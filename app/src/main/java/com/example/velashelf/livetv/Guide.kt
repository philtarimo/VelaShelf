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

/**
 * Programmes parsed from an XMLTV file, by XMLTV channel id in lower case ([GuideMatch.id]),
 * with lookups to find a playlist channel's id by its feed-less id or its name.
 */
class XmltvGuide(
    val byId: Map<String, List<Programme>>,
    /** [GuideMatch.name] of each display name → channel id. */
    val idByName: Map<String, String>,
    /** Channel logos by channel id. */
    val logoById: Map<String, String> = emptyMap(),
    /** [GuideMatch.base] of each channel id → a channel id with programmes ("cnn.us" → "cnn.us@east"). */
    val idByBase: Map<String, String> = emptyMap(),
    /** [GuideMatch.exactName] of each display name → channel id. */
    val idByExactName: Map<String, String> = emptyMap(),
) {
    /** The guide's id for a playlist channel by its tvg-id: as written (any case), then without its feed (after @). */
    fun idForId(guideId: String?): String? {
        val id = guideId?.let(GuideMatch::id) ?: return null
        return id.takeIf { it in byId } ?: idByBase[GuideMatch.base(id)]
    }

    /**
     * The guide's id for a playlist channel by name: its tvg-name, then the name it shows, each
     * exactly (any case) before simplified, so "Fox (West)" finds Fox West rather than plain Fox.
     */
    fun idForName(guideName: String?, name: String): String? {
        val names = listOfNotNull(guideName, name)
        return names.firstNotNullOfOrNull { idByExactName[GuideMatch.exactName(it)] }
            ?: names.firstNotNullOfOrNull { idByName[GuideMatch.name(it)] }
    }

    /** By tvg-id, then by name. */
    fun idFor(guideId: String?, guideName: String?, name: String): String? =
        idForId(guideId) ?: idForName(guideName, name)
}

/**
 * How playlist channels are matched to guide channels. Playlists and guides rarely agree exactly:
 * ids differ in case or carry a feed ("CNN.us@East"), and names carry quality tags and notes
 * ("CNN HD", "BBC One (720p) [Geo-blocked]") the guide doesn't.
 */
object GuideMatch {
    private val BRACKETS = Regex("""\(([^)]*)\)|\[([^\]]*)]""")
    // A feed's region in brackets is part of the channel: Fox (East) and Fox (West) differ by hours.
    private val REGIONS = Regex("""\b(?:east|west|pacific|mountain|central|atlantic)\b""")
    private val TAGS = Regex("""\b(?:hd|fhd|uhd|sd|hq|4k|8k|hevc|h\.?265|h\.?264|\d{3,4}[pi]|50fps|60fps)\b""")
    private val SEPARATORS = Regex("""[^\p{L}\p{N}+&]+""")

    fun id(raw: String): String = raw.trim().lowercase()

    /** An id without its feed: "cnn.us@east" → "cnn.us". */
    fun base(id: String): String = id.substringBefore('@')

    /** A name as written, only in lower case and trimmed. */
    fun exactName(raw: String): String = raw.trim().lowercase()

    /**
     * A name reduced to what both sides share: lower case, no quality tags or punctuation, and
     * no brackets unless they hold a feed's region ("Fox (West)" → "fox west").
     */
    fun name(raw: String): String {
        val lower = raw.lowercase()
        val unbracketed = lower.replace(BRACKETS) { m ->
            val inside = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (REGIONS.containsMatchIn(inside)) " $inside " else " "
        }
        val cleaned = unbracketed.replace(TAGS, " ").replace(SEPARATORS, " ").trim()
        // A name that was nothing but tags ("HD") stays as it was rather than matching everything empty.
        return cleaned.ifEmpty { lower.trim() }
    }
}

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
     * whose tvg-id is in [ids] or whose tvg-name or name is in [names] (as written: matching
     * loosens both, see [GuideMatch]).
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

    internal fun parseXmltv(
        stream: InputStream,
        ids: Set<String>,
        names: Set<String>,
        now: Long,
        // Android's own; tests pass a plain kXML one, the parser Android's is built on.
        parser: XmlPullParser = Xml.newPullParser(),
    ): XmltvGuide {
        val until = now + WINDOW_MS
        // A show without a stop time ends when the next one starts, so those are kept from a day
        // back (one may still be on) and closed off once the whole file is read.
        val openFrom = now - OPEN_ENDED_LOOKBACK_MS
        val utc = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        fun time(text: String?): Long = xmltvTime(text, utc)

        val byId = HashMap<String, MutableList<Programme>>()
        val idByName = HashMap<String, String>()
        val idByExactName = HashMap<String, String>()
        val idByBase = HashMap<String, String>()
        val logoById = HashMap<String, String>()
        val wantedNames = names.mapTo(HashSet()) { GuideMatch.name(it) }
        val wantedExactNames = names.mapTo(HashSet()) { GuideMatch.exactName(it) }
        val wanted = ids.mapTo(HashSet()) { GuideMatch.id(it) }
        val wantedBases = wanted.mapTo(HashSet()) { GuideMatch.base(it) }
        fun isWanted(id: String) = id in wanted || GuideMatch.base(id) in wantedBases
        // The first start at or after the window, per channel: closes the last open-ended show in it.
        val nextAfterWindow = HashMap<String, Long>()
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

        parser.setInput(stream, null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "channel" -> channelId = parser.getAttributeValue(null, "id")?.let(GuideMatch::id)
                    "display-name" -> {
                        val id = channelId
                        val text = parser.nextText()
                        val name = GuideMatch.name(text)
                        val exact = GuideMatch.exactName(text)
                        if (id != null && name.isNotEmpty()) {
                            if (name !in idByName) idByName[name] = id
                            if (exact !in idByExactName) idByExactName[exact] = id
                            if (name in wantedNames || exact in wantedExactNames) wanted += id
                        }
                    }
                    "programme" -> {
                        inProgramme = true
                        progChannel = GuideMatch.id(parser.getAttributeValue(null, "channel").orEmpty())
                        start = time(parser.getAttributeValue(null, "start"))
                        end = time(parser.getAttributeValue(null, "stop"))
                        val wantedHere = start > 0 && isWanted(progChannel)
                        if (wantedHere && start >= until) {
                            val seen = nextAfterWindow[progChannel]
                            if (seen == null || start < seen) nextAfterWindow[progChannel] = start
                        }
                        val inWindow = start < until && (if (end > 0) end > now else start > openFrom)
                        keep = wantedHere && inWindow && kept < MAX_PROGRAMMES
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
                            id != null && isWanted(id) -> if (id !in logoById) logoById[id] = src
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

        val guide = HashMap<String, List<Programme>>(byId.size)
        for ((id, list) in byId) {
            val sorted = list.sortedBy { it.start }
            val closed = sorted.mapIndexed { i, show ->
                if (show.end > show.start) return@mapIndexed show
                // No stop time: until the next show, or the first one past the window, or half an hour.
                val next = sorted.getOrNull(i + 1)?.start ?: nextAfterWindow[id] ?: (show.start + OPEN_ENDED_DEFAULT_MS)
                show.copy(end = next)
            }.filter { it.end > now && it.end > it.start }
            if (closed.isNotEmpty()) {
                guide[id] = closed
                val base = GuideMatch.base(id)
                if (base !in idByBase) idByBase[base] = id
            }
        }
        return XmltvGuide(guide, idByName, logoById, idByBase, idByExactName)
    }

    private const val OPEN_ENDED_LOOKBACK_MS = 24 * 60 * 60_000L
    private const val OPEN_ENDED_DEFAULT_MS = 30 * 60_000L
}
