package com.example.velashelf.data

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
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

/** Weather and city search from Open-Meteo (free, no account or key). */
object WeatherSource {

    private const val TAG = "WeatherSource"

    /** Cities matching [query]; null when the search couldn't be reached. */
    suspend fun search(query: String): List<WeatherPlace>? = withContext(Dispatchers.IO) {
        runCatching {
            val q = URLEncoder.encode(query.trim(), "UTF-8")
            val json = JSONObject(
                httpGet("https://geocoding-api.open-meteo.com/v1/search?name=$q&count=6&language=en&format=json")
            )
            val results = json.optJSONArray("results") ?: return@runCatching emptyList()
            buildList {
                for (i in 0 until results.length()) {
                    val o = results.optJSONObject(i) ?: continue
                    val name = o.optString("name").ifBlank { continue }
                    if (!o.has("latitude") || !o.has("longitude")) continue
                    val region = listOf(o.optString("admin1"), o.optString("country"))
                        .filter { it.isNotBlank() }
                        .joinToString(", ")
                    add(WeatherPlace(name, region, o.getDouble("latitude"), o.getDouble("longitude")))
                }
            }
        }.getOrElse {
            Log.w(TAG, "place search failed", it)
            null
        }
    }

    /** Current conditions for the saved place; null when off or unreachable. */
    suspend fun current(prefs: WeatherPrefs): WeatherNow? = withContext(Dispatchers.IO) {
        val place = prefs.place ?: return@withContext null
        runCatching {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&current=temperature_2m,weather_code,is_day" +
                    "&daily=temperature_2m_max,temperature_2m_min" +
                    "&temperature_unit=%s&timezone=auto&forecast_days=1",
                prefs.lat, prefs.lon, if (prefs.fahrenheit) "fahrenheit" else "celsius",
            )
            val json = JSONObject(httpGet(url))
            val now = json.getJSONObject("current")
            val daily = json.optJSONObject("daily")
            val code = now.optInt("weather_code", -1)
            WeatherNow(
                temperature = now.getDouble("temperature_2m").roundToInt(),
                high = daily?.optJSONArray("temperature_2m_max")?.optDouble(0)?.takeIf { !it.isNaN() }?.roundToInt(),
                low = daily?.optJSONArray("temperature_2m_min")?.optDouble(0)?.takeIf { !it.isNaN() }?.roundToInt(),
                sky = skyOf(code),
                isDay = now.optInt("is_day", 1) == 1,
                summary = summaryOf(code),
                place = place,
            )
        }.getOrElse {
            Log.w(TAG, "weather failed", it)
            null
        }
    }

    /** The next 12 hours and the next 7 days for the saved place; null when off or unreachable. */
    suspend fun forecast(prefs: WeatherPrefs): Forecast? = withContext(Dispatchers.IO) {
        val place = prefs.place ?: return@withContext null
        runCatching {
            val url = String.format(
                Locale.US,
                "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f" +
                    "&hourly=temperature_2m,weather_code,is_day" +
                    "&daily=temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max" +
                    "&temperature_unit=%s&timezone=auto&timeformat=unixtime&forecast_days=7",
                prefs.lat, prefs.lon, if (prefs.fahrenheit) "fahrenheit" else "celsius",
            )
            val json = JSONObject(httpGet(url))
            val now = System.currentTimeMillis()
            val hourly = json.getJSONObject("hourly")
            val hourTimes = hourly.getJSONArray("time")
            val hours = (0 until hourTimes.length()).map { i ->
                HourForecast(
                    time = hourTimes.getLong(i) * 1000,
                    temperature = hourly.getJSONArray("temperature_2m").optDouble(i).roundToInt(),
                    sky = skyOf(hourly.getJSONArray("weather_code").optInt(i, -1)),
                    isDay = hourly.getJSONArray("is_day").optInt(i, 1) == 1,
                )
            }.filter { it.time + 3_600_000 > now }.take(12)
            val daily = json.getJSONObject("daily")
            val dayTimes = daily.getJSONArray("time")
            val days = (0 until dayTimes.length()).map { i ->
                val code = daily.getJSONArray("weather_code").optInt(i, -1)
                DayForecast(
                    date = dayTimes.getLong(i) * 1000,
                    high = daily.getJSONArray("temperature_2m_max").optDouble(i).roundToInt(),
                    low = daily.getJSONArray("temperature_2m_min").optDouble(i).roundToInt(),
                    sky = skyOf(code),
                    summary = summaryOf(code),
                    rainChance = daily.optJSONArray("precipitation_probability_max")?.optInt(i, -1)?.takeIf { it >= 0 },
                )
            }
            Forecast(place, hours, days)
        }.getOrElse {
            Log.w(TAG, "forecast failed", it)
            null
        }
    }

    // WMO weather interpretation codes, as used by Open-Meteo.
    private fun skyOf(code: Int): Sky = when (code) {
        0, 1 -> Sky.CLEAR
        2 -> Sky.PARTLY
        3 -> Sky.CLOUDY
        45, 48 -> Sky.FOG
        in 51..67, in 80..82 -> Sky.RAIN
        in 71..77, 85, 86 -> Sky.SNOW
        in 95..99 -> Sky.STORM
        else -> Sky.CLOUDY
    }

    private fun summaryOf(code: Int): String = when (code) {
        0 -> "Clear"
        1 -> "Mostly clear"
        2 -> "Partly cloudy"
        3 -> "Cloudy"
        45, 48 -> "Fog"
        in 51..57 -> "Drizzle"
        in 61..67 -> "Rain"
        in 71..77 -> "Snow"
        in 80..82 -> "Showers"
        85, 86 -> "Snow showers"
        in 95..99 -> "Thunderstorm"
        else -> ""
    }

    private fun httpGet(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 6000
        conn.readTimeout = 8000
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
