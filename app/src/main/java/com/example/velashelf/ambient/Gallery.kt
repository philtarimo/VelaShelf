package com.example.velashelf.ambient

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Shadow
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.example.velashelf.data.AmbientPrefs
import com.example.velashelf.data.FrameStyle
import com.example.velashelf.data.GallerySource
import com.example.velashelf.data.Http
import com.example.velashelf.ui.theme.ClockFont
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** A picture for the Gallery, with what to say about it (nothing, for the viewer's own picture). */
class GalleryPiece(val image: ImageBitmap, val title: String?, val credit: String?)

/**
 * Pictures for the Gallery's collections, all free to show:
 *  - paintings and prints from three museums' open-access collections (all CC0, no account or
 *    key): the Art Institute of Chicago, the Metropolitan Museum of Art and the Cleveland Museum
 *    of Art, mixed in every collection. Their searches put the best-known works first;
 *  - space photos from NASA's image library (NASA images are public domain).
 */
object MuseumArt {
    private const val TAG = "MuseumArt"
    private const val SEARCH = "https://api.artic.edu/api/v1/artworks/search"
    private const val NASA = "https://images-api.nasa.gov/search"
    private const val PER_PAGE = 40

    /** A picture found online: its full image for the screensaver, a small one for browsing. */
    class Work(val title: String, val credit: String?, val imageUrl: String, val previewUrl: String)

    private val queue = ArrayDeque<Work>()
    private var queueFor: String? = null

    /** Pictures kept on the TV for each collection; the Gallery cycles through these. */
    private const val KEEP = 30

    /** How often one new picture is fetched once a collection has its [KEEP]. */
    private const val NEW_EVERY_MS = 60 * 60_000L

    private var lastShownFile: File? = null

    /**
     * The next picture for [collection]. Pictures are kept on the TV and shown again, so the
     * Gallery downloads one picture an hour once it has [KEEP] of a collection, not one every few
     * minutes (that would be about half a gigabyte a day with the screensaver on all day). It
     * also keeps working offline from what it has.
     */
    suspend fun next(context: Context, collection: GallerySource): GalleryPiece? = withContext(Dispatchers.IO) {
        // Your favourites and your own photos: only what's saved, nothing fetched, never cleared.
        GalleryLibrary.folderFor(context, collection)?.let { own ->
            val pool = GalleryLibrary.pictures(own)
            val file = (pool - setOfNotNull(lastShownFile)).randomOrNull() ?: pool.randomOrNull() ?: return@withContext null
            lastShownFile = file
            return@withContext read(file)
        }
        val dir = folder(context, collection)
        // Pictures kept from before every picture filled the screen may be tall: they go first, so
        // they don't count towards the set and new wide ones are fetched in their place.
        val kept = dir.listFiles { f -> f.extension == "jpg" }.orEmpty().filter { keepIfWide(it) }.sortedBy { it.lastModified() }
        val fetchNew = kept.size < KEEP || System.currentTimeMillis() - (kept.lastOrNull()?.lastModified() ?: 0L) > NEW_EVERY_MS
        if (fetchNew) {
            repeat(3) {
                val work = nextWork(collection) ?: return@repeat
                // Up to 20 MB: the Met's only TV-sharp image is its original (about 4000 px, 8 MB).
                val bytes = runCatching { Http.getBytes(work.imageUrl, timeoutMs = 30000, maxBytes = 20 * 1024 * 1024) }
                    .onFailure { Log.w(TAG, "image failed: ${it.message}") }
                    .getOrNull() ?: return@repeat
                val bitmap = decode(bytes) ?: return@repeat
                // NASA doesn't say a photo's shape until it's here; a tall one is passed over.
                if (!isWide(bitmap.width, bitmap.height)) return@repeat
                // Kept at TV size: a large original is saved as the smaller picture already decoded.
                val file = keep(dir, if (bytes.size > 2_500_000) jpeg(bitmap) else bytes, work.title, work.credit)
                // Oldest first out, so the set slowly renews.
                (kept + listOfNotNull(file)).dropLast(KEEP).forEach { old ->
                    old.delete()
                    File(old.path.removeSuffix(".jpg") + ".json").delete()
                }
                lastShownFile = file
                return@withContext GalleryPiece(bitmap.asImageBitmap(), work.title, work.credit)
            }
        }
        // From what's on the TV: this collection's pictures, or any collection's when offline and
        // this one has none yet. Never the same picture twice in a row.
        val pool = kept.ifEmpty {
            File(context.cacheDir, "gallery").walkTopDown().filter { it.isFile && it.extension == "jpg" && keepIfWide(it) }.toList()
        }
        val file = (pool - setOfNotNull(lastShownFile)).randomOrNull() ?: pool.randomOrNull() ?: return@withContext null
        lastShownFile = file
        read(file)
    }

    /** For Browse: the pictures of [collection] already kept on the TV, newest first. */
    fun keptFiles(context: Context, collection: GallerySource): List<File> =
        folder(context, collection).listFiles { f -> f.extension == "jpg" }.orEmpty()
            .filter { keepIfWide(it) }.sortedByDescending { it.lastModified() }

    /** For Browse: more pictures of [collection] online, beyond what's kept. Empty offline. */
    suspend fun online(collection: GallerySource): List<Work> = withContext(Dispatchers.IO) {
        runCatching {
            if (collection == GallerySource.SPACE) nasa() else art(collection)
        }.getOrDefault(emptyList())
    }

    /** Each collection's own folder; Seasonal has one per season, so old seasons drop away. */
    private fun folder(context: Context, collection: GallerySource): File {
        val season = if (collection == GallerySource.SEASONAL) "-" + museumSearch(collection)?.first?.substringBefore(' ') else ""
        return File(File(context.cacheDir, "gallery"), collection.name.lowercase() + season).apply { mkdirs() }
    }

    private suspend fun nextWork(collection: GallerySource): Work? {
        // Seasonal changes its search with the season, so it counts as a new collection then.
        val search = museumSearch(collection)
        val key = "${collection.name}:${search?.first}"
        if (key != queueFor) {
            queue.clear()
            queueFor = key
        }
        if (queue.isEmpty()) {
            val found = runCatching {
                if (collection == GallerySource.SPACE) nasa() else art(collection)
            }.onFailure { Log.w(TAG, "search failed: ${it.message}") }.getOrDefault(emptyList())
            queue.addAll(found.shuffled())
        }
        return queue.removeFirstOrNull()
    }

    /**
     * A collection's art from all three museums at once (the Art Institute of Chicago, the
     * Metropolitan Museum of Art and the Cleveland Museum of Art), mixed so no one museum leads.
     * Each search is on its own: one museum being down leaves the other two.
     */
    private suspend fun art(collection: GallerySource): List<Work> = coroutineScope {
        val search = museumSearch(collection) ?: return@coroutineScope emptyList()
        val chicago = async { runCatching { museum(search.first, search.second) }.getOrDefault(emptyList()) }
        val met = async { runCatching { met(collection, search.first) }.getOrDefault(emptyList()) }
        val cleveland = async { runCatching { cleveland(collection, search.first, search.second) }.getOrDefault(emptyList()) }
        val lists = listOf(chicago.await().shuffled(), met.await().shuffled(), cleveland.await().shuffled())
        // Take turns, one from each museum, so the mix is even.
        (0 until lists.maxOf { it.size }).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
    }

    /**
     * The Metropolitan Museum of Art: public-domain works (Open Access, CC0). Its search gives object
     * numbers; each object is then fetched for its title, artist and images. It doesn't give a
     * picture's shape, so tall ones are passed over once downloaded.
     */
    private suspend fun met(collection: GallerySource, query: String): List<Work> = coroutineScope {
        val base = "https://collectionapi.metmuseum.org/public/collection/v1.1"
        val q = when (collection) {
            GallerySource.JAPANESE_PRINTS -> "ukiyo-e landscape"
            GallerySource.IMPRESSIONISTS -> "impressionism"
            else -> query
        }
        val filters = when (collection) {
            GallerySource.MUSEUM -> "&isHighlight=true&medium=Paintings"
            GallerySource.JAPANESE_PRINTS -> ""
            else -> "&medium=Paintings"
        }
        val url = "$base/search?q=" + URLEncoder.encode(q, "UTF-8") + "&hasImages=true&isPublicDomain=true$filters&limit=80&offset=0"
        val ids = JSONObject(Http.getString(url, timeoutMs = 15000, maxBytes = 1024 * 1024)).optJSONArray("objectIDs") ?: return@coroutineScope emptyList()
        val picked = (0 until ids.length()).map { ids.optLong(it) }.filter { it > 0 }.shuffled().take(16)
        picked.map { id ->
            async {
                runCatching {
                    val o = JSONObject(Http.getString("$base/objects/$id", timeoutMs = 15000, maxBytes = 512 * 1024))
                    val full = o.optString("primaryImage").takeIf { it.startsWith("http") }
                    if (!o.optBoolean("isPublicDomain") || full == null) return@runCatching null
                    val artist = o.optString("artistDisplayName").ifBlank { null }
                    val date = o.optString("objectDate").ifBlank { null }
                    Work(
                        title = o.optString("title").ifBlank { "Untitled" },
                        credit = listOfNotNull(artist, date).joinToString(", ").ifBlank { null },
                        imageUrl = full,
                        previewUrl = o.optString("primaryImageSmall").takeIf { it.startsWith("http") } ?: full,
                    )
                }.getOrNull()
            }
        }.awaitAll().filterNotNull()
    }

    /**
     * The Cleveland Museum of Art: its Open Access works (CC0), which come with each picture's size,
     * so only wide ones are taken. The large "print" image is used on screen, the web one to browse.
     */
    private fun cleveland(collection: GallerySource, query: String, type: String): List<Work> {
        val highlights = collection == GallerySource.MUSEUM
        val q = if (collection == GallerySource.JAPANESE_PRINTS) "woodblock" else query
        val url = "https://openaccess-api.clevelandart.org/api/artworks/?q=" + URLEncoder.encode(q, "UTF-8") +
            "&cc0=1&has_image=1&type=" + URLEncoder.encode(type, "UTF-8") + (if (highlights) "&highlight=1" else "") +
            // The first hundred results, picked from at random: many searches have only a few dozen,
            // so a random page further in would often be empty.
            "&limit=100&skip=0"
        val data = JSONObject(Http.getString(url, timeoutMs = 15000, maxBytes = 4 * 1024 * 1024)).optJSONArray("data") ?: return emptyList()
        return (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val images = o.optJSONObject("images") ?: return@mapNotNull null
            val web = images.optJSONObject("web") ?: return@mapNotNull null
            val w = web.optString("width").toIntOrNull() ?: web.optInt("width")
            val h = web.optString("height").toIntOrNull() ?: web.optInt("height")
            if (w <= 0 || h <= 0 || !isWide(w, h)) return@mapNotNull null
            val webUrl = web.optString("url").takeIf { it.startsWith("http") } ?: return@mapNotNull null
            val printUrl = images.optJSONObject("print")?.optString("url")?.takeIf { it.startsWith("http") }
            // "Jan Gossaert (Flemish, c. 1475–1532)" → "Jan Gossaert".
            val artist = o.optJSONArray("creators")?.optJSONObject(0)?.optString("description")?.substringBefore(" (")?.ifBlank { null }
            val date = o.optString("creation_date").ifBlank { null }
            Work(
                title = o.optString("title").ifBlank { "Untitled" },
                credit = listOfNotNull(artist, date).joinToString(", ").ifBlank { null },
                imageUrl = printUrl ?: webUrl,
                previewUrl = webUrl,
            )
        }
    }

    /** A decoded picture as a JPEG, to keep a large original at the size it's shown. */
    private fun jpeg(bitmap: Bitmap): ByteArray =
        java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }.toByteArray()

    /** The museum search and the kind of work to keep, for a collection. */
    private fun museumSearch(collection: GallerySource): Pair<String, String>? = when (collection) {
        GallerySource.MUSEUM -> "painting" to "Painting"
        GallerySource.IMPRESSIONISTS -> "impressionism" to "Painting"
        GallerySource.LANDSCAPES -> "landscape" to "Painting"
        GallerySource.JAPANESE_PRINTS -> "Japanese woodblock" to "Print"
        GallerySource.SEASONAL -> when (java.util.Calendar.getInstance().get(java.util.Calendar.MONTH)) {
            11, 0, 1 -> "winter snow"
            2, 3, 4 -> "spring flowers"
            5, 6, 7 -> "summer sea"
            else -> "autumn"
        } to "Painting"
        GallerySource.SPACE, GallerySource.WALLPAPER, GallerySource.FAVOURITES, GallerySource.PHOTOS -> null
    }

    private fun museum(query: String, type: String): List<Work> {
        val url = SEARCH + "?q=" + URLEncoder.encode(query, "UTF-8") +
            "&" + URLEncoder.encode("query[term][is_public_domain]", "UTF-8") + "=true" +
            "&fields=title,artist_title,date_display,image_id,artwork_type_title,thumbnail" +
            "&limit=$PER_PAGE&page=${Random.nextInt(1, 11)}"
        val data = JSONObject(Http.getString(url, timeoutMs = 15000, maxBytes = 2 * 1024 * 1024)).optJSONArray("data") ?: JSONArray()
        return (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val imageId = o.optString("image_id").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
            if (o.optString("artwork_type_title") != type) return@mapNotNull null
            // Wide pictures only: every picture fills the screen, and a tall one would lose most
            // of itself to the crop. The museum reports each work's shape with its thumbnail.
            val thumb = o.optJSONObject("thumbnail")
            val w = thumb?.optInt("width") ?: 0
            val h = thumb?.optInt("height") ?: 0
            if (w <= 0 || h <= 0 || !isWide(w, h)) return@mapNotNull null
            val artist = o.optString("artist_title").takeIf { it.isNotBlank() && it != "null" }
            val date = o.optString("date_display").takeIf { it.isNotBlank() && it != "null" }
            Work(
                title = o.optString("title").ifBlank { "Untitled" },
                credit = listOfNotNull(artist, date).joinToString(", ").ifBlank { null },
                // IIIF at 1686 px wide, the museum's larger standard size: sharp on a 1080p TV.
                imageUrl = "https://www.artic.edu/iiif/2/$imageId/full/1686,/0/default.jpg",
                // 400 px: one of the sizes the museum serves (it refuses others, such as 480).
                previewUrl = "https://www.artic.edu/iiif/2/$imageId/full/400,/0/default.jpg",
            )
        }
    }

    private fun nasa(): List<Work> {
        val topic = listOf("nebula", "galaxy", "earth from space", "hubble", "aurora from space", "saturn").random()
        val url = NASA + "?q=" + URLEncoder.encode(topic, "UTF-8") + "&media_type=image&page_size=40&page=${Random.nextInt(1, 4)}"
        val items = JSONObject(Http.getString(url, timeoutMs = 15000, maxBytes = 4 * 1024 * 1024))
            .optJSONObject("collection")?.optJSONArray("items") ?: return emptyList()
        return (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val data = item.optJSONArray("data")?.optJSONObject(0) ?: return@mapNotNull null
            val links = item.optJSONArray("links") ?: return@mapNotNull null
            // The 1280-px "medium" copy: sharp enough on a TV, and light to download.
            val hrefs = (0 until links.length()).mapNotNull { links.optJSONObject(it)?.optString("href") }
            val image = hrefs.firstOrNull { it.endsWith("~medium.jpg") } ?: return@mapNotNull null
            val preview = hrefs.firstOrNull { it.endsWith("~small.jpg") || it.endsWith("~thumb.jpg") } ?: image
            Work(
                title = data.optString("title").ifBlank { "Space" },
                credit = data.optString("secondary_creator").ifBlank { "NASA" },
                imageUrl = image,
                previewUrl = preview,
            )
        }
    }

    /** Wide enough to fill a widescreen TV with only a little cropped: 5:4 or wider. */
    private fun isWide(width: Int, height: Int) = width >= height * 1.25f

    /** True for a wide picture; a tall one is deleted with its title file. */
    private fun keepIfWide(file: File): Boolean = isWide(file).also { wide ->
        if (!wide) {
            file.delete()
            File(file.path.removeSuffix(".jpg") + ".json").delete()
        }
    }

    private fun isWide(file: File): Boolean {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        return bounds.outWidth > 0 && isWide(bounds.outWidth, bounds.outHeight)
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1600 || bounds.outHeight / (sample * 2) >= 1600) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    /** Saves a picture and its title and credit beside it; returns the picture's file. */
    private fun keep(dir: File, bytes: ByteArray, title: String, credit: String?): File? = runCatching {
        val name = System.currentTimeMillis().toString()
        val image = File(dir, "$name.jpg")
        image.writeBytes(bytes)
        File(dir, "$name.json").writeText(JSONObject().put("title", title).put("credit", credit ?: "").toString())
        image
    }.getOrNull()

    private fun read(image: File): GalleryPiece? = runCatching {
        val bitmap = decode(image.readBytes()) ?: return null
        val json = runCatching { JSONObject(File(image.path.removeSuffix(".jpg") + ".json").readText()) }.getOrNull()
        GalleryPiece(bitmap.asImageBitmap(), json?.optString("title")?.ifBlank { null }, json?.optString("credit")?.ifBlank { null })
    }.getOrNull()
}

