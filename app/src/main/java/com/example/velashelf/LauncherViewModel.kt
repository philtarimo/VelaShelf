package com.example.velashelf

import android.app.Application
import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.AppRepository
import com.example.velashelf.data.AppearancePrefs
import com.example.velashelf.data.AppsLayout
import com.example.velashelf.data.StockLauncher
import com.example.velashelf.data.StockLauncherState
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.data.WallpaperStore
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.example.velashelf.data.CustomStream
import com.example.velashelf.data.HomeState
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.LayoutPrefs
import com.example.velashelf.data.SettingsStore
import com.example.velashelf.data.TvPrefs
import com.example.velashelf.livetv.Channel
import com.example.velashelf.livetv.LiveTvRepository
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.data.WeatherPlace
import com.example.velashelf.data.WeatherPrefs
import com.example.velashelf.data.WeatherSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val store = SettingsStore(application)
    private val appRepo = AppRepository(application)
    private val liveTv = LiveTvRepository(store, viewModelScope)
    private val wallpapers = WallpaperStore(application)
    private val stockLauncherControl = StockLauncher(application, store)

    private val _stockLauncher = MutableStateFlow(StockLauncherState())
    val stockLauncher: StateFlow<StockLauncherState> = _stockLauncher

    private val installed = MutableStateFlow<List<LauncherApp>?>(null)

    val homeState: StateFlow<HomeState> = combine(installed, store.layout) { apps, layout ->
        if (apps == null) HomeState() else buildHomeState(apps, layout)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeState())

    val tvPrefs: StateFlow<TvPrefs> = store.tv.stateIn(viewModelScope, SharingStarted.Eagerly, TvPrefs())

    val liveTvState: StateFlow<LiveTvState> = liveTv.state

    val appearance: StateFlow<AppearancePrefs> =
        store.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, AppearancePrefs())

    /** The user's wallpaper photo, loaded only while the photo wallpaper is selected. */
    val wallpaperPhoto: StateFlow<ImageBitmap?> = store.appearance
        .map { (it.wallpaper == Wallpaper.PHOTO) to it.photoStamp }
        .distinctUntilChanged()
        .map { (isPhoto, _) -> if (isPhoto) wallpapers.load() else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val weatherPrefs: StateFlow<WeatherPrefs> =
        store.weather.stateIn(viewModelScope, SharingStarted.Eagerly, WeatherPrefs())

    private val _weather = MutableStateFlow<WeatherNow?>(null)
    val weather: StateFlow<WeatherNow?> = _weather

    suspend fun searchPlaces(query: String): List<WeatherPlace>? = WeatherSource.search(query)

    fun setWeatherPlace(place: WeatherPlace) = viewModelScope.launch { store.setWeatherPlace(place) }

    fun clearWeatherPlace() = viewModelScope.launch { store.clearWeatherPlace() }

    fun setFahrenheit(fahrenheit: Boolean) = viewModelScope.launch { store.setFahrenheit(fahrenheit) }

    init {
        viewModelScope.launch {
            store.initializeLayoutIfNeeded()
            reloadApps()
        }
        // Reload whenever the city or unit changes, then every half hour (sooner after a failure).
        viewModelScope.launch {
            store.weather.collectLatest { prefs ->
                _weather.value = null
                if (prefs.place == null) return@collectLatest
                while (true) {
                    val now = WeatherSource.current(prefs)
                    if (now != null) _weather.value = now
                    delay(if (now != null) 30 * 60_000L else 2 * 60_000L)
                }
            }
        }
        liveTv.refresh(rescan = true)
    }

    /** @param invalidateArtwork true when packages changed (an update may ship new icons/banners). */
    fun reloadApps(invalidateArtwork: Boolean = false) {
        viewModelScope.launch {
            if (invalidateArtwork) appRepo.invalidateArtwork()
            installed.value = appRepo.loadInstalledApps()
        }
    }

    suspend fun artwork(app: LauncherApp): AppArtwork = appRepo.artwork(app)

    fun launch(app: LauncherApp) = appRepo.launch(app)

    fun openAppInfo(app: LauncherApp) = appRepo.openAppInfo(app)

    fun openSystemSettings() = appRepo.startSafely(Intent(Settings.ACTION_SETTINGS))

    fun openHomeSettings() {
        if (!appRepo.startSafely(Intent(Settings.ACTION_HOME_SETTINGS))) openSystemSettings()
    }

    // ---- Layout editing ----

    fun togglePin(id: String) = viewModelScope.launch {
        val layout = store.layout.first()
        store.setPinned(if (id in layout.pinned) layout.pinned - id else layout.pinned + id)
    }

    /** Swaps an app with [neighborId], the app next to it in whichever row they share on screen. */
    fun move(id: String, neighborId: String) = viewModelScope.launch {
        val state = homeState.value
        val layout = store.layout.first()
        val dockIds = state.dock.map { it.id }
        if (id in dockIds) {
            val reordered = dockIds.swapped(id, neighborId) ?: return@launch
            // The screen is mid-update (another edit hasn't reached it yet); drop this move.
            if (layout.pinned.filter { it in dockIds } != dockIds) return@launch
            // Write the new order into the visible slots only, so favorites that are hidden or
            // uninstalled keep their place and come back where they were.
            val next = reordered.iterator()
            store.setPinned(layout.pinned.map { if (it in dockIds) next.next() else it })
        } else {
            val gridIds = state.grid.map { it.id }
            val reordered = gridIds.swapped(id, neighborId) ?: return@launch
            store.setOrder(reordered + layout.order.filter { it !in gridIds })
        }
    }

    // ---- Stock home screen ----

    fun refreshStockLauncher() = viewModelScope.launch {
        if (!_stockLauncher.value.busy) _stockLauncher.value = stockLauncherControl.find()
    }

    /** Disables the device's own home screen (so Home always opens VelaShelf) or brings it back. */
    fun setStockLauncherEnabled(enable: Boolean) = viewModelScope.launch {
        val current = _stockLauncher.value
        val pkg = current.packageName ?: return@launch
        if (current.busy) return@launch
        _stockLauncher.value = current.copy(busy = true, error = null)
        _stockLauncher.value = stockLauncherControl.setEnabled(pkg, enable)
    }

    // ---- Appearance ----

    fun setAppsLayout(layout: AppsLayout) = viewModelScope.launch { store.setAppsLayout(layout) }

    fun setWallpaper(wallpaper: Wallpaper) = viewModelScope.launch { store.setWallpaper(wallpaper) }

    fun setWallpaperPhoto(uri: Uri) = viewModelScope.launch {
        if (wallpapers.import(uri)) store.setPhotoWallpaper(System.currentTimeMillis())
    }

    fun setHidden(id: String, hidden: Boolean) = viewModelScope.launch { store.setHidden(id, hidden) }

    fun resetLayout() = viewModelScope.launch { store.resetLayout() }

    // ---- Live TV ----

    fun refreshChannels(rescan: Boolean = true) = liveTv.refresh(rescan)

    fun setStereoAudio(stereo: Boolean) = viewModelScope.launch { store.setStereoAudio(stereo) }

    fun toggleFavoriteChannel(channel: Channel) = viewModelScope.launch {
        store.toggleFavoriteChannel(channel.url)
    }

    fun markLiveTvOpened() = viewModelScope.launch {
        if (!tvPrefs.value.liveTvOpened) store.setLiveTvOpened()
    }

    fun onChannelWatched(channel: Channel) = viewModelScope.launch {
        store.setLastChannel(channel.number, channel.name, channel.url)
    }

    fun addManualIp(ip: String) = viewModelScope.launch {
        store.addManualIp(ip.trim())
        liveTv.refresh(rescan = false)
    }

    fun removeManualIp(ip: String) = viewModelScope.launch {
        store.removeManualIp(ip)
        liveTv.refresh(rescan = false)
    }

    fun addCustomStream(name: String, url: String) = viewModelScope.launch {
        store.addCustomStream(CustomStream(name.trim().ifEmpty { url.trim() }, url.trim()))
        liveTv.refresh(rescan = false)
    }

    fun removeCustomStream(stream: CustomStream) = viewModelScope.launch {
        store.removeCustomStream(stream)
        liveTv.refresh(rescan = false)
    }

    fun addPlaylist(url: String) = viewModelScope.launch {
        store.addPlaylist(url.trim())
        liveTv.refresh(rescan = false)
    }

    fun removePlaylist(url: String) = viewModelScope.launch {
        store.removePlaylist(url)
        liveTv.refresh(rescan = false)
    }

    private fun buildHomeState(apps: List<LauncherApp>, layout: LayoutPrefs): HomeState {
        val all = listOf(LauncherApp.LiveTv) + apps
        val byId = all.associateBy { it.id }
        val dock = layout.pinned.mapNotNull { byId[it] }.filter { it.id !in layout.hidden }
        val dockIds = dock.map { it.id }.toSet()
        val orderIndex = layout.order.withIndex().associate { (i, id) -> id to i }
        val grid = all
            .filter { it.id !in layout.hidden && it.id !in dockIds }
            .sortedWith(compareBy<LauncherApp>({ orderIndex[it.id] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
        return HomeState(loaded = true, dock = dock, grid = grid, all = all, hidden = layout.hidden)
    }

    private fun List<String>.swapped(a: String, b: String): List<String>? {
        val i = indexOf(a)
        val j = indexOf(b)
        if (i < 0 || j < 0 || i == j) return null
        return toMutableList().apply {
            this[i] = b
            this[j] = a
        }
    }
}
