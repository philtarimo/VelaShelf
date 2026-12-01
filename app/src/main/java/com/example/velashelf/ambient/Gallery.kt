package com.example.velashelf.ambient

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
 *  - paintings and prints from the Art Institute of Chicago's open-access collection (CC0, no
 *    account or key). Its search puts the best-known works first, so a random page among the
 *    first few dozen keeps each collection to well-known pieces;
 *  - space photos from NASA's image library (NASA images are public domain).
 */
object MuseumArt {
    private const val TAG = "MuseumArt"
    private const val SEARCH = "https://api.artic.edu/api/v1/artworks/search"
    private const val NASA = "https://images-api.nasa.gov/search"
    private const val PER_PAGE = 40

    private class Work(val title: String, val credit: String?, val imageUrl: String)

    private val queue = ArrayDeque<Work>()
    private var queueFor: String? = null

    /** The next picture for [collection], or the last one shown when offline. */
    suspend fun next(context: Context, collection: GallerySource): GalleryPiece? = withContext(Dispatchers.IO) {
        repeat(3) {
            val work = nextWork(collection) ?: return@repeat
            val bytes = runCatching { Http.getBytes(work.imageUrl, timeoutMs = 20000, maxBytes = 8 * 1024 * 1024) }
                .onFailure { Log.w(TAG, "image failed: ${it.message}") }
                .getOrNull() ?: return@repeat
            val bitmap = decode(bytes) ?: return@repeat
            keep(context, bytes, work.title, work.credit)
            return@withContext GalleryPiece(bitmap.asImageBitmap(), work.title, work.credit)
        }
        lastShown(context)
    }

    private fun nextWork(collection: GallerySource): Work? {
        // Seasonal changes its search with the season, so it counts as a new collection then.
        val search = museumSearch(collection)
        val key = "${collection.name}:${search?.first}"
        if (key != queueFor) {
            queue.clear()
            queueFor = key
        }
        if (queue.isEmpty()) {
            val found = runCatching {
                if (collection == GallerySource.SPACE) nasa() else search?.let { (q, type) -> museum(q, type) }.orEmpty()
            }.onFailure { Log.w(TAG, "search failed: ${it.message}") }.getOrDefault(emptyList())
            queue.addAll(found.shuffled())
        }
        return queue.removeFirstOrNull()
    }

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
        GallerySource.SPACE, GallerySource.WALLPAPER -> null
    }

    private fun museum(query: String, type: String): List<Work> {
        val url = SEARCH + "?q=" + URLEncoder.encode(query, "UTF-8") +
            "&" + URLEncoder.encode("query[term][is_public_domain]", "UTF-8") + "=true" +
            "&fields=title,artist_title,date_display,image_id,artwork_type_title" +
            "&limit=$PER_PAGE&page=${Random.nextInt(1, 11)}"
        val data = JSONObject(Http.getString(url, timeoutMs = 15000, maxBytes = 2 * 1024 * 1024)).optJSONArray("data") ?: JSONArray()
        return (0 until data.length()).mapNotNull { i ->
            val o = data.optJSONObject(i) ?: return@mapNotNull null
            val imageId = o.optString("image_id").takeIf { it.isNotBlank() && it != "null" } ?: return@mapNotNull null
            if (o.optString("artwork_type_title") != type) return@mapNotNull null
            val artist = o.optString("artist_title").takeIf { it.isNotBlank() && it != "null" }
            val date = o.optString("date_display").takeIf { it.isNotBlank() && it != "null" }
            Work(
                title = o.optString("title").ifBlank { "Untitled" },
                credit = listOfNotNull(artist, date).joinToString(", ").ifBlank { null },
                // IIIF at 1686 px wide, the museum's larger standard size: sharp on a 1080p TV.
                imageUrl = "https://www.artic.edu/iiif/2/$imageId/full/1686,/0/default.jpg",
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
            val image = (0 until links.length()).mapNotNull { links.optJSONObject(it)?.optString("href") }
                .firstOrNull { it.endsWith("~medium.jpg") } ?: return@mapNotNull null
            Work(
                title = data.optString("title").ifBlank { "Space" },
                credit = data.optString("secondary_creator").ifBlank { "NASA" },
                imageUrl = image,
            )
        }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1600 || bounds.outHeight / (sample * 2) >= 1600) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    // The last painting is kept on disk, so the Gallery still has something to hang offline.
    private fun files(context: Context) = File(context.cacheDir, "gallery_last.jpg") to File(context.cacheDir, "gallery_last.json")

    private fun keep(context: Context, bytes: ByteArray, title: String, credit: String?) {
        runCatching {
            val (image, info) = files(context)
            image.writeBytes(bytes)
            info.writeText(JSONObject().put("title", title).put("credit", credit ?: "").toString())
        }
    }

    private fun lastShown(context: Context): GalleryPiece? = runCatching {
        val (image, info) = files(context)
        if (!image.exists()) return null
        val bitmap = decode(image.readBytes()) ?: return null
        val json = runCatching { JSONObject(info.readText()) }.getOrNull()
        GalleryPiece(bitmap.asImageBitmap(), json?.optString("title")?.ifBlank { null }, json?.optString("credit")?.ifBlank { null })
    }.getOrNull()
}

