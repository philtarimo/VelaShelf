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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.CustomStream
import com.example.velashelf.data.STREAMS_DISCLAIMER
import com.example.velashelf.data.SavedPlaylist
import com.example.velashelf.data.TvPrefs
import com.example.velashelf.data.soundSyncLabel
import com.example.velashelf.phone.PhoneAddForm
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.TvEntryField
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
    /** A new playlist's name and address, and its guide address (name and guide may be blank). */
    onAddPlaylist: (String, String, String) -> Unit,
    onRemovePlaylist: (String) -> Unit,
    /** A saved stream's new name and address. */
    onEditStream: (CustomStream, String, String) -> Unit,
    /** A saved playlist's address, then its new name, address and guide address. */
    onEditPlaylist: (String, String, String, String) -> Unit,
    onStereoAudio: (Boolean) -> Unit,
    onResetSoundSync: () -> Unit,
    onWatch: () -> Unit,
    /** The user acknowledged [STREAMS_DISCLAIMER]; it isn't asked again. */
    onAcceptNotice: () -> Unit,
    /** Whether playlists can be added: Premium, or within their 7 free days. */
    playlistsOpen: () -> Boolean = { true },
    /** The free playlist days left; -1 before the first playlist starts them; null with Premium. */
    playlistDaysLeft: () -> Int? = { null },
) {
    val premium = com.example.velashelf.premium.LocalPremium.current
    var ip by rememberSaveable { mutableStateOf("") }
    // A playlist and a single stream are added on rows of their own.
    var playlistName by rememberSaveable { mutableStateOf("") }
    var playlistUrl by rememberSaveable { mutableStateOf("") }
    var streamName by rememberSaveable { mutableStateOf("") }
    var streamUrl by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    // Adds waiting for the user to acknowledge the streams notice (first time only), in order.
    val pendingAdds = remember { androidx.compose.runtime.mutableStateListOf<() -> Unit>() }
    // A saved stream or playlist that was pressed: its options, then possibly its edit box.
    var optionsFor by remember { mutableStateOf<SavedSource?>(null) }
    var editing by remember { mutableStateOf<SavedSource?>(null) }
    // Edit opened from "Add Guide Address": the guide box shows straight away.
    var editingGuide by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current

    fun afterNotice(add: () -> Unit) {
        if (prefs.streamsNoticeAccepted) add() else pendingAdds += add
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    // Adding from a phone: the add card's QR code opens a form there. Runs while this screen is open.
    val savedPlaylists by androidx.compose.runtime.rememberUpdatedState(prefs.playlists)
    val noticeAccepted by androidx.compose.runtime.rememberUpdatedState(prefs.streamsNoticeAccepted)
    val phoneForm = remember {
        PhoneAddForm(taken = { url -> savedPlaylists.any { it.url == url } }, waitsForNotice = { !noticeAccepted }, needsPremium = { !playlistsOpen() })
    }
    androidx.compose.runtime.DisposableEffect(phoneForm) {
        phoneForm.start()
        onDispose { phoneForm.stop() }
    }
    val phoneConnected by phoneForm.connected.collectAsState()
    // This runs for the whole visit, so it reads the latest of these rather than the ones from when it started.
    val addPlaylist by androidx.compose.runtime.rememberUpdatedState(onAddPlaylist)
    val addStream by androidx.compose.runtime.rememberUpdatedState(onAddStream)
    LaunchedEffect(phoneForm) {
        phoneForm.added.collect { add ->
            val run = {
                if (add.playlist && !playlistsOpen()) {
                    // Past the 7 free days: a playlist sent from the phone needs Premium too.
                    message = "Playlists are part of Premium: your 7 free days are over"
                    premium.ask("Playlists")
                } else if (add.playlist) {
                    addPlaylist(add.name, add.url, add.guide)
                    message = "Importing ${add.name.ifBlank { "playlist" }} from your phone…"
                } else {
                    addStream(add.name, add.url)
                    message = "Added stream ${add.name.ifBlank { add.url }} from your phone"
                }
            }
            if (noticeAccepted) run() else pendingAdds += run
        }
    }

    val playlistTaken = prefs.playlists.any { it.url == playlistUrl.trim() }
    val playlistValid = playlistUrl.trim().startsWith("http") && !playlistTaken
    val streamValid = isStreamAddress(streamUrl)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 64.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    SettingsHeader("Live TV", state.status ?: "${state.channels.size} channels")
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
                GlassRow(
                    title = "Sound Sync: ${soundSyncLabel(prefs.soundOffsetMs)}",
                    subtitle = if (prefs.soundOffsetMs != null) {
                        "Set by hand. Change it while watching: hold OK, then Sound Sync. Press OK here to go back to Automatic."
                    } else {
                        "Your TV keeps lips and voice together. Still out of step? While watching, hold OK and choose Sound Sync."
                    },
                    icon = Icons.Filled.Refresh,
                    onClick = { if (prefs.soundOffsetMs != null) onResetSoundSync() },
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
                    TvEntryField(
                        value = ip,
                        onValueChange = { ip = it.filter { c -> c.isDigit() || c == '.' }.take(15) },
                        placeholder = "192.168.1.100",
                        label = "Tuner IP address",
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
                // One row each, playlist first: what's being added is named above its own boxes,
                // with its own button at the end. A playlist's guide is added afterwards, from its
                // entry in the list below (Add Guide Address).
                // The QR panel and both add rows scroll into view together: coming down from the
                // HDHomeRun box, focus lands on the first row, which alone would leave the panel cut off.
                val addGroup = remember { BringIntoViewRequester() }
                val addScope = androidx.compose.runtime.rememberCoroutineScope()
                var addFocused by remember { mutableStateOf(false) }
                Column(
                    Modifier
                        .bringIntoViewRequester(addGroup)
                        .onFocusChanged {
                            if (it.hasFocus && !addFocused) addScope.launch { addGroup.bringIntoView() }
                            addFocused = it.hasFocus
                        },
                ) {
                    Spacer(Modifier.height(20.dp))
                    PhoneAddPanel(phoneForm.address, phoneConnected)
                    Spacer(Modifier.height(24.dp))
                    Text("M3U Playlist", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    // Playlists: free for 7 days from the first one, then part of Premium.
                    val daysLeft = playlistDaysLeft()
                    if (daysLeft != null && premium.sold) {
                        Text(
                            when {
                                daysLeft == 0 -> "Part of Premium: your 7 free days with playlists are over"
                                daysLeft < 0 -> "Free for 7 days from your first playlist, then part of Premium"
                                daysLeft == 1 -> "Last free day with playlists, then part of Premium"
                                else -> "$daysLeft free days left with playlists, then part of Premium"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvEntryField(
                            value = playlistName,
                            onValueChange = { playlistName = it.take(60) },
                            placeholder = "Name (optional)",
                            label = "Playlist name (optional)",
                            showPhone = false,
                            modifier = Modifier.weight(0.3f),
                        )
                        TvEntryField(
                            value = playlistUrl,
                            onValueChange = { playlistUrl = it.trim() },
                            placeholder = "https://…/playlist.m3u",
                            label = "M3U playlist address",
                            keyboardType = KeyboardType.Uri,
                            showPhone = false,
                            modifier = Modifier.weight(0.7f),
                        )
                        GlassButton(
                            "Import Playlist",
                            icon = Icons.AutoMirrored.Filled.List,
                            enabled = playlistValid,
                            onClick = {
                                val name = playlistName
                                val url = playlistUrl
                                if (!playlistsOpen()) premium.ask("Playlists") else afterNotice {
                                    onAddPlaylist(name, url, "")
                                    message = "Importing ${name.ifBlank { "playlist" }}…"
                                    playlistName = ""
                                    playlistUrl = ""
                                }
                            },
                        )
                    }
                    // Why Import is off, rather than a button that silently does nothing.
                    when {
                        playlistTaken -> "This playlist is already added. Press it in the list below to edit it."
                        playlistUrl.isNotBlank() && !playlistValid -> "A playlist address starts with http:// or https://."
                        else -> null
                    }?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
    
                    // Breathing room between the two groups; each title stays close to its own row.
                    Spacer(Modifier.height(28.dp))
                    Text("Single Stream", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        TvEntryField(
                            value = streamName,
                            onValueChange = { streamName = it.take(60) },
                            placeholder = "Name (optional)",
                            label = "Stream name (optional)",
                            showPhone = false,
                            modifier = Modifier.weight(0.3f),
                        )
                        TvEntryField(
                            value = streamUrl,
                            onValueChange = { streamUrl = it.trim() },
                            placeholder = "http://… or udp://@239.0.0.1:1234",
                            label = "Stream address",
                            keyboardType = KeyboardType.Uri,
                            showPhone = false,
                            modifier = Modifier.weight(0.7f),
                        )
                        GlassButton(
                            "Add Stream",
                            icon = Icons.Filled.Add,
                            enabled = streamValid,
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
                    }
                    if (streamUrl.isNotBlank() && !streamValid) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "A stream address starts with http://, https://, udp://, rtp://, rtsp:// or rtmp://.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }
                if (prefs.customStreams.isNotEmpty() || prefs.playlists.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        items(prefs.customStreams, key = { "s:" + it.url + "\t" + it.name }) { stream ->
            GlassRow(
                title = stream.name,
                subtitle = "${stream.url} · Press OK to edit, copy or delete",
                icon = Icons.Filled.Edit,
                onClick = { optionsFor = SavedSource.Stream(stream) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        items(prefs.playlists, key = { "p:" + it.url }) { playlist ->
            val status = state.playlistStatus[playlist.url]
            val loaded = when {
                status == null -> if (state.scanning) "Loading…" else "Not loaded yet"
                status.needsPremium -> "Part of Premium: the 7 free days are over"
                status.error != null -> "Couldn't load: ${status.error}"
                status.channels == 1 -> "1 channel"
                else -> "${status.channels} channels"
            }
            val guide = when {
                status == null || status.error != null || status.needsPremium -> null
                !status.hasGuide -> "No guide"
                status.guideError != null -> "Guide couldn't load: ${status.guideError}"
                status.guideMatched == null -> "Guide loading…"
                else -> "Guide: ${status.guideMatched} of ${status.channels} channels"
            }
            GlassRow(
                title = playlist.title,
                subtitle = listOfNotNull(
                    playlist.url,
                    loaded,
                    guide,
                    playlist.guide.takeIf { it.isNotBlank() }?.let { "Guide address: $it" },
                    "Press OK to edit, copy or delete",
                ).joinToString(" · "),
                icon = Icons.Filled.Edit,
                onClick = { optionsFor = SavedSource.Playlist(playlist) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    optionsFor?.let { source ->
        ChoiceDialog(
            title = source.title,
            message = source.url,
            // Guide choices only for playlists: Add when it has no guide address of its own,
            // Copy and Remove when it has one.
            options = run {
                val guide = (source as? SavedSource.Playlist)?.playlist?.guide
                SourceAction.entries.filter {
                    when (it.guide) {
                        GuideChoice.NONE -> true
                        GuideChoice.WITHOUT -> guide != null && guide.isBlank()
                        GuideChoice.WITH -> !guide.isNullOrBlank()
                    }
                }
            },
            label = { it.label },
            onDismiss = { optionsFor = null },
            onPick = { action ->
                optionsFor = null
                fun copy(text: String) {
                    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(android.content.ClipData.newPlainText(source.title, text))
                    message = "Copied $text"
                }
                when (action) {
                    SourceAction.EDIT -> {
                        editingGuide = false
                        editing = source
                    }
                    SourceAction.ADD_GUIDE -> {
                        editingGuide = true
                        editing = source
                    }
                    SourceAction.COPY -> copy(source.url)
                    SourceAction.COPY_GUIDE -> (source as? SavedSource.Playlist)?.let { copy(it.playlist.guide) }
                    SourceAction.REMOVE_GUIDE -> (source as? SavedSource.Playlist)?.playlist?.let { p ->
                        onEditPlaylist(p.url, p.name, p.url, "")
                        message = "Removed the guide address. ${p.title} uses the guide it names, if any."
                    }
                    SourceAction.DELETE -> {
                        when (source) {
                            is SavedSource.Stream -> onRemoveStream(source.stream)
                            is SavedSource.Playlist -> onRemovePlaylist(source.url)
                        }
                        message = "Deleted ${source.title}"
                    }
                }
            },
        )
    }

    editing?.let { source ->
        EditSourceDialog(
            source = source,
            startWithGuide = editingGuide,
            // Addresses the other saved playlists already use. Streams may share one (the same
            // channel under two names), so there's nothing to refuse for them.
            taken = when (source) {
                is SavedSource.Playlist -> prefs.playlists.map { it.url }.filter { it != source.url }.toSet()
                is SavedSource.Stream -> emptySet()
            },
            onDismiss = { editing = null },
            onSave = { name, url, guide ->
                editing = null
                when (source) {
                    is SavedSource.Stream -> onEditStream(source.stream, name, url)
                    is SavedSource.Playlist -> onEditPlaylist(source.url, name, url, guide)
                }
                message = "Saved. Refreshing channels…"
            },
        )
    }

    if (pendingAdds.isNotEmpty()) {
        StreamsNoticeDialog(
            onAccept = {
                onAcceptNotice()
                val adds = pendingAdds.toList()
                pendingAdds.clear()
                adds.forEach { it() }
            },
            onDismiss = { pendingAdds.clear() },
        )
    }
}

/** A stream or playlist the viewer saved, as offered in its options. */
private sealed interface SavedSource {
    val title: String
    val url: String

    data class Stream(val stream: CustomStream) : SavedSource {
        override val title get() = stream.name
        override val url get() = stream.url
    }

    data class Playlist(val playlist: SavedPlaylist) : SavedSource {
        override val title get() = playlist.title
        override val url get() = playlist.url
    }
}

/** Which saved sources a guide choice is offered for. */
private enum class GuideChoice { NONE, WITHOUT, WITH }

/**
 * A saved stream or playlist's options. Guide ones are for playlists only: [GuideChoice.WITHOUT]
 * when it has no guide address of its own, [GuideChoice.WITH] when it has one.
 */
private enum class SourceAction(val label: String, val guide: GuideChoice = GuideChoice.NONE) {
    EDIT("Edit"),
    COPY("Copy Address"),
    ADD_GUIDE("Add Guide Address", GuideChoice.WITHOUT),
    COPY_GUIDE("Copy Guide Address", GuideChoice.WITH),
    REMOVE_GUIDE("Remove Guide Address", GuideChoice.WITH),
    DELETE("Delete"),
}

private fun isStreamAddress(url: String) = url.trim().let {
    it.startsWith("http://") || it.startsWith("https://") || it.startsWith("udp://") ||
        it.startsWith("rtp://") || it.startsWith("rtsp://") || it.startsWith("rtmp://")
}

/** Changes a saved stream's name and address, or a playlist's name, address and guide address. */
@Composable
private fun EditSourceDialog(
    source: SavedSource,
    startWithGuide: Boolean,
    taken: Set<String>,
    onDismiss: () -> Unit,
    onSave: (name: String, url: String, guide: String) -> Unit,
) {
    val stream = source as? SavedSource.Stream
    val kind = if (stream != null) "Stream" else "Playlist"
    var name by remember {
        mutableStateOf(
            when (source) {
                is SavedSource.Stream -> source.stream.name
                is SavedSource.Playlist -> source.playlist.name
            },
        )
    }
    var url by remember { mutableStateOf(source.url) }
    var guide by remember { mutableStateOf((source as? SavedSource.Playlist)?.playlist?.guide.orEmpty()) }
    // The guide is an option: its box shows when there's an address already or it was asked for.
    var guideShown by remember { mutableStateOf(startWithGuide || guide.isNotBlank()) }
    val guideBox = remember { FocusRequester() }
    // A playlist and its guide are downloaded over the web; a stream can use any of the stream addresses.
    val problem = when {
        stream != null && !isStreamAddress(url) -> "The address must start with http://, https://, udp://, rtp://, rtsp:// or rtmp://."
        stream == null && !url.trim().startsWith("http") -> "A playlist address must start with http:// or https://."
        url.trim() in taken -> "Another ${kind.lowercase()} already uses this address."
        stream == null && guideShown && guide.isNotBlank() && !guide.startsWith("http") -> "A guide address must start with http:// or https://."
        else -> null
    }
    val valid = problem == null
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    GlassDialog("Edit $kind", onDismiss, width = 760) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TvEntryField(
                value = name,
                onValueChange = { name = it.take(60) },
                placeholder = "Name (optional)",
                label = "$kind name (optional)",
                modifier = Modifier.fillMaxWidth().focusRequester(first),
            )
            TvEntryField(
                value = url,
                onValueChange = { url = it.trim() },
                placeholder = if (stream != null) "http://… or udp://@239.0.0.1:1234" else "http://…",
                label = if (stream != null) "Stream address" else "M3U playlist address",
                keyboardType = KeyboardType.Uri,
                modifier = Modifier.fillMaxWidth(),
            )
            if (stream == null && guideShown) {
                TvEntryField(
                    value = guide,
                    onValueChange = { guide = it.trim() },
                    placeholder = "Empty: the guide the playlist names, if any",
                    label = "Program guide (EPG / XMLTV) address (optional)",
                    keyboardType = KeyboardType.Uri,
                    modifier = Modifier.fillMaxWidth().focusRequester(guideBox),
                )
                // Opened to add a guide: start on its box.
                if (startWithGuide) LaunchedEffect(Unit) { guideBox.requestFocusSafely() }
            }
            // Why Save is off, rather than a button that silently does nothing.
            problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = TextSecondary) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton("Save", onClick = { onSave(name, url, if (guideShown) guide else "") }, enabled = valid)
                if (stream == null && !guideShown) {
                    GlassButton("Add Program Guide (optional)", onClick = { guideShown = true }, icon = Icons.Filled.Add)
                }
                GlassButton("Cancel", onClick = onDismiss)
            }
        }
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

/**
 * Always in view on the add card, like modern TV apps: a QR code that opens the add form on a
 * phone, so long addresses can be pasted there instead of typed with the remote.
 */
@Composable
private fun PhoneAddPanel(address: String?, connected: Boolean) {
    val qr = remember(address) { address?.let { com.example.velashelf.ui.components.qrCode(it, 360) } }
    Row(
        Modifier.fillMaxWidth()
            .background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.06f), androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (qr != null && address != null) {
            androidx.compose.foundation.Image(
                qr,
                contentDescription = "QR code to add from your phone",
                modifier = Modifier.size(132.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
            )
            Spacer(Modifier.width(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text("Easier on your phone", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
            Spacer(Modifier.height(4.dp))
            if (address == null) {
                Text(
                    "Connect the TV to your home Wi-Fi or Ethernet to add from a phone. Or use the remote below.",
                    style = MaterialTheme.typography.bodyMedium, color = TextSecondary,
                )
            } else {
                Text(
                    "Scan with your phone's camera to paste a playlist or stream address there. The phone needs to be on the same Wi-Fi. Or use the remote below.",
                    style = MaterialTheme.typography.bodyMedium, color = TextSecondary,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (connected) "Phone connected ✓" else address,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (connected) com.example.velashelf.ui.theme.Accent else TextTertiary,
                )
            }
        }
    }
}