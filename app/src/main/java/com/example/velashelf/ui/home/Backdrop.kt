package com.example.velashelf.ui.home

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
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
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.ui.components.RemoteImages
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.Scrim
import com.example.velashelf.ui.theme.ThemeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The full-screen picture behind Home, for the highlighted favorite (Live TV has its own live
 * picture instead, in [LiveBackdrop]):
 *  - an app that shares shows: its first show's artwork, softened so the cards on top stay clear;
 *  - any other app: a wash in its own colour;
 *  - the wallpaper still shows through at the bottom, where the app rows sit.
 *
 * Show pictures are softened once (a tiny copy scaled back up) and cached, so
 * nothing is blurred live: live blur is what made a TV stick slow before.
 */
@Composable
internal fun AppBackdrop(
    app: LauncherApp?,
    active: Boolean,
    showArtFor: (LauncherApp) -> String?,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    modifier: Modifier = Modifier,
) {
    val shown = active && app != null && !app.isLiveTv
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(if (shown) 500 else 300), label = "backdrop")
    if (alpha == 0f && !shown) return
    Box(modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }.fadeBottom()) {
        Crossfade(targetState = app?.takeUnless { it.isLiveTv }, animationSpec = tween(450), label = "backdropApp") { target ->
            if (target != null) BackdropLayer(target, showArtFor(target), loadArtwork)
        }
    }
}

@Composable
private fun BackdropLayer(app: LauncherApp, showArt: String?, loadArtwork: suspend (LauncherApp) -> AppArtwork) {
    val context = LocalContext.current
    val artwork = rememberArtwork(app, loadArtwork)
    val light = ThemeState.palette.isLight
    val tint = (if (app.isFolder) Accent else artwork?.tint) ?: Color(0xFF4A5B7D)

    val show by produceState<ImageBitmap?>(null, showArt) {
        value = showArt?.let { uri ->
            Softened.get("show:$uri") { RemoteImages.load(context, uri, maxWidth = 640)?.let { soften(it, 48) } }
        }
    }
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
        // A show's own picture, when the app shares one, covers the colour.
        show?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Low,
                alpha = 0.9f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        // Keeps the clock, the shelf and the cards readable on any picture, in either theme.
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Scrim.copy(alpha = 0.45f),
                    0.5f to Scrim.copy(alpha = if (show != null) 0.35f else 0.15f),
                    1f to Scrim.copy(alpha = 0.25f),
                )
            )
        )
    }
}

/** Softened copies of artwork, made once and kept. */
private object Softened {
    private val cache = object : LruCache<String, ImageBitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    suspend fun get(key: String, make: suspend () -> ImageBitmap?): ImageBitmap? {
        cache.get(key)?.let { return it }
        return make()?.also { cache.put(key, it) }
    }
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
        val smooth = Bitmap.createScaledBitmap(tiny, w * 12, h * 12, true)
        if (tiny !== smooth) tiny.recycle()
        smooth.asImageBitmap()
    }.getOrNull()
}
