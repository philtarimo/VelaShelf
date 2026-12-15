package com.example.velashelf.glance

import androidx.core.graphics.scale
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Does nothing itself: Android only hands the list of playing media sessions to apps that hold
 * notification-listener access, and this service is how VelaShelf holds it.
 */
class MediaListener : NotificationListenerService()

data class NowPlaying(
    val title: String,
    val artist: String?,
    val packageName: String,
    val playing: Boolean,
    val art: ImageBitmap?,
)

/**
 * Follows whichever media session is active (music, podcasts, a cast video…). [artWidth] is how
 * wide, in pixels, the artwork is kept: small for Home's thumbnail, larger for the screensaver.
 */
class NowPlayingSource(private val context: Context, private val artWidth: Int = 96) {

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state

    private val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
    private val component = ComponentName(context, MediaListener::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var controller: MediaController? = null
    private var started = false

    val hasAccess: Boolean
        get() = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list -> follow(list.orEmpty()) }

    // What the followed session last said. Kept from its callbacks rather than asked for again:
    // many apps report their playback position every second or so, and asking would fetch the
    // whole artwork from that app each time, in the middle of its video.
    private var metadata: MediaMetadata? = null
    private var playbackState: Int? = null
    private var art: ImageBitmap? = null

    private val callback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // Only playing/paused matters here, not the position ticking along.
            if (state?.state == playbackState) return
            playbackState = state?.state
            publish()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            this@NowPlayingSource.metadata = metadata
            art = scaledArt(metadata)
            publish()
        }
        override fun onSessionDestroyed() = follow(runCatching { manager.getActiveSessions(component) }.getOrDefault(emptyList()))
    }

    fun start() {
        if (started || !hasAccess) return
        runCatching {
            manager.addOnActiveSessionsChangedListener(sessionsListener, component, main)
            follow(manager.getActiveSessions(component))
            started = true
        }.onFailure { Log.w(TAG, "media sessions unavailable", it) }
    }

    fun stop() {
        if (!started) return
        runCatching { manager.removeOnActiveSessionsChangedListener(sessionsListener) }
        controller?.unregisterCallback(callback)
        controller = null
        metadata = null
        playbackState = null
        art = null
        started = false
        _state.value = null
    }

    private fun follow(sessions: List<MediaController>) {
        // Prefer whatever is actually playing; otherwise the most recent session.
        val next = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: sessions.firstOrNull()
        if (next?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = next
            next?.registerCallback(callback, main)
            // Asked once per session; its callbacks keep these up to date from here.
            metadata = next?.metadata
            playbackState = next?.playbackState?.state
            art = scaledArt(metadata)
        }
        publish()
    }

    /** The session's artwork, [artWidth] wide: shown as a thumbnail. */
    private fun scaledArt(meta: MediaMetadata?): ImageBitmap? {
        val art: Bitmap = meta?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: return null
        // Never wider than the app gave it (scaling up only blurs), and kept within 1 to 3 widths
        // tall: a very wide banner would otherwise round to 0 (a crash) and a very tall one would
        // waste memory.
        val width = artWidth.coerceAtMost(art.width).coerceAtLeast(1)
        return runCatching { art.scale(width, (width * art.height / art.width.coerceAtLeast(1)).coerceIn(1, width * 3)).asImageBitmap() }.getOrNull()
    }

    private fun publish() {
        val c = controller
        val meta = metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        if (c == null || meta == null || title.isNullOrBlank()) {
            _state.value = null
            return
        }
        // Equal to the last one (same art, same state) unless something shown changed, so
        // nothing on screen is redrawn for nothing.
        _state.value = NowPlaying(
            title = title,
            artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE),
            packageName = c.packageName,
            playing = playbackState == PlaybackState.STATE_PLAYING,
            art = art,
        )
    }

    fun playPause() {
        val c = controller ?: return
        if (c.playbackState?.state == PlaybackState.STATE_PLAYING) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() = controller?.transportControls?.skipToNext()

    fun previous() = controller?.transportControls?.skipToPrevious()

    /** Shell command that grants VelaShelf the listener access. */
    val grantCommand: String get() = "cmd notification allow_listener ${component.flattenToString()}"

    private companion object {
        const val TAG = "NowPlaying"
    }
}
