package com.example.velashelf.livetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser

/** Matching playlists to their programme guides, as real playlists and guides write them. */
class GuideMatchTest {
    // 2026-12-16 12:00:00 UTC
    private val noon = 1797422400000L
    private val minute = 60_000L

    private fun guide(xml: String, ids: Set<String> = emptySet(), names: Set<String> = emptySet()) =
        GuideSources.parseXmltv(xml.byteInputStream(), ids, names, noon, KXmlParser())

    // Playlists

    @Test fun tvgUrlHeaderIsRead() {
        val playlist = ChannelSources.parseM3u("#EXTM3U tvg-url=\"https://example.com/guide.xml.gz\"\n")
        assertEquals(listOf("https://example.com/guide.xml.gz"), playlist.guideUrls)
    }

    @Test fun xTvgUrlAndSeveralGuidesStillRead() {
        val playlist = ChannelSources.parseM3u("#EXTM3U x-tvg-url=\"https://a.com/1.xml, https://b.com/2.xml\"\n")
        assertEquals(listOf("https://a.com/1.xml", "https://b.com/2.xml"), playlist.guideUrls)
    }

    @Test fun nameWithACommaStaysWhole() {
        val playlist = ChannelSources.parseM3u(
            "#EXTM3U\n#EXTINF:-1 tvg-id=\"news.us\" group-title=\"News, Sports\",News, Weather & Traffic\nhttps://example.com/news.m3u8\n",
        )
        val channel = playlist.channels.single()
        assertEquals("News, Weather & Traffic", channel.name)
        assertEquals("news.us", channel.guideId)
    }

    @Test fun tvgNameIsKept() {
        val playlist = ChannelSources.parseM3u(
            "#EXTM3U\n#EXTINF:-1 tvg-name=\"BBC One\",BBC One HD (1080p)\nhttps://example.com/bbc1\n",
        )
        assertEquals("BBC One", playlist.channels.single().guideName)
    }

    // Names and ids

    @Test fun namesLoseQualityTagsAndNotes() {
        assertEquals("cnn", GuideMatch.name("CNN HD"))
        assertEquals("bbc one", GuideMatch.name("BBC One (720p) [Geo-blocked]"))
        assertEquals("canal+", GuideMatch.name("Canal+ FHD"))
        // A name that is only a tag isn't emptied out.
        assertEquals("hd", GuideMatch.name("HD"))
    }

    // Guides

    private val cnnGuide = """
        <tv>
          <channel id="CNN.us@East"><display-name>CNN</display-name></channel>
          <programme channel="CNN.us@East" start="20261216113000 +0000" stop="20261216123000 +0000"><title>News</title></programme>
        </tv>
    """.trimIndent()

    @Test fun idMatchesIgnoringCase() {
        val g = guide(cnnGuide, ids = setOf("cnn.US@east"))
        assertEquals("News", g.byId[g.idFor("cnn.US@east", null, "Anything")]?.single()?.title)
    }

    @Test fun idMatchesWithoutItsFeed() {
        val g = guide(cnnGuide, ids = setOf("CNN.us"))
        assertEquals("News", g.byId[g.idFor("CNN.us", null, "Anything")]?.single()?.title)
    }

    @Test fun nameMatchesWithQualityTags() {
        val g = guide(cnnGuide, names = setOf("CNN HD (720p)"))
        assertEquals("News", g.byId[g.idFor(null, null, "CNN HD (720p)")]?.single()?.title)
    }

    @Test fun tvgNameMatchesWhenTheShownNameDoesnt() {
        val g = guide(cnnGuide, names = setOf("US: Cable News", "CNN"))
        assertEquals("News", g.byId[g.idFor(null, "CNN", "US: Cable News")]?.single()?.title)
    }

    @Test fun unrelatedChannelDoesntMatch() {
        val g = guide(cnnGuide, names = setOf("Fox News"))
        assertNull(g.idFor(null, null, "Fox News"))
    }

