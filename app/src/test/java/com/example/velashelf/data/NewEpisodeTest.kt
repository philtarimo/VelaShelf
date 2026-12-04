package com.example.velashelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NewEpisodeTest {
    private val day = 24 * 60 * 60_000L
    private val now = 20_000 * day + 15 * 60 * 60_000L // mid-afternoon, UTC

    private fun saved(daysAgo: Int) = WatchItem(Title(1, true, "Show"), emptySet(), now - daysAgo * day)
    private fun aired(daysAgo: Int) = Titles.Episode(season = 2, number = 5, aired = (now / day - daysAgo) * day)

    @Test fun anEpisodeOutSinceSavingIsNew() = assertEquals("S2 E5", newEpisodeNote(saved(30), aired(3), now))

    @Test fun oneOutTheDayItWasSavedCounts() = assertEquals("S2 E5", newEpisodeNote(saved(0), aired(0), now))

    @Test fun oneFromBeforeItWasSavedIsnt() = assertNull(newEpisodeNote(saved(5), aired(10), now))

    @Test fun afterTwoWeeksItsNoLongerNew() = assertNull(newEpisodeNote(saved(60), aired(15), now))

    @Test fun nothingKnownSaysNothing() = assertNull(newEpisodeNote(saved(5), null, now))
}
