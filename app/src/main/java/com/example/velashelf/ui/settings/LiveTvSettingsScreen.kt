package com.example.velashelf.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.CustomStream
import com.example.velashelf.data.STREAMS_DISCLAIMER
import com.example.velashelf.data.TvPrefs
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.TvTextField
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

private val IPV4 = Regex("""^((25[0-5]|2[0-4]\d|1?\d?\d)\.){3}(25[0-5]|2[0-4]\d|1?\d?\d)$""")

@Composable
fun LiveTvSettingsScreen(
    state: LiveTvState,
    prefs: TvPrefs,
    onScan: () -> Unit,
    onAddIp: (String) -> Unit,
    onRemoveIp: (String) -> Unit,
    onAddStream: (String, String) -> Unit,
    onRemoveStream: (CustomStream) -> Unit,
    onAddPlaylist: (String) -> Unit,
    onRemovePlaylist: (String) -> Unit,
    onStereoAudio: (Boolean) -> Unit,
    onWatch: () -> Unit,
    /** The user acknowledged [STREAMS_DISCLAIMER]; it isn't asked again. */
    onAcceptNotice: () -> Unit,
) {
    var ip by rememberSaveable { mutableStateOf("") }
    var streamName by rememberSaveable { mutableStateOf("") }
    var streamUrl by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    // The add waiting for the user to acknowledge the streams notice (first time only).
    var pendingAdd by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun afterNotice(add: () -> Unit) {
        if (prefs.streamsNoticeAccepted) add() else pendingAdd = add
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    val urlValid = streamUrl.trim().let {
        it.startsWith("http://") || it.startsWith("https://") || it.startsWith("udp://") ||
            it.startsWith("rtp://") || it.startsWith("rtsp://") || it.startsWith("rtmp://")
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 80.dp, vertical = 56.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Live TV Settings", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
                    Text(
                        state.status ?: "${state.channels.size} channels",
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                    )
                    message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TextSecondary) }
                }
                GlassButton(
                    "Watch Live TV",
                    onClick = onWatch,
                    icon = Icons.Filled.PlayArrow,
                    enabled = state.channels.isNotEmpty(),
                )
            }
        }

        item {
            SectionHeader("Sound")
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(12.dp)) {
                GlassRow(
                    title = if (prefs.stereoAudio) "Audio: Stereo (compatibility)" else "Audio: Standard",
                    subtitle = if (prefs.stereoAudio) {
                        "Mixed down to stereo. Press OK to go back to Standard."
                    } else {
                        "No sound on antenna channels? Press OK to switch to Stereo compatibility."
                    },
                    icon = Icons.Filled.Refresh,
                    onClick = { onStereoAudio(!prefs.stereoAudio) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // ---- Option A: auto-discovery ----
        item {
            SectionHeader("HDHomeRun tuners")
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    "VelaShelf broadcasts on UDP port 65001 to find HDHomeRun tuners, then loads each tuner's lineup.json.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(16.dp))
                GlassButton(
                    if (state.scanning) "Scanning…" else "Scan Network & Refresh Channels",
                    onClick = onScan,
                    icon = Icons.Filled.Search,
                    enabled = !state.scanning,
                    modifier = Modifier.focusRequester(first),
                )
                Spacer(Modifier.height(12.dp))
                if (state.tuners.isEmpty() && state.hasScanned) {
                    Text("No tuners found yet.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                state.tuners.forEach { tuner ->
                    // A saved IP can also be auto-discovered; it must still be removable here.
                    val manual = !tuner.discovered || tuner.ip in prefs.manualIps
                    GlassRow(
                        title = tuner.ip + (tuner.deviceId?.let { "  ·  $it" } ?: ""),
                        subtitle = buildString {
                            append(if (tuner.discovered) "Auto-discovered" else "Manual")
                            append(" · ")
                            append(tuner.error?.let { "Error: $it" } ?: "${tuner.channelCount} channels")
                            when {
                                tuner.discovered && manual -> append(" · Also saved manually · Press OK to remove")
                                manual -> append(" · Press OK to remove")
                            }
                        },
                        icon = if (manual) Icons.Filled.Delete else Icons.Filled.Refresh,
                        onClick = { if (manual) onRemoveIp(tuner.ip) else onScan() },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // ---- Option B: manual tuner ----
        item {
            SectionHeader("Manual tuner")
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    "Enter an HDHomeRun IP if auto-discovery can't see it (different subnet, VPN, or blocked broadcasts).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    TvTextField(
                        value = ip,
                        onValueChange = { ip = it.filter { c -> c.isDigit() || c == '.' }.take(15) },
                        placeholder = "192.168.1.100",
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        "Add Tuner",
                        icon = Icons.Filled.Add,
                        onClick = {
                            if (IPV4.matches(ip.trim())) {
                                onAddIp(ip.trim())
                                message = "Added tuner ${ip.trim()}"
                                ip = ""
                            } else {
                                message = "Enter a valid IPv4 address, e.g. 192.168.1.100"
                            }
                        },
                    )
                }
                prefs.manualIps.filter { saved -> state.tuners.none { it.ip == saved } }.forEach { saved ->
                    GlassRow(
                        title = saved,
                        subtitle = "Manual · Press OK to remove",
                        icon = Icons.Filled.Delete,
                        onClick = { onRemoveIp(saved) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // ---- Custom streams / M3U ----
        item {
            SectionHeader("Custom streams & playlists")
            GlassCard(Modifier.fillMaxWidth()) {
                Text(
                    "Add a direct stream (HTTP, HLS, UDP, RTSP) or import an M3U playlist. These appear alongside antenna channels.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    STREAMS_DISCLAIMER,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TvTextField(
                        value = streamName,
                        onValueChange = { streamName = it.take(60) },
                        placeholder = "Name (optional)",
                        modifier = Modifier.widthIn(max = 320.dp).weight(0.4f),
                    )
                    TvTextField(
                        value = streamUrl,
                        onValueChange = { streamUrl = it.trim() },
                        placeholder = "http://… or udp://@239.0.0.1:1234",
                        keyboardType = KeyboardType.Uri,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    GlassButton(
                        "Add Stream",
                        icon = Icons.Filled.Add,
                        enabled = urlValid,
                        onClick = {
                            val name = streamName
                            val url = streamUrl
                            afterNotice {
                                onAddStream(name, url)
                                message = "Added stream ${name.ifBlank { url }}"
                                streamName = ""
                                streamUrl = ""
                            }
                        },
                    )
                    GlassButton(
                        "Import as M3U Playlist",
                        icon = Icons.AutoMirrored.Filled.List,
                        enabled = urlValid && streamUrl.startsWith("http"),
                        onClick = {
                            val url = streamUrl
                            afterNotice {
                                onAddPlaylist(url)
                                message = "Importing playlist…"
                                streamName = ""
                                streamUrl = ""
                            }
                        },
                    )
                }
                if (prefs.customStreams.isNotEmpty() || prefs.playlists.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        items(prefs.customStreams, key = { "s:" + it.url + it.name }) { stream ->
            GlassRow(
                title = stream.name,
                subtitle = "${stream.url} · Press OK to remove",
                icon = Icons.Filled.Delete,
                onClick = { onRemoveStream(stream) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(prefs.playlists, key = { "p:$it" }) { url ->
            val count = state.channels.count { it.source == com.example.velashelf.livetv.ChannelSource.PLAYLIST }
            GlassRow(
                title = "M3U Playlist",
                subtitle = "$url · $count playlist channels total · Press OK to remove",
                icon = Icons.Filled.Delete,
                onClick = { onRemovePlaylist(url) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    pendingAdd?.let { add ->
        StreamsNoticeDialog(
            onAccept = {
                onAcceptNotice()
                pendingAdd = null
                add()
            },
            onDismiss = { pendingAdd = null },
        )
    }
}

/**
 * Asked once, before the first stream or playlist is added: VelaShelf only plays what the user
 * brings, and the user is responsible for having the right to watch it.
 */
@Composable
private fun StreamsNoticeDialog(onAccept: () -> Unit, onDismiss: () -> Unit) {
    val cancel = remember { FocusRequester() }
    // Focus starts on Cancel so the notice can't be accepted by a stray press.
    LaunchedEffect(Unit) { cancel.requestFocusSafely() }
    GlassDialog("Your Own Streams", onDismiss, STREAMS_DISCLAIMER, width = 640) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton("I Understand", onClick = onAccept)
            GlassButton("Cancel", onClick = onDismiss, modifier = Modifier.focusRequester(cancel))
        }
    }
}
