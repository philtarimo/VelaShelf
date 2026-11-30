package com.example.velashelf.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(name = "velashelf_prefs")

/** DataStore-backed persistence for layout (pins, order, hidden apps) and Live TV settings. */
class SettingsStore(context: Context) {

    private val store = context.applicationContext.launcherDataStore

    private object Keys {
        val INITIALIZED = booleanPreferencesKey("layout_initialized")
        val PINNED = stringPreferencesKey("layout_pinned")
        val ORDER = stringPreferencesKey("layout_order")
        val HIDDEN = stringSetPreferencesKey("layout_hidden")

        val APPS_LAYOUT = stringPreferencesKey("look_apps_layout")
        val WALLPAPER = stringPreferencesKey("look_wallpaper")
        val PHOTO_STAMP = longPreferencesKey("look_photo_stamp")
        val STOCK_HOME = stringPreferencesKey("stock_home_package")

        val MANUAL_IPS =stringPreferencesKey("tv_manual_ips")
        val CUSTOM_STREAMS = stringPreferencesKey("tv_custom_streams")
        val PLAYLISTS = stringPreferencesKey("tv_playlists")
        val LAST_URL = stringPreferencesKey("tv_last_url")
        val LAST_NAME = stringPreferencesKey("tv_last_name")
        val LAST_NUMBER = stringPreferencesKey("tv_last_number")
        val TV_OPENED = booleanPreferencesKey("tv_opened")
        val FAV_CHANNELS = stringSetPreferencesKey("tv_favorite_channels")
        val STEREO_AUDIO = booleanPreferencesKey("tv_stereo_audio")

        val WEATHER_PLACE = stringPreferencesKey("weather_place")
        val WEATHER_LAT = doublePreferencesKey("weather_lat")
        val WEATHER_LON = doublePreferencesKey("weather_lon")
        val WEATHER_F = booleanPreferencesKey("weather_fahrenheit")
    }

    private val data: Flow<Preferences> = store.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val layout: Flow<LayoutPrefs> = data.map { p ->
        LayoutPrefs(
            initialized = p[Keys.INITIALIZED] ?: false,
            pinned = p[Keys.PINNED].toList(),
            order = p[Keys.ORDER].toList(),
            hidden = p[Keys.HIDDEN] ?: emptySet(),
        )
    }.distinctUntilChanged()

    val tv: Flow<TvPrefs> = data.map { p ->
        TvPrefs(
            manualIps = p[Keys.MANUAL_IPS].toList(),
            // distinct: a stream saved twice would give the settings list two rows with one key.
            customStreams = p[Keys.CUSTOM_STREAMS].toList().distinct().mapNotNull { line ->
                val parts = line.split('\t', limit = 2)
                if (parts.size == 2) CustomStream(parts[0], parts[1]) else null
            },
            playlists = p[Keys.PLAYLISTS].toList().distinct(),
            lastChannelUrl = p[Keys.LAST_URL],
            lastChannelName = p[Keys.LAST_NAME],
            lastChannelNumber = p[Keys.LAST_NUMBER],
            liveTvOpened = p[Keys.TV_OPENED] ?: false,
            favoriteChannels = p[Keys.FAV_CHANNELS] ?: emptySet(),
            stereoAudio = p[Keys.STEREO_AUDIO] ?: false,
        )
    }.distinctUntilChanged()

    val appearance: Flow<AppearancePrefs> = data.map { p ->
        AppearancePrefs(
            appsLayout = AppsLayout.entries.firstOrNull { it.name == p[Keys.APPS_LAYOUT] } ?: AppsLayout.GRID,
            wallpaper = Wallpaper.entries.firstOrNull { it.name == p[Keys.WALLPAPER] } ?: Wallpaper.MIDNIGHT,
            photoStamp = p[Keys.PHOTO_STAMP] ?: 0L,
        )
    }.distinctUntilChanged()

    suspend fun setAppsLayout(layout: AppsLayout) = store.edit { it[Keys.APPS_LAYOUT] = layout.name }

    suspend fun setWallpaper(wallpaper: Wallpaper) = store.edit { it[Keys.WALLPAPER] = wallpaper.name }

    /** Selects the photo wallpaper and bumps the stamp so observers reload the saved image. */
    suspend fun setPhotoWallpaper(stamp: Long) = store.edit { p ->
        p[Keys.WALLPAPER] = Wallpaper.PHOTO.name
        p[Keys.PHOTO_STAMP] = stamp
    }

    suspend fun stockHomePackage(): String? = data.first()[Keys.STOCK_HOME]

