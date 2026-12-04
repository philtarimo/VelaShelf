package com.example.velashelf.update

import com.example.velashelf.phone.LanServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterVersionTest {
    @Test fun laterVersionsAreNewer() {
        assertTrue(Updater.isNewer("1.4", "1.3"))
        assertTrue(Updater.isNewer("1.10", "1.9")) // numbers, not text
        assertTrue(Updater.isNewer("2.0", "1.99"))
        assertTrue(Updater.isNewer("1.3.1", "1.3"))
    }

    @Test fun sameOrOlderVersionsAreNot() {
        assertFalse(Updater.isNewer("1.3", "1.3"))
        assertFalse(Updater.isNewer("1.3.0", "1.3"))
        assertFalse(Updater.isNewer("1.2", "1.3"))
        assertFalse(Updater.isNewer("", "1.3"))
    }

    @Test fun phonePagesEscapeWhatTheyShow() {
        assertEquals("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp;", LanServer.escape("<script>alert(\"x\")</script> &"))
    }
}
