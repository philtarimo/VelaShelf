package com.example.velashelf.livetv

import com.example.velashelf.data.Http
import android.util.Xml
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.InputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream

/** One show in the programme guide. [start] and [end] are epoch milliseconds. */
data class Programme(
    val title: String,
    val subtitle: String?,
    val start: Long,
    val end: Long,
    /** A picture of the show, when the guide has one. */
    val image: String? = null,
)

/** The show on at [time], and the one after it. */
fun List<Programme>.nowAndNext(time: Long): Pair<Programme?, Programme?> {
    val index = indexOfFirst { it.start <= time && time < it.end }
    if (index >= 0) return this[index] to getOrNull(index + 1)
    return null to firstOrNull { it.start > time }
}

/** Programmes parsed from an XMLTV file: by XMLTV channel id, plus a display-name → id lookup. */
class XmltvGuide(
    val byId: Map<String, List<Programme>>,
    val idByName: Map<String, String>,
    /** Channel logos by XMLTV channel id. */
    val logoById: Map<String, String> = emptyMap(),
)

/** An HDHomeRun guide: shows and logos, both by channel number. */
class HdHomeRunGuide(val byNumber: Map<String, List<Programme>>, val logoByNumber: Map<String, String>)

/** Programme guide data: SiliconDust's guide service for HDHomeRun, XMLTV for M3U playlists. */
object GuideSources {

    private const val WINDOW_MS = 12 * 60 * 60_000L
    private const val MAX_PROGRAMMES = 50_000

    /**
     * Guide for one tuner, keyed by channel number. The tuner hands out a "DeviceAuth" token that
     * SiliconDust's guide service accepts; without a DVR subscription it covers the next few hours.
     */
    suspend fun fetchHdHomeRunGuide(ip: String): HdHomeRunGuide = withContext(Dispatchers.IO) {
        val auth = JSONObject(ChannelSources.httpGet("http://$ip/discover.json")).optString("DeviceAuth")
        if (auth.isBlank()) return@withContext HdHomeRunGuide(emptyMap(), emptyMap())
        val body = ChannelSources.httpGet(
            "https://api.hdhomerun.com/api/guide.php?DeviceAuth=" + URLEncoder.encode(auth, "UTF-8")
        )
        val array = JSONArray(body)
        val result = HashMap<String, List<Programme>>()
        val logos = HashMap<String, String>()
        for (i in 0 until array.length()) {
            val channel = array.optJSONObject(i) ?: continue
            val number = channel.optString("GuideNumber").trim().ifEmpty { continue }
            channel.optString("ImageURL").takeIf { it.startsWith("http") }?.let { logos[number] = it }
            val shows = channel.optJSONArray("Guide") ?: continue
            val list = ArrayList<Programme>(shows.length())
            for (j in 0 until shows.length()) {
                val show = shows.optJSONObject(j) ?: continue
                val start = show.optLong("StartTime", 0L) * 1000
                val end = show.optLong("EndTime", 0L) * 1000
                if (start <= 0 || end <= start) continue
                list += Programme(
                    title = show.optString("Title").ifBlank { "No information" },
                    subtitle = show.optString("EpisodeTitle").ifBlank { null },
                    start = start,
                    end = end,
                    image = show.optString("ImageURL").takeIf { it.startsWith("http") },
                )
            }
            if (list.isNotEmpty()) result[number] = list.sortedBy { it.start }
        }
        HdHomeRunGuide(result, logos)
    }

    /**
     * Reads an XMLTV file (plain or gzipped), keeping only shows in the next 12 hours for channels
     * whose id is in [ids] or whose display name (lower-case) is in [names].
     */
    suspend fun fetchXmltv(url: String, ids: Set<String>, names: Set<String>): XmltvGuide =
        withContext(Dispatchers.IO) {
            // Streamed (guides can be hundreds of MB) and redirect-following, like playlists.
            Http.stream(url, timeoutMs = 20000) { parseXmltv(unzipIfNeeded(it), ids, names, System.currentTimeMillis()) }
        }

