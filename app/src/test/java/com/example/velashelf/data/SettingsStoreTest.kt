package com.example.velashelf.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONException
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Save & Restore writes VelaShelf's own format; a quiet break in it
 * loses someone's setup, so these pin them down.
 */
class SettingsStoreTest {

    @get:Rule val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    private fun newStore(name: String): Pair<SettingsStore, androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>> {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scopes += it }
        val data = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "$name.preferences_pb") }
        return SettingsStore(data) to data
    }

    @After fun tearDown() = scopes.forEach { it.cancel() }

    @Test fun liveTvBehindAllAppsIsOffUntilChosen() = runBlocking {
        val (store, _) = newStore("rows")
        assertFalse(store.rows.first().liveBehindApps)
        store.setRows(store.rows.first().copy(liveBehindApps = true))
        assertTrue(store.rows.first().liveBehindApps)
        val (other, _) = newStore("rows2")
        other.importJson(store.exportJson())
        assertTrue(other.rows.first().liveBehindApps)
    }

    @Test fun backupRoundTripKeepsEveryType() = runBlocking {
        val (source, sourceData) = newStore("source")
        sourceData.edit {
            it[stringPreferencesKey("look_wallpaper")] = "AURORA"
            it[booleanPreferencesKey("look_click_sounds")] = true
            it[intPreferencesKey("look_dim")] = 30
            it[longPreferencesKey("look_photo_stamp")] = 1_733_000_000_000L
            it[doublePreferencesKey("weather_lat")] = 47.6
            it[stringSetPreferencesKey("tv_favorite_channels")] = setOf("http://a/1", "http://a/2")
        }
        val json = source.exportJson()

        val (target, targetData) = newStore("target")
        targetData.edit { it[stringPreferencesKey("look_wallpaper")] = "MIDNIGHT" }
        target.importJson(json)

        assertEquals(sourceData.data.first().asMap(), targetData.data.first().asMap())
    }

    @Test fun backupLeavesOutThisTvsPinAndRestoreKeepsIt() = runBlocking {
        val (source, sourceData) = newStore("source")
        sourceData.edit {
            it[stringPreferencesKey("family_pin")] = "1234"
            it[stringPreferencesKey("look_wallpaper")] = "AURORA"
        }
        val json = source.exportJson()
        assertFalse(JSONObject(json).getJSONObject("prefs").has("family_pin"))

        val (target, targetData) = newStore("target")
        targetData.edit { it[stringPreferencesKey("family_pin")] = "9999" }
        target.importJson(json)
        val restored = targetData.data.first()
        assertEquals("9999", restored[stringPreferencesKey("family_pin")])
        assertEquals("AURORA", restored[stringPreferencesKey("look_wallpaper")])
    }

    @Test fun restoreRefusesFilesThatArentBackups() = runBlocking<Unit> {
        val (store, data) = newStore("store")
        data.edit { it[stringPreferencesKey("look_wallpaper")] = "AURORA" }
        assertThrows(IllegalArgumentException::class.java) { runBlocking { store.importJson("""{"app":"Other","prefs":{}}""") } }
        assertThrows(JSONException::class.java) { runBlocking { store.importJson("not a backup") } }
        // A refused file changes nothing.
        assertEquals("AURORA", data.data.first()[stringPreferencesKey("look_wallpaper")])
    }

    @Test fun playlistsKeepNamesAndOldOnesStillRead() = runBlocking {
        val (store, _) = newStore("playlists")
        // Saved without a name, as every playlist was before names existed: just the address.
        store.addPlaylist(SavedPlaylist("", "http://old/list.m3u"))
        store.addPlaylist(SavedPlaylist("Sports", "http://a/sports.m3u"))
        store.addPlaylist(SavedPlaylist("Sports again", "http://a/sports.m3u"))
        assertEquals(
            listOf(SavedPlaylist("", "http://old/list.m3u"), SavedPlaylist("Sports", "http://a/sports.m3u")),
            store.tv.first().playlists,
        )
        assertEquals("M3U Playlist", store.tv.first().playlists.first().title)

        // Naming the old one keeps its place in the list.
        store.replacePlaylist("http://old/list.m3u", SavedPlaylist("News", "http://old/news.m3u"))
        assertEquals(
            listOf(SavedPlaylist("News", "http://old/news.m3u"), SavedPlaylist("Sports", "http://a/sports.m3u")),
            store.tv.first().playlists,
        )

        store.removePlaylist("http://a/sports.m3u")
        assertEquals(listOf(SavedPlaylist("News", "http://old/news.m3u")), store.tv.first().playlists)

        // A guide address is kept, with or without a name, and removing it leaves the rest.
        store.replacePlaylist("http://old/news.m3u", SavedPlaylist("", "http://old/news.m3u", "http://g/epg.xml.gz"))
        assertEquals(listOf(SavedPlaylist("", "http://old/news.m3u", "http://g/epg.xml.gz")), store.tv.first().playlists)
        store.replacePlaylist("http://old/news.m3u", SavedPlaylist("News", "http://old/news.m3u", ""))
        assertEquals(listOf(SavedPlaylist("News", "http://old/news.m3u")), store.tv.first().playlists)

        // Editing one onto another's address is refused, and both stay as they were.
        store.addPlaylist(SavedPlaylist("Movies", "http://m/movies.m3u", "http://g/m.xml"))
        assertEquals(false, store.replacePlaylist("http://m/movies.m3u", SavedPlaylist("Movies", "http://old/news.m3u")))
        assertEquals(
            listOf(SavedPlaylist("News", "http://old/news.m3u"), SavedPlaylist("Movies", "http://m/movies.m3u", "http://g/m.xml")),
            store.tv.first().playlists,
        )
        assertEquals(true, store.replacePlaylist("http://m/movies.m3u", SavedPlaylist("Films", "http://m/movies.m3u", "http://g/m.xml")))
        assertEquals("Films", store.tv.first().playlists[1].name)
    }

    @Test fun playlistListStaysPlainAddressesForOlderBuilds() = runBlocking {
        val (store, data) = newStore("playlistsOld")
        store.addPlaylist(SavedPlaylist("Sports", "http://a/sports.m3u", "http://g/epg.xml"))
        store.addPlaylist(SavedPlaylist("", "http://b/plain.m3u"))
        // What an older build reads: one address per line, nothing else on it.
        assertEquals("http://a/sports.m3u\nhttp://b/plain.m3u", data.data.first()[androidx.datastore.preferences.core.stringPreferencesKey("tv_playlists")])

        // A line from the test build that kept everything in the list still reads.
        data.updateData { p ->
            p.toMutablePreferences().apply {
                this[androidx.datastore.preferences.core.stringPreferencesKey("tv_playlists")] = "News\thttp://n/news.m3u\thttp://g/n.xml"
                remove(androidx.datastore.preferences.core.stringPreferencesKey("tv_playlist_names"))
                remove(androidx.datastore.preferences.core.stringPreferencesKey("tv_playlist_guides"))
            }
        }
        assertEquals(listOf(SavedPlaylist("News", "http://n/news.m3u", "http://g/n.xml")), store.tv.first().playlists)
    }

    @Test fun playlistHeaderGivesEveryGuide() {
        val playlist = com.example.velashelf.livetv.ChannelSources.parseM3u(
            """
            #EXTM3U url-tvg="http://a/one.xml, http://b/two.xml.gz,http://a/one.xml"
            #EXTINF:-1 tvg-id="news.uk",News
            http://s/news
            """.trimIndent(),
        )
        assertEquals(listOf("http://a/one.xml", "http://b/two.xml.gz"), playlist.guideUrls)
        assertEquals(1, playlist.channels.size)
    }

    @Test fun soundSyncNoAdjustmentIsAutomatic() = runBlocking {
        val (store, data) = newStore("sync")
        assertNull(store.tv.first().soundOffsetMs)

        // Builds before Automatic saved 0 for "No adjustment": that's Automatic, not set by hand.
        data.edit { it[intPreferencesKey("tv_sound_offset_ms")] = 0 }
        assertNull(store.tv.first().soundOffsetMs)

        store.setSoundOffset(-100)
        assertEquals(-100, store.tv.first().soundOffsetMs)
        store.setSoundOffset(9_999)
        assertEquals(SOUND_OFFSET_LIMIT_MS, store.tv.first().soundOffsetMs)

        // Back to "No adjustment", or to Automatic from Settings: nothing is kept.
        store.setSoundOffset(0)
        assertNull(store.tv.first().soundOffsetMs)
        store.setSoundOffset(-50)
        store.setSoundOffset(null)
        assertNull(store.tv.first().soundOffsetMs)
    }

    @Test fun soundSyncLabels() {
        assertEquals("Automatic", soundSyncLabel(null))
        assertEquals("No adjustment", soundSyncLabel(0))
        assertEquals("Sound 100 ms earlier", soundSyncLabel(-100))
        assertEquals("Sound 50 ms later", soundSyncLabel(50))
    }
}
