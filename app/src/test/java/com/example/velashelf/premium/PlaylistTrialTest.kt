package com.example.velashelf.premium

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The 7 free days for playlists, including TV boxes whose clock is wrong at start-up. */
class PlaylistTrialTest {
    private val hour = 60 * 60 * 1000L
    private val day = 24 * hour
    private val start = PlaylistTrial.CLOCK_FLOOR + 30 * day

    private fun check(open: Boolean, days: Int, now: Long, from: Long? = start) {
        assertEquals(open, PlaylistTrial.isOpen(from, now))
        assertEquals(days, PlaylistTrial.daysLeft(from, now))
    }

    @Test fun floorIsDecember2026() {
        val c = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { timeInMillis = PlaylistTrial.CLOCK_FLOOR }
        assertEquals(listOf(2026, 11, 1), listOf(c.get(1), c.get(2), c.get(5)))
    }

    @Test fun beforeTheFirstPlaylist() = check(true, 7, start, from = null)

    @Test fun countsDownThenEnds() {
        check(true, 7, start)
        check(true, 6, start + day)
        check(true, 1, start + 7 * day - 1)
        check(false, 0, start + 7 * day)
    }

    @Test fun clockNotSetYetNeverEndsThem() = check(true, 7, 0L)

    @Test fun smallCorrectionIsFineButPuttingTheClockBackIsNot() {
        assertTrue(PlaylistTrial.isOpen(start, start - hour))
        assertEquals(7, PlaylistTrial.daysLeft(start, start - hour))
        assertFalse(PlaylistTrial.isOpen(start, start - 3 * day))
    }
}
