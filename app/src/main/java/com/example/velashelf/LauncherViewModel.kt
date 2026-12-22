package com.example.velashelf

import com.example.velashelf.data.DaySegment
import kotlinx.coroutines.flow.flow
import androidx.core.content.edit
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.velashelf.data.AmbientPrefs
import com.example.velashelf.data.isLight
import com.example.velashelf.data.favoriteSlots
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.AppRepository
import com.example.velashelf.data.AppearancePrefs
import com.example.velashelf.data.CustomStream
import com.example.velashelf.data.DEFAULT_PROFILE
import com.example.velashelf.data.DeviceShell
import com.example.velashelf.data.FOLDER_PREFIX
import com.example.velashelf.data.FamilyPrefs
import com.example.velashelf.data.FamilyRules
import com.example.velashelf.data.Folder
import com.example.velashelf.data.Forecast
import com.example.velashelf.data.GlancePrefs
import com.example.velashelf.data.HomeState
import com.example.velashelf.data.IconPackInfo
import com.example.velashelf.data.LaunchBlock
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.LayoutPrefs
import com.example.velashelf.data.MAX_PROFILES
import com.example.velashelf.data.MediaItem
import com.example.velashelf.data.DeepLinks
import com.example.velashelf.data.PopularOn
import com.example.velashelf.data.Title
import com.example.velashelf.data.Titles
import com.example.velashelf.data.WatchItem
import com.example.velashelf.data.newEpisodeNote
import com.example.velashelf.data.OnlineWallpapers
import com.example.velashelf.data.PinHash
import com.example.velashelf.data.Profile
import com.example.velashelf.data.ProfilesState
import com.example.velashelf.data.Reminder
import com.example.velashelf.data.RemoteShortcut
import com.example.velashelf.data.RowsPrefs
import com.example.velashelf.data.SettingsStore
import com.example.velashelf.data.ShellUnavailable
import com.example.velashelf.data.StartupPrefs
import com.example.velashelf.data.StockLauncher
import com.example.velashelf.data.StockLauncherState
import com.example.velashelf.data.TvContentRepository
import com.example.velashelf.data.TvContentState
import com.example.velashelf.data.TvInput
import com.example.velashelf.data.TvPrefs
import com.example.velashelf.data.WallpaperStore
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.data.WeatherPlace
import com.example.velashelf.data.WeatherPrefs
import com.example.velashelf.data.WeatherSource
import com.example.velashelf.glance.ConnectionInfo
import com.example.velashelf.glance.ConnectionSource
import com.example.velashelf.glance.Game
import com.example.velashelf.glance.HeadlinesSource
import com.example.velashelf.glance.NowPlayingSource
import com.example.velashelf.glance.ReminderScheduler
import com.example.velashelf.glance.ScoresSource
import com.example.velashelf.livetv.Channel
import com.example.velashelf.livetv.LiveTvRepository
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.remote.RemoteKeyService
import com.example.velashelf.ui.theme.AccentPicker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Duration.Companion.milliseconds

private const val SCREENSAVER_COMPONENTS = "screensaver_components"

/** Shown when the TV's Notification access page opened for the viewer to switch VelaShelf on. */
const val MEDIA_SETTINGS_OPENED = "In Notification access, turn on VelaShelf Now Playing and allow it, then come back."
private const val KEY_PREVIOUS_DREAM = "previous"

/** How long Jump Back In keeps its order after an app opens (see [LauncherViewModel.recentApps]). */
const val RECENTS_HOLD_MS = 5_000L
/** Google TV's home screen; its Settings offer no choice of screensaver. */
private const val GOOGLE_TV_LAUNCHER = "com.google.android.apps.tv.launcherx"

class LauncherViewModel(application: Application) : AndroidViewModel(application) {

    private val context: Context get() = getApplication()
    private val store = SettingsStore(application)
    private val appRepo = AppRepository(application)
    private val liveTv = LiveTvRepository(store, viewModelScope)
    private val wallpapers = WallpaperStore(application)
    val shell = DeviceShell(application)
    private val stockLauncherControl = StockLauncher(application, store, shell)
    private val tvContentRepo = TvContentRepository(application, shell)
    val nowPlayingSource = NowPlayingSource(application)

    /** While Control Center is open, Now Playing runs whatever its Home switch says. */
    val controlCenterOpen = MutableStateFlow(false)

    /** The name of the app with [packageName], for "Playing in Spotify". */
    fun appName(packageName: String): String? = homeState.value.all.firstOrNull { it.packageName == packageName }?.label
    private val onlinePrefs = application.getSharedPreferences("wallpaper_online", Context.MODE_PRIVATE)

    /** True while Home (the activity) is in front; background polling pauses otherwise. */
    private val homeVisible = MutableStateFlow(false)

    // ---- Saved settings ----

    val appearance: StateFlow<AppearancePrefs> = store.appearance.stateIn(viewModelScope, SharingStarted.Eagerly, AppearancePrefs())
    val rows: StateFlow<RowsPrefs> = store.rows.stateIn(viewModelScope, SharingStarted.Eagerly, RowsPrefs())

    /** Until when Jump Back In keeps its old order after an app was opened (elapsedRealtime). */
    @Volatile private var holdRecentsUntil = 0L

    private val _recentApps = MutableStateFlow<List<String>>(emptyList())

    /**
     * This viewer's recently opened apps, newest first (Jump Back In in the top shelf). An app
     * that was just opened is saved at once but moves to the front a few seconds later, so the
     * row doesn't visibly reshuffle before the app's own window covers the launcher.
     */
    val recentApps: StateFlow<List<String>> = _recentApps

    init {
        viewModelScope.launch {
            store.recentApps.collectLatest { list ->
                val wait = holdRecentsUntil - SystemClock.elapsedRealtime()
                if (wait > 0) delay(wait)
                _recentApps.value = list
            }
        }
    }

    fun forgetRecentApps() = viewModelScope.launch { store.forgetRecentApps() }
    val profiles: StateFlow<ProfilesState> = store.profiles.stateIn(viewModelScope, SharingStarted.Eagerly, ProfilesState())
    val family: StateFlow<FamilyPrefs> = store.family.stateIn(viewModelScope, SharingStarted.Eagerly, FamilyPrefs())
    val glances: StateFlow<GlancePrefs> = store.glances.stateIn(viewModelScope, SharingStarted.Eagerly, GlancePrefs())
    val ambient: StateFlow<AmbientPrefs> = store.ambient.stateIn(viewModelScope, SharingStarted.Eagerly, AmbientPrefs())
    val remoteShortcuts: StateFlow<List<RemoteShortcut>> = store.remoteShortcuts.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val startup: StateFlow<StartupPrefs> = store.startup.stateIn(viewModelScope, SharingStarted.Eagerly, StartupPrefs())
    val tvPrefs: StateFlow<TvPrefs> = store.tv.stateIn(viewModelScope, SharingStarted.Eagerly, TvPrefs())
    val weatherPrefs: StateFlow<WeatherPrefs> = store.weather.stateIn(viewModelScope, SharingStarted.Eagerly, WeatherPrefs())
    private val layout: StateFlow<LayoutPrefs> = store.layout.stateIn(viewModelScope, SharingStarted.Eagerly, LayoutPrefs())

