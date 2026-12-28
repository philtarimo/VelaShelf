package com.example.velashelf.ui.home

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.BackdropMode
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.MediaItem
import com.example.velashelf.player.PlaybackStatus
import com.example.velashelf.ui.components.RemoteImages
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.Scrim
import com.example.velashelf.ui.theme.ThemeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * What the picture behind Home is of: the highlighted favorite and, while the viewer is in the
 * top shelf on a show or film, that card.
 */
internal data class BackdropArt(val app: LauncherApp, val title: MediaItem? = null)

/**
 * Everything behind the top of Home, in one place, as far as [mode] allows:
 *  - [AppBackdrop]: the highlighted app's colour or show, or the highlighted card's own picture;
 *  - [LiveBackdrop]: a muted live picture while Live TV (or On Now) is highlighted.
 * Both sit behind the rows, so nothing on Home moves as they come and go.
 */
@Composable
internal fun HomeBackdrop(
    mode: BackdropMode,
    art: BackdropArt?,
    artActive: Boolean,
    showArtFor: (LauncherApp) -> String?,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    channel: PreviewChannel?,
    liveActive: Boolean,
    onLiveStatus: (PlaybackStatus) -> Unit,
    liveModifier: Modifier,
) {
    AppBackdrop(art, artActive && mode == BackdropMode.EVERYTHING, showArtFor, loadArtwork)
    LiveBackdrop(channel, liveActive && mode != BackdropMode.OFF, onLiveStatus, liveModifier)
}

/**
 * The full-screen picture behind Home, for the highlighted favorite (Live TV has its own live
 * picture instead, in [LiveBackdrop]):
 *  - a show or film highlighted in the top shelf: its own picture (a poster is softened instead,
 *    as a tall picture cropped to the screen would be all forehead);
 *  - an app that shares shows (or has Popular titles): its first one's artwork, softened so the
 *    cards on top stay clear;
 *  - any other app: a wash in its own colour;
 *  - the wallpaper still shows through at the bottom, where the app rows sit.
 *
 * Show pictures are softened once (a tiny copy scaled back up) and cached, so
 * nothing is blurred live: live blur is what made a TV stick slow before.
 */
@Composable
private fun AppBackdrop(
    art: BackdropArt?,
    active: Boolean,
    showArtFor: (LauncherApp) -> String?,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    modifier: Modifier = Modifier,
) {
    val target = art?.takeUnless { it.app.isLiveTv }
    val shown = active && target != null
    // Waits for the viewer to stop on something, so sweeping along a row doesn't load and fade a
    // picture for every card passed. Showing the first one, and hiding, happen at once.
    var settled by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        if (target != null && settled != null) delay(SettleDelay)
        settled = target
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 500 else 300), label = "backdrop")
    if (alpha == 0f && !shown) return
    Box(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.fadeBottom()) {
        Crossfade(targetState = settled, animationSpec = tween(450), label = "backdropApp") { shownArt ->
            if (shownArt != null) BackdropLayer(shownArt.app, shownArt.title, showArtFor(shownArt.app), loadArtwork)
        }
    }
}

private val SettleDelay = 400.milliseconds

