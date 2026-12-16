package com.example.velashelf.livetv

import org.junit.Assert.assertEquals
import org.junit.Test

class XmltvTimeTest {
    // 2026-12-16 12:00:00 UTC
    private val noon = 1797422400000L
    private val hour = 3_600_000L

    @Test fun standardForm() = assertEquals(noon, GuideSources.xmltvTime("20261216120000 +0000"))

    @Test fun noSpaceBeforeOffset() = assertEquals(noon, GuideSources.xmltvTime("20261216120000+0000"))

    @Test fun colonInOffset() = assertEquals(noon - hour, GuideSources.xmltvTime("20261216120000 +01:00"))

    @Test fun negativeOffset() = assertEquals(noon + 5 * hour, GuideSources.xmltvTime("20261216120000 -0500"))

    @Test fun noOffsetIsUtc() = assertEquals(noon, GuideSources.xmltvTime("20261216120000"))

    @Test fun noSeconds() = assertEquals(noon, GuideSources.xmltvTime("202612161200 +0000"))

    @Test fun unreadableIsZero() {
        assertEquals(0L, GuideSources.xmltvTime(""))
        assertEquals(0L, GuideSources.xmltvTime(null))
        assertEquals(0L, GuideSources.xmltvTime("tomorrow"))
    }
}