    // ---- Apps ----

    private val installed = MutableStateFlow<List<LauncherApp>?>(null)

    val homeState: StateFlow<HomeState> = combine(
        installed, store.layout, store.profiles, appearance.map { it.favoriteSlots() }.distinctUntilChanged(),
    ) { apps, layout, viewers, slots ->
        if (apps == null) HomeState(favoriteSlots = slots) else buildHomeState(apps, layout, viewers.active.kids, slots)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, HomeState())

    /** Bumped whenever artwork must be reloaded (icon pack or custom art changed). */
    private val _artEpoch = MutableStateFlow(0)
    val artEpoch: StateFlow<Int> = _artEpoch

    suspend fun artwork(app: LauncherApp): AppArtwork = appRepo.artwork(app, appearance.value.iconPack, appearance.value.iconShape)

    fun iconPacks(): List<IconPackInfo> = appRepo.iconPacks.installed()

    fun iconPackLabel(pack: String): String? = appRepo.iconPacks.label(pack)

    // ---- Stock launcher ----

    private val _stockLauncher = MutableStateFlow(StockLauncherState())
    val stockLauncher: StateFlow<StockLauncherState> = _stockLauncher

    // ---- Wallpaper ----

    private val onlineStamp = MutableStateFlow(0L)
    private val forceOnline = MutableStateFlow(0)
    private val _wallpaperCaption = MutableStateFlow<String?>(null)
    val wallpaperCaption: StateFlow<String?> = _wallpaperCaption

