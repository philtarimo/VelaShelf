package com.example.velashelf.livetv

import com.example.velashelf.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

enum class ChannelSource(val label: String) { OTA("Antenna"), CUSTOM("Custom Stream"), PLAYLIST("Playlist") }

data class Channel(
    val number: String,
    val name: String,
    val url: String,
    val source: ChannelSource,
    /** The channel's id in its playlist's programme guide (tvg-id), when it has one. */
    val guideId: String? = null,
    /** The channel's name for the guide (tvg-name), often cleaner than its shown name. */
    val guideName: String? = null,
    /** Audio codec the tuner reports (e.g. "AC3", "AC4"), when it reports one. */
    val audioCodec: String? = null,
    /** The channel's logo from its playlist (tvg-logo), when it has one. */
    val logo: String? = null,
) {
    /** ATSC 3.0 (NextGen TV) stations send AC-4 audio, which the built-in player can't decode. */
    val audioUnsupported: Boolean get() = audioCodec.equals("AC4", ignoreCase = true)
}

/** A parsed M3U playlist. [guideUrls] are the XMLTV programme guides its header points to, if any. */
class Playlist(val channels: List<Channel>, val guideUrls: List<String>)

data class Tuner(
    val ip: String,
    val deviceId: String? = null,
    val discovered: Boolean,
    val channelCount: Int = 0,
    val error: String? = null,
)

/** Network fetchers for HDHomeRun lineups and M3U playlists. */
object ChannelSources {

    /** Pulls http://<ip>/lineup.json and maps each entry to http://<ip>:5004/auto/v<GuideNumber>. */
    suspend fun fetchHdHomeRunLineup(ip: String): List<Channel> = withContext(Dispatchers.IO) {
        val body = httpGet("http://$ip/lineup.json")
        val array = JSONArray(body)
        buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val number = obj.optString("GuideNumber").trim()
                if (number.isEmpty()) continue
                // DRM-protected channels can't be decoded by libVLC.
                if (obj.optInt("DRM", 0) == 1) continue
                add(
                    Channel(
                        number = number,
                        name = obj.optString("GuideName").ifBlank { "Channel $number" },
                        url = "http://$ip:5004/auto/v$number",
                        source = ChannelSource.OTA,
                        audioCodec = obj.optString("AudioCodec").trim().ifEmpty { null },
                    )
                )
            }
        }
    }

    suspend fun fetchPlaylist(url: String): Playlist = withContext(Dispatchers.IO) {
        parseM3u(httpGet(url))
    }

    fun parseM3u(text: String): Playlist {
        val channels = mutableListOf<Channel>()
        var pendingName: String? = null
        var pendingNumber: String? = null
        var pendingId: String? = null
        var pendingGuideName: String? = null
        var pendingLogo: String? = null
        var guideUrls: List<String> = emptyList()
        val chnoRegex = Regex("""tvg-chno="([^"]*)"""")
        val idRegex = Regex("""tvg-id="([^"]*)"""")
        val tvgNameRegex = Regex("""tvg-name="([^"]*)"""")
        val logoRegex = Regex("""tvg-logo="([^"]*)"""")
        val guideRegex = Regex("""(?:url-tvg|x-tvg-url|tvg-url)="([^"]*)"""")
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    // The header may list several guides separated by commas; each one is read.
                    guideUrls = guideRegex.find(line)?.groupValues?.get(1)
                        ?.split(',')?.map { it.trim() }?.filter { it.startsWith("http") }?.distinct()
                        .orEmpty()
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = extinfName(line)
                    pendingNumber = chnoRegex.find(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
                    pendingId = idRegex.find(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
                    pendingGuideName = tvgNameRegex.find(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
                    pendingLogo = logoRegex.find(line)?.groupValues?.get(1)?.trim()?.takeIf { it.startsWith("http") }
                }
                line.startsWith("#") -> Unit
                else -> {
                    channels += Channel(
                        number = pendingNumber.orEmpty(),
                        name = pendingName ?: line.substringAfterLast('/'),
                        url = line,
                        source = ChannelSource.PLAYLIST,
                        guideId = pendingId,
                        guideName = pendingGuideName,
                        logo = pendingLogo,
                    )
                    pendingName = null
                    pendingLogo = null
                    pendingNumber = null
                    pendingId = null
                    pendingGuideName = null
                }
            }
        }
        return Playlist(channels, guideUrls)
    }

    /**
     * The channel name on an #EXTINF line: everything after the first comma outside the quoted
     * attributes, so a name with its own comma ("News, Weather & Traffic") stays whole and a comma
     * inside an attribute (group-title="News, Sports") isn't taken for the start of the name.
     */
    internal fun extinfName(line: String): String? {
        var quoted = false
        for (i in line.indices) {
            when (line[i]) {
                '"' -> quoted = !quoted
                ',' -> if (!quoted) return line.substring(i + 1).trim().ifEmpty { null }
            }
        }
        return null
    }

    /**
     * Follows redirects (playlist links often bounce from http to https) and refuses anything
     * over 16 MB, so an enormous playlist can't run a TV stick out of memory.
     */
    internal fun httpGet(url: String): String = Http.getString(url, timeoutMs = 8000, maxBytes = MAX_DOWNLOAD)

    private const val MAX_DOWNLOAD = 16 * 1024 * 1024
}
