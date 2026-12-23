package com.example.velashelf.player

import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioCapabilities
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Live TV's full-screen picture and sound.
 *
 * Played by Media3, Android's own media player (the one most TV apps are built on), because it
 * keeps sound and picture together on TVs whose sound output VLC misjudges: on one TV VLC put the
 * voice ahead of the lips, or behind them, depending on its version, where every other app was
 * in sync. Media3 also tells the TV each channel's frame rate, so a TV that can switch to match
 * (a 120 Hz panel showing 60 fps sport, say) moves more smoothly.
 *
 * VLC still plays what Media3 can't: a stream type it doesn't handle (UDP, RTSP…), a channel
 * whose picture or sound this TV can't decode with its own decoders, and a stream that won't open.
 * Stereo compatibility is Media3 too, mixed down to two channels here ([StereoMix]), so it keeps
 * the TV's own lip sync (tunneled playback), which VLC can't use.
 */
@Composable
fun LiveVideo(
    url: String?,
    audioMode: AudioMode,
    onStatus: (PlaybackStatus) -> Unit,
    onAudioInfo: (String?) -> Unit,
    modifier: Modifier = Modifier,
    /** Sound against picture in milliseconds: below 0 the sound comes earlier, above 0 later; null is Automatic. */
    soundOffsetMs: Int? = null,
) {
    // Per channel: the next channel tries Media3 again.
    var useVlc by remember(url) { mutableStateOf(false) }
    // The TV changed its sound output (or woke up): open the stream again on the new one.
    val soundOutput = rememberSoundOutputChanges()
    val vlcOnly = url?.let { !it.startsWith("http://") && !it.startsWith("https://") } == true
    if (url == null || vlcOnly || useVlc) {
        VlcVideo(url = url, muted = false, audioMode = audioMode, restartKey = soundOutput, soundOffsetMs = soundOffsetMs ?: 0, onStatus = onStatus, onAudioInfo = onAudioInfo, modifier = modifier)
    } else {
        // A new player when Stereo is switched: its sound output is built in.
        val stereo = audioMode == AudioMode.STEREO
        key(stereo) {
            MediaVideo(url, stereo, soundOutput, soundOffsetMs, onStatus, onAudioInfo, onCantPlay = { useVlc = true }, modifier)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MediaVideo(
    url: String,
    stereo: Boolean,
    soundOutput: Int,
    soundOffsetMs: Int?,
    onStatus: (PlaybackStatus) -> Unit,
    onAudioInfo: (String?) -> Unit,
    onCantPlay: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val active = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val status by rememberUpdatedState(onStatus)
    val audio by rememberUpdatedState(onAudioInfo)
    val cantPlay by rememberUpdatedState(onCantPlay)

    // Read by the player's own thread on every clock tick, so a change shows at once.
    val sync = remember { SoundSync() }
    SideEffect { sync.offsetUs = (soundOffsetMs ?: 0) * 1_000L }

    // Tunneled playback: the TV's own hardware keeps picture and sound together, counting every
    // delay on the way to the speakers (a soundbar's or receiver's on HDMI, the TV's own sound
    // processing) that Android doesn't tell apps about. It's how YouTube and Netflix keep lips in
    // step on TVs. Off for a channel whose picture didn't show with it (then tried without), on a TV
    // where that keeps happening, and once the viewer set Sound Sync by hand, which it would ignore (until it's back on Automatic).
    var tunnelOff by remember(url) { mutableStateOf(false) }
    val tunnel = soundOffsetMs == null && !tunnelOff && Tunneling.allowed(context)
    val selector = remember { DefaultTrackSelector(context) }
    // For the player's listener, made once: always this channel's switch.
    val dropTunnel by rememberUpdatedState { tunnelOff = true }

    val player = remember {
        // Antenna and IPTV streams are MPEG transport streams; these let a channel start on its
        // first decodable picture and find H.264 pictures in streams that don't mark them.
        val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
        )
        ExoPlayer.Builder(
            context,
            // A second decoder is tried before giving up on a format (some TVs list one that fails).
            object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioOutputPlaybackParams: Boolean): AudioSink? {
                    val sink = if (stereo) {
                        // Stereo compatibility: every channel's sound decoded here (never sent on
                        // as Dolby to the TV or a soundbar) and mixed down to two channels. Built
                        // without a context on purpose: given one, Media3 asks the TV what it takes
                        // and ignores the capabilities set here, sending Dolby on past the mix.
                        DefaultAudioSink.Builder()
                            .setAudioCapabilities(AudioCapabilities.DEFAULT_AUDIO_CAPABILITIES)
                            .setAudioProcessors(arrayOf(StereoMix()))
                            .setEnableFloatOutput(false)
                            .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                            .build()
                    } else {
                        super.buildAudioSink(context, enableFloatOutput, enableAudioOutputPlaybackParams)
                    }
                    return sink?.let { SyncedAudioSink(it, sync) }
                }
            }.setEnableDecoderFallback(true),
            DefaultMediaSourceFactory(context, extractors),
        ).setTrackSelector(selector).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            // Asks the TV for the channel's frame rate when it can switch without a blank screen.
            videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
            // No captions, as with VLC (--no-spu): the guide and info bar sit where they'd go.
            selector.setParameters(selector.buildUponParameters().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true))
            playWhenReady = true
        }
    }

    // How the current channel is going, for the listener below.
    val session = remember { Session() }
    // Retries a moment later, on the main thread like the listener.
    val main = remember { Handler(Looper.getMainLooper()) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                val now = when (playbackState) {
                    Player.STATE_BUFFERING -> PlaybackStatus.Buffering
                    Player.STATE_READY -> PlaybackStatus.Playing.also { session.played = true; session.retries = 0 }
                    // A live stream that ends has gone off the air (or the tuner was taken).
                    Player.STATE_ENDED -> PlaybackStatus.Error
                    else -> null
                }
                if (now != null) report(now)
            }

            override fun onTracksChanged(tracks: Tracks) {
                // A picture or sound this TV's own decoders can't handle (MPEG-2 on some boxes,
                // Dolby on some without it): VLC carries its own decoders, so hand the channel over.
                val video = tracks.groups.filter { it.type == C.TRACK_TYPE_VIDEO }
                val sound = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                if ((video.isNotEmpty() && video.none { it.isSupported }) || (sound.isNotEmpty() && sound.none { it.isSupported })) {
                    handOver()
                    return
                }
                audio(
                    sound.firstOrNull { it.isSelected }?.let { g -> (0 until g.length).firstOrNull { g.isTrackSelected(it) }?.let(g::getTrackFormat) }
                        ?.let(::describe)
                        ?: if (sound.isEmpty() && video.isNotEmpty()) "No audio track" else null,
                )
            }

            override fun onRenderedFirstFrame() {
                session.firstFrame = true
                when {
                    // Tunneled playback works on this TV.
                    player.isTunnelingEnabled -> Tunneling.worked(context)
                    // This channel failed with it and plays without it: count it against this TV, once
                    // (it retunes again on wake or a network hiccup, and that's no new evidence).
                    session.untunneledRetry -> {
                        session.untunneledRetry = false
                        session.url?.let { session.counted += it }
                        Tunneling.failed(context)
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val tune = session.tune
                // Decoding or sound output, where tunneled playback lives; not the network or the tuner.
                val playbackFault = error.errorCode in 4000..5999
                when {
                    // The decoder wouldn't open with it, perhaps still held by a Home preview that
                    // was stopping: try it with tunneled playback once more before giving up on it.
                    session.tunneled && !session.firstFrame && playbackFault && !session.decoderRetried -> {
                        session.decoderRetried = true
                        player.stop()
                        report(PlaybackStatus.Buffering)
                        main.postDelayed({ if (session.tune == tune) player.prepare() }, RETRY_MS)
                    }
                    // Nothing showed with tunneled playback: try the channel without it before VLC.
                    session.tunneled && !session.firstFrame && playbackFault -> {
                        player.stop()
                        report(PlaybackStatus.Buffering)
                        dropTunnel()
                    }
                    // The stream didn't open (a busy tuner, a network hiccup): try again before VLC,
                    // which can't keep lips and voice together the way the TV does.
                    !session.played && !playbackFault && error.errorCode != PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && session.openRetries < 2 -> {
                        session.openRetries++
                        player.stop()
                        report(PlaybackStatus.Buffering)
                        main.postDelayed({ if (session.tune == tune) player.prepare() }, RETRY_MS)
                    }
                    // An HLS channel fell behind its live edge: jump back to it.
                    error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW -> {
                        player.seekToDefaultPosition()
                        player.prepare()
                    }
                    // A channel that was playing dropped out (a network hiccup): tune it again.
                    session.played && session.retries < 3 -> {
                        session.retries++
                        player.prepare()
                    }
                    else -> handOver()
                }
            }

            fun report(now: PlaybackStatus) {
                VlcEngine.mediaPlaying = now == PlaybackStatus.Buffering || now == PlaybackStatus.Playing
                status(now)
            }

            fun handOver() {
                player.stop()
                report(PlaybackStatus.Buffering)
                cantPlay()
            }
        }
        player.addListener(listener)
        onDispose {
            session.tune++
            main.removeCallbacksAndMessages(null)
            player.removeListener(listener)
            player.release()
            VlcEngine.mediaPlaying = false
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(Color.BLACK)
                // The last picture stays up while the next channel tunes, rather than a black flash.
                setKeepContentOnPlayerReset(true)
                subtitleView?.visibility = View.GONE
                keepScreenOn = true
                // The remote's keys belong to the Live TV screen around it (surfing, the guide).
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                this.player = player
            }
        },
    )

    LaunchedEffect(url, active, soundOutput, tunnel) {
        // A retry still waiting belongs to the last tune (and mustn't start one in the background).
        session.tune++
        main.removeCallbacksAndMessages(null)
        if (!active) {
            player.stop()
            VlcEngine.mediaPlaying = false
            return@LaunchedEffect
        }
        session.played = false
        session.retries = 0
        session.openRetries = 0
        session.decoderRetried = false
        session.firstFrame = false
        session.tunneled = tunnel
        session.url = url
        session.untunneledRetry = tunnelOff && url !in session.counted
        selector.setParameters(selector.buildUponParameters().setTunnelingEnabled(tunnel))
        audio(null)
        status(PlaybackStatus.Buffering)
        // The tuner and the hardware decoder to itself: stop any VLC preview still holding them, and
        // wait for it, or the decoder may not open with tunneled playback (counted against the TV).
        val stopped = VlcEngine.stopAll()
        // Stopping first lets go of the old sound output and decoder, so a retune on the same channel
        // opens new ones (the last picture stays up meanwhile).
        player.stop()
        withContext(Dispatchers.IO) { runCatching { stopped.get(VLC_STOP_WAIT_MS, TimeUnit.MILLISECONDS) } }
        val item = MediaItem.Builder().setUri(url).apply {
            // A playlist channel can be HLS without saying so in its address.
            if (url.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()
        player.setMediaItem(item)
        // Media3 turns this off for good when another app takes the sound away (a music app, a
        // voice search that doesn't hand it back); without it, the next channel would sit paused.
        player.playWhenReady = true
        player.prepare()

        // On some TVs tunneled playback plays sound but never shows the picture. Once the stream
        // has been playing a few seconds with no picture, try the channel without it.
        if (tunnel) {
            var playingFor = 0L
            while (!session.firstFrame && playingFor < TUNNEL_PICTURE_WAIT_MS) {
                delay(TUNNEL_CHECK_MS)
                playingFor = if (player.isPlaying && player.isTunnelingEnabled) playingFor + TUNNEL_CHECK_MS else 0L
            }
            if (!session.firstFrame) {
                player.stop()
                status(PlaybackStatus.Buffering)
                dropTunnel()
            }
        }
    }
}

/** How long a tunneled stream may play without a picture, and how often that's checked. */
private const val TUNNEL_PICTURE_WAIT_MS = 4_000L
private const val TUNNEL_CHECK_MS = 250L

/** A retry's pause, and the longest wait for VLC previews to let go of the decoder. */
private const val RETRY_MS = 750L
private const val VLC_STOP_WAIT_MS = 2_000L

private class Session {
    // Counts tunes, so a retry posted for one is dropped once another has started.
    var tune = 0
    var played = false
    var retries = 0
    // Opening again before VLC (busy tuner, network), and the decoder tried again with tunneled playback.
    var openRetries = 0
    var decoderRetried = false
    // The current tune: its first picture showed, it asked for tunneled playback, and it's a
    // retry without tunneled playback after the picture didn't show with it.
    var firstFrame = false
    var tunneled = false
    var untunneledRetry = false
    // The channel being tuned, and the channels already counted against tunneled playback.
    var url: String? = null
    val counted = mutableSetOf<String>()
}

/**
 * Whether this TV gets tunneled playback, remembered between visits. A channel that only plays
 * without it counts against the TV; after [MAX_FAILURES] in a row it goes off ([MAX_FAILURES_ONCE_WORKED]
 * on a TV where it has played before, where a failure is far more likely the channel's than the
 * TV's), and a channel that plays with it clears the count (so one flaky stream can't turn it
 * off). Off is never for good: a day after the last failure it's tried again (a TV update or a
 * passing fault may have cleared it), and one more failure turns it off for another day.
 */
@OptIn(UnstableApi::class)
internal object Tunneling {
    private const val PREFS = "live_tv_player"
    private const val KEY_FAILURES = "tunneling_failures"
    private const val KEY_FAILED_AT = "tunneling_failed_at"
    private const val KEY_WORKED = "tunneling_worked"
    private const val MAX_FAILURES = 2
    private const val MAX_FAILURES_ONCE_WORKED = 5
    private const val RETRY_AFTER_MS = 24 * 60 * 60 * 1000L

    @Volatile
    private var failures: Int? = null

    @Volatile
    private var everWorked: Boolean? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun count(context: Context): Int = failures ?: prefs(context).getInt(KEY_FAILURES, 0).also { failures = it }

    fun allowed(context: Context): Boolean {
        val limit = if (hasWorked(context)) MAX_FAILURES_ONCE_WORKED else MAX_FAILURES
        if (count(context) < limit) return true
        val since = System.currentTimeMillis() - prefs(context).getLong(KEY_FAILED_AT, 0L)
        // A clock set back counts as time passed, so it can't keep it off.
        return since !in 0 until RETRY_AFTER_MS
    }

    fun failed(context: Context) {
        prefs(context).edit().putLong(KEY_FAILED_AT, System.currentTimeMillis()).apply()
        save(context, count(context) + 1)
    }

    private fun hasWorked(context: Context): Boolean = everWorked ?: prefs(context).getBoolean(KEY_WORKED, false).also { everWorked = it }

    fun worked(context: Context) {
        if (!hasWorked(context)) {
            everWorked = true
            prefs(context).edit().putBoolean(KEY_WORKED, true).apply()
        }
        if (count(context) != 0) save(context, 0)
    }

    private fun save(context: Context, value: Int) {
        failures = value
        prefs(context).edit().putInt(KEY_FAILURES, value).apply()
    }
}

/** Live TV's Sound Sync, shared with the player's thread. */
private class SoundSync {
    @Volatile var offsetUs = 0L
}

/**
 * Moves the picture against the sound. Media3 shows each picture when the sound reaches it, by
 * the sound's position here; reporting the position later holds the pictures back (so the sound
 * comes earlier against them), reporting it sooner brings them forward. It's for a delay the TV
 * doesn't tell apps about, such as a soundbar's or a receiver's on HDMI, which leaves the lips
 * ahead of the voice even though Media3 keeps to everything Android reports.
 */
@OptIn(UnstableApi::class)
private class SyncedAudioSink(sink: AudioSink, private val sync: SoundSync) : ForwardingAudioSink(sink) {
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val position = super.getCurrentPositionUs(sourceEnded)
        if (position == AudioSink.CURRENT_POSITION_NOT_SET) return position
        return (position + sync.offsetUs).coerceAtLeast(0)
    }
}

/** "English · Dolby Digital 5.1", in the spirit of what VLC reported. */
private fun describe(format: Format): String {
    val codec = when (format.sampleMimeType) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"
        MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital Plus"
        MimeTypes.AUDIO_AC4 -> "Dolby AC-4"
        MimeTypes.AUDIO_AAC -> "AAC"
        MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> "MPEG"
        MimeTypes.AUDIO_OPUS -> "Opus"
        else -> null
    }
    val channels = when (format.channelCount) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> null
    }
    val language = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
        ?.let { Locale.forLanguageTag(it).displayLanguage.takeIf { name -> name.isNotBlank() } ?: it }
    return listOfNotNull(language, listOfNotNull(codec, channels).joinToString(" ").ifBlank { null }).joinToString(" · ").ifBlank { "Track 1" }
}
