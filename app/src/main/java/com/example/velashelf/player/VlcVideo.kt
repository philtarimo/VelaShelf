package com.example.velashelf.player

import androidx.core.net.toUri
import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** One LibVLC instance for the whole process (it's expensive to create). */
object VlcEngine {
    @Volatile
    private var instance: LibVLC? = null

    fun get(context: Context): LibVLC = instance ?: synchronized(this) {
        instance ?: LibVLC(
            context.applicationContext,
            arrayListOf(
                "--network-caching=1500",
                "--live-caching=1500",
                // No software deinterlacing: on a TV stick it pins the CPU (and forces every hardware
                // decoded frame to be copied back to the CPU). TV decoders deinterlace by themselves.
                "--deinterlace=0",
                "--audio-time-stretch",
                "--no-sub-autodetect-file",
                "--no-spu",
            ),
        ).also { instance = it }
    }

    /**
     * One thread for every player's blocking calls, so they run in the order they were asked
     * for: a preview's stop always finishes before the full-screen player starts tuning.
     */
    internal val worker: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "vlc-player") }

    /**
     * Every live player, so the full-screen one can stop the others first. Snapshot state (added
     * and removed on the main thread, from play() and release()) so [playing] is re-read when a player comes or goes.
     */
    internal val controllers = mutableStateListOf<VlcController>()

    /**
     * True while some player is really tuning or showing a stream; one that failed, ended or was
     * stopped doesn't count. The video wallpaper pauses meanwhile, so a TV stick never decodes
     * two videos at once, and resumes as soon as the picture goes.
     */
    val playing: Boolean
        get() = mediaPlaying || controllers.any { it.status == PlaybackStatus.Buffering || it.status == PlaybackStatus.Playing }

    /** True while Live TV's Media3 player (see [LiveVideo]) is tuning or showing a stream. */
    internal var mediaPlaying by mutableStateOf(false)

    /**
     * Lets go of every VLC player's stream, for a player that isn't VLC and needs the tuner and
     * the hardware decoder to itself (as a full-screen VLC player does for itself in play()).
     */
    /** Done once every player has stopped (and anything asked of them before has finished). */
    internal fun stopAll(): Future<*> = worker.submit { controllers.toList().forEach { it.stopNow() } }
}

enum class PlaybackStatus { Idle, Buffering, Playing, Error }

/** How audio is sent to the TV. */
enum class AudioMode(val vlcModule: String) {
    /** Android AudioTrack: multichannel PCM, the normal choice. */
    STANDARD("android_audiotrack"),

    /** OpenSL ES: always mixed down to stereo; works on devices that stay silent with surround. */
    STEREO("opensles_android"),
}

/**
 * Wraps one libVLC player. Every libVLC call that can block (play, stop, release) runs on a
 * private background thread, so network streams never freeze the remote's navigation.
 */
class VlcController(context: Context, audioMode: AudioMode) {
    private val libVlc = VlcEngine.get(context)
    val player = MediaPlayer(libVlc)
    private val worker = VlcEngine.worker

    var status by mutableStateOf(PlaybackStatus.Idle)
        private set

    /** Human-readable audio state, e.g. "Track 1 - [English]" or "No audio track". */
    var audioInfo by mutableStateOf<String?>(null)
        private set

    @Volatile
    private var currentUrl: String? = null

    @Volatile
    private var released = false

    // The stream this player was last asked to play, for [PreviewGuard].
    @Volatile
    private var sessionUrl: String? = null
    private var sessionMuted = false
    @Volatile
    private var sessionPlayed = false

    // Sound Sync for the full-screen player, in microseconds (VLC: above 0 holds the sound back).
    @Volatile
    private var audioDelayUs = 0L

    init {
        player.setAudioOutput(audioMode.vlcModule)
        player.setEventListener { event ->
            when (event.type) {
                MediaPlayer.Event.Opening -> status = PlaybackStatus.Buffering
                MediaPlayer.Event.Buffering ->
                    if (event.buffering < 100f && status != PlaybackStatus.Playing) status = PlaybackStatus.Buffering
                MediaPlayer.Event.Playing -> {
                    status = PlaybackStatus.Playing
                    sessionPlayed = true
                    ensureAudio()
                    // VLC starts every stream with no delay, so each one gets it again.
                    applyAudioDelay()
                }
                MediaPlayer.Event.Vout -> if (player.isPlaying) status = PlaybackStatus.Playing
                MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESSelected -> ensureAudio()
                MediaPlayer.Event.EncounteredError, MediaPlayer.Event.EndReached -> status = PlaybackStatus.Error
                MediaPlayer.Event.Stopped -> if (status != PlaybackStatus.Error) status = PlaybackStatus.Idle
            }
        }
    }

    /**
     * TV broadcasts often announce their audio a moment after the video, and libVLC can end up
     * with no audio track selected. Pick the first real one when that happens.
     */
    private fun ensureAudio() {
        if (released) return
        worker.execute {
            if (released) return@execute
            runCatching {
                val tracks = player.audioTracks?.filter { it.id >= 0 }.orEmpty()
                if (tracks.isEmpty()) {
                    audioInfo = "No audio track"
                    return@runCatching
                }
                if (player.audioTrack < 0) player.setAudioTrack(tracks.first().id)
                val selected = tracks.firstOrNull { it.id == player.audioTrack } ?: tracks.first()
                audioInfo = selected.name
            }.onFailure { Log.w(TAG, "audio track check failed", it) }
        }
    }