    private fun unzipIfNeeded(raw: InputStream): InputStream {
        val stream = BufferedInputStream(raw)
        stream.mark(2)
        val a = stream.read()
        val b = stream.read()
        stream.reset()
        return if (a == 0x1f && b == 0x8b) GZIPInputStream(stream) else stream
    }

    private val OFFSET = Regex("""([+-])(\d{2}):?(\d{2})""")

    /**
     * An XMLTV time in epoch milliseconds, 0 when unreadable. The standard form is
     * "20261216120000 +0000", but guides in the wild drop the space, put a colon in the offset,
     * leave the offset out (UTC) or cut the seconds; all of those are read here.
     * [utc] is a "yyyyMMddHHmmss" format in UTC, passed in so one parse run reuses it.
     */
    internal fun xmltvTime(
        text: String?,
        utc: SimpleDateFormat = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") },
    ): Long {
        val value = text?.trim().orEmpty()
        val digits = value.takeWhile { it.isDigit() }
        if (digits.length < 12) return 0L
        val base = runCatching { utc.parse(digits.take(14).padEnd(14, '0'))?.time }.getOrNull() ?: return 0L
        val offset = OFFSET.find(value.substring(digits.length))?.destructured?.let { (sign, h, m) ->
            (h.toLong() * 60 + m.toLong()) * 60_000 * (if (sign == "-") -1 else 1)
        } ?: 0L
        return base - offset
    }

    internal fun parseXmltv(stream: InputStream, ids: Set<String>, names: Set<String>, now: Long): XmltvGuide {
        val until = now + WINDOW_MS
        val utc = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        fun time(text: String?): Long = xmltvTime(text, utc)

        val byId = HashMap<String, MutableList<Programme>>()
        val idByName = HashMap<String, String>()
        val logoById = HashMap<String, String>()
        val wanted = HashSet(ids)
        var kept = 0

        var channelId: String? = null
        var inProgramme = false
        var keep = false
        var progChannel = ""
        var start = 0L
        var end = 0L
        var title: String? = null
        var subtitle: String? = null
        var image: String? = null

        val parser = Xml.newPullParser()
        parser.setInput(stream, null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> channelId = parser.getAttributeValue(null, "id")
                    "display-name" -> {
                        val id = channelId
                        val name = parser.nextText().trim().lowercase()
                        if (id != null && name.isNotEmpty()) {
                            if (name !in idByName) idByName[name] = id
                            if (name in names) wanted += id
                        }
                    }
                    "programme" -> {
                        inProgramme = true
                        progChannel = parser.getAttributeValue(null, "channel").orEmpty()
                        start = time(parser.getAttributeValue(null, "start"))
                        end = time(parser.getAttributeValue(null, "stop"))
                        keep = progChannel in wanted && start > 0 && end > now && start < until &&
                            kept < MAX_PROGRAMMES
                        title = null
                        subtitle = null
                        image = null
                    }
                    // A picture of the show inside a programme; the channel's logo inside a channel.
                    "icon" -> {
                        val src = parser.getAttributeValue(null, "src")?.trim()?.takeIf { it.startsWith("http") }
                        val id = channelId
                        when {
                            src == null -> Unit
                            inProgramme -> if (keep && image == null) image = src
                            // Only for channels in the lineup: a big guide lists thousands.
                            id != null && id in wanted -> if (id !in logoById) logoById[id] = src
                        }
                    }
                    "title" -> if (inProgramme && keep && title == null) title = parser.nextText().trim()
                    "sub-title" -> if (inProgramme && keep && subtitle == null) subtitle = parser.nextText().trim()
                }
            } else if (event == XmlPullParser.END_TAG) {
                when (parser.name) {
                    "channel" -> channelId = null
                    "programme" -> {
                        if (keep) {
                            byId.getOrPut(progChannel) { ArrayList() } += Programme(
                                title = title?.ifBlank { null } ?: "No information",
                                subtitle = subtitle?.ifBlank { null },
                                start = start,
                                end = end,
                                image = image,
                            )
                            kept++
                        }
                        inProgramme = false
                        keep = false
                    }
                }
            }
            event = parser.next()
        }
        return XmltvGuide(byId.mapValues { (_, list) -> list.sortedBy { it.start } }, idByName, logoById)
    }
}