/**
 * Gallery: a picture filling the screen, framed by the TV or a drawn frame, changing every few
 * minutes with a slow cross-fade, so nothing stays on screen long enough to burn into an OLED
 * screen.
 */
@Composable
fun GalleryScene(prefs: AmbientPrefs, wallpaper: ImageBitmap?, corner: @Composable (Modifier, Color) -> Unit) {
    val context = LocalContext.current
    val useWallpaper = prefs.gallerySource == GallerySource.WALLPAPER && wallpaper != null
    val piece by produceState<GalleryPiece?>(null, useWallpaper, wallpaper, prefs.gallerySource) {
        if (useWallpaper) {
            value = GalleryPiece(wallpaper, null, null)
            return@produceState
        }
        while (true) {
            // "Your Wallpaper" with no picture to frame (a colour or video wallpaper) hangs paintings instead.
            val collection = if (prefs.gallerySource == GallerySource.WALLPAPER) GallerySource.MUSEUM else prefs.gallerySource
            val next = MuseumArt.next(context, collection)
            // Gallery is the default screensaver, so a new TV with no internet yet shows the Home
            // wallpaper until the first picture arrives, rather than a black screen.
            value = next ?: value ?: wallpaper?.let { GalleryPiece(it, null, null) }
            // Try again soon if nothing could be shown yet (no network at all).
            delay(if (next == null) 30.seconds else 4.minutes)
        }
    }
    // Every picture fills the screen. A drawn frame runs round the screen's edge, and the mat is a
    // slim pale mount inside it: a print framed to the size of the TV. With "Your TV's Frame" the
    // bezel is the frame. Only wide pictures are hung (see MuseumArt), so filling crops little.
    // OLED care: with each picture the frame, the mat's edge, the clock and the caption move a few
    // pixels, so no line or letter stays in one place for hours with the Gallery on all day.
    val shift by produceState(0.5f, piece) { value = Random.nextFloat() }
    val drift = (shift * 16f - 8f).dp
    val framed = prefs.frame != FrameStyle.TV

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Crossfade(targetState = piece, animationSpec = tween(2500), label = "gallery") { shown ->
            if (shown != null) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val short = min(maxWidth, maxHeight)
                    // About a real frame's proportion to its picture; it varies a little with each picture (OLED care).
                    val frameWidth = if (framed) short * 0.05f * (0.85f + 0.3f * shift) else 0.dp
                    val matWidth = if (prefs.mat) short * 0.03f * (1.2f - 0.4f * shift) else 0.dp
                    Box(
                        Modifier
                            .fillMaxSize()
                            .padding(frameWidth)
                            .then(if (prefs.mat) Modifier.background(MatColour).padding(matWidth) else Modifier),
                    ) {
                        val tall = shown.image.width < shown.image.height * 1.2f
                        if (tall) {
                            // Your own photos can be tall, and filling a widescreen would cut most
                            // of one away. It shows whole, over a soft, enlarged copy of itself.
                            Image(
                                shown.image,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize().blur(48.dp).graphicsLayer { alpha = 0.55f },
                            )
                        }
                        Image(
                            shown.image,
                            contentDescription = shown.title,
                            contentScale = if (tall) ContentScale.Fit else ContentScale.Crop,
                            // What's cut, if anything, comes a little more from the bottom than the
                            // top: skies and faces tend to sit high in a picture.
                            alignment = if (tall) Alignment.Center else BiasAlignment(0f, -0.25f),
                            modifier = Modifier
                                .fillMaxSize()
                                // A fine bevel where the picture meets the mat.
                                .then(if (prefs.mat) Modifier.border(1.dp, Color.Black.copy(alpha = 0.2f)) else Modifier),
                        )
                    }
                    // The frame itself: mitred moulding with grain and depth, over the edge of the mat.
                    FrameArt(prefs.frame, frameWidth, Modifier.fillMaxSize())
                    if (prefs.caption && shown.title != null) {
                        Caption(
                            shown,
                            Color.White,
                            Modifier.align(Alignment.BottomEnd)
                                .padding(end = frameWidth + matWidth + 40.dp + drift, bottom = frameWidth + matWidth + 24.dp - drift / 2),
                        )
                    }
                }
            }
        }
        // Clear of a frame and mat at the edge.
        corner(Modifier.align(Alignment.TopStart).padding(start = 72.dp + drift, top = 48.dp + drift / 2), Color.White)
    }
}

private val MatColour = Color(0xFFEAE6DD)

@Composable
private fun Caption(piece: GalleryPiece, ink: Color, modifier: Modifier) {
    // Light text gets a soft shadow so it reads over a picture that fills the screen.
    val shadow = if (ink == Color.White) Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), blurRadius = 10f) else null
    Column(modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.End) {
        Text(
            piece.title.orEmpty(),
            style = TextStyle(fontFamily = ClockFont, fontSize = 18.sp, fontStyle = FontStyle.Italic, shadow = shadow),
            color = ink.copy(alpha = 0.8f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        piece.credit?.let {
            Text(
                it,
                style = TextStyle(fontFamily = ClockFont, fontSize = 15.sp, shadow = shadow),
                color = ink.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