    fun play(url: String, muted: Boolean, restart: Boolean = false) {
        if (released) return
        if (url != sessionUrl) {
            endSession()
            sessionUrl = url
            sessionMuted = muted
            sessionPlayed = false
            // Here on the main thread, in order with stop(), so a stop can never be undone by a
            // late write; it's on disk well before libVLC opens the stream.
            if (muted) PreviewGuard.starting(url)
        }
        currentUrl = url
        status = PlaybackStatus.Buffering
        audioInfo = null
        // Registered here (not while the screen is built) so it never changes state mid-layout.
        if (this !in VlcEngine.controllers) VlcEngine.controllers += this
        worker.execute {
            if (released || currentUrl != url) return@execute
            // The full-screen player comes first: stop any preview still holding the tuner or
            // the hardware decoder, or this stream may fall back to slow software decoding.
            if (!muted) VlcEngine.controllers.filter { it !== this }.forEach { it.stopNow() }
            // A restart lets go of the old sound output, so the same stream opens on the new one.
            if (restart) runCatching { player.stop() }
            if (player.isPlaying && player.media?.uri?.toString() == url) {
                // Already on this stream (e.g. surfed away and back before the switch ran), so no
                // new player events will arrive: restore the state play() just reset.
                status = PlaybackStatus.Playing
                ensureAudio()
                return@execute
            }
            val media = Media(libVlc, url.toUri()).apply {
                setHWDecoderEnabled(true, false)
                if (muted) addOption(":no-audio")
            }
            player.media = media
            media.release()
            player.play()
        }
    }

    fun stop() {
        currentUrl = null
        endSession()
        status = PlaybackStatus.Idle
        audioInfo = null
        if (released) return
        // Also stops a stream that is still tuning: isPlaying is false until the first frame, and
        // leaving it would keep the tuner and the hardware decoder busy.
        worker.execute { if (!released && currentUrl == null) runCatching { player.stop() } }
    }

    /** Live TV's Sound Sync: below 0 the sound comes earlier, above 0 later. */
    fun setSoundOffset(ms: Int) {
        val us = ms * 1_000L
        if (us == audioDelayUs) return
        audioDelayUs = us
        applyAudioDelay()
    }

    private fun applyAudioDelay() {
        if (released) return
        worker.execute { if (!released) runCatching { player.setAudioDelay(audioDelayUs) } }
    }

    /** On the worker thread: let go of the stream at once because another player needs it. */
    internal fun stopNow() {
        if (released) return
        currentUrl = null
        endSession()
        runCatching { player.stop() }
    }

    fun release() {
        if (released) return
        released = true
        VlcEngine.controllers -= this
        endSession()
        player.setEventListener(null)
        runCatching { player.detachViews() }
        worker.execute {
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }

    /** This player let go of its stream normally, so the stream didn't take the app down. */
    private fun endSession() {
        val url = sessionUrl ?: return
        sessionUrl = null
        if (sessionMuted) PreviewGuard.survived(url) else if (sessionPlayed) PreviewGuard.allow(url)
    }

    private companion object {
        const val TAG = "VlcController"
    }
}

/**
 * Renders a libVLC stream. Playback only runs while the host is in front (RESUMED), so the Home
 * preview lets go of the tuner and the hardware video decoder the moment another app starts —
 * before that app needs the decoder for its own video.
 */
@Composable
fun VlcVideo(
    url: String?,
    muted: Boolean,
    modifier: Modifier = Modifier,
    fillScreen: Boolean = false,
    useTextureView: Boolean = false,
    audioMode: AudioMode = AudioMode.STANDARD,
    /** Changing it opens the stream again (the TV changed its sound output). */
    restartKey: Int = 0,
    /** Live TV's Sound Sync in milliseconds; previews have no sound, so it's left alone for them. */
    soundOffsetMs: Int = 0,
    onStatus: (PlaybackStatus) -> Unit = {},
    onAudioInfo: (String?) -> Unit = {},
) {
    val context = LocalContext.current
    val controller = remember(audioMode) { VlcController(context, audioMode) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)

    DisposableEffect(controller) {
        onDispose { controller.release() }
    }

    // Keyed so a new controller (audio mode changed) gets a fresh view attached to it; the factory
    // alone runs only once and would leave the new player with no surface.
    key(controller) {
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
    }

    var playedKey by remember(controller) { mutableIntStateOf(restartKey) }
    LaunchedEffect(controller, url, active, restartKey) {
        if (active && url != null) {
            controller.play(url, muted, restart = restartKey != playedKey)
            playedKey = restartKey
        } else {
            controller.stop()
        }
    }

    val status = controller.status
    LaunchedEffect(status) { onStatus(status) }
    LaunchedEffect(controller, soundOffsetMs, muted) { if (!muted) controller.setSoundOffset(soundOffsetMs) }

    val audio = controller.audioInfo
    LaunchedEffect(audio) { onAudioInfo(audio) }
}
