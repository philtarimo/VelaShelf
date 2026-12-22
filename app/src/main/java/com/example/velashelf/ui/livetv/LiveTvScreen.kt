package com.example.velashelf.ui.livetv

import android.text.format.DateFormat
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.SOUND_OFFSET_LIMIT_MS
import com.example.velashelf.data.SOUND_OFFSET_STEP_MS
import com.example.velashelf.data.soundSyncLabel
import com.example.velashelf.livetv.Channel
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.livetv.Programme
import com.example.velashelf.livetv.nowAndNext
import androidx.compose.foundation.layout.widthIn
import com.example.velashelf.player.AudioMode
import com.example.velashelf.player.PlaybackStatus
import com.example.velashelf.player.LiveVideo
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.GlassPanel
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.Ink
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import java.util.Date
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds

private const val ENTRY_TIMEOUT_MS = 2000L
private const val MAX_ENTRY = 6

/**
 * Full-screen libVLC player.
 * D-pad Up/Down (or CH+/CH-) surf, favorites first; Left opens the slide-over guide; OK shows
 * channel info and holding OK opens the channel's options (favorite or not);
 * number keys jump straight to a channel; Back closes the guide or returns Home.
 */
@Composable
fun LiveTvScreen(
    state: LiveTvState,
    initialUrl: String?,
    favorites: Set<String>,
    audioMode: AudioMode,
    /** Sound Sync in milliseconds (below 0 the sound comes earlier; null is Automatic), and a change to it. */
    soundOffsetMs: Int?,
    onSoundOffset: (Int) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onChannelWatched: (Channel) -> Unit,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onRescan: () -> Unit,
) {
    val channels = state.channels
    if (channels.isEmpty()) {
        NoChannels(state, onOpenSettings, onRescan, onBack)
        return
    }

    // Tracked by URL, not list position, so a rescan that reorders the list keeps the same channel.
    var currentUrl by remember { mutableStateOf(initialUrl) }
    // Favorites first, each group in channel order: the same order as the guide, so surfing starts with them.
    val order = remember(channels, favorites) {
        channels.filter { it.url in favorites } + channels.filter { it.url !in favorites }
    }
    val index = order.indexOfFirst { it.url == currentUrl }.coerceAtLeast(0)
    val current = order[index]

    var guideOpen by remember { mutableStateOf(false) }
    var infoTick by remember { mutableIntStateOf(0) }
    var infoVisible by remember { mutableStateOf(true) }
    var options by remember { mutableStateOf(false) }
    // Sound Sync being adjusted: ◀ ▶ move the sound while the picture plays. Kept here as well
    // as saved, so quick presses each count before the saved value comes back.
    var syncing by remember { mutableStateOf(false) }
    var syncMs by remember { mutableStateOf(soundOffsetMs) }
    LaunchedEffect(soundOffsetMs) { if (!syncing) syncMs = soundOffsetMs }
    fun nudgeSound(step: Int) {
        val next = ((syncMs ?: 0) + step).coerceIn(-SOUND_OFFSET_LIMIT_MS, SOUND_OFFSET_LIMIT_MS)
        if (next == syncMs) return
        syncMs = next
        onSoundOffset(next)
    }
    // Closing at "No adjustment" is Automatic again (that's what is saved), so the TV's own
    // hardware keeps them together rather than leaving it set by hand at nothing.
    fun closeSoundSync() {
        syncing = false
        if (syncMs == 0) syncMs = null
    }
    // OK pressed here (not in the guide), and whether it is being held for the options.
    var okDown by remember { mutableStateOf(false) }
    var okHeld by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf(PlaybackStatus.Idle) }
    var audioInfo by remember { mutableStateOf<String?>(null) }
    val rootFocus = remember { FocusRequester() }

    // Channel number being typed on the remote, and the last number that matched nothing.
    var entry by remember { mutableStateOf("") }
    var entryMiss by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current
    val timeFormat = remember { DateFormat.getTimeFormat(context) }
    val formatTime: (Long) -> String = { timeFormat.format(Date(it)) }
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30.seconds)
            value = System.currentTimeMillis()
        }
    }

    fun commitEntry() {
        val typed = entry
        entry = ""
        if (typed.isEmpty()) return
        val match = findChannel(channels, typed)
        if (match != null) currentUrl = match.url else entryMiss = typed
    }

    LaunchedEffect(current.url) { onChannelWatched(current) }
    LaunchedEffect(index, infoTick) {
        infoVisible = true
        delay(5.seconds)
        infoVisible = false
    }
    LaunchedEffect(guideOpen, options) { if (!guideOpen && !options) rootFocus.requestFocusSafely() }
    LaunchedEffect(entry) {
        if (entry.isNotEmpty()) {
            delay(ENTRY_TIMEOUT_MS.milliseconds)
            commitEntry()
        }
    }
    LaunchedEffect(entryMiss) {
        if (entryMiss != null) {
            delay(ENTRY_TIMEOUT_MS.milliseconds)
            entryMiss = null
        }
    }

    BackHandler {
        when {
            syncing -> closeSoundSync()
            guideOpen -> guideOpen = false
            entry.isNotEmpty() -> entry = ""
            else -> onBack()
        }
    }

    fun surf(delta: Int) {
        currentUrl = order[(index + delta + order.size) % order.size].url
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .onKeyEvent { event ->
                if (guideOpen) return@onKeyEvent false
                if (syncing) {
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionLeft -> nudgeSound(-SOUND_OFFSET_STEP_MS)
                            Key.DirectionRight -> nudgeSound(SOUND_OFFSET_STEP_MS)
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> if (event.nativeKeyEvent.repeatCount == 0) closeSoundSync()
                            else -> Unit
                        }
                    }
                    // Nothing else while adjusting (no surfing away mid-way); Back still closes it.
                    return@onKeyEvent event.key != Key.Back
                }
                // A tap of OK shows the channel info; holding it opens the channel's options. Decided
                // on release, so the release can't land on a button in the options.
                val ok = event.key == Key.DirectionCenter || event.key == Key.Enter || event.key == Key.NumPadEnter
                if (ok && entry.isEmpty()) {
                    when {
                        event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0 -> {
                            okDown = true
                            okHeld = false
                        }
                        event.type == KeyEventType.KeyDown -> okHeld = true
                        event.type == KeyEventType.KeyUp && okDown -> {
                            okDown = false
                            if (okHeld) options = true else infoTick++
                        }
                    }
                    return@onKeyEvent true
                }
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                val typed = entryChar(event.nativeKeyEvent.keyCode, entry)
                if (typed != null) {
                    if (entry.length < MAX_ENTRY) entry += typed
                    entryMiss = null
                    return@onKeyEvent true
                }
                when (event.key) {
                    Key.DirectionUp, Key.ChannelUp -> { surf(1); true }
                    Key.DirectionDown, Key.ChannelDown -> { surf(-1); true }
                    Key.DirectionLeft, Key.Menu, Key.Guide -> { guideOpen = true; true }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { commitEntry(); true }
                    Key.Info -> { infoTick++; true }
                    else -> false
                }
            }
            .focusable(),
    ) {
        LiveVideo(
            url = current.url,
            audioMode = audioMode,
            onStatus = { status = it },
            onAudioInfo = { audioInfo = it },
            modifier = Modifier.fillMaxSize(),
            soundOffsetMs = syncMs,
        )

        // Say plainly why a channel is silent rather than leaving the user guessing.
        if (!guideOpen && status == PlaybackStatus.Playing && current.audioUnsupported) {
            GlassCard(
                Modifier.align(Alignment.TopCenter).padding(top = 48.dp),
                padding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
            ) {
                Text("No sound on this channel", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(
                    "It broadcasts in ATSC 3.0 with AC-4 audio, which the built-in player can't decode.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }

        // Hidden behind the guide, which is translucent and would show it through.
        if (!guideOpen && (status == PlaybackStatus.Buffering || status == PlaybackStatus.Error)) {
            GlassCard(Modifier.align(Alignment.Center), padding = PaddingValues(horizontal = 32.dp, vertical = 20.dp)) {
                Text(
                    if (status == PlaybackStatus.Buffering) "Tuning ${current.displayTitle()}…" else "Signal unavailable on ${current.displayTitle()}",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                if (status == PlaybackStatus.Error) {
                    Text(
                        "Press ▲ / ▼ to change channels, or ◀ for the guide.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                }
            }
        }

        if (entry.isNotEmpty() || entryMiss != null) {
            GlassCard(
                Modifier.align(Alignment.TopEnd).padding(48.dp),
                padding = PaddingValues(horizontal = 28.dp, vertical = 16.dp),
            ) {
                if (entry.isNotEmpty()) {
                    Text(entry, style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                    Text(
                        findChannel(channels, entry)?.displayTitle() ?: "No channel with this number",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                } else {
                    Text("No channel $entryMiss", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                }
            }
        }

        if (syncing) {
            GlassCard(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 56.dp),
                padding = PaddingValues(horizontal = 36.dp, vertical = 22.dp),
            ) {
                Text("Sound Sync", style = MaterialTheme.typography.titleMedium, color = TextSecondary)
                Text(soundSyncLabel(syncMs), style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    "Lips ahead of the voice? Press ◀ to bring the sound earlier. ▶ makes it later.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Text("Press OK when they match. It's kept for every channel.", style = MaterialTheme.typography.bodyMedium, color = TextTertiary)
            }
        }

        AnimatedVisibility(
            visible = infoVisible && !guideOpen && !syncing,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ChannelInfoBar(
                channel = current,
                index = index,
                total = order.size,
                favorite = current.url in favorites,
                programmes = state.guide[current.url].orEmpty(),
                audio = when {
                    current.audioUnsupported -> "Audio: AC-4 (not supported)"
                    audioInfo != null -> "Audio: $audioInfo"
                    else -> null
                },
                now = now,
                formatTime = formatTime,
            )
        }

        AnimatedVisibility(
            visible = guideOpen,
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            GuideGrid(
                channels = channels,
                currentUrl = current.url,
                favorites = favorites,
                guide = state.guide,
                now = now,
                formatTime = formatTime,
                onSelect = { channel ->
                    currentUrl = channel.url
                    guideOpen = false
                },
                onToggleFavorite = onToggleFavorite,
            )
        }
    }

    if (options) {
        ChannelOptionsDialog(
            channel = current,
            favorite = current.url in favorites,
            onToggleFavorite = {
                onToggleFavorite(current)
                infoTick++
            },
            onDismiss = { options = false },
            onSoundSync = {
                options = false
                // From Automatic to set by hand while it's open: once, here, so each press after is a
                // plain step (tunneled playback goes off now, not on the first press).
                if (syncMs == null) syncMs = 0
                syncing = true
            },
        )
    }
}

private fun Channel.displayTitle(): String =
    listOf(number, name).filter { it.isNotBlank() }.joinToString(" ")

/** The character a remote key adds to a channel number being typed, or null if it isn't one. */
private fun entryChar(keyCode: Int, entry: String): Char? = when (keyCode) {
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> '0' + (keyCode - KeyEvent.KEYCODE_0)
    in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> '0' + (keyCode - KeyEvent.KEYCODE_NUMPAD_0)
    // A dot or dash separates the sub-channel, as in 5.1.
    KeyEvent.KEYCODE_PERIOD, KeyEvent.KEYCODE_NUMPAD_DOT, KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT ->
        if (entry.isNotEmpty() && '.' !in entry) '.' else null
    else -> null
}

/** Exact number first ("5.1"), otherwise the first sub-channel of that number ("5" finds "5.1"). */
private fun findChannel(channels: List<Channel>, typed: String): Channel? {
    val wanted = typed.trimEnd('.')
    if (wanted.isEmpty()) return null
    fun Channel.normal() = number.replace('-', '.')
    return channels.firstOrNull { it.normal() == wanted }
        ?: channels.firstOrNull { it.normal().substringBefore('.') == wanted }
}

@Composable
private fun ChannelInfoBar(
    channel: Channel,
    index: Int,
    total: Int,
    favorite: Boolean,
    programmes: List<Programme>,
    audio: String?,
    now: Long,
    formatTime: (Long) -> String,
) {
    val (current, next) = programmes.nowAndNext(now)
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
            .padding(horizontal = 64.dp, vertical = 40.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(GlassPanel)
                .border(1.dp, GlassStroke, RoundedCornerShape(24.dp))
                .padding(horizontal = 32.dp, vertical = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (channel.number.isNotBlank()) {
                Text(channel.number, style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                Spacer(Modifier.width(28.dp))
            }
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(LiveRed))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "LIVE · ${channel.source.label}" + if (favorite) " · ★ Favorite" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = TextSecondary,
                    )
                }
                Text(
                    channel.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (current != null) {
                    Text(
                        "Now: ${current.fullTitle()} · ${formatTime(current.start)} – ${formatTime(current.end)}",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (next != null) {
                    Text(
                        "Next: ${next.fullTitle()} · ${formatTime(next.start)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(24.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text("${index + 1} of $total", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                Text("▲▼ Surf   ◀ Guide   Hold OK ★", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
                if (audio != null) {
                    Text(
                        audio,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 320.dp),
                    )
                }
            }
        }
    }
}

private fun Programme.fullTitle(): String = if (subtitle != null) "$title: $subtitle" else title

@Composable
private fun NoChannels(
    state: LiveTvState,
    onOpenSettings: () -> Unit,
    onRescan: () -> Unit,
    onBack: () -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    BackHandler(onBack = onBack)

    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        GlassCard(Modifier.width(640.dp), padding = PaddingValues(40.dp)) {
            Text("Live TV", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
            Spacer(Modifier.height(8.dp))
            Text(
                when {
                    state.scanning -> state.status ?: "Searching for tuners…"
                    else -> (state.status ?: "No channels yet.") +
                        "\nConnect an HDHomeRun on this network, enter its IP address, or add custom streams."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
            )
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                GlassButton(
                    "Live TV Settings",
                    onClick = onOpenSettings,
                    icon = Icons.Filled.Settings,
                    modifier = Modifier.focusRequester(first),
                )
                GlassButton(
                    if (state.scanning) "Scanning…" else "Scan Again",
                    onClick = onRescan,
                    icon = Icons.Filled.Refresh,
                    enabled = !state.scanning,
                )
            }
        }
    }
}
