package com.example.velashelf.player

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.util.VLCVideoLayout

/** One LibVLC instance for the whole process (it's expensive to create). */
object VlcEngine {
    @Volatile
    private var instance: LibVLC? = null

    fun get(context: Context): LibVLC = instance ?: synchronized(this) {
        instance ?: LibVLC(
            context.applicationContext,
            arrayListOf(
                "--network-caching=1200",
                "--live-caching=1200",
                "--deinterlace=1",
                "--deinterlace-mode=yadif2x",
                "--audio-time-stretch",
                "--no-sub-autodetect-file",
            ),
        ).also { instance = it }
    }
}

enum class PlaybackStatus { Idle, Buffering, Playing, Error }

class VlcController(context: Context) {
    private val libVlc = VlcEngine.get(context)
    val player = MediaPlayer(libVlc)
    var status by mutableStateOf(PlaybackStatus.Idle)
        private set

    private var currentUrl: String? = null

    init {
        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Opening -> status = PlaybackStatus.Buffering
                MediaPlayer.Event.Buffering ->
                    if (event.buffering < 100f && status != PlaybackStatus.Playing) status = PlaybackStatus.Buffering
                MediaPlayer.Event.Playing, MediaPlayer.Event.Vout ->
                    if (event.type == MediaPlayer.Event.Playing || player.isPlaying) status = PlaybackStatus.Playing
                MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> status = PlaybackStatus.Error
                MediaPlayer.Event.Stopped -> if (status != PlaybackStatus.Error) status = PlaybackStatus.Idle
            }
        }
    }

    fun play(url: String, muted: Boolean) {
        if (url == currentUrl && player.isPlaying) return
        currentUrl = url
        status = PlaybackStatus.Buffering
        val media = Media(libVlc, Uri.parse(url)).apply {
            setHWDecoderEnabled(true, false)
            addOption(":network-caching=1200")
            addOption(":deinterlace=1")
            if (muted) addOption(":no-audio")
        }
        player.media = media
        media.release()
        player.play()
    }

    fun stop() {
        val wasLoaded = currentUrl != null
        currentUrl = null
        // Also stop a stream that is still tuning: isPlaying is false until the first frame, and
        // leaving it would keep the tuner busy after Home goes to the background.
        if (wasLoaded || player.isPlaying) player.stop()
        status = PlaybackStatus.Idle
    }

    fun release() {
        player.setEventListener(null)
        runCatching { player.stop() }
        runCatching { player.detachViews() }
        player.release()
    }
}

/**
 * Renders a libVLC stream. Playback only runs while the host lifecycle is STARTED, so the muted
 * Top Shelf preview stops as soon as another app is launched and resumes when Home comes back.
 */
@Composable
fun VlcVideo(
    url: String?,
    muted: Boolean,
    modifier: Modifier = Modifier,
    fillScreen: Boolean = false,
    useTextureView: Boolean = false,
    onStatus: (PlaybackStatus) -> Unit = {},
) {
    val context = LocalContext.current
    val controller = remember { VlcController(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            VLCVideoLayout(ctx).also { layout ->
                controller.player.attachViews(layout, null, false, useTextureView)
                controller.player.videoScale = if (fillScreen) {
                    MediaPlayer.ScaleType.SURFACE_FIT_SCREEN
                } else {
                    MediaPlayer.ScaleType.SURFACE_BEST_FIT
                }
            }
        },
    )

    LaunchedEffect(url, active) {
        if (active && url != null) controller.play(url, muted) else controller.stop()
    }

    val status = controller.status
    LaunchedEffect(status) { onStatus(status) }
}
