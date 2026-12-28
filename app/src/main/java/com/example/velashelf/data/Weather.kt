package com.example.velashelf.data

import android.content.Context
import android.location.Geocoder
import android.util.Log
import com.example.velashelf.BuildConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.roundToInt

enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, RAIN, SNOW, STORM }

/** A city found by the place search. [region] is e.g. "Washington, United States". */
data class WeatherPlace(val name: String, val region: String, val lat: Double, val lon: Double)

/** Persisted weather settings. Weather is off while [place] is null. */
data class WeatherPrefs(
    val place: String? = null,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val fahrenheit: Boolean = defaultFahrenheit(),
    /**
     * The one-time "Show the weather?" suggestion on Home was already made. Defaults to true so
     * it can't flash up before the saved value has loaded.
     */
    val offered: Boolean = true,
)

/** Current conditions, already rounded in the user's unit. */
data class WeatherNow(
    val temperature: Int,
    val high: Int?,
    val low: Int?,
    val sky: Sky,
    val isDay: Boolean,
    val summary: String,
    val place: String,
)

data class HourForecast(val time: Long, val temperature: Int, val sky: Sky, val isDay: Boolean)

data class DayForecast(
    val date: Long,
    val high: Int,
    val low: Int,
    val sky: Sky,
    val summary: String,
    /** Highest chance of rain that day, in percent. */
    val rainChance: Int?,
)

data class Forecast(val place: String, val hours: List<HourForecast>, val days: List<DayForecast>)

/** Countries that use Fahrenheit day to day. */
fun defaultFahrenheit(): Boolean =
    Locale.getDefault().country in setOf("US", "BS", "BZ", "KY", "PW", "LR", "FM", "MH")

/**
 * Weather from MET Norway (the Norwegian Meteorological Institute's Locationforecast: free,
 * worldwide, open for commercial use under CC BY 4.0, credited in Settings and on the weather
 * page). Its terms ask each app to name itself and a way to reach it, to cache, and to send at most
 * four decimals of a coordinate: one forecast serves the top bar, the screensaver and the weather
 * page alike, kept half an hour.
 *
 * City search uses Android's own place lookup, and OpenStreetMap's Nominatim (ODbL, credited)
 * only when that finds nothing or isn't there: one search per press of Search, as Nominatim's policy asks.
 */
object WeatherSource {

    private const val TAG = "WeatherSource"
    private val agent = mapOf(
        "User-Agent" to "VelaShelf/${BuildConfig.VERSION_NAME} (+https://play.google.com/store/apps/details?id=${BuildConfig.APPLICATION_ID})",
    )

