package com.example.velashelf.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LookPresetTest {

    /** A viewer's own choices that a ready-made look must leave alone. */
    private val mine = AppearancePrefs(
        photoStamp = 42L,
        iconPack = "com.example.icons",
        videoUri = "content://video",
        subreddit = "SpacePorn",
        clickSounds = true,
        largerText = true,
        reduceMotion = true,
        boldFocus = true,
        matchWallpaper = false,
        blur = 2,
    )

    @Test
    fun eachLookAppliesAndRecognisesItself() {
        LookPreset.entries.forEach { preset ->
            val look = preset.applyTo(mine)
            assertTrue("${preset.name} should match once applied", preset.matches(look))
            assertEquals(preset.appsLayout, look.appsLayout)
            assertEquals(preset.wallpaper, look.wallpaper)
            assertEquals(preset.themeMode, look.themeMode)
            // Only one look matches at a time, so only one card carries the tick.
            assertEquals(1, LookPreset.entries.count { it.matches(look) })
        }
    }

    @Test
    fun aLookKeepsTheViewersOwnChoices() {
        LookPreset.entries.forEach { preset ->
            val look = preset.applyTo(mine)
            assertEquals(mine.photoStamp, look.photoStamp)
            assertEquals(mine.iconPack, look.iconPack)
            assertEquals(mine.videoUri, look.videoUri)
            assertEquals(mine.subreddit, look.subreddit)
            assertEquals(mine.clickSounds, look.clickSounds)
            assertEquals(mine.largerText, look.largerText)
            assertEquals(mine.reduceMotion, look.reduceMotion)
            assertEquals(mine.boldFocus, look.boldFocus)
            assertEquals(mine.matchWallpaper, look.matchWallpaper)
            assertEquals(mine.blur, look.blur)
        }
    }

    @Test
    fun keepingTheWallpaperKeepsTheViewersPhotoDimAndBlur() {
        val photo = mine.copy(wallpaper = Wallpaper.PHOTO, dim = 20, blur = 2)
        LookPreset.entries.forEach { preset ->
            val look = preset.applyTo(photo, keepWallpaper = true)
            assertEquals(Wallpaper.PHOTO, look.wallpaper)
            assertEquals(20, look.dim)
            assertEquals(2, look.blur)
            // Everything else is the look's.
            assertEquals(preset.appsLayout, look.appsLayout)
            assertEquals(preset.tileStyle, look.tileStyle)
            assertEquals(preset.themeMode, look.themeMode)
        }
    }

    @Test
    fun changingAMainPartMeansNoLookMatches() {
        val changed = LookPreset.GLASS.applyTo(mine).copy(wallpaper = Wallpaper.EMBER)
        assertFalse(LookPreset.entries.any { it.matches(changed) })
    }
}
