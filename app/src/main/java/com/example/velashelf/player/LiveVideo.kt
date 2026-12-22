package com.example.velashelf.player

import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import java.util.Locale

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
 * whose picture or sound this TV can't decode with its own decoders, a stream that won't open,
 * and everything when the viewer chose Stereo compatibility, which is VLC's own sound output.
 */
@Composable
fun LiveVideo(
    url: String?,
    audioMode: AudioMode,
    onStatus: (PlaybackStatus) -> Unit,
    onAudioInfo: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Per channel: the next channel tries Media3 again.
    var useVlc by remember(url) { mutableStateOf(false) }
    // The TV changed its sound output (or woke up): open the stream again on the new one.
    val soundOutput = rememberSoundOutputChanges()
    val vlcOnly = audioMode == AudioMode.STEREO || url?.let { !it.startsWith("http://") && !it.startsWith("https://") } == true
    if (url == null || vlcOnly || useVlc) {
        VlcVideo(url = url, muted = false, audioMode = audioMode, restartKey = soundOutput, onStatus = onStatus, onAudioInfo = onAudioInfo, modifier = modifier)
    } else {
        MediaVideo(url, soundOutput, onStatus, onAudioInfo, onCantPlay = { useVlc = true }, modifier)
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun MediaVideo(
    url: String,
    soundOutput: Int,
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

    val player = remember {
        // Antenna and IPTV streams are MPEG transport streams; these let a channel start on its
        // first decodable picture and find H.264 pictures in streams that don't mark them.
        val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
        )
        ExoPlayer.Builder(
            context,
            // A second decoder is tried before giving up on a format (some TVs list one that fails).
            DefaultRenderersFactory(context).setEnableDecoderFallback(true),
            DefaultMediaSourceFactory(context, extractors),
        ).build().apply {
            setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true,
            )
            // Asks the TV for the channel's frame rate when it can switch without a blank screen.
            videoChangeFrameRateStrategy = C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
            // No captions, as with VLC (--no-spu): the guide and info bar sit where they'd go.
            trackSelectionParameters = trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            playWhenReady = true
        }
    }

    // How the current channel is going, for the listener below.
    val session = remember { Session() }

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

            override fun onPlayerError(error: PlaybackException) {
                when {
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

    LaunchedEffect(url, active, soundOutput) {
        if (!active) {
            player.stop()
            VlcEngine.mediaPlaying = false
            return@LaunchedEffect
        }
        session.played = false
        session.retries = 0
        // The tuner and the hardware decoder to itself: stop any VLC preview still holding them.
        VlcEngine.stopAll()
        audio(null)
        status(PlaybackStatus.Buffering)
        val item = MediaItem.Builder().setUri(url).apply {
            // A playlist channel can be HLS without saying so in its address.
            if (url.contains(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8)
        }.build()
        // Stopping first lets go of the old sound output, so a retune on the same channel opens a new one.
        player.stop()
        player.setMediaItem(item)
        // Media3 turns this off for good when another app takes the sound away (a music app, a
        // voice search that doesn't hand it back); without it, the next channel would sit paused.
        player.playWhenReady = true
        player.prepare()
    }
}

private class Session {
    var played = false
    var retries = 0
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