    private val wallpaperBitmap: StateFlow<Bitmap?> = combine(appearance, onlineStamp) { look, online ->
        WallpaperKey(look.wallpaper, look.photoStamp, look.blur, if (look.wallpaper.isOnline) online else 0L)
    }.distinctUntilChanged()
        .map { key -> if (key.wallpaper.hasImage) wallpapers.load(key.wallpaper, key.blur) else null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val wallpaperPhoto: StateFlow<ImageBitmap?> = wallpaperBitmap.map { it?.asImageBitmap() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The UI accent, taken from the wallpaper; null when matching is off or it has no colour. */
    // The part of the day, so the accent is picked again when Automatic switches Night and Daylight.
    private val daySegment = flow {
        while (true) {
            emit(DaySegment.now())
            delay(1.minutes)
        }
    }.distinctUntilChanged()

    val accent: StateFlow<Color?> = combine(appearance, wallpaperBitmap, daySegment) { look, bitmap, segment ->
        val light = look.themeMode.isLight(segment)
        when {
            !look.matchWallpaper -> null
            bitmap != null -> withContext(Dispatchers.Default) { AccentPicker.fromBitmap(bitmap, light) }
            else -> AccentPicker.fromColors(look.wallpaper.colors, light)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private data class WallpaperKey(val wallpaper: com.example.velashelf.data.Wallpaper, val stamp: Long, val blur: Int, val online: Long)

    // ---- Weather ----

    private val _weather = MutableStateFlow<WeatherNow?>(null)
    val weather: StateFlow<WeatherNow?> = _weather

    suspend fun searchPlaces(query: String): List<WeatherPlace>? = WeatherSource.search(query)

    suspend fun forecast(): Forecast? = WeatherSource.forecast(weatherPrefs.value)

    /** The one-time weather suggestion was shown (whatever the answer), so it isn't shown again. */
    fun markWeatherOffered() = viewModelScope.launch { store.markWeatherOffered() }

    // ---- First-run setup ----

    /**
     * True on a fresh install that hasn't been through setup. An update of an older VelaShelf
     * (installed earlier, then replaced) is already set up, so it never sees it.
     */
    suspend fun setupNeeded(): Boolean {
        if (store.setupDone()) return false
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return false
        return info.firstInstallTime == info.lastUpdateTime
    }

    fun markSetupDone() = viewModelScope.launch {
        store.markSetupDone()
        store.markWeatherOffered()
    }

    /** True when the TV's Home button opens VelaShelf. */
    fun isDefaultHome(): Boolean = runCatching {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(home, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName == context.packageName
    }.getOrDefault(false)

    fun setWeatherPlace(place: WeatherPlace) = viewModelScope.launch { store.setWeatherPlace(place) }

    fun clearWeatherPlace() = viewModelScope.launch { store.clearWeatherPlace() }

    fun setFahrenheit(fahrenheit: Boolean) = viewModelScope.launch { store.setFahrenheit(fahrenheit) }

    // ---- Up Next, Picks, Inputs ----

    private val _tvContent = MutableStateFlow(TvContentState())

    /** Up Next / Picks / Inputs; a kids viewer only sees shows from apps on their Home. */
    val tvContent: StateFlow<TvContentState> = combine(_tvContent, profiles, homeState) { content, viewers, home ->
        if (!viewers.active.kids) return@combine content
        val allowed = home.all.filter { it.id !in home.hidden }.map { it.packageName }.toSet()
        content.copy(
            upNext = content.upNext.filter { it.packageName in allowed },
            picks = content.picks.filter { it.packageName in allowed },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, TvContentState())
    private var tvContentLoadedAt = 0L

    fun refreshTvContent(force: Boolean = false) = viewModelScope.launch {
        val now = System.currentTimeMillis()
        if (!force && now - tvContentLoadedAt < 20_000) return@launch
        tvContentLoadedAt = now
        _tvContent.value = tvContentRepo.load()
    }

    /** Opens a show from Up Next / Picks. Returns why it was refused, if it was. */
    fun openMedia(item: MediaItem): LaunchBlock {
        val owner = homeState.value.all.firstOrNull { it.packageName == item.packageName }
        if (owner != null) {
            val block = checkLaunch(owner)
            if (block != LaunchBlock.NONE) return block
        } else if (profiles.value.active.kids) {
            // Not an app on this kids viewer's Home (or not one VelaShelf can launch).
            return LaunchBlock.NOT_ON_HOME
        }
        val intent = tvContentRepo.intentFor(item) ?: return LaunchBlock.NONE
        if (appRepo.startSafely(intent)) noteLaunch()
        return LaunchBlock.NONE
    }

    /** Opens a show after the parent PIN was entered for it. */
    fun openMediaNow(item: MediaItem) {
        val intent = tvContentRepo.intentFor(item) ?: return
        if (appRepo.startSafely(intent)) {
            noteLaunch()
            // The app the show is in moves to the front of Jump Back In.
            homeState.value.all.firstOrNull { it.packageName == item.packageName }?.let { noteRecent(it.id) }
        }
    }

    // ---- Titles: search, watchlist, opening a title in its app ----

    /** Each saved series' latest episode, by title key; refreshed every few hours. */
    private val latestEpisodes = MutableStateFlow<Map<String, Titles.Episode>>(emptyMap())

    /** This viewer's saved titles; those with a new episode come first and say so. */
    val watchlist: StateFlow<List<WatchItem>> = combine(store.watchlist, latestEpisodes) { list, episodes ->
        list.map { it.copy(newEpisode = newEpisodeNote(it, episodes[it.title.key])) }.sortedByDescending { it.newEpisode != null }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        // A quiet look for a newer VelaShelf, at most once a day; Settings says if there is one.
        viewModelScope.launch { com.example.velashelf.update.Updater.get(application).checkDaily() }
    }

    init {
        viewModelScope.launch {
            store.watchlist.map { list -> list.map { it.title }.filter { it.series } }.distinctUntilChanged().collectLatest { series ->
                while (true) {
                    // A lookup that fails (offline, proxy down) keeps what was known, so New Episode
                    // tags don't vanish until the next round.
                    val before = latestEpisodes.value
                    latestEpisodes.value = series.mapNotNull { title -> (Titles.latestEpisode(title) ?: before[title.key])?.let { title.key to it } }.toMap()
                    delay(3.hours)
                }
            }
        }
    }

    /** Saves [title] to this viewer's watchlist, or takes it off if it's there. */
    fun toggleWatchlist(title: Title, packages: Set<String>) = viewModelScope.launch {
        store.updateWatchlist { list ->
            if (list.any { it.title.key == title.key }) list.filter { it.title.key != title.key }
            else listOf(WatchItem(title, packages, System.currentTimeMillis())) + list
        }
    }

    /**
     * The apps on this TV, as this viewer sees them, that stream [title] in the viewer's country;
     * null if that couldn't be looked up (offline, or no TMDB in this build).
     */
    suspend fun appsFor(title: Title): List<LauncherApp>? {
        val ids = Titles.providerIds(title) ?: return null
        val packages = PopularOn.packagesFor(ids)
        val state = homeState.value
        return state.all.filter { it.packageName in packages && it.id !in state.hidden }.distinctBy { it.packageName }
    }

    /** Opens [title] in [app]: the app's own search for it where the app takes one, else the app. */
    fun openTitle(title: Title, app: LauncherApp): LaunchBlock {
        val block = checkLaunch(app)
        if (block == LaunchBlock.NONE) openTitleNow(title, app)
        return block
    }

    /** As [openTitle], after the parent PIN. */
    fun openTitleNow(title: Title, app: LauncherApp) {
        unlocked += app.id
        val opened = DeepLinks.candidates(context.packageManager, app.packageName, title.name).any { appRepo.startSafely(it) }
        if (opened) {
            noteLaunch()
            noteRecent(app.id)
        } else {
            launchNow(app)
        }
    }

    /** Switches to an HDMI / TV input; a kids viewer is held to bedtime and the daily limit. */
    fun openInput(input: TvInput): LaunchBlock {
        val family = family.value
        if (profiles.value.active.kids) {
            if (FamilyRules.inBedtime(family)) return LaunchBlock.BEDTIME
            if (FamilyRules.minutesLeft(family) == 0) return LaunchBlock.TIME_UP
        }
        openInputNow(input)
        return LaunchBlock.NONE
    }

    /** Switches input after a parent override. */
    fun openInputNow(input: TvInput) {
        if (appRepo.startSafely(tvContentRepo.intentFor(input))) noteLaunch()
    }

    // ---- Glances ----

    private val _connection = MutableStateFlow<ConnectionInfo?>(null)
    val connection: StateFlow<ConnectionInfo?> = _connection
    private val _games = MutableStateFlow<List<Game>>(emptyList())
    val games: StateFlow<List<Game>> = _games
    private val _headlines = MutableStateFlow<List<String>>(emptyList())
    val headlines: StateFlow<List<String>> = _headlines
    private val _dueReminder = MutableStateFlow<Reminder?>(null)
    val dueReminder: StateFlow<Reminder?> = _dueReminder

    fun updateGlances(transform: (GlancePrefs) -> GlancePrefs) = viewModelScope.launch { store.updateGlances(transform) }

    fun addReminder(text: String, at: Long) = updateGlances { g ->
        g.copy(reminders = g.reminders + Reminder(Random.nextLong(1, Int.MAX_VALUE.toLong()), text.trim().ifBlank { "Reminder" }, at))
    }

    fun removeReminder(id: Long) = updateGlances { g -> g.copy(reminders = g.reminders.filter { it.id != id }) }

    /**
     * Opens the TV's own Notification access page (where media access is switched on), at
     * VelaShelf's entry where Android allows that. False where the TV hides the page.
     */
    fun openMediaAccessSettings(): Boolean {
        val component = android.content.ComponentName(context, com.example.velashelf.glance.MediaListener::class.java)
        val detail = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R &&
            appRepo.startSafely(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                    .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, component.flattenToString()),
            )
        return detail || appRepo.startSafely(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
    }

    /**
     * Turns media access on (for Now Playing): by itself where Device Access is already connected,
     * otherwise by opening the TV's Notification access page for the viewer to switch VelaShelf on,
     * and only where the TV hides that page, through Device Access (which may ask to allow it).
     * Null once it's on; otherwise what to tell the viewer (including what to do on that page).
     */
    suspend fun turnOnMediaAccess(): String? {
        if (nowPlayingSource.hasAccess) return null
        if (shell.approved && grantMediaAccess() == null) return null
        if (openMediaAccessSettings()) return MEDIA_SETTINGS_OPENED
        val error = grantMediaAccess() ?: return null
        return "This TV hides its Notification access settings, so this needs Device Access. $error"
    }

    /** Grants VelaShelf access to the media sessions (for Now Playing) through the device shell. */
    suspend fun grantMediaAccess(): String? = try {
        val result = shell.run(nowPlayingSource.grantCommand)
        if (result.ok) {
            nowPlayingSource.stop()
            nowPlayingSource.start()
            null
        } else {
            result.output.trim().ifBlank { "The TV refused the change." }
        }
    } catch (e: ShellUnavailable) {
        e.message
    }

    // ---- Family ----

    /** Apps unlocked with the PIN since the viewer last changed. */
    private val unlocked = mutableSetOf<String>()

    /** Start of a stretch of app time: wall clock, plus time since boot to notice reboots. */
    private class SessionStart(val wall: Long, val sinceBoot: Long)

    /**
     * When a kids viewer's current stretch of app time began. Kept on disk, so it survives the
     * TV killing the launcher while the app is in front.
     */
    private val session = application.getSharedPreferences("family_session", Context.MODE_PRIVATE)
    private var kidsSession: SessionStart?
        get() {
            val wall = session.getLong(KEY_SESSION_START, 0L)
            return if (wall > 0L) SessionStart(wall, session.getLong(KEY_SESSION_BOOT, -1L)) else null
        }
        set(value) = session.edit {
            putLong(KEY_SESSION_START, value?.wall ?: 0L)
            putLong(KEY_SESSION_BOOT, value?.sinceBoot ?: -1L)
        }

    private fun startKidsSession() {
        kidsSession = SessionStart(System.currentTimeMillis(), SystemClock.elapsedRealtime())
    }

    fun checkLaunch(app: LauncherApp): LaunchBlock =
        FamilyRules.check(app, family.value, profiles.value.active.kids, homeState.value.hidden, unlocked)

    /** Lets [id] open for the rest of this viewer's session (after the parent PIN). */
    fun unlock(id: String) {
        unlocked += id
    }

    fun verifyPin(pin: String): Boolean {
        val stored = family.value.parentPin ?: return false
        val ok = PinHash.matches(pin, stored)
        // Upgrade a PIN saved in plain digits by an earlier version.
        if (ok && !PinHash.isHashed(stored)) setParentPin(pin)
        return ok
    }

    /** Saves [pin] (hashed), or removes the PIN when null. */
    fun setParentPin(pin: String?) = updateFamily { it.copy(parentPin = pin?.let(PinHash::hash)) }

    fun updateFamily(transform: (FamilyPrefs) -> FamilyPrefs) = viewModelScope.launch { store.updateFamily(transform) }

    fun toggleAppLock(id: String) = updateFamily { f ->
        f.copy(lockedApps = if (id in f.lockedApps) f.lockedApps - id else f.lockedApps + id)
    }

    private fun noteLaunch() {
        if (profiles.value.active.kids) startKidsSession()
    }

    /** Counts the time a kids viewer just spent in another app towards today's limit. */
    private fun recordKidsUsage() {
        val started = kidsSession ?: return
        kidsSession = null
        // The TV rebooted since it began: when it really ended is unknown, so it isn't counted.
        if (started.sinceBoot < 0 || SystemClock.elapsedRealtime() < started.sinceBoot) return
        addKidsTime(started.wall, System.currentTimeMillis())
    }

    /** Adds watching time inside VelaShelf itself (Live TV) to a kids viewer's day. */
    fun recordWatchTime(from: Long, to: Long) {
        if (profiles.value.active.kids) addKidsTime(from, to)
    }

    /**
     * Adds the stretch [from]..[to] to today's usage. Only the part since midnight counts, and one
     * stretch counts for at most [MAX_SESSION_MS]: if VelaShelf was killed and never saw the
     * screen go off, a whole night in standby can't be charged to the next morning.
     */
    private fun addKidsTime(from: Long, to: Long) {
        val midnight = java.util.Calendar.getInstance().apply {
            set(java.util.Calendar.HOUR_OF_DAY, 0)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val spent = (to - maxOf(from, midnight)).coerceIn(0, MAX_SESSION_MS)
        if (spent == 0L) return
        updateFamily { f ->
            val today = FamilyRules.today()
            val base = if (f.usageDay == today) f.usageMs else 0L
            f.copy(usageDay = today, usageMs = base + spent)
        }
    }

    // ---- Viewers ----

    fun switchProfile(id: Int) = viewModelScope.launch {
        unlocked.clear()
        store.setActiveProfile(id)
        store.initializeLayoutIfNeeded()
    }

    fun addProfile(name: String, kids: Boolean) = viewModelScope.launch {
        store.updateProfiles { current ->
            if (current.size >= MAX_PROFILES) return@updateProfiles current
            val id = (current.maxOfOrNull { it.id } ?: 0) + 1
            current + Profile(id, name.trim().ifBlank { "Viewer $id" }, id % PROFILE_COLORS, kids)
        }
    }

    /** Applies [change] to the saved viewer with [id] (no-op if it was deleted meanwhile). */
    fun updateProfile(id: Int, change: (Profile) -> Profile) = viewModelScope.launch {
        store.updateProfiles { current -> current.map { if (it.id == id) change(it) else it } }
    }

    fun deleteProfile(id: Int) = viewModelScope.launch {
        if (id != DEFAULT_PROFILE.id) store.deleteProfile(id)
    }

    // ---- Launching ----

    /** Opens [app] unless a family rule blocks it; returns the rule that did. */
    fun launch(app: LauncherApp): LaunchBlock {
        val block = checkLaunch(app)
        if (block == LaunchBlock.NONE) launchNow(app)
        return block
    }

    /** Opens [app] after the parent PIN was entered for it. */
    fun launchUnlocked(app: LauncherApp) {
        unlocked += app.id
        launchNow(app)
    }

    private fun launchNow(app: LauncherApp) {
        if (appRepo.launch(app)) {
            noteLaunch()
            noteRecent(app.id)
        }
    }

    /**
     * Saves [appId] as the newest of Jump Back In straight away (so it isn't lost if Android
     * closes VelaShelf while the app runs); [recentApps] shows the new order a few seconds later.
     */
    private fun noteRecent(appId: String) {
        holdRecentsUntil = SystemClock.elapsedRealtime() + RECENTS_HOLD_MS
        viewModelScope.launch { store.noteRecentApp(appId) }
    }

    fun openAppInfo(app: LauncherApp) = appRepo.openAppInfo(app)

    fun uninstall(app: LauncherApp) = appRepo.uninstall(app)

    fun uninstallKind(app: LauncherApp) = appRepo.uninstallKind(app)

    fun openSystemSettings() = appRepo.startSafely(Intent(Settings.ACTION_SETTINGS))

    fun openHomeSettings() {
        if (!appRepo.startSafely(Intent(Settings.ACTION_HOME_SETTINGS))) openSystemSettings()
    }

    fun openScreensaverSettings(): Boolean = appRepo.startSafely(Intent(Settings.ACTION_DREAM_SETTINGS))

    /** One of the TV's own settings pages, from the control panel; the TV's main settings if it lacks that page. */
    fun openSystemPage(page: com.example.velashelf.ui.home.SystemPage) {
        val action = when (page) {
            com.example.velashelf.ui.home.SystemPage.WIFI -> Settings.ACTION_WIFI_SETTINGS
            com.example.velashelf.ui.home.SystemPage.BLUETOOTH -> Settings.ACTION_BLUETOOTH_SETTINGS
            com.example.velashelf.ui.home.SystemPage.PICTURE -> Settings.ACTION_DISPLAY_SETTINGS
            com.example.velashelf.ui.home.SystemPage.SOUND -> Settings.ACTION_SOUND_SETTINGS
            com.example.velashelf.ui.home.SystemPage.ALL -> Settings.ACTION_SETTINGS
        }
        if (!appRepo.startSafely(Intent(action))) appRepo.startSafely(Intent(Settings.ACTION_SETTINGS))
    }

    // ---- The TV's screensaver ----

    private val dreamComponent get() = android.content.ComponentName(context, com.example.velashelf.ambient.AmbientDream::class.java)
    private val screensaverFlags get() = context.getSharedPreferences("tv_screensaver", Context.MODE_PRIVATE)

    private fun isOurDream(value: String?): Boolean = value.orEmpty().split(',').any {
        android.content.ComponentName.unflattenFromString(it.trim()) == dreamComponent
    }

    /**
     * Whether VelaShelf is the TV's screensaver now; null if the TV won't say. Read directly where
     * Android allows it, otherwise through device access once that's been connected.
     */
    suspend fun isTvScreensaver(): Boolean? {
        val direct = runCatching { Settings.Secure.getString(context.contentResolver, SCREENSAVER_COMPONENTS) }
        if (direct.isSuccess) return isOurDream(direct.getOrNull())
        val viaShell = shell.runIfApproved("settings get secure $SCREENSAVER_COMPONENTS") ?: return null
        return isOurDream(viaShell.output.trim())
    }

    /**
     * Whether the TV's own Settings let you pick VelaShelf as the screensaver. Google TV removed that
     * choice (it offers only its own Ambient mode), and some TVs hide the page altogether.
     */
    val tvSettingsCanPickScreensaver: Boolean
        get() = _stockLauncher.value.packageName.let { it != null && it != GOOGLE_TV_LAUNCHER } &&
            runCatching { context.packageManager.resolveActivity(Intent(Settings.ACTION_DREAM_SETTINGS), 0) != null }.getOrDefault(false)

    /**
     * Makes VelaShelf the TV's screensaver through device access, which works on TVs that hide the
     * choice (Google TV included). The screensaver it replaces is kept, to switch back to.
     * Returns an error message, or null when it worked.
     */
    suspend fun useAsTvScreensaver(): String? = try {
        val previous = shell.run("settings get secure $SCREENSAVER_COMPONENTS").output.trim()
        if (!isOurDream(previous) && previous != "null" && previous.isNotBlank()) {
            screensaverFlags.edit { putString(KEY_PREVIOUS_DREAM, previous) }
        }
        shell.run("settings put secure $SCREENSAVER_COMPONENTS '${dreamComponent.flattenToString()}'")
        shell.run("settings put secure screensaver_enabled 1")
        if (isTvScreensaver() == false) "The TV didn't accept the change." else null
    } catch (e: ShellUnavailable) {
        e.message
    }

    /** Puts the TV's own screensaver back. Returns an error message, or null when it worked. */
    suspend fun restoreTvScreensaver(): String? = try {
        val previous = screensaverFlags.getString(KEY_PREVIOUS_DREAM, null)
        if (previous != null) shell.run("settings put secure $SCREENSAVER_COMPONENTS '$previous'")
        else shell.run("settings delete secure $SCREENSAVER_COMPONENTS")
        null
    } catch (e: ShellUnavailable) {
        e.message
    }

    fun openAccessibilitySettings(): Boolean = appRepo.startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))

    /**
     * Opens Developer options, where USB / Network debugging is switched on. Until Developer options
     * has been unlocked the TV quietly ignores that page, so About opens instead (press Build seven
     * times there). Returns true when Developer options itself opened.
     */
    fun openDeveloperOptions(): Boolean {
        val unlocked = runCatching {
            Settings.Global.getInt(context.contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        }.getOrDefault(false)
        if (unlocked && appRepo.startSafely(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))) return true
        if (!appRepo.startSafely(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))) openSystemSettings()
        return false
    }

    fun startSafely(intent: Intent) = appRepo.startSafely(intent)

    // ---- Lifecycle ----

    init {
        viewModelScope.launch {
            store.initializeLayoutIfNeeded()
            reloadApps()
            // Kids viewers made before the allowed-apps list existed get one now.
            store.profiles.first().profiles.filter { it.kids }.forEach { startAllowList(it.id) }
        }
        // Reload whenever the city or unit changes, then every half hour (sooner after a failure).
        viewModelScope.launch {
            store.weather.collectLatest { prefs ->
                _weather.value = null
                if (prefs.place == null) return@collectLatest
                while (true) {
                    val now = WeatherSource.current(prefs)
                    if (now != null) _weather.value = now
                    delay(if (now != null) 30.minutes else 2.minutes)
                }
            }
        }
        // A new icon pack means new icons everywhere.
        viewModelScope.launch {
            // The icon shape too: cards for phone apps draw their icon in it.
            appearance.map { it.iconPack to it.iconShape }.distinctUntilChanged().collect { _artEpoch.value++ }
        }
        viewModelScope.launch { runOnlineWallpaper() }
        viewModelScope.launch { runGlances() }
        viewModelScope.launch {
            var previous = emptyList<Reminder>()
            glances.map { it.reminders }.distinctUntilChanged().collect { list ->
                ReminderScheduler.sync(context, list, previous)
                previous = list
            }
        }
        // Up Next and Picks change as people watch; refresh every few minutes while Home is up.
        viewModelScope.launch {
            while (true) {
                homeVisible.first { it }
                refreshTvContent(force = true)
                delay(5.minutes)
            }
        }
        liveTv.refresh(rescan = true)
    }

    fun onHomeResumed() {
        homeVisible.value = true
        liveTv.setVisible(true)
        recordKidsUsage()
        reloadApps()
        refreshStockLauncher()
        refreshTvContent()
    }

    fun onHomePaused() {
        homeVisible.value = false
        liveTv.setVisible(false)
    }

    /**
     * Opens the start-up app once per boot. The boot is recorded even when no app is set, so
     * choosing one later doesn't make it open the next time the launcher restarts mid-session.
     */
    fun handleBoot() = viewModelScope.launch {
        val boot = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        if (boot < 0 || !store.markBootHandled(boot)) return@launch
        val app = startup.first().app ?: return@launch
        openStartupApp(app)
    }

    /** The screen went off: a kids viewer's app time stops counting. */
    fun handleScreenOff() {
        if (!homeVisible.value) recordKidsUsage()
    }

    /** Opens the start-up app when the TV wakes from standby, if asked to. */
    fun handleWake() = viewModelScope.launch {
        // An app was still in front when the screen went off: its time counts again from now.
        if (!homeVisible.value && profiles.value.active.kids && kidsSession == null) {
            startKidsSession()
        }
        val prefs = startup.first()
        if (prefs.onWake && prefs.app != null) openStartupApp(prefs.app)
    }

    private suspend fun openStartupApp(id: String) {
        val app = homeState.first { it.loaded }.all.firstOrNull { it.id == id } ?: return
        if (app.isInstalledApp) launch(app)
    }

    /** @param invalidateArtwork true when packages changed (an update may ship new icons/banners). */
    fun reloadApps(invalidateArtwork: Boolean = false) {
        viewModelScope.launch {
            if (invalidateArtwork) appRepo.invalidateArtwork()
            installed.value = appRepo.loadInstalledApps()
        }
    }

    // ---- Layout editing ----

    /**
     * Adds [id] to Favorites or takes it out, by what Home shows: a favorite past the tray's
     * last box sits among the apps and is offered Add, which (with room) moves it into the tray.
     * With every box taken, Add does nothing; the menu says the row is full instead.
     */
    fun togglePin(id: String) = viewModelScope.launch {
        val layout = store.layout.first()
        val state = homeState.value
        val shown = state.dock.map { it.id }
        when {
            id in shown -> store.setPinned(layout.pinned - id)
            state.favoritesFull -> Unit
            // Straight after the last one shown, ahead of any hidden favorites.
            else -> {
                val rest = layout.pinned - id
                val after = rest.indexOfLast { it in shown }
                store.setPinned(rest.toMutableList().apply { add(after + 1, id) })
            }
        }
    }

    /**
     * Saves the order Move mode ends with. [ids] is the moved row in its new order: Favorites,
     * or the apps (with the Favorites row hidden, favorites and other apps share that row, each
     * keeping its own order, so both parts are saved).
     */
    fun reorder(ids: List<String>) = viewModelScope.launch {
        val state = homeState.value
        val layout = store.layout.first()
        val dockIds = state.dock.map { it.id }
        val newDock = ids.filter { it in dockIds }
        // Only a complete, changed order; and not while another edit is still reaching the screen.
        if (newDock.size == dockIds.size && newDock != dockIds && layout.pinned.filter { it in dockIds } == dockIds) {
            // Into the visible slots only, so hidden or uninstalled favorites keep their place.
            val next = newDock.iterator()
            store.setPinned(layout.pinned.map { if (it in dockIds) next.next() else it })
        }
        val gridIds = state.grid.map { it.id }
        val newGrid = ids.filter { it in gridIds }
        if (newGrid.size == gridIds.size && newGrid != gridIds) {
            store.setOrder(newGrid + layout.order.filter { it !in gridIds })
        }
    }

    /** Shows or hides [id] on Home; for a kids viewer that means adding it to or removing it from their allowed apps. */
    fun setHidden(id: String, hidden: Boolean) = viewModelScope.launch {
        if (profiles.value.active.kids) store.setAllowed(id, !hidden) else store.setHidden(id, hidden)
    }

    /** Makes viewer [id] a kids viewer (starting their allowed-apps list) or a standard one. */
    fun setKids(id: Int, kids: Boolean) = viewModelScope.launch {
        if (kids) startAllowList(id)
        store.updateProfiles { list -> list.map { if (it.id == id) it.copy(kids = kids) else it } }
    }

    private suspend fun startAllowList(profileId: Int) {
        val apps = installed.first { it != null }.orEmpty()
        store.startKidsAllowList(profileId, apps.map { it.id }.toSet())
    }

    fun resetLayout() = viewModelScope.launch { store.resetLayout() }

    // ---- Folders ----

    /** Makes a new folder holding [appId], in the app's place. Returns the new folder's tile id. */
    fun createFolder(appId: String): String {
        val folder = Folder(id = Random.nextInt(100_000, 999_999).toString(), name = nextFolderName(), apps = listOf(appId))
        val tileId = FOLDER_PREFIX + folder.id
        viewModelScope.launch {
            val layout = store.layout.first()
            store.setFolders(layout.folders.map { it.copy(apps = it.apps - appId) }.filter { it.apps.isNotEmpty() } + folder)
            // The folder takes the app's slot in Favorites and in the app order.
            if (appId in layout.pinned) store.setPinned(layout.pinned.map { if (it == appId) tileId else it })
            val order = homeState.value.grid.map { it.id }
            if (appId in order) store.setOrder(order.map { if (it == appId) tileId else it })
        }
        return tileId
    }

    private fun nextFolderName(): String {
        val used = layout.value.folders.map { it.name }.toSet()
        return (1..99).map { "Folder $it" }.first { it !in used }
    }

    fun addToFolder(appId: String, folderId: String) = viewModelScope.launch {
        val layout = store.layout.first()
        val folders = layout.folders.map { f ->
            if (f.id == folderId) f.copy(apps = (f.apps - appId) + appId) else f.copy(apps = f.apps - appId)
        }.filter { it.apps.isNotEmpty() }
        store.setFolders(folders)
        if (appId in layout.pinned) store.setPinned(layout.pinned - appId)
    }

    fun removeFromFolder(appId: String) = viewModelScope.launch {
        val layout = store.layout.first()
        val emptied = layout.folders.filter { it.apps == listOf(appId) }.map { FOLDER_PREFIX + it.id }
        store.setFolders(layout.folders.map { it.copy(apps = it.apps - appId) }.filter { it.apps.isNotEmpty() })
        if (emptied.isNotEmpty()) {
            store.setPinned(layout.pinned - emptied.toSet())
            store.setOrder(layout.order - emptied.toSet())
        }
    }

    fun renameFolder(folderId: String, name: String) = viewModelScope.launch {
        val clean = name.trim().ifBlank { return@launch }
        store.setFolders(store.layout.first().folders.map { if (it.id == folderId) it.copy(name = clean) else it })
    }

    /** Ungroups a folder: its apps go back onto Home. */
    fun deleteFolder(folderId: String) = viewModelScope.launch {
        val layout = store.layout.first()
        val tileId = FOLDER_PREFIX + folderId
        store.setFolders(layout.folders.filter { it.id != folderId })
        store.setPinned(layout.pinned - tileId)
        store.setOrder(layout.order - tileId)
    }

    // ---- Artwork ----

    fun setCustomArt(appId: String, uri: Uri) = viewModelScope.launch {
        if (appRepo.setCustomArt(appId, uri)) _artEpoch.value++
    }

    fun clearCustomArt(appId: String) {
        appRepo.clearCustomArt(appId)
        _artEpoch.value++
    }

    fun hasCustomArt(appId: String) = appRepo.hasCustomArt(appId)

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

    /** True after Uninstall VelaShelf turned the stock home screen back on, until the viewer decides. */
    private val _uninstallCancelled = MutableStateFlow(false)
    val uninstallCancelled: StateFlow<Boolean> = _uninstallCancelled
    private var uninstallPending = false
    private var stockWasOff = false

    /**
     * Uninstalls VelaShelf safely: Android gives an app no chance to act while it's being removed,
     * so the stock home screen is switched back on first (if it was off), then Android's own
     * uninstall prompt opens. The TV keeps a home screen whatever happens next.
     */
    fun uninstallVelaShelf() = viewModelScope.launch {
        // Once at a time: a second press while the first is under way would open two prompts.
        if (uninstalling) return@launch
        uninstalling = true
        try { uninstallSafely() } finally { uninstalling = false }
    }

    private var uninstalling = false

    private suspend fun uninstallSafely() {
        val current = _stockLauncher.value
        val pkg = current.packageName
        stockWasOff = pkg != null && !current.enabled
        if (stockWasOff && pkg != null) {
            _stockLauncher.value = current.copy(busy = true, error = null)
            val after = stockLauncherControl.setEnabled(pkg, true)
            _stockLauncher.value = after
            // If it couldn't be switched back on, don't uninstall into a TV with no home screen.
            if (!after.enabled) return
        }
        uninstallPending = true
        val opened = appRepo.startSafely(
            Intent(Intent.ACTION_DELETE, Uri.fromParts("package", getApplication<Application>().packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        // No uninstall prompt on this TV: nothing was removed, so offer to undo the switch now.
        if (!opened) {
            uninstallPending = false
            if (stockWasOff) _uninstallCancelled.value = true
        }
    }

    /** Back in VelaShelf after the uninstall prompt: it was cancelled, so offer to undo the switch. */
    fun onSettingsResumed() {
        if (!uninstallPending) return
        uninstallPending = false
        if (stockWasOff) _uninstallCancelled.value = true
    }

    /** After a cancelled uninstall: switch the stock home screen off again, or keep it. */
    fun answerUninstallCancelled(switchOffAgain: Boolean) {
        _uninstallCancelled.value = false
        if (switchOffAgain) setStockLauncherEnabled(false)
    }

    // ---- Device shell ----

    /** Connects to the device shell (the TV may ask to allow it). Returns an error message or null. */
    suspend fun connectShell(): String? = try {
        val ok = shell.run("echo ok").ok
        if (ok) refreshTvContent(force = true)
        if (ok) null else "The TV refused the connection."
    } catch (e: ShellUnavailable) {
        e.message
    }

    /** Turns VelaShelf's remote-button service on through the device shell. */
    suspend fun enableRemoteService(): String? = try {
        val component = "${context.packageName}/${RemoteKeyService::class.java.name}"
        val current = shell.run("settings get secure enabled_accessibility_services").output.trim()
            .takeUnless { it == "null" || it.isBlank() }
        if (current?.split(':')?.contains(component) != true) {
            val value = listOfNotNull(current, component).joinToString(":")
            shell.run("settings put secure enabled_accessibility_services $value")
            shell.run("settings put secure accessibility_enabled 1")
        }
        if (RemoteKeyService.isEnabled(context)) null else "The TV didn't turn the service on. Try Accessibility settings instead."
    } catch (e: ShellUnavailable) {
        e.message
    }

    /**
     * Turns VelaShelf's accessibility service on: by itself where Device Access is connected,
     * otherwise by opening Accessibility settings for the viewer to switch it on. Null once on
     * (or once the settings page is open); a message to show otherwise.
     */
    suspend fun turnOnAccessibility(): String? {
        if (shell.approved && enableRemoteService() == null) return null
        return if (openAccessibilitySettings()) null else "This TV has no Accessibility settings screen."
    }

    // ---- Look & rows ----

    fun updateLook(transform: (AppearancePrefs) -> AppearancePrefs) = viewModelScope.launch { store.updateAppearance(transform) }

    fun setWallpaperPhoto(uri: Uri) = viewModelScope.launch {
        if (wallpapers.import(uri)) {
            store.updateAppearance { it.copy(wallpaper = com.example.velashelf.data.Wallpaper.PHOTO, photoStamp = System.currentTimeMillis()) }
        }
    }

    /** Returns false when the video couldn't be kept (unreadable, or too big to copy). */
    suspend fun setWallpaperVideo(uri: Uri): Boolean {
        // Keep read access to the document across restarts; when the picker only gives one-off
        // access, keep a private copy instead, or the wallpaper would vanish after a restart.
        val kept = runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            uri.toString()
        }.getOrNull() ?: wallpapers.importVideo(uri) ?: return false
        store.updateAppearance { it.copy(wallpaper = com.example.velashelf.data.Wallpaper.VIDEO, videoUri = kept) }
        releaseUnusedVideoGrants()
        return true
    }

    /**
     * Android caps how many documents an app may keep access to, so give back the grants for
     * videos that no viewer uses any more.
     */
    private suspend fun releaseUnusedVideoGrants() = withContext(Dispatchers.IO) {
        val inUse = store.allVideoUris()
        val resolver = context.contentResolver
        for (grant in resolver.persistedUriPermissions) {
            if (grant.uri.toString() !in inUse) {
                runCatching { resolver.releasePersistableUriPermission(grant.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            }
        }
    }

    /** Fetches a new online picture right away. */
    fun nextOnlineWallpaper() {
        onlinePrefs.edit { putLong(KEY_ONLINE_AT, 0L) }
        forceOnline.value++
    }

    private suspend fun runOnlineWallpaper() {
        combine(appearance, forceOnline) { look, force -> Triple(look.wallpaper, look.subreddit, look.rotateMinutes) to force }
            .distinctUntilChanged()
            .collectLatest { (key, _) ->
                val (wallpaper, subreddit, minutes) = key
                if (!wallpaper.isOnline) {
                    _wallpaperCaption.value = null
                    return@collectLatest
                }
                val source = "${wallpaper.name}|$subreddit"
                _wallpaperCaption.value = onlinePrefs.getString(KEY_ONLINE_CAPTION, null)
                    .takeIf { onlinePrefs.getString(KEY_ONLINE_SOURCE, null) == source }
                while (true) {
                    // Keep the current picture until its time is up, even across restarts.
                    val savedAt = onlinePrefs.getLong(KEY_ONLINE_AT, 0L)
                    val due = savedAt + minutes * 60_000L
                    val sameSource = onlinePrefs.getString(KEY_ONLINE_SOURCE, null) == source
                    if (sameSource && due > System.currentTimeMillis()) delay((due - System.currentTimeMillis()).milliseconds)
                    homeVisible.first { it }
                    var picture = OnlineWallpapers.next(wallpaper, subreddit)
                    if (picture == null) picture = OnlineWallpapers.next(wallpaper, subreddit) // e.g. today's was portrait
                    if (picture != null && wallpapers.download(picture.url)) {
                        onlinePrefs.edit {
                            putLong(KEY_ONLINE_AT, System.currentTimeMillis())
                            putString(KEY_ONLINE_SOURCE, source)
                            putString(KEY_ONLINE_CAPTION, picture.caption)
                        }
                        _wallpaperCaption.value = picture.caption
                        onlineStamp.value = System.currentTimeMillis()
                    } else {
                        delay(5.minutes)
                    }
                }
            }
    }

    private suspend fun runGlances() {
        // Now Playing follows its switch; the others poll while Home is visible.
        viewModelScope.launch {
            combine(glances, homeVisible, controlCenterOpen) { g, visible, panel -> (g.nowPlaying && visible) || panel }.distinctUntilChanged().collect { on ->
                if (on) nowPlayingSource.start() else nowPlayingSource.stop()
            }
        }
        viewModelScope.launch {
            glances.map { it.connection }.distinctUntilChanged().collectLatest { on ->
                _connection.value = null
                if (!on) return@collectLatest
                while (true) {
                    homeVisible.first { it }
                    _connection.value = ConnectionSource.read(context)
                    delay(10.seconds)
                }
            }
        }
        viewModelScope.launch {
            glances.map { Triple(it.scores, it.league, it.team) }.distinctUntilChanged().collectLatest { (on, league, team) ->
                _games.value = emptyList()
                if (!on) return@collectLatest
                while (true) {
                    homeVisible.first { it }
                    val games = ScoresSource.games(league, team)
                    if (games != null) _games.value = games
                    delay(if (games?.any { it.live } == true) 1.minutes else 10.minutes)
                }
            }
        }
        viewModelScope.launch {
            glances.map { it.headlines to it.feedUrl }.distinctUntilChanged().collectLatest { (on, url) ->
                _headlines.value = emptyList()
                if (!on || url.isBlank()) return@collectLatest
                while (true) {
                    homeVisible.first { it }
                    val titles = HeadlinesSource.titles(url)
                    if (titles != null) _headlines.value = titles
                    delay(if (titles != null) 15.minutes else 3.minutes)
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                val now = System.currentTimeMillis()
                _dueReminder.value = glances.value.reminders.firstOrNull { it.at <= now && it.at > now - 2 * 3_600_000L }
                // Forget reminders that are long past.
                val stale = glances.value.reminders.filter { it.at < now - 24 * 3_600_000L }
                if (stale.isNotEmpty()) updateGlances { g -> g.copy(reminders = g.reminders - stale.toSet()) }
                delay(15.seconds)
            }
        }
    }

    fun setRows(rows: RowsPrefs) = viewModelScope.launch { store.setRows(rows) }

    fun setAmbient(prefs: AmbientPrefs) = viewModelScope.launch { store.setAmbient(prefs) }

    fun setRemoteShortcuts(list: List<RemoteShortcut>) = viewModelScope.launch { store.setRemoteShortcuts(list) }

    fun setStartup(prefs: StartupPrefs) = viewModelScope.launch { store.setStartup(prefs) }

    // ---- Save & Restore ----

    suspend fun exportSettings(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val json = store.exportJson()
            context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray()) } ?: error("Can't write")
            true
        }.getOrDefault(false)
    }

    /** Returns an error message, or null when the settings were restored. */
    suspend fun importSettings(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val json = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("Can't read the file")
            importSettingsJson(json)
        }.getOrElse { it.message ?: "That file couldn't be restored." }
    }

    /** Every setting as a backup, for Save & Restore with a phone. */
    suspend fun exportSettingsJson(): String = store.exportJson()

    /** Restores a backup; returns an error message, or null when it worked. */
    suspend fun importSettingsJson(json: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            store.importJson(json)
            // A backup from before the allowed-apps list gives its kids viewers one now.
            store.profiles.first().profiles.filter { it.kids }.forEach { startAllowList(it.id) }
            null
        }.getOrElse { if (it is org.json.JSONException) "That isn't a VelaShelf backup." else it.message ?: "That file couldn't be restored." }
    }

    // ---- Live TV ----

    val liveTvState: StateFlow<LiveTvState> = liveTv.state

    fun refreshChannels(rescan: Boolean = true) = liveTv.refresh(rescan)

    fun setStereoAudio(stereo: Boolean) = viewModelScope.launch { store.setStereoAudio(stereo) }

    fun setSoundOffset(ms: Int?) = viewModelScope.launch { store.setSoundOffset(ms) }

    fun acceptStreamsNotice() = viewModelScope.launch { store.acceptStreamsNotice() }

    fun toggleFavoriteChannel(channel: Channel) = viewModelScope.launch { store.toggleFavoriteChannel(channel.url) }

    fun markLiveTvOpened() = viewModelScope.launch {
        store.noteRecentApp(LauncherApp.LiveTv.id)
        if (!tvPrefs.value.liveTvOpened) store.setLiveTvOpened()
    }

    /** This viewer's recently watched channels, newest first: On Now leads with them. */
    val recentChannels: StateFlow<List<String>> = store.recentChannels.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var watchJob: Job? = null

    fun onChannelWatched(channel: Channel) {
        viewModelScope.launch { store.setLastChannel(channel.number, channel.name, channel.url) }
        // Counted as watched after a little while on it, so surfing past channels with ▲▼
        // doesn't fill the list with ones nobody watched.
        watchJob?.cancel()
        watchJob = viewModelScope.launch {
            delay(15_000)
            store.noteRecentChannel(channel.url)
        }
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

    fun addPlaylist(name: String, url: String, guide: String) = viewModelScope.launch {
        store.addPlaylist(com.example.velashelf.data.SavedPlaylist(name.trim(), url.trim(), guide.trim()))
        liveTv.refresh(rescan = false)
    }

    fun removePlaylist(url: String) = viewModelScope.launch {
        store.removePlaylist(url)
        liveTv.refresh(rescan = false)
    }

    fun editPlaylist(oldUrl: String, name: String, url: String, guide: String) = viewModelScope.launch {
        store.replacePlaylist(oldUrl, com.example.velashelf.data.SavedPlaylist(name.trim(), url.trim(), guide.trim()))
        liveTv.refresh(rescan = false)
    }

    fun editCustomStream(old: CustomStream, name: String, url: String) = viewModelScope.launch {
        store.replaceCustomStream(old, CustomStream(name.trim().ifEmpty { url.trim() }, url.trim()))
        liveTv.refresh(rescan = false)
    }

    override fun onCleared() {
        nowPlayingSource.stop()
    }

    /**
     * A kids viewer sees only their allowed apps, so everything else (including apps installed
     * later) counts as hidden for them; other viewers see all but what they hid.
     */
    private fun buildHomeState(apps: List<LauncherApp>, layout: LayoutPrefs, kids: Boolean, slots: Int): HomeState {
        val all = listOf(LauncherApp.LiveTv) + apps
        val hidden = if (kids) {
            val allowed = layout.allowed ?: setOf(LauncherApp.LiveTv.id)
            all.map { it.id }.filter { it !in allowed }.toSet()
        } else {
            layout.hidden
        }
        val byId = all.associateBy { it.id }
        val inFolders = layout.folders.flatMap { it.apps }.toSet()
        val folderTiles = layout.folders.mapNotNull { folder ->
            val members = folder.apps.mapNotNull { byId[it] }.filter { it.id !in hidden }
            if (members.isEmpty()) null else LauncherApp.folder(folder, members)
        }
        val tiles = all.filter { it.id !in inFolders } + folderTiles
        val tileById = tiles.associateBy { it.id }
        // One row's worth: favorites past that (from before the limit, or after switching to
        // bigger boxes) sit among the apps, and come back to the tray if it gets room again.
        val dock = layout.pinned.distinct().mapNotNull { tileById[it] }.filter { it.id !in hidden }.take(slots)
        val dockIds = dock.map { it.id }.toSet()
        val orderIndex = layout.order.withIndex().associate { (i, id) -> id to i }
        val grid = tiles
            .filter { it.id !in hidden && it.id !in dockIds }
            .sortedWith(compareBy<LauncherApp>({ orderIndex[it.id] ?: Int.MAX_VALUE }, { it.label.lowercase() }))
        return HomeState(loaded = true, dock = dock, grid = grid, all = all, hidden = hidden, folders = layout.folders, favoriteSlots = slots)
    }


    companion object {
        const val PROFILE_COLORS = 6
        private const val KEY_ONLINE_AT = "at"
        private const val KEY_ONLINE_SOURCE = "source"
        private const val KEY_ONLINE_CAPTION = "caption"
        private const val KEY_SESSION_START = "kids_session_start"
        private const val KEY_SESSION_BOOT = "kids_session_boot"

        /** The most one stretch of kids app time can count (see addKidsTime). */
        private const val MAX_SESSION_MS = 3 * 3_600_000L
    }
}
