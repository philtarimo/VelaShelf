package com.example.velashelf.data

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.TimeZone

/** The weather, read from a real MET Norway forecast (Oslo, from 05:00 UTC on December 28, 2026). */
class WeatherTest {
    private val zone = TimeZone.getDefault()
    private val body = javaClass.getResource("/met_oslo.json")!!.readText()
    private val points = WeatherSource.parse(body)
    private val hour = 3_600_000L
    private val start = points.first().time

    // Each test its own place: the hours gone by are remembered per place.
    private fun prefs(lat: Double, fahrenheit: Boolean = false) = WeatherPrefs(place = "Oslo", lat = lat, fahrenheit = fahrenheit)

    @Before fun utc() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

    @After fun back() = TimeZone.setDefault(zone)

    @Test fun readsEveryPoint() {
        assertEquals(86, points.size)
        assertEquals(1798434000000L, start)
    }

    @Test fun nowIsTheCurrentHour() {
        val now = WeatherSource.nowFrom("Oslo", points, prefs(1.0), start + 10 * 60_000L)
        assertEquals(4, now.temperature)
        assertEquals("Cloudy", now.summary)
        assertEquals(39, WeatherSource.nowFrom("Oslo", points, prefs(1.5, fahrenheit = true), start).temperature)
    }

    /** High, low and chance of rain, worked out separately from the same file. */
    @Test fun theWeekAhead() {
        val forecast = WeatherSource.forecastFrom("Oslo", points, prefs(2.0), start)
        val expected = listOf(Triple(4, 3, 22), Triple(3, -1, 2), Triple(3, -1, 55), Triple(3, 2, 50), Triple(3, 1, 32), Triple(1, -2, 12), Triple(-2, -6, 10))
        assertEquals(expected, forecast.days.map { Triple(it.high, it.low, it.rainChance) })
        assertEquals(12, forecast.hours.size)
        assertTrue(forecast.days.all { it.summary.isNotEmpty() })
    }

    @Test fun afterMidnightTheWeekStartsToday() {
        val justAfter = start + 19 * hour + 10 * 60_000L // 00:10 on the 29th
        val lastHourOn = points.filter { it.time >= start + 18 * hour }
        val days = WeatherSource.forecastFrom("Oslo", lastHourOn, prefs(3.0), justAfter).days
        assertEquals(start + 19 * hour, days.first().date)
    }

    @Test fun anEveningStillKnowsTheDaysHigh() {
        val place = prefs(4.0)
        fun point(h: Int, t: Double) = WeatherSource.Point(start + h * hour, t, null, null, "cloudy", null, null, null)
        WeatherSource.nowFrom("Oslo", listOf(point(7, 12.0), point(8, 11.0)), place, start + 7 * hour)
        assertEquals(12, WeatherSource.nowFrom("Oslo", listOf(point(16, 3.0)), place, start + 16 * hour).high)
    }

    /** A forecast that changes its mind about later today or tomorrow is taken as it now stands. */
    @Test fun aLoweredForecastIsNotStuckAtTheOldHigh() {
        val place = prefs(5.0)
        fun point(h: Int, t: Double) = WeatherSource.Point(start + h * hour, t, null, null, "cloudy", null, null, null)
        val high = { later: Double -> WeatherSource.forecastFrom("Oslo", listOf(point(0, 2.0), point(6, later), point(24, later)), place, start).days.map { it.high } }
        assertEquals(listOf(10, 10), high(10.0))
        assertEquals(listOf(8, 8), high(8.0))
    }
}