@Composable
private fun BackdropLayer(app: LauncherApp, title: MediaItem?, showArt: String?, loadArtwork: suspend (LauncherApp) -> AppArtwork) {
    val context = LocalContext.current
    val artwork = rememberArtwork(app, loadArtwork)
    val light = ThemeState.palette.isLight
    val tint = (if (app.isFolder) Accent else artwork?.tint) ?: Color(0xFF4A5B7D)

    val titleArt = title?.imageUri
    val show by produceState<ImageBitmap?>(null, titleArt, showArt) {
        val uri = titleArt ?: showArt
        value = uri?.let { u ->
            // The card's own picture, from the same cache and at the same size as the card on
            // screen, so it costs no extra download or memory. A wide picture fills the screen
            // as it is, sharp; only a tall poster (stretched far past its size to fill a wide
            // screen) is softened, and just enough to hide that.
            val picture = RemoteImages.load(context, u) ?: return@let null
            if (picture.width >= picture.height * 1.2f) picture
            else Softened.get("show:$u") { soften(picture, 160) }
        }
    }
    // No show picture: a glow made from the app's own card. Only its colors are kept (white and
    // grey drop out, so a logo on white doesn't blur into smudges) and spread across the screen.
    val card = artwork?.card
    val glow by produceState<ImageBitmap?>(null, card, show == null, app.isFolder) {
        value = if (card != null && titleArt == null && showArt == null && !app.isFolder) {
            Softened.get("glow:${app.id}:${app.version}") { colorGlow(card) }
        } else null
    }
    val glowAlpha by animateFloatAsState(if (glow != null && show == null) 0.6f else 0f, tween(450), label = "backdropGlow")
    val wide = show?.let { it.width >= it.height * 1.2f } == true
    // Fades in over the colour once loaded, rather than popping.
    val showAlpha by animateFloatAsState(if (show != null) 0.9f else 0f, tween(350), label = "backdropShow")
    Box(Modifier.fillMaxSize()) {
        // The app's colour: deep (or, in Daylight, pale) across the screen, with a soft glow of
        // its brighter shade from the top right. A blurred banner was tried here, but most
        // banners are a logo on white, which blurs into dark smudges.
        val far = if (light) Color.White else Color.Black
        Box(
            Modifier.fillMaxSize()
                .background(Brush.verticalGradient(0f to lerp(tint, far, 0.45f), 1f to lerp(tint, far, 0.85f)))
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            0f to lerp(tint, Color.White, if (light) 0.55f else 0.10f).copy(alpha = 0.85f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.85f, size.height * 0.05f),
                            radius = size.width * 0.75f,
                        )
                    )
                    drawRect(
                        Brush.radialGradient(
                            0f to tint.copy(alpha = 0.35f),
                            1f to Color.Transparent,
                            center = Offset(size.width * 0.1f, size.height * 0.75f),
                            radius = size.width * 0.5f,
                        )
                    )
                },
        )
        glow?.let { DriftingGlow(it, glowAlpha) }
        // A show's own picture, when there is one, covers the colour.
        show?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = if (wide) FilterQuality.Medium else FilterQuality.Low,
                alpha = showAlpha,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Keeps the clock, the shelf and the cards readable on any picture, in either theme. A
        // sharp picture, with detail right behind the status row, gets a little more at the top.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Scrim.copy(alpha = if (wide && show != null) 0.55f else 0.45f),
                    0.5f to Scrim.copy(alpha = if (show != null) 0.35f else 0.15f),
                    1f to Scrim.copy(alpha = 0.25f),
                )
            )
        )
    }
}

/**
 * Softened copies of posters, made once and kept: two or three (about 3 MB each; wide pictures
 * aren't softened), enough to go back and forth along the favorites without remaking them, without
 * holding on to memory a TV stick needs.
 */
internal object Softened {
    private val cache = object : LruCache<String, ImageBitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    /** Only Home's backdrop uses these, so they go as soon as another app is in front. */
    fun clear() = cache.evictAll()

    suspend fun get(key: String, make: suspend () -> ImageBitmap?): ImageBitmap? {
        cache.get(key)?.let { return it }
        return make()?.also { cache.put(key, it) }
    }
}

/**
 * The glow, drifting very slowly (a slight sway and breathing over half a minute), so Home feels
 * alive without anything to watch. Only a transform: the picture isn't redrawn, so it costs next
 * to nothing, and the clock behind the drift runs only while a glow is on screen.
 */