/**
 * Gallery: one framed picture on a dark wall, like art hanging in a room, changing every few
 * minutes with a slow cross-fade. The whole picture shifts a little each time, so no edge stays
 * in one place long enough to burn into an OLED screen.
 */
@Composable
fun GalleryScene(prefs: AmbientPrefs, wallpaper: ImageBitmap?, corner: @Composable (Modifier) -> Unit) {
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
            MuseumArt.next(context, collection)?.let { value = it }
            // Try again soon if nothing could be shown yet (no network at all).
            delay(if (value == null) 30.seconds else 4.minutes)
        }
    }
    val nudge by produceState(0 to 0, piece) { value = Random.nextInt(-10, 11) to Random.nextInt(-8, 9) }

    Box(
        Modifier.fillMaxSize().background(
            // A dim wall, slightly lighter at the top, as if lit from above.
            Brush.verticalGradient(0f to Color(0xFF26252A), 1f to Color(0xFF111114))
        ),
    ) {
        Crossfade(targetState = piece, animationSpec = tween(2500), label = "gallery") { shown ->
            if (shown != null) {
                BoxWithConstraints(
                    Modifier.fillMaxSize().offset(nudge.first.dp, nudge.second.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    // Leaves the corners free for the clock (top left) and the caption (bottom right).
                    FramedPicture(shown, prefs, maxWidth * 0.64f, maxHeight * 0.66f)
                    if (prefs.caption && shown.title != null) {
                        Caption(shown, Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 36.dp))
                    }
                }
            }
        }
        corner(Modifier.align(Alignment.TopStart).padding(start = 56.dp, top = 40.dp))
    }
}

/** The picture fitted inside [maxW] × [maxH], counting its mat and frame. */
@Composable
private fun FramedPicture(piece: GalleryPiece, prefs: AmbientPrefs, maxW: Dp, maxH: Dp) {
    val frameWidth = if (prefs.frame == FrameStyle.NONE) 0.dp else 16.dp
    val aspect = piece.image.width.toFloat() / piece.image.height.coerceAtLeast(1)
    // The mat is a set share of the picture's shorter side, so it looks the same on any shape.
    val matShare = if (prefs.mat) 0.09f else 0f
    // Solve for the picture size that, with mat and frame added, fits the space.
    val byWidth = (maxW - frameWidth * 2) / (1f + 2 * matShare * minOf(1f, 1f / aspect))
    val byHeight = (maxH - frameWidth * 2) / (1f + 2 * matShare * minOf(1f, aspect)) * aspect
    val pictureW = min(byWidth, byHeight)
    val pictureH = pictureW / aspect
    val mat = min(pictureW, pictureH) * matShare

    val frameBrush = when (prefs.frame) {
        FrameStyle.BLACK -> Brush.linearGradient(listOf(Color(0xFF2A2A2D), Color(0xFF0B0B0C)))
        FrameStyle.WHITE -> Brush.linearGradient(listOf(Color(0xFFFAF8F3), Color(0xFFD9D5CC)))
        FrameStyle.WOOD -> Brush.linearGradient(listOf(Color(0xFF8A5A36), Color(0xFF5A3720), Color(0xFF7A4E2E)))
        FrameStyle.NONE -> null
    }
    Box(
        Modifier
            .shadow(28.dp, RectangleShape)
            .then(if (frameBrush != null) Modifier.background(frameBrush).padding(frameWidth) else Modifier)
            .then(if (prefs.mat) Modifier.background(Color(0xFFEFECE5)).padding(mat) else Modifier),
    ) {
        Image(
            piece.image,
            contentDescription = piece.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(pictureW, pictureH)
                // A fine bevel where the picture meets the mat.
                .then(if (prefs.mat) Modifier.border(1.dp, Color.Black.copy(alpha = 0.18f)) else Modifier),
        )
    }
}

@Composable
private fun Caption(piece: GalleryPiece, modifier: Modifier) {
    Column(modifier.widthIn(max = 420.dp), horizontalAlignment = Alignment.End) {
        Text(
            piece.title.orEmpty(),
            style = TextStyle(fontFamily = ClockFont, fontSize = 18.sp, fontStyle = FontStyle.Italic),
            color = Color.White.copy(alpha = 0.78f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        piece.credit?.let {
            Text(
                it,
                style = TextStyle(fontFamily = ClockFont, fontSize = 15.sp),
                color = Color.White.copy(alpha = 0.55f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
