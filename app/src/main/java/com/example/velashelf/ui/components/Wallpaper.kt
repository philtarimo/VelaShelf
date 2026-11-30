package com.example.velashelf.ui.components

import androidx.core.net.toUri
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.player.VlcEngine
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * What the app background is painted with: a vertical gradient, optionally under a picture.
 * [dim] (0-0.8) darkens it in Night or washes it out in Daylight ([light]) so text stays legible.
 */
@Immutable
class WallpaperPaint(
    val colors: List<Color>,
    val image: ImageBitmap? = null,
    val dim: Float = 0.45f,
    val light: Boolean = false,
)

val LocalWallpaper = staticCompositionLocalOf { WallpaperPaint(Wallpaper.MIDNIGHT.colors) }

/** Paints the wallpaper over [area], anchored at the current origin. */
fun DrawScope.drawWallpaper(wallpaper: WallpaperPaint, area: Size) {
    drawRect(Brush.verticalGradient(wallpaper.colors, startY = 0f, endY = area.height), size = area)
    val image = wallpaper.image
    if (image != null) {
        // Cover-crop the picture.
        val scale = max(area.width / image.width, area.height / image.height)
        val srcW = (area.width / scale).roundToInt().coerceIn(1, image.width)
        val srcH = (area.height / scale).roundToInt().coerceIn(1, image.height)
        drawImage(
            image = image,
            srcOffset = IntOffset((image.width - srcW) / 2, (image.height - srcH) / 2),
            srcSize = IntSize(srcW, srcH),
            dstSize = IntSize(area.width.roundToInt(), area.height.roundToInt()),
        )
    }
    drawWallpaperScrim(wallpaper, area, hasPicture = image != null)
}

/** The dim (Night) or wash (Daylight) layer over a wallpaper picture, video or gradient. */
fun DrawScope.drawWallpaperScrim(wallpaper: WallpaperPaint, area: Size, hasPicture: Boolean) {
    if (wallpaper.light) {
        // Daylight turns even the darkest gradient into a soft pastel.
        val wash = if (hasPicture) 0.30f + wallpaper.dim * 0.7f else 0.82f
        drawRect(Color.White.copy(alpha = wash.coerceAtMost(0.9f)), size = area)
    } else if (hasPicture) {
        drawRect(Color.Black.copy(alpha = wallpaper.dim), size = area)
    }
}

/**
 * A muted, looping video drawn cover-cropped behind everything. It only plays while the screen is
 * in front, so it never competes with another app for the video decoder.
 */
@Composable
fun VideoWallpaper(uri: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    // Paused while a Live TV picture plays (e.g. the Home preview): a TV stick can't decode two
    // videos at once without slowing everything down, and the preview covers it anyway.
    val active = state.isAtLeast(Lifecycle.State.RESUMED) && VlcEngine.playing == 0
    val player = remember(uri) { VideoLoop(context, uri.toUri()) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, active) { player.setActive(active) }
    AndroidView(
        modifier = modifier,
        factory = { ctx -> TextureView(ctx).also { player.attach(it) } },
    )
}

/** MediaPlayer bound to a TextureView, scaled to cover the view like a background image. */
private class VideoLoop(private val context: android.content.Context, private val uri: Uri) {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var view: TextureView? = null
    private var active = false
    private var videoW = 0
    private var videoH = 0

    fun attach(textureView: TextureView) {
        view = textureView
        textureView.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                surface = Surface(st)
                startIfReady()
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = fit()
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                stopPlayer()
                surface?.release()
                surface = null
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
    }

    fun setActive(value: Boolean) {
        active = value
        if (value) startIfReady() else stopPlayer()
    }

    private fun startIfReady() {
        val target = surface ?: return
        if (!active || player != null) return
        player = runCatching {
            MediaPlayer().apply {
                setDataSource(context, uri)
                setSurface(target)
                isLooping = true
                setVolume(0f, 0f)
                setOnVideoSizeChangedListener { _, w, h ->
                    videoW = w
                    videoH = h
                    fit()
                }
                setOnPreparedListener { it.start() }
                setOnErrorListener { _, what, extra ->
                    Log.w("VideoWallpaper", "playback error $what/$extra")
                    true
                }
                prepareAsync()
            }
        }.onFailure { Log.w("VideoWallpaper", "can't play $uri", it) }.getOrNull()
    }

    private fun fit() {
        val v = view ?: return
        if (videoW <= 0 || videoH <= 0 || v.width <= 0 || v.height <= 0) return
        // TextureView stretches the video to the view; undo that and scale up to cover instead.
        val viewW = v.width.toFloat()
        val viewH = v.height.toFloat()
        val scale = max(viewW / videoW, viewH / videoH)
        val sx = videoW * scale / viewW
        val sy = videoH * scale / viewH
        v.setTransform(Matrix().apply { setScale(sx, sy, viewW / 2f, viewH / 2f) })
    }

    private fun stopPlayer() {
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
    }

    fun release() {
        active = false
        stopPlayer()
    }
}