    /** Cities matching [query]; null when the search couldn't be reached. */
    suspend fun search(context: Context, query: String): List<WeatherPlace>? = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        val local = if (Geocoder.isPresent()) runCatching { androidSearch(context, q) }.onFailure { Log.w(TAG, "place lookup failed", it) }.getOrNull() else null
        if (!local.isNullOrEmpty()) return@withContext local
        runCatching { osmSearch(q) }.getOrElse {
            // Nothing found on the TV and OpenStreetMap unreachable: "couldn't reach", not "no places".
            Log.w(TAG, "place search failed", it)
            null
        }
    }

    @Suppress("DEPRECATION") // The listener form is Android 13+ only; this runs off the main thread.
    private fun androidSearch(context: Context, q: String): List<WeatherPlace> =
        Geocoder(context, Locale.getDefault()).getFromLocationName(q, 6).orEmpty().mapNotNull { a ->
            if (!a.hasLatitude() || !a.hasLongitude()) return@mapNotNull null
            val name = a.locality ?: a.subAdminArea ?: a.featureName ?: return@mapNotNull null
            val region = listOfNotNull(a.adminArea, a.countryName).filter { it.isNotBlank() && it != name }.joinToString(", ")
            WeatherPlace(name, region, a.latitude, a.longitude)
        }.distinctBy { it.name to it.region }

    private fun osmSearch(q: String): List<WeatherPlace> {
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=6&featureType=settlement" +
            "&accept-language=" + URLEncoder.encode(Locale.getDefault().toLanguageTag(), "UTF-8") +
            "&q=" + URLEncoder.encode(q, "UTF-8")
        val results = JSONArray(Http.getString(url, maxBytes = 512 * 1024, headers = agent))
        return buildList {
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                val address = o.optJSONObject("address")
                val name = listOf("city", "town", "village", "municipality", "hamlet")
                    .firstNotNullOfOrNull { address?.optString(it)?.takeIf(String::isNotBlank) }
                    ?: o.optString("name").ifBlank { continue }
                val region = listOfNotNull(address?.optString("state"), address?.optString("country"))
                    .filter { it.isNotBlank() }.joinToString(", ")
                val lat = o.optString("lat").toDoubleOrNull() ?: continue
                val lon = o.optString("lon").toDoubleOrNull() ?: continue
                add(WeatherPlace(name, region, lat, lon))
            }
        }.distinctBy { it.name to it.region }
    }

    /** Current conditions for the saved place; null when off or unreachable. */
    suspend fun current(prefs: WeatherPrefs): WeatherNow? = withContext(Dispatchers.IO) {
        val place = prefs.place ?: return@withContext null
        runCatching {
            nowFrom(place, series(prefs), prefs, System.currentTimeMillis())
        }.getOrElse {
            Log.w(TAG, "weather failed", it)
            null
        }
    }

    internal fun nowFrom(place: String, series: List<Point>, prefs: WeatherPrefs, now: Long): WeatherNow {
        val at = series.lastOrNull { it.time <= now } ?: series.first()
        val (high, low) = dayRange(prefs, localDay(now), series, now)
        val symbol = at.symbol1 ?: at.symbol6 ?: at.symbol12
        return WeatherNow(
            temperature = unit(at.temperature, prefs),
            high = high?.let { unit(it, prefs) },
            low = low?.let { unit(it, prefs) },
            sky = skyOf(symbol),
            isDay = isDay(symbol, at.time),
            summary = summaryOf(symbol),
            place = place,
        )
    }

    /** The next 12 hours and the next 7 days for the saved place; null when off or unreachable. */
    suspend fun forecast(prefs: WeatherPrefs): Forecast? = withContext(Dispatchers.IO) {
        val place = prefs.place ?: return@withContext null
        runCatching {
            forecastFrom(place, series(prefs), prefs, System.currentTimeMillis())
        }.getOrElse {
            Log.w(TAG, "forecast failed", it)
            null
        }
    }

    internal fun forecastFrom(place: String, series: List<Point>, prefs: WeatherPrefs, now: Long): Forecast {
        val hours = series.filter { it.time + 3_600_000 > now && it.symbol1 != null }.take(12).map {
            HourForecast(it.time, unit(it.temperature, prefs), skyOf(it.symbol1), isDay(it.symbol1, it.time))
        }
        // Just after midnight the forecast can still begin in yesterday's last hour: start from today.
        val days = series.filter { localDay(it.time) >= localDay(now) }.groupBy { localDay(it.time) }.entries.sortedBy { it.key }.take(7).mapNotNull { (day, points) ->
            val (high, low) = dayRange(prefs, day, series, now)
            if (high == null || low == null) return@mapNotNull null
            // The day's look: the forecast nearest midday.
            val noon = points.minBy { kotlin.math.abs(localHour(it.time) - 12) }
            val symbol = noon.symbol6 ?: noon.symbol12 ?: noon.symbol1
            DayForecast(
                date = points.first().time,
                high = unit(high, prefs),
                low = unit(low, prefs),
                sky = skyOf(symbol),
                summary = summaryOf(symbol),
                rainChance = points.mapNotNull { it.rainChance }.maxOrNull()?.roundToInt(),
            )
        }
        return Forecast(place, hours, days)
    }

    /** One point of MET's forecast. Temperatures in °C. */
    internal class Point(
        val time: Long,
        val temperature: Double,
        val max6: Double?,
        val min6: Double?,
        val symbol1: String?,
        val symbol6: String?,
        val symbol12: String?,
        val rainChance: Double?,
    )

    private class Cached(val lat: Double, val lon: Double, val expires: Long, val points: List<Point>)

    @Volatile private var cached: Cached? = null
    private val fetching = Mutex()

    /** MET's forecast for the saved place, kept half an hour (MET refreshes it about that often). */
    private suspend fun series(prefs: WeatherPrefs): List<Point> = fetching.withLock {
        val lat = round4(prefs.lat)
        val lon = round4(prefs.lon)
        cached?.takeIf { it.lat == lat && it.lon == lon && System.currentTimeMillis() < it.expires }?.let { return it.points }
        val url = String.format(Locale.US, "https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=%.4f&lon=%.4f", lat, lon)
        val body = Http.stream(url, timeoutMs = 10_000, headers = agent) { it.bufferedReader().readText() }
        val points = parse(body)
        check(points.isNotEmpty()) { "empty forecast" }
        cached = Cached(lat, lon, System.currentTimeMillis() + 30 * 60_000L, points)
        points
    }

    internal fun parse(body: String): List<Point> {
        val series = JSONObject(body).getJSONObject("properties").getJSONArray("timeseries")
        return buildList {
            for (i in 0 until series.length()) {
                val entry = series.optJSONObject(i) ?: continue
                val time = parseTime(entry.optString("time")) ?: continue
                val data = entry.getJSONObject("data")
                val temperature = data.optJSONObject("instant")?.optJSONObject("details")?.optDouble("air_temperature")?.takeIf { !it.isNaN() } ?: continue
                val n1 = data.optJSONObject("next_1_hours")
                val n6 = data.optJSONObject("next_6_hours")
                val n12 = data.optJSONObject("next_12_hours")
                fun JSONObject?.symbol() = this?.optJSONObject("summary")?.optString("symbol_code")?.takeIf { it.isNotBlank() }
                fun JSONObject?.detail(key: String) = this?.optJSONObject("details")?.optDouble(key)?.takeIf { !it.isNaN() }
                add(
                    Point(
                        time, temperature, n6.detail("air_temperature_max"), n6.detail("air_temperature_min"),
                        n1.symbol(), n6.symbol(), n12.symbol(),
                        n1.detail("probability_of_precipitation") ?: n6.detail("probability_of_precipitation") ?: n12.detail("probability_of_precipitation"),
                    )
                )
            }
        }
    }

    private fun round4(v: Double) = Math.round(v * 10_000.0) / 10_000.0

    /**
     * The local [day]'s high and low in °C: its hourly readings, and the six-hour extremes that end
     * that same day (one starting at 9 pm runs into tomorrow). MET's forecast starts at the current
     * hour, so for today the hours already gone come from [passed]: an evening's high is still the
     * day's, not the night's. Only temperatures whose hour has come are kept, so a forecast that
     * changes its mind about later is always taken as it now stands.
     */
    private fun dayRange(prefs: WeatherPrefs, day: Long, series: List<Point>, now: Long): Pair<Double?, Double?> {
        val highs = mutableListOf<Double>()
        val lows = mutableListOf<Double>()
        for (p in series) {
            if (localDay(p.time) != day) continue
            highs += p.temperature
            lows += p.temperature
            if (localDay(p.time + 6 * 3_600_000L - 1) == day) {
                p.max6?.let { highs += it }
                p.min6?.let { lows += it }
            }
        }
        val today = localDay(now)
        if (day == today) {
            val key = "${round4(prefs.lat)},${round4(prefs.lon)},$day"
            synchronized(passed) {
                passed.keys.retainAll { it.endsWith(",$today") }
                val gone = series.filter { it.time <= now && localDay(it.time) == today }.map { it.temperature }
                val before = passed[key]
                val high = (gone + listOfNotNull(before?.first)).maxOrNull()
                val low = (gone + listOfNotNull(before?.second)).minOrNull()
                if (high != null && low != null) {
                    passed[key] = high to low
                    highs += high
                    lows += low
                }
            }
        }
        return highs.maxOrNull() to lows.minOrNull()
    }

    /** Today's high and low over the hours already gone, by "lat,lon,day" (see [dayRange]). */
    private val passed = HashMap<String, Pair<Double, Double>>()

    private fun unit(celsius: Double, prefs: WeatherPrefs): Int =
        (if (prefs.fahrenheit) celsius * 9 / 5 + 32 else celsius).roundToInt()

    // MET's times are UTC ("2026-12-28T05:00:00Z"). java.time would need Android 8; VelaShelf runs on 7.
    private fun parseTime(text: String): Long? = runCatching {
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(text)?.time
    }.getOrNull()

    private fun localDay(ms: Long): Long {
        val c = Calendar.getInstance().apply { timeInMillis = ms }
        return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR)
    }

    private fun localHour(ms: Long): Int = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.HOUR_OF_DAY)

    /** MET marks day and night in its symbol ("clearsky_night"); rain and snow have no mark. */
    private fun isDay(symbol: String?, time: Long): Boolean = when {
        symbol?.endsWith("_night") == true -> false
        symbol?.endsWith("_day") == true || symbol?.endsWith("_polartwilight") == true -> true
        else -> localHour(time) in 6..17
    }

    // MET Norway's weather symbols ("partlycloudy_day", "lightrainshowersandthunder_night", …).
    private fun skyOf(symbol: String?): Sky {
        val s = symbol?.substringBefore('_') ?: return Sky.CLOUDY
        return when {
            "thunder" in s -> Sky.STORM
            s == "clearsky" || s == "fair" -> Sky.CLEAR
            s == "partlycloudy" -> Sky.PARTLY
            s == "fog" -> Sky.FOG
            "snow" in s -> Sky.SNOW
            "rain" in s || "sleet" in s -> Sky.RAIN
            else -> Sky.CLOUDY
        }
    }

    private fun summaryOf(symbol: String?): String {
        val s = symbol?.substringBefore('_') ?: return ""
        return when {
            "thunder" in s -> "Thunderstorm"
            s == "clearsky" -> "Clear"
            s == "fair" -> "Mostly clear"
            s == "partlycloudy" -> "Partly cloudy"
            s == "cloudy" -> "Cloudy"
            s == "fog" -> "Fog"
            "snowshowers" in s -> "Snow showers"
            "snow" in s -> if (s.startsWith("heavy")) "Heavy snow" else if (s.startsWith("light")) "Light snow" else "Snow"
            "sleet" in s -> "Sleet"
            "rainshowers" in s -> "Showers"
            "rain" in s -> if (s.startsWith("heavy")) "Heavy rain" else if (s.startsWith("light")) "Light rain" else "Rain"
            else -> ""
        }
    }
}