    suspend fun setStockHomePackage(packageName: String) = store.edit { it[Keys.STOCK_HOME] = packageName }

    // ---- Layout ----

    suspend fun initializeLayoutIfNeeded() = store.edit { p ->
        if (p[Keys.INITIALIZED] != true) {
            p[Keys.PINNED] = listOf(LIVE_TV_ID).encode()
            p[Keys.INITIALIZED] = true
        }
    }

    suspend fun setPinned(ids: List<String>) = store.edit { it[Keys.PINNED] = ids.encode() }

    suspend fun setOrder(ids: List<String>) = store.edit { it[Keys.ORDER] = ids.encode() }

    suspend fun setHidden(id: String, hidden: Boolean) = store.edit { p ->
        val current = p[Keys.HIDDEN] ?: emptySet()
        p[Keys.HIDDEN] = if (hidden) current + id else current - id
    }

    suspend fun resetLayout() = store.edit { p ->
        p.remove(Keys.ORDER)
        p.remove(Keys.HIDDEN)
        p[Keys.PINNED] = listOf(LIVE_TV_ID).encode()
        p[Keys.INITIALIZED] = true
    }

    // ---- Live TV ----

    suspend fun addManualIp(ip: String) = editList(Keys.MANUAL_IPS) { if (ip in it) it else it + ip }

    // Removals drop every copy: List.minus(element) removes only the first, so a duplicate saved by
    // an older build would survive and the row would seem impossible to delete.
    suspend fun removeManualIp(ip: String) = editList(Keys.MANUAL_IPS) { list -> list.filter { it != ip } }

    suspend fun addCustomStream(stream: CustomStream) = editList(Keys.CUSTOM_STREAMS) {
        val line = "${stream.name.clean()}\t${stream.url.clean()}"
        if (line in it) it else it + line
    }

    suspend fun removeCustomStream(stream: CustomStream) = editList(Keys.CUSTOM_STREAMS) { list ->
        val line = "${stream.name.clean()}\t${stream.url.clean()}"
        list.filter { it != line }
    }

    suspend fun addPlaylist(url: String) = editList(Keys.PLAYLISTS) { if (url in it) it else it + url.clean() }

    suspend fun removePlaylist(url: String) = editList(Keys.PLAYLISTS) { list -> list.filter { it != url } }

    suspend fun setLastChannel(number: String, name: String, url: String) = store.edit { p ->
        p[Keys.LAST_URL] = url
        p[Keys.LAST_NAME] = name
        p[Keys.LAST_NUMBER] = number
    }

    // ---- Weather ----

    val weather: Flow<WeatherPrefs> = data.map { p ->
        WeatherPrefs(
            place = p[Keys.WEATHER_PLACE],
            lat = p[Keys.WEATHER_LAT] ?: 0.0,
            lon = p[Keys.WEATHER_LON] ?: 0.0,
            fahrenheit = p[Keys.WEATHER_F] ?: defaultFahrenheit(),
        )
    }.distinctUntilChanged()

    suspend fun setWeatherPlace(place: WeatherPlace) = store.edit { p ->
        p[Keys.WEATHER_PLACE] = place.name
        p[Keys.WEATHER_LAT] = place.lat
        p[Keys.WEATHER_LON] = place.lon
    }

    suspend fun clearWeatherPlace() = store.edit { p ->
        p.remove(Keys.WEATHER_PLACE)
        p.remove(Keys.WEATHER_LAT)
        p.remove(Keys.WEATHER_LON)
    }

    suspend fun setFahrenheit(fahrenheit: Boolean) = store.edit { it[Keys.WEATHER_F] = fahrenheit }

    suspend fun setStereoAudio(stereo: Boolean) = store.edit { it[Keys.STEREO_AUDIO] = stereo }

    suspend fun toggleFavoriteChannel(url: String) = store.edit { p ->
        val current = p[Keys.FAV_CHANNELS] ?: emptySet()
        p[Keys.FAV_CHANNELS] = if (url in current) current - url else current + url
    }

    suspend fun setLiveTvOpened() = store.edit { it[Keys.TV_OPENED] = true }

    private suspend fun editList(
        key: Preferences.Key<String>,
        transform: (List<String>) -> List<String>,
    ) = store.edit { p: MutablePreferences -> p[key] = transform(p[key].toList()).encode() }

    private fun String?.toList(): List<String> =
        if (isNullOrEmpty()) emptyList() else split('\n').filter { it.isNotBlank() }

    private fun List<String>.encode(): String = joinToString("\n")

    private fun String.clean(): String = replace('\n', ' ').replace('\t', ' ').trim()
}