@Composable
private fun DriftingGlow(glow: ImageBitmap, alpha: Float) {
    val drift = rememberInfiniteTransition(label = "glowDrift")
    val sway by drift.animateFloat(-1f, 1f, infiniteRepeatable(tween(26_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "sway")
    val breathe by drift.animateFloat(0f, 1f, infiniteRepeatable(tween(19_000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breathe")
    Image(
        glow,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.Medium,
        alpha = alpha,
        // Enlarged a little first, so the sway never shows an edge.
        modifier = Modifier.fillMaxSize().graphicsLayer {
            val grow = 1.14f + 0.05f * breathe
            scaleX = grow
            scaleY = grow
            translationX = size.width * 0.04f * sway
            translationY = size.height * 0.025f * (breathe - 0.5f)
        },
    )
}

/**
 * The app card's colors as a soft glow: shrunk to a few dozen pixels, with every pale or grey
 * pixel (the white behind most logos, and black) made clear, the rest a little richer and never
 * glaring, then scaled back up in steps so it spreads smoothly. Null when the card has almost no
 * color of its own, so the plain color wash shows instead.
 */
private suspend fun colorGlow(art: ImageBitmap): ImageBitmap? = withContext(Dispatchers.Default) {
    runCatching {
        var bitmap = art.asAndroidBitmap()
        if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val w = 40
        val h = (w * bitmap.height / bitmap.width.coerceAtLeast(1)).coerceIn(1, 40)
        val tiny = Bitmap.createScaledBitmap(bitmap, w, h, true).copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(w * h)
        tiny.getPixels(pixels, 0, w, 0, 0, w, h)
        val hsv = FloatArray(3)
        var colored = 0
        for (i in pixels.indices) {
            android.graphics.Color.colorToHSV(pixels[i], hsv)
            val a = android.graphics.Color.alpha(pixels[i])
            if (a > 128 && hsv[1] > 0.3f && hsv[2] > 0.25f) {
                hsv[1] = (hsv[1] * 1.15f).coerceAtMost(1f)
                hsv[2] = hsv[2].coerceAtMost(0.75f)
                pixels[i] = android.graphics.Color.HSVToColor(255, hsv)
                colored++
            } else {
                pixels[i] = 0
            }
        }
        if (colored < pixels.size * 0.03f) {
            tiny.recycle()
            return@runCatching null
        }
        tiny.setPixels(pixels, 0, w, 0, 0, w, h)
        // Down once more and up in two steps: the colors spread into soft clouds, without blocks.
        val smaller = Bitmap.createScaledBitmap(tiny, w / 2, (h / 2).coerceAtLeast(1), true)
        val mid = Bitmap.createScaledBitmap(smaller, 160, (160 * h / w).coerceAtLeast(1), true)
        val out = Bitmap.createScaledBitmap(mid, 720, (720 * h / w).coerceAtLeast(1), true)
        listOf(tiny, smaller, mid).forEach { if (it !== out) it.recycle() }
        out.asImageBitmap()
    }.getOrNull()
}

/**
 * A soft, blurred-looking copy of [art]: shrunk to [across] pixels wide, which throws away the
 * detail, then scaled back up with smoothing so it stretches over the screen without blocks.
 */
private suspend fun soften(art: ImageBitmap, across: Int): ImageBitmap? = withContext(Dispatchers.Default) {
    runCatching {
        var bitmap = art.asAndroidBitmap()
        // Hardware bitmaps (Android 8+) can't be drawn into a software one.
        if (android.os.Build.VERSION.SDK_INT >= 26 && bitmap.config == Bitmap.Config.HARDWARE) {
            bitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val w = across
        val h = (across * bitmap.height / bitmap.width.coerceAtLeast(1)).coerceAtLeast(1)
        val tiny = Bitmap.createScaledBitmap(bitmap, w, h, true)
        // Back up to a fixed width (not a multiple), so a tall poster stays within the cache.
        val outW = 720
        val smooth = Bitmap.createScaledBitmap(tiny, outW, (outW * h / w).coerceAtLeast(1), true)
        if (tiny !== smooth) tiny.recycle()
        smooth.asImageBitmap()
    }.getOrNull()
}
