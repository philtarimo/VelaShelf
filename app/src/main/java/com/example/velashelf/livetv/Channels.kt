package com.example.velashelf.livetv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

enum class ChannelSource(val label: String) { OTA("Antenna"), CUSTOM("Custom Stream"), PLAYLIST("Playlist") }

data class Channel(
    val number: String,
    val name: String,
    val url: String,
    val source: ChannelSource,
    /** The channel's id in its playlist's programme guide (tvg-id), when it has one. */
    val guideId: String? = null,
    /** Audio codec the tuner reports (e.g. "AC3", "AC4"), when it reports one. */
    val audioCodec: String? = null,
) {
    /** ATSC 3.0 (NextGen TV) stations send AC-4 audio, which the built-in player can't decode. */
    val audioUnsupported: Boolean get() = audioCodec.equals("AC4", ignoreCase = true)
}

/** A parsed M3U playlist. [guideUrl] is the XMLTV programme guide its header points to, if any. */
class Playlist(val channels: List<Channel>, val guideUrl: String?)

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
        var guideUrl: String? = null
        val chnoRegex = Regex("""tvg-chno="([^"]*)"""")
        val idRegex = Regex("""tvg-id="([^"]*)"""")
        val guideRegex = Regex("""(?:url-tvg|x-tvg-url)="([^"]*)"""")
        text.lineSequence().map { it.trim() }.forEach { line ->
            when {
                line.isEmpty() -> Unit
                line.startsWith("#EXTM3U", ignoreCase = true) -> {
                    // The header may list several guides separated by commas; use the first.
                    guideUrl = guideRegex.find(line)?.groupValues?.get(1)
                        ?.split(',')?.firstOrNull()?.trim()?.ifEmpty { null }
                }
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingName = line.substringAfterLast(',', "").trim().ifEmpty { null }
                    pendingNumber = chnoRegex.find(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
                    pendingId = idRegex.find(line)?.groupValues?.get(1)?.trim()?.ifEmpty { null }
                }
                line.startsWith("#") -> Unit
                else -> {
                    channels += Channel(
                        number = pendingNumber.orEmpty(),
                        name = pendingName ?: line.substringAfterLast('/'),
                        url = line,
                        source = ChannelSource.PLAYLIST,
                        guideId = pendingId,
                    )
                    pendingName = null
                    pendingNumber = null
                    pendingId = null
                }
            }
        }
        return Playlist(channels, guideUrl)
    }

    internal fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 4000
        conn.readTimeout = 8000
        conn.instanceFollowRedirects = true
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code from $url")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
