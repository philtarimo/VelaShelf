package com.example.velashelf.livetv

import android.util.Log
import com.example.velashelf.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes

data class LiveTvState(
    val channels: List<Channel> = emptyList(),
    val tuners: List<Tuner> = emptyList(),
    val scanning: Boolean = false,
    val hasScanned: Boolean = false,
    val status: String? = null,
    /** Programme guide by channel URL; empty for channels with no guide data. */
    val guide: Map<String, List<Programme>> = emptyMap(),
    /** Channel logos by channel URL, from playlists and guides. */
    val logos: Map<String, String> = emptyMap(),
    /** How each saved playlist loaded last time, by its address. */
    val playlistStatus: Map<String, PlaylistStatus> = emptyMap(),
)

/**
 * One playlist's last load: its channel count, or why it couldn't be read; and its programme
 * guide: whether it has one, how many of its channels the guide covers once loaded, or why a
 * guide couldn't be read.
 */
data class PlaylistStatus(
    val channels: Int = 0,
    val error: String? = null,
    val hasGuide: Boolean = false,
    val guideMatched: Int? = null,
    val guideError: String? = null,
    /** Not loaded: its 7 free days are over and Premium isn't owned. */
    val needsPremium: Boolean = false,
)

/** Merges auto-discovered HDHomeRun tuners, manual tuner IPs, custom streams and M3U playlists. */
class LiveTvRepository(
    private val store: SettingsStore,
    private val scope: CoroutineScope,
    /** Whether M3U playlists load: Premium, or within their 7 free days (see PlaylistTrial). */
    private val playlistsAllowed: () -> Boolean = { true },
) {
    private val _state = MutableStateFlow(LiveTvState())
    val state: StateFlow<LiveTvState> = _state.asStateFlow()

    private var lastDiscovered: List<Tuner> = emptyList()
    private var job: Job? = null
    private var guideJob: Job? = null

    /**
     * True while VelaShelf is on screen. The guide is refreshed only then: reading a big playlist's
     * guide is real work for a TV stick, and done behind another app it can make that app's video
     * stutter. Coming back after a while catches up at once.
     */
    private val visible = MutableStateFlow(true)

    fun setVisible(shown: Boolean) {
        visible.value = shown
    }

    /**
     * @param rescan run UDP auto-discovery again; when false, reuse the tuners found last time
     *   (used after editing manual IPs / custom streams so the list updates quickly).
     */
    fun refresh(rescan: Boolean = true) {
        job?.cancel()
        guideJob?.cancel()
        job = scope.launch {
            _state.update { it.copy(scanning = true, status = if (rescan) "Searching for tuners…" else "Updating channels…") }
            val prefs = store.tv.first()

            if (rescan || !_state.value.hasScanned) {
                lastDiscovered = HdHomeRunDiscovery.discover()
            }
            val discoveredIps = lastDiscovered.map { it.ip }.toSet()
            val tunerSeeds = lastDiscovered + prefs.manualIps
                .filter { it !in discoveredIps }
                .map { Tuner(ip = it, discovered = false) }

            val (tuners, ota) = coroutineScope {
                val results = tunerSeeds.map { tuner ->
                    async {
                        try {
                            val lineup = ChannelSources.fetchHdHomeRunLineup(tuner.ip)
                            tuner.copy(channelCount = lineup.size) to lineup
                        } catch (e: Exception) {
                            Log.w(TAG, "lineup failed for ${tuner.ip}", e)
                            tuner.copy(error = e.message ?: "Unreachable") to emptyList()
                        }
                    }
                }.awaitAll()
                results.map { it.first } to results.flatMap { it.second }
            }

            // Past the free days without Premium: the playlists stay saved, their channels don't load.
            val allowed = playlistsAllowed()
            val loaded = if (!allowed) emptyList() else coroutineScope {
                prefs.playlists.map { saved ->
                    async {
                        saved to runCatching { ChannelSources.fetchPlaylist(saved.url) }
                            .onFailure { Log.w(TAG, "playlist failed: ${saved.url}", it) }
                    }
                }.awaitAll()
            }
            val playlists = loaded.mapNotNull { it.second.getOrNull() }
            // Each playlist's guides: the address the viewer gave, or else every one the playlist names.
            val guidesFor = loaded.associate { (saved, result) ->
                saved.url to (saved.guide.takeIf { it.isNotBlank() }?.let(::listOf) ?: result.getOrNull()?.guideUrls.orEmpty())
            }
            val channelsFor = loaded.associate { (saved, result) ->
                saved.url to result.getOrNull()?.channels?.map { it.url }.orEmpty()
            }
            val playlistStatus = loaded.associate { (saved, result) ->
                saved.url to result.fold(
                    // A playlist with no channels has nothing for a guide to cover, and no guide is
                    // loaded for it: "No guide" rather than "loading" forever.
                    onSuccess = {
                        PlaylistStatus(
                            channels = it.channels.size,
                            hasGuide = it.channels.isNotEmpty() && guidesFor[saved.url].orEmpty().isNotEmpty(),
                        )
                    },
                    onFailure = { PlaylistStatus(error = shortReason(it)) },
                )
            }.let { status -> if (allowed) status else prefs.playlists.associate { it.url to PlaylistStatus(needsPremium = true) } }
            // Off the main thread: a playlist can hold thousands of channels, and sorting and
            // de-duplicating them there would freeze the remote while it ran.
            val (channels, urls) = withContext(Dispatchers.Default) {
                val playlistChannels = playlists.flatMap { it.channels }
                val custom = prefs.customStreams.map {
                    Channel(number = "", name = it.name, url = it.url, source = ChannelSource.CUSTOM)
                }
                val otaSorted = ota
                    .distinctBy { it.number }
                    .sortedWith(compareBy<Channel>({ it.number.majorNumber() }, { it.number.minorNumber() }))
                val all = (otaSorted + custom + playlistChannels).distinctBy { it.url }
                all to all.mapTo(HashSet(all.size)) { it.url }
            }

            _state.value = LiveTvState(
                channels = channels,
                tuners = tuners,
                scanning = false,
                hasScanned = true,
                status = when {
                    channels.isNotEmpty() -> "${channels.size} channels available"
                    !allowed && prefs.playlists.isNotEmpty() -> "Your playlists are part of Premium: the 7 free days are over"
                    tuners.isEmpty() -> "No HDHomeRun tuners found on your network"
                    else -> "No channels found"
                },
                // Keep showing the old guide until the new one arrives.
                guide = _state.value.guide.filterKeys { it in urls },
                logos = _state.value.logos.filterKeys { it in urls } +
                    channels.mapNotNull { c -> c.logo?.let { c.url to it } },
                playlistStatus = playlistStatus,
            )
            loadGuide(tuners, channels, urls, guidesFor, channelsFor)
        }
    }

    /**
     * Loads the programme guide in the background and refreshes it every half hour.
     * @param guidesFor each playlist's guide addresses, by playlist address
     * @param channelsFor each playlist's channel addresses, by playlist address (for its guide count)
     */
    private fun loadGuide(
        tuners: List<Tuner>,
        channels: List<Channel>,
        urls: Set<String>,
        guidesFor: Map<String, List<String>>,
        channelsFor: Map<String, List<String>>,
    ) {
        // One after another: a big guide is real work for a TV stick, and several at once would
        // slow down whatever is playing.
        val guideUrls = guidesFor.values.flatten().distinct()
        guideJob?.cancel()
        if (channels.isEmpty()) return
        // Matching thousands of playlist channels to guide entries is CPU work: keep it off the
        // main thread (the downloads switch to IO by themselves).
        guideJob = scope.launch(Dispatchers.Default) {
            while (true) {
                val byUrl = HashMap<String, List<Programme>>()
                // A playlist's own logo (tvg-logo) comes first; the guide's fills the gaps.
                val logos = HashMap<String, String>()
                for (channel in channels) channel.logo?.let { logos[channel.url] = it }
                var failed = false
                val guideErrors = HashMap<String, String>()

                val byNumber = HashMap<String, List<Programme>>()
                val logoByNumber = HashMap<String, String>()
                for (tuner in tuners.filter { it.error == null }) {
                    runCatching { GuideSources.fetchHdHomeRunGuide(tuner.ip) }
                        .onSuccess {
                            byNumber.putAll(it.byNumber)
                            logoByNumber.putAll(it.logoByNumber)
                        }
                        .onFailure {
                            failed = true
                            Log.w(TAG, "guide failed for ${tuner.ip}", it)
                        }
                }
                for (channel in channels) {
                    if (channel.source != ChannelSource.OTA) continue
                    byNumber[channel.number]?.let { byUrl[channel.url] = it }
                    logoByNumber[channel.number]?.let { logos.putIfAbsent(channel.url, it) }
                }

                val listed = channels.filter { it.source == ChannelSource.PLAYLIST }
                if (listed.isNotEmpty()) {
                    val ids = listed.mapNotNull { it.guideId }.toSet()
                    val names = listed.flatMap { listOfNotNull(it.name, it.guideName) }.toSet()
                    // Every guide is read before any is matched: a channel's tvg-id in a later guide
                    // beats a match by name in an earlier one. (Each holds only the lineup's channels
                    // for 12 hours, so keeping them all at once is small.)
                    val read = ArrayList<XmltvGuide>()
                    for (url in guideUrls) {
                        runCatching { GuideSources.fetchXmltv(url, ids, names) }
                            .onSuccess { read += it }
                            .onFailure {
                                failed = true
                                guideErrors[url] = shortReason(it)
                                Log.w(TAG, "guide failed: $url", it)
                            }
                    }
                    fun attach(channel: Channel, xmltv: XmltvGuide, id: String?): Boolean {
                        val shows = xmltv.byId[id] ?: return false
                        byUrl[channel.url] = shows
                        xmltv.logoById[id]?.let { logos.putIfAbsent(channel.url, it) }
                        return true
                    }
                    for (channel in listed) {
                        if (channel.url in byUrl) continue
                        read.any { attach(channel, it, it.idForId(channel.guideId)) } ||
                            read.any { attach(channel, it, it.idForName(channel.guideName, channel.name)) }
                    }
                }

                _state.update { s ->
                    // A source that failed this round keeps its last data rather than going blank.
                    val guide = if (failed) {
                        s.guide.filterKeys { it in urls } + byUrl
                    } else {
                        byUrl
                    }
                    // How much of each playlist the guide covers, for Settings.
                    val status = s.playlistStatus.mapValues { (playlistUrl, st) ->
                        val sources = guidesFor[playlistUrl].orEmpty()
                        if (sources.isEmpty() || st.error != null) return@mapValues st
                        st.copy(
                            guideMatched = channelsFor[playlistUrl].orEmpty().count { it in guide },
                            guideError = sources.firstNotNullOfOrNull { guideErrors[it] },
                        )
                    }
                    s.copy(
                        guide = guide,
                        logos = if (failed) s.logos.filterKeys { it in urls } + logos else logos,
                        playlistStatus = status,
                    )
                }
                // Retry sooner after a failure.
                delay(if (failed) 5.minutes else 30.minutes)
                visible.first { it }
            }
        }
    }

    /**
     * Why a playlist or guide couldn't be read, briefly: Settings already shows the address, and
     * an IPTV address often carries a login that shouldn't be repeated on screen.
     */
    private fun shortReason(e: Throwable): String {
        val message = e.message.orEmpty()
        return when {
            e is java.net.UnknownHostException -> "server not found"
            e is java.net.SocketTimeoutException -> "the server didn't answer in time"
            e is java.net.ConnectException -> "couldn't connect to the server"
            e is javax.net.ssl.SSLException -> "secure connection failed"
            message.startsWith("HTTP ") -> message.substringBefore(" from ")
            message.isBlank() || message.contains("://") -> "couldn't be read"
            else -> message.take(80)
        }
    }

    private fun String.majorNumber(): Int = substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE
    private fun String.minorNumber(): Int = substringAfter('.', "0").toIntOrNull() ?: 0

    private companion object {
        const val TAG = "LiveTvRepository"
    }
}
