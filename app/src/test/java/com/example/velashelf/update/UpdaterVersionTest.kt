package com.example.velashelf.update

import com.example.velashelf.phone.LanServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private val release = listOf("VelaShelf-1.4-armeabi-v7a.apk", "VelaShelf-1.4-arm64-v8a.apk", "VelaShelf-1.4-x86_64.apk", "VelaShelf-1.4-x86.apk")

    @Test fun eachTvGetsItsOwnApk() {
        assertEquals(1, Updater.pickApk(release, listOf("arm64-v8a", "armeabi-v7a", "armeabi")))
        // Many sticks have a 64-bit chip but run 32-bit Android: they list only the 32-bit types.
        assertEquals(0, Updater.pickApk(release, listOf("armeabi-v7a", "armeabi")))
        assertEquals(3, Updater.pickApk(release, listOf("x86", "armeabi-v7a")))
        assertEquals(2, Updater.pickApk(release, listOf("x86_64", "x86")))
    }

    @Test fun aSingleApkForEveryTvStillWorks() {
        assertEquals(1, Updater.pickApk(listOf("notes.txt", "VelaShelf-1.4.apk"), listOf("arm64-v8a")))
        // Nothing this TV can run, and nothing built for all: no update offered.
        assertNull(Updater.pickApk(listOf("VelaShelf-1.4-x86.apk"), listOf("arm64-v8a")))
        assertNull(Updater.pickApk(listOf("source.zip"), listOf("arm64-v8a")))
    }

    @Test fun capitalisedNamesAreStillRecognised() {
        // An x86 build named in capitals must not pass for one built for every TV.
        assertNull(Updater.pickApk(listOf("VelaShelf-1.5-x86.APK"), listOf("arm64-v8a")))
        assertEquals(0, Updater.pickApk(listOf("VelaShelf-1.5-ARM64-V8A.APK"), listOf("arm64-v8a")))
    }

    @Test fun phonePagesEscapeWhatTheyShow() {
        assertEquals("&lt;script&gt;alert(&quot;x&quot;)&lt;/script&gt; &amp;", LanServer.escape("<script>alert(\"x\")</script> &"))
    }
}
