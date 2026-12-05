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
)

/** Merges auto-discovered HDHomeRun tuners, manual tuner IPs, custom streams and M3U playlists. */
class LiveTvRepository(
    private val store: SettingsStore,
    private val scope: CoroutineScope,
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

            val playlists = coroutineScope {
                prefs.playlists.map { url ->
                    async {
                        runCatching { ChannelSources.fetchPlaylist(url) }
                            .onFailure { Log.w(TAG, "playlist failed: $url", it) }
                            .getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }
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
                    tuners.isEmpty() -> "No HDHomeRun tuners found on your network"
                    else -> "No channels found"
                },
                // Keep showing the old guide until the new one arrives.
                guide = _state.value.guide.filterKeys { it in urls },
                logos = _state.value.logos.filterKeys { it in urls } +
                    channels.mapNotNull { c -> c.logo?.let { c.url to it } },
            )
            loadGuide(tuners, channels, urls, playlists.mapNotNull { it.guideUrl }.distinct())
        }
    }

    /** Loads the programme guide in the background and refreshes it every half hour. */
    private fun loadGuide(tuners: List<Tuner>, channels: List<Channel>, urls: Set<String>, guideUrls: List<String>) {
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
                    val names = listed.map { it.name.lowercase() }.toSet()
                    for (url in guideUrls) {
                        runCatching { GuideSources.fetchXmltv(url, ids, names) }
                            .onSuccess { xmltv ->
                                for (channel in listed) {
                                    if (channel.url in byUrl) continue
                                    val id = channel.guideId?.takeIf { it in xmltv.byId }
                                        ?: xmltv.idByName[channel.name.lowercase()]
                                    xmltv.byId[id]?.let { byUrl[channel.url] = it }
                                    xmltv.logoById[id]?.let { logos.putIfAbsent(channel.url, it) }
                                }
                            }
                            .onFailure {
                                failed = true
                                Log.w(TAG, "guide failed: $url", it)
                            }
                    }
                }

                _state.update { s ->
                    // A source that failed this round keeps its last data rather than going blank.
                    val guide = if (failed) {
                        s.guide.filterKeys { it in urls } + byUrl
                    } else {
                        byUrl
                    }
                    s.copy(guide = guide, logos = if (failed) s.logos.filterKeys { it in urls } + logos else logos)
                }
                // Retry sooner after a failure.
                delay(if (failed) 5.minutes else 30.minutes)
                visible.first { it }
            }
        }
    }

    private fun String.majorNumber(): Int = substringBefore('.').toIntOrNull() ?: Int.MAX_VALUE
    private fun String.minorNumber(): Int = substringAfter('.', "0").toIntOrNull() ?: 0

    private companion object {
        const val TAG = "LiveTvRepository"
    }
}
