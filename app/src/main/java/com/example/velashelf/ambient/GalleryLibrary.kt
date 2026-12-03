package com.example.velashelf.ambient

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.exifinterface.media.ExifInterface
import com.example.velashelf.data.GallerySource
import com.example.velashelf.data.Http
import com.example.velashelf.ui.components.RemoteImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * One picture in Browse: either saved on the TV ([file]) or still online ([work]).
 * [key] identifies the picture itself, so the same painting is one favourite wherever it's seen.
 */
class GalleryItem(
    val key: String,
    val title: String?,
    val credit: String?,
    val file: File? = null,
    val work: MuseumArt.Work? = null,
)

/**
 * The pictures that are the viewer's own: favourites starred in Browse, and their own photos. Both
 * are kept in the app's files (not its cache), so they stay until removed and work offline.
 */
object GalleryLibrary {
    /** Bumped on every change, so Browse and the screensaver see new favourites and photos at once. */
    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes

    /** Photos are stored no larger than this on their long side: sharp on a 4K TV, light to keep. */
    private const val MAX_SIDE = 2560

    private fun favourites(context: Context) = File(context.filesDir, "gallery/favourites").apply { mkdirs() }
    private fun photos(context: Context) = File(context.filesDir, "gallery/photos").apply { mkdirs() }

    /** The folder of a collection that's the viewer's own, or null for the online ones. */
    fun folderFor(context: Context, collection: GallerySource): File? = when (collection) {
        GallerySource.FAVOURITES -> favourites(context)
        GallerySource.PHOTOS -> photos(context)
        else -> null
    }

    fun pictures(dir: File): List<File> =
        dir.listFiles { f -> f.extension == "jpg" }.orEmpty().sortedByDescending { it.lastModified() }

    /** What Browse shows for [collection]: saved pictures first, then (for online ones) more to find. */
    suspend fun items(context: Context, collection: GallerySource): List<GalleryItem> = withContext(Dispatchers.IO) {
        folderFor(context, collection)?.let { dir -> return@withContext pictures(dir).map { itemFor(it) } }
        val kept = MuseumArt.keptFiles(context, collection).map { itemFor(it) }
        val seen = kept.mapTo(HashSet()) { it.key }
        val online = MuseumArt.online(collection)
            .map { GalleryItem(keyOf(it.title, it.credit), it.title, it.credit, work = it) }
            .filter { seen.add(it.key) }
        (kept + online).take(48)
    }

    private fun itemFor(file: File): GalleryItem {
        val info = runCatching { JSONObject(sidecar(file).readText()) }.getOrNull()
        val title = info?.optString("title")?.ifBlank { null }
        val credit = info?.optString("credit")?.ifBlank { null }
        return GalleryItem(info?.optString("key")?.ifBlank { null } ?: keyOf(title, credit, file.name), title, credit, file = file)
    }

    private fun keyOf(title: String?, credit: String?, fallback: String = "") =
        if (title == null && credit == null) fallback else "${title.orEmpty()}|${credit.orEmpty()}"

    private fun sidecar(image: File) = File(image.path.removeSuffix(".jpg") + ".json")

    /** The keys of every favourite, to show their stars. */
    suspend fun favouriteKeys(context: Context): Set<String> = withContext(Dispatchers.IO) {
        pictures(favourites(context)).mapTo(HashSet()) { itemFor(it).key }
    }

    /** Stars [item]: its full picture is saved among the favourites (downloaded if it's online). */
    suspend fun addFavourite(context: Context, item: GalleryItem): Boolean = withContext(Dispatchers.IO) {
        // A file can be gone by now (removed from My Favourites a moment ago): then it's not saved.
        val bytes = item.file?.let { runCatching { it.readBytes() }.getOrNull() }
            // Up to 20 MB: the Met's sharp images are originals of 8 MB and more.
            ?: item.work?.let { runCatching { Http.getBytes(it.imageUrl, timeoutMs = 30000, maxBytes = 20 * 1024 * 1024) }.getOrNull() }
            ?: return@withContext false
        // Kept at TV size, like photos: a museum original would otherwise take 8 MB or more.
        val kept = if (bytes.size > 2_500_000) tvJpeg(bytes) ?: return@withContext false else bytes
        save(favourites(context), kept, item.title, item.credit, item.key)
        true
    }

    suspend fun removeFavourite(context: Context, key: String) = withContext(Dispatchers.IO) {
        pictures(favourites(context)).filter { itemFor(it).key == key }.forEach { delete(it) }
        _changes.value++
    }

    /** Deletes one of the viewer's own photos (or a favourite, from My Favourites). */
    suspend fun delete(context: Context, item: GalleryItem) = withContext(Dispatchers.IO) {
        item.file?.let { delete(it) }
        _changes.value++
    }

    private fun delete(file: File) {
        file.delete()
        sidecar(file).delete()
    }

    /**
     * Adds a photo from its bytes (sent from a phone, or picked on the TV): turned the right way up,
     * scaled to at most [MAX_SIDE] on its long side, and saved as JPEG. False if it isn't a picture.
     */
    suspend fun importPhoto(context: Context, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val jpeg = tvJpeg(bytes) ?: return@withContext false
        save(photos(context), jpeg, null, null, null)
        true
    }

    /** [bytes] as a JPEG turned the right way up and at most [MAX_SIDE] on its long side; null if not a picture. */
    private fun tvJpeg(bytes: ByteArray): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        // Phones store which way up a photo was taken separately from its pixels.
        val turn = runCatching {
            when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (turn != 0f) bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(turn) }, true)
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest > MAX_SIDE) {
            val k = MAX_SIDE.toFloat() / longest
            bitmap = Bitmap.createScaledBitmap(bitmap, (bitmap.width * k).toInt(), (bitmap.height * k).toInt(), true)
        }
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
        return out.toByteArray()
    }

    /** Adds the photos picked on the TV; returns how many were pictures. */
    suspend fun importUris(context: Context, uris: List<Uri>): Int {
        var added = 0
        for (uri in uris) {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            } ?: continue
            if (importPhoto(context, bytes)) added++
        }
        return added
    }

    private fun save(dir: File, bytes: ByteArray, title: String?, credit: String?, key: String?) {
        val name = System.currentTimeMillis().toString() + (0..999).random()
        File(dir, "$name.jpg").writeBytes(bytes)
        File(dir, "$name.json").writeText(
            JSONObject().put("title", title.orEmpty()).put("credit", credit.orEmpty()).put("key", key.orEmpty()).toString()
        )
        _changes.value++
    }

    /** A small picture of [item] for Browse's grid, or a large one for viewing it. */
    suspend fun picture(context: Context, item: GalleryItem, maxWidth: Int): ImageBitmap? {
        item.file?.let { file ->
            return withContext(Dispatchers.IO) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
                    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
                }.getOrNull()
            }
        }
        val work = item.work ?: return null
        if (maxWidth <= 640) return RemoteImages.load(context, work.previewUrl, maxWidth)
        // The full picture can be a museum original of 8 MB and more, beyond the general image
        // loader's limit; it's fetched here and shrunk to the screen as it's decoded.
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = Http.getBytes(work.imageUrl, timeoutMs = 30000, maxBytes = 20 * 1024 * 1024)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= maxWidth) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
}