    private val foxGuide = """
        <tv>
          <channel id="fox.east"><display-name>Fox (East)</display-name></channel>
          <channel id="fox.west"><display-name>Fox (West)</display-name></channel>
          <programme channel="fox.east" start="20261216113000 +0000" stop="20261216123000 +0000"><title>East Show</title></programme>
          <programme channel="fox.west" start="20261216113000 +0000" stop="20261216123000 +0000"><title>West Show</title></programme>
        </tv>
    """.trimIndent()

    @Test fun regionsInBracketsAreKept() {
        assertEquals("fox west", GuideMatch.name("Fox (West) HD"))
        assertEquals("fox", GuideMatch.name("Fox (1080p)"))
    }

    @Test fun eastAndWestFeedsGetTheirOwnSchedules() {
        val g = guide(foxGuide, names = setOf("Fox (West)", "Fox (East) HD"))
        assertEquals("West Show", g.byId[g.idFor(null, null, "Fox (West)")]?.single()?.title)
        assertEquals("East Show", g.byId[g.idFor(null, null, "Fox (East) HD")]?.single()?.title)
    }

    @Test fun anExactNameBeatsASimplifiedOne() {
        val g = guide(
            """
            <tv>
              <channel id="a"><display-name>Sky News</display-name></channel>
              <channel id="b"><display-name>Sky News HD</display-name></channel>
              <programme channel="a" start="20261216113000 +0000" stop="20261216123000 +0000"><title>A</title></programme>
              <programme channel="b" start="20261216113000 +0000" stop="20261216123000 +0000"><title>B</title></programme>
            </tv>
            """.trimIndent(),
            names = setOf("Sky News HD"),
        )
        assertEquals("b", g.idFor(null, null, "Sky News HD"))
    }

    @Test fun idAndNameMatchingAreSeparate() {
        val g = guide(cnnGuide, ids = setOf("CNN.us"), names = setOf("CNN"))
        assertEquals("cnn.us@east", g.idForId("CNN.us"))
        assertNull(g.idForId("Other.us"))
        assertEquals("cnn.us@east", g.idForName(null, "CNN"))
    }

    @Test fun showsWithoutStopTimesEndWhenTheNextStarts() {
        val g = guide(
            """
            <tv>
              <channel id="one"><display-name>One</display-name></channel>
              <programme channel="one" start="20261216110000 +0000"><title>Earlier</title></programme>
              <programme channel="one" start="20261216113000 +0000"><title>On Now</title></programme>
              <programme channel="one" start="20261216123000 +0000"><title>Next</title></programme>
            </tv>
            """.trimIndent(),
            ids = setOf("one"),
        )
        val shows = g.byId.getValue("one")
        // "Earlier" ended at 11:30, before noon, so it's gone.
        assertEquals(listOf("On Now", "Next"), shows.map { it.title })
        assertEquals(noon - 30 * minute, shows[0].start)
        assertEquals(noon + 30 * minute, shows[0].end)
        // The last one has nothing after it: half an hour.
        assertEquals(noon + 60 * minute, shows[1].end)
    }

    @Test fun lastOpenEndedShowEndsAtTheFirstShowPastTheWindow() {
        val g = guide(
            """
            <tv>
              <programme channel="one" start="20261216230000 +0000"><title>Late</title></programme>
              <programme channel="one" start="20261217020000 +0000"><title>Tomorrow</title></programme>
            </tv>
            """.trimIndent(),
            ids = setOf("one"),
        )
        val late = g.byId.getValue("one").single()
        assertEquals("Late", late.title)
        // 02:00 the next day is past the 12-hour window, but still closes "Late".
        assertEquals(noon + 14 * 60 * minute, late.end)
    }

    @Test fun showsWithStopTimesAreUnchanged() {
        val g = guide(cnnGuide, ids = setOf("CNN.us@East"))
        val show = g.byId.getValue("cnn.us@east").single()
        assertEquals(noon - 30 * minute, show.start)
        assertEquals(noon + 30 * minute, show.end)
        assertTrue(show.end > show.start)
    }
}
