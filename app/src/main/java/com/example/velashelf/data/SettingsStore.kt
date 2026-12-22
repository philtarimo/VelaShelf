package com.example.velashelf.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.launcherDataStore: DataStore<Preferences> by preferencesDataStore(name = "velashelf_prefs")

/**
 * DataStore-backed persistence for everything VelaShelf remembers.
 *
 * Home layout, look and rows belong to the active viewer: viewer 0 uses the original key names
 * (so existing installs keep their setup) and every other viewer's keys are prefixed "p<id>_".
 */
/** How many apps Jump Back In remembers. */
private const val MAX_RECENT_APPS = 8

/** How many watched channels On Now remembers. */
private const val MAX_RECENT_CHANNELS = 10

class SettingsStore internal constructor(private val store: DataStore<Preferences>) {

    constructor(context: Context) : this(context.applicationContext.launcherDataStore)

    private object Keys {
        // Per viewer (see scoped()).
        const val INITIALIZED = "layout_initialized"
        const val PINNED = "layout_pinned"
        const val ORDER = "layout_order"
        const val HIDDEN = "layout_hidden"
        const val ALLOWED = "layout_allowed"
        const val FOLDERS = "layout_folders"
        const val APPS_LAYOUT = "look_apps_layout"
        const val WALLPAPER = "look_wallpaper"
        const val PHOTO_STAMP = "look_photo_stamp"
        const val TILE_STYLE = "look_tile_style"
        const val ICON_SHAPE = "look_icon_shape"
        const val FOCUS_ZOOM = "look_focus_zoom"
        const val BOX_SIZE = "look_box_size"
        const val THEME_MODE = "look_theme"
        const val MATCH_WALLPAPER = "look_match_wallpaper"
        const val ICON_PACK = "look_icon_pack"
        const val VIDEO_URI = "look_video_uri"
        const val SUBREDDIT = "look_subreddit"
        const val ROTATE_MINUTES = "look_rotate_minutes"
        const val BLUR = "look_blur"
        const val DIM = "look_dim"
        const val HOME_CLOCK = "look_home_clock"
        const val TOP_BAR_POSITION = "look_top_bar_position"
        const val BACKDROP = "look_backdrop"
        const val WATCHLIST = "watchlist"
        const val CLICK_SOUNDS = "look_click_sounds"
        const val LARGER_TEXT = "look_larger_text"
        const val REDUCE_MOTION = "look_reduce_motion"
        const val BOLD_FOCUS = "look_bold_focus"
        const val ROWS_ORDER = "rows_order"
        const val ROWS_HIDDEN = "rows_hidden"
        const val SHELF_APP_SHOWS = "shelf_app_shows"
        const val SHELF_RECENTS = "shelf_recents"
        const val SHELF_POPULAR = "shelf_popular"
        // The apps this viewer opened last, newest first, comma-separated.
        const val RECENT_APPS = "recent_apps"
        // The channels this viewer watched last, newest first, one stream URL per line.
        const val RECENT_CHANNELS = "recent_channels"

        // Shared by everyone.
        val ACTIVE_PROFILE = intPreferencesKey("profile_active")
        val PROFILES = stringPreferencesKey("profiles")
        val STOCK_HOME = stringPreferencesKey("stock_home_package")

        val MANUAL_IPS = stringPreferencesKey("tv_manual_ips")
        val CUSTOM_STREAMS = stringPreferencesKey("tv_custom_streams")
        // Playlist addresses only, one per line, as every build has read them; names and guide
        // addresses live in their own keys ("address<TAB>value" lines), so going back to an older
        // build still finds working playlists.
        val PLAYLISTS = stringPreferencesKey("tv_playlists")
        val PLAYLIST_NAMES = stringPreferencesKey("tv_playlist_names")
        val PLAYLIST_GUIDES = stringPreferencesKey("tv_playlist_guides")
        val LAST_URL = stringPreferencesKey("tv_last_url")
        val LAST_NAME = stringPreferencesKey("tv_last_name")
        val LAST_NUMBER = stringPreferencesKey("tv_last_number")
        val TV_OPENED = booleanPreferencesKey("tv_opened")
        val FAV_CHANNELS = stringSetPreferencesKey("tv_favorite_channels")
        val STEREO_AUDIO = booleanPreferencesKey("tv_stereo_audio")
        val SOUND_OFFSET = intPreferencesKey("tv_sound_offset_ms")
        val STREAMS_NOTICE = booleanPreferencesKey("tv_streams_notice")

        val WEATHER_PLACE = stringPreferencesKey("weather_place")
        val WEATHER_LAT = doublePreferencesKey("weather_lat")
        val WEATHER_LON = doublePreferencesKey("weather_lon")
        val WEATHER_F = booleanPreferencesKey("weather_fahrenheit")
        val WEATHER_OFFERED = booleanPreferencesKey("weather_offered")
        val SETUP_DONE = booleanPreferencesKey("setup_done")

        val PARENT_PIN = stringPreferencesKey("family_pin")
        val LOCKED_APPS = stringSetPreferencesKey("family_locked_apps")
        val LOCK_SETTINGS = booleanPreferencesKey("family_lock_settings")
        val DAILY_LIMIT = intPreferencesKey("family_daily_limit")
        val BEDTIME_START = intPreferencesKey("family_bedtime_start")
        val BEDTIME_END = intPreferencesKey("family_bedtime_end")
        val USAGE_DAY = stringPreferencesKey("family_usage_day")
        val USAGE_MS = longPreferencesKey("family_usage_ms")

        val GLANCE_NOW_PLAYING = booleanPreferencesKey("glance_now_playing")
        val GLANCE_CONNECTION = booleanPreferencesKey("glance_connection")
        val GLANCE_SCORES = booleanPreferencesKey("glance_scores")
        val GLANCE_LEAGUE = stringPreferencesKey("glance_league")
        val GLANCE_TEAM = stringPreferencesKey("glance_team")
        val GLANCE_HEADLINES = booleanPreferencesKey("glance_headlines")
        val GLANCE_FEED = stringPreferencesKey("glance_feed")
        val REMINDERS = stringPreferencesKey("glance_reminders")

        val IDLE_FADE = intPreferencesKey("ambient_idle_fade")
        val AMBIENT_CLOCK = booleanPreferencesKey("ambient_clock")
        val AMBIENT_WEATHER = booleanPreferencesKey("ambient_weather")
        val AMBIENT_NOW_PLAYING = booleanPreferencesKey("ambient_now_playing")
        const val AMBIENT_STYLE = "ambient_style"
        const val GALLERY_SOURCE = "gallery_source"
        const val GALLERY_FRAME = "gallery_frame"
        // Set once the viewer has seen the frame choice since "Your TV's Frame" became the default.
        val GALLERY_FRAME_CHOSEN = booleanPreferencesKey("gallery_frame_chosen")
        val GALLERY_MAT = booleanPreferencesKey("gallery_mat")
        val GALLERY_CAPTION = booleanPreferencesKey("gallery_caption")
        const val AMBIENT_BRIGHTNESS = "ambient_brightness"
        const val AMBIENT_DIM_LEVEL = "ambient_dim_level"

        val REMOTE_SHORTCUTS = stringPreferencesKey("remote_shortcuts")
        val STARTUP_APP = stringPreferencesKey("startup_app")
        val STARTUP_ON_WAKE = booleanPreferencesKey("startup_on_wake")
        val STARTUP_BOOT = intPreferencesKey("startup_last_boot")
    }

    private val data: Flow<Preferences> = store.data.catch { e ->
        android.util.Log.w("SettingsStore", "settings unreadable", e)
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    // ---- Per-viewer key helpers ----

    private fun Preferences.pid(): Int = this[Keys.ACTIVE_PROFILE] ?: 0
    private fun scoped(name: String, pid: Int) = if (pid == 0) name else "p${pid}_$name"
    private fun Preferences.str(name: String) = this[stringPreferencesKey(scoped(name, pid()))]
    private fun Preferences.bool(name: String) = this[booleanPreferencesKey(scoped(name, pid()))]
    private fun Preferences.long(name: String) = this[longPreferencesKey(scoped(name, pid()))]
    private fun Preferences.int(name: String) = this[intPreferencesKey(scoped(name, pid()))]
    private fun Preferences.strSet(name: String) = this[stringSetPreferencesKey(scoped(name, pid()))]
    private fun MutablePreferences.putStr(name: String, value: String?) {
        val key = stringPreferencesKey(scoped(name, pid()))
        if (value == null) remove(key) else this[key] = value
    }
    private fun MutablePreferences.putBool(name: String, value: Boolean) {
        this[booleanPreferencesKey(scoped(name, pid()))] = value
    }
    private fun MutablePreferences.putLong(name: String, value: Long) {
        this[longPreferencesKey(scoped(name, pid()))] = value
    }
    private fun MutablePreferences.putInt(name: String, value: Int) {
        this[intPreferencesKey(scoped(name, pid()))] = value
    }
    private fun MutablePreferences.putStrSet(name: String, value: Set<String>) {
        this[stringSetPreferencesKey(scoped(name, pid()))] = value
    }

    private suspend fun editViewer(block: MutablePreferences.() -> Unit) = store.edit { it.block() }

    private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
        enumValues<T>().firstOrNull { it.name == this } ?: default

    // ---- Layout ----

    val layout: Flow<LayoutPrefs> = data.map { p ->
        LayoutPrefs(
            initialized = p.bool(Keys.INITIALIZED) ?: false,
            pinned = p.str(Keys.PINNED).toList(),
            order = p.str(Keys.ORDER).toList(),
            hidden = p.strSet(Keys.HIDDEN) ?: emptySet(),
            allowed = p.strSet(Keys.ALLOWED),
            folders = p.str(Keys.FOLDERS).toList().mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 2) return@mapNotNull null
                Folder(parts[0], parts[1], parts.getOrNull(2)?.split(',')?.filter { it.isNotBlank() }.orEmpty())
            },
        )
    }.distinctUntilChanged()

    suspend fun initializeLayoutIfNeeded() = editViewer {
        if (bool(Keys.INITIALIZED) != true) {
            putStr(Keys.PINNED, listOf(LIVE_TV_ID).encode())
            putBool(Keys.INITIALIZED, true)
        }
    }

    suspend fun setPinned(ids: List<String>) = editViewer { putStr(Keys.PINNED, ids.encode()) }

    suspend fun setOrder(ids: List<String>) = editViewer { putStr(Keys.ORDER, ids.encode()) }

    suspend fun setHidden(id: String, hidden: Boolean) = editViewer {
        val current = strSet(Keys.HIDDEN) ?: emptySet()
        putStrSet(Keys.HIDDEN, if (hidden) current + id else current - id)
    }

    /** Adds [id] to, or removes it from, the active kids viewer's allowed apps. */
    suspend fun setAllowed(id: String, allowed: Boolean) = editViewer {
        val current = strSet(Keys.ALLOWED) ?: setOf(LIVE_TV_ID)
        putStrSet(Keys.ALLOWED, if (allowed) current + id else current - id)
    }

    /**
     * Gives kids viewer [profileId] an allowed-apps list the first time they become kids. If a
     * parent had already hidden apps for them, the apps still showing are kept; otherwise they
     * start with Live TV only and a parent adds the rest in Add / Manage Apps.
     */
    suspend fun startKidsAllowList(profileId: Int, installedIds: Set<String>) = store.edit { p ->
        val key = stringSetPreferencesKey(scoped(Keys.ALLOWED, profileId))
        if (p[key] != null) return@edit
        val hidden = p[stringSetPreferencesKey(scoped(Keys.HIDDEN, profileId))].orEmpty()
        p[key] = if (hidden.isEmpty()) setOf(LIVE_TV_ID) else (installedIds + LIVE_TV_ID) - hidden
    }

    suspend fun setFolders(folders: List<Folder>) = editViewer {
        putStr(
            Keys.FOLDERS,
            folders.map { "${it.id}\t${it.name.clean()}\t${it.apps.joinToString(",")}" }.encode(),
        )
    }

    suspend fun resetLayout() = editViewer {
        putStr(Keys.ORDER, null)
        remove(stringSetPreferencesKey(scoped(Keys.HIDDEN, pid())))
        // A kids viewer goes back to Live TV only.
        if (strSet(Keys.ALLOWED) != null) putStrSet(Keys.ALLOWED, setOf(LIVE_TV_ID))
        putStr(Keys.FOLDERS, null)
        putStr(Keys.PINNED, listOf(LIVE_TV_ID).encode())
        putBool(Keys.INITIALIZED, true)
    }

    // ---- Look ----

    val appearance: Flow<AppearancePrefs> = data.map { p -> appearanceOf(p) }.distinctUntilChanged()

    private fun appearanceOf(p: Preferences) = AppearancePrefs(
            appsLayout = p.str(Keys.APPS_LAYOUT).toEnum(AppsLayout.GRID),
            wallpaper = p.str(Keys.WALLPAPER).toEnum(Wallpaper.MIDNIGHT),
            photoStamp = p.long(Keys.PHOTO_STAMP) ?: 0L,
            tileStyle = p.str(Keys.TILE_STYLE).toEnum(TileStyle.COLOUR),
            iconShape = p.str(Keys.ICON_SHAPE).toEnum(IconShape.ROUNDED),
            focusZoom = p.str(Keys.FOCUS_ZOOM).toEnum(FocusZoom.STANDARD),
            boxSize = p.str(Keys.BOX_SIZE).toEnum(BoxSize.MEDIUM),
            themeMode = p.str(Keys.THEME_MODE).toEnum(ThemeMode.NIGHT),
            matchWallpaper = p.bool(Keys.MATCH_WALLPAPER) ?: true,
            iconPack = p.str(Keys.ICON_PACK),
            videoUri = p.str(Keys.VIDEO_URI),
            subreddit = p.str(Keys.SUBREDDIT) ?: "EarthPorn",
            rotateMinutes = p.int(Keys.ROTATE_MINUTES) ?: 60,
            blur = p.int(Keys.BLUR) ?: 0,
            dim = p.int(Keys.DIM) ?: 45,
            homeClock = p.str(Keys.HOME_CLOCK).toEnum(HomeClock.CORNER),
            topBarPosition = p.str(Keys.TOP_BAR_POSITION).toEnum(TopBarPosition.RIGHT),
            backdrop = p.str(Keys.BACKDROP).toEnum(BackdropMode.EVERYTHING),
            clickSounds = p.bool(Keys.CLICK_SOUNDS) ?: false,
            largerText = p.bool(Keys.LARGER_TEXT) ?: false,
            reduceMotion = p.bool(Keys.REDUCE_MOTION) ?: false,
            boldFocus = p.bool(Keys.BOLD_FOCUS) ?: false,
        )

    /**
     * Reads, changes and writes the look in one transaction, so two quick changes can't overwrite
     * each other and a viewer switch in between can't land one viewer's look on another.
     */
    suspend fun updateAppearance(transform: (AppearancePrefs) -> AppearancePrefs) {
        editViewer {
            val new = transform(appearanceOf(this))
            putStr(Keys.APPS_LAYOUT, new.appsLayout.name)
            putStr(Keys.WALLPAPER, new.wallpaper.name)
            putLong(Keys.PHOTO_STAMP, new.photoStamp)
            putStr(Keys.TILE_STYLE, new.tileStyle.name)
            putStr(Keys.ICON_SHAPE, new.iconShape.name)
            putStr(Keys.FOCUS_ZOOM, new.focusZoom.name)
            putStr(Keys.BOX_SIZE, new.boxSize.name)
            putStr(Keys.THEME_MODE, new.themeMode.name)
            putBool(Keys.MATCH_WALLPAPER, new.matchWallpaper)
            putStr(Keys.ICON_PACK, new.iconPack)
            putStr(Keys.VIDEO_URI, new.videoUri)
            putStr(Keys.SUBREDDIT, new.subreddit.clean())
            putInt(Keys.ROTATE_MINUTES, new.rotateMinutes)
            putInt(Keys.BLUR, new.blur)
            putInt(Keys.DIM, new.dim)
            putStr(Keys.HOME_CLOCK, new.homeClock.name)
            putStr(Keys.TOP_BAR_POSITION, new.topBarPosition.name)
            putStr(Keys.BACKDROP, new.backdrop.name)
            putBool(Keys.CLICK_SOUNDS, new.clickSounds)
            putBool(Keys.LARGER_TEXT, new.largerText)
            putBool(Keys.REDUCE_MOTION, new.reduceMotion)
            putBool(Keys.BOLD_FOCUS, new.boldFocus)
        }
    }

    // ---- Watchlist (per viewer) ----

    val watchlist: Flow<List<WatchItem>> = data.map { p -> p.str(Keys.WATCHLIST).toList().mapNotNull(::watchItemOf) }.distinctUntilChanged()

    /** Changes this viewer's watchlist in one transaction; newest first, at most 200 titles. */
    suspend fun updateWatchlist(transform: (List<WatchItem>) -> List<WatchItem>) = editViewer {
        val now = str(Keys.WATCHLIST).toList().mapNotNull(::watchItemOf)
        putStr(Keys.WATCHLIST, transform(now).take(200).map(::watchLine).encode())
    }

    private fun watchLine(w: WatchItem): String = with(w.title) {
        listOf(
            if (series) "tv" else "movie", tmdbId.toString(), name, year.orEmpty(), backdrop.orEmpty(), poster.orEmpty(),
            w.packages.joinToString(","), w.added.toString(), overview.orEmpty().take(600),
        ).joinToString("\t") { it.clean() }
    }

    private fun watchItemOf(line: String): WatchItem? {
        val f = line.split('\t')
        if (f.size < 9) return null
        val title = Title(
            tmdbId = f[1].toLongOrNull() ?: return null,
            series = f[0] == "tv",
            name = f[2].ifBlank { return null },
            year = f[3].ifBlank { null },
            overview = f[8].ifBlank { null },
            backdrop = f[4].ifBlank { null },
            poster = f[5].ifBlank { null },
        )
        return WatchItem(title, f[6].split(',').filter { it.isNotBlank() }.toSet(), f[7].toLongOrNull() ?: 0L)
    }

    // ---- Home rows ----

    val rows: Flow<RowsPrefs> = data.map { p ->
        val saved = p.str(Keys.ROWS_ORDER)?.split(',')?.mapNotNull { name -> HomeRow.entries.firstOrNull { it.name == name } }
        // Rows added in later versions go to the end of a saved order.
        val order = saved?.let { it + HomeRow.entries.filter { row -> row !in it } } ?: DEFAULT_ROW_ORDER
        RowsPrefs(
            order = order.distinct(),
            hidden = p.str(Keys.ROWS_HIDDEN)?.split(',')?.mapNotNull { name ->
                HomeRow.entries.firstOrNull { it.name == name }
            }?.toSet().orEmpty(),
            appShows = p.bool(Keys.SHELF_APP_SHOWS) ?: true,
            recentApps = p.bool(Keys.SHELF_RECENTS) ?: true,
            popularOn = p.bool(Keys.SHELF_POPULAR) ?: true,
        )
    }.distinctUntilChanged()

    suspend fun setRows(rows: RowsPrefs) = editViewer {
        putStr(Keys.ROWS_ORDER, rows.order.joinToString(",") { it.name })
        putStr(Keys.ROWS_HIDDEN, rows.hidden.joinToString(",") { it.name })
        putBool(Keys.SHELF_APP_SHOWS, rows.appShows)
        putBool(Keys.SHELF_RECENTS, rows.recentApps)
        putBool(Keys.SHELF_POPULAR, rows.popularOn)
        // Turning Jump Back In off forgets what was opened, so it isn't there when it's turned back on.
        if (!rows.recentApps) putStr(Keys.RECENT_APPS, null)
    }

    /** The ids of the apps this viewer opened last, newest first (Jump Back In). */
    val recentApps: Flow<List<String>> = data.map { p ->
        p.str(Keys.RECENT_APPS)?.split(',')?.filter { it.isNotBlank() }.orEmpty()
    }.distinctUntilChanged()

    /** Puts [appId] at the front of this viewer's recent apps, unless Jump Back In is off. */
    suspend fun noteRecentApp(appId: String) = editViewer {
        if (bool(Keys.SHELF_RECENTS) == false) return@editViewer
        val now = str(Keys.RECENT_APPS)?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        putStr(Keys.RECENT_APPS, (listOf(appId) + (now - appId)).take(MAX_RECENT_APPS).joinToString(","))
    }

    suspend fun forgetRecentApps() = editViewer { putStr(Keys.RECENT_APPS, null) }

    /** The stream URLs of the channels this viewer watched last, newest first (On Now leads with them). */
    val recentChannels: Flow<List<String>> = data.map { p ->
        p.str(Keys.RECENT_CHANNELS)?.lines()?.filter { it.isNotBlank() }.orEmpty()
    }.distinctUntilChanged()

    suspend fun noteRecentChannel(url: String) = editViewer {
        val now = str(Keys.RECENT_CHANNELS)?.lines()?.filter { it.isNotBlank() }.orEmpty()
        putStr(Keys.RECENT_CHANNELS, (listOf(url) + (now - url)).take(MAX_RECENT_CHANNELS).joinToString("\n"))
    }

    // ---- Viewers ----

    val profiles: Flow<ProfilesState> = data.map { p ->
        val profiles = profilesOf(p)
        ProfilesState(profiles, p.pid().takeIf { id -> profiles.any { it.id == id } } ?: 0)
    }.distinctUntilChanged()

    private fun profilesOf(p: Preferences): List<Profile> {
        val list = p[Keys.PROFILES].toList().mapNotNull { line ->
            val parts = line.split('\t')
            val id = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            Profile(id, parts.getOrNull(1).orEmpty().ifBlank { "Viewer" }, parts.getOrNull(2)?.toIntOrNull() ?: 0, parts.getOrNull(3) == "1")
        }
        val profiles = if (list.none { it.id == 0 }) listOf(DEFAULT_PROFILE) + list else list
        return profiles.distinctBy { it.id }.sortedBy { it.id }
    }

    /**
     * Changes the viewer list in one transaction: [transform] gets the list as saved right now,
     * so two quick edits (or an edit right after a delete) can't undo each other.
     */
    suspend fun updateProfiles(transform: (List<Profile>) -> List<Profile>) = store.edit { p ->
        val profiles = transform(profilesOf(p)).distinctBy { it.id }
        p[Keys.PROFILES] = profiles.map { "${it.id}\t${it.name.clean()}\t${it.color}\t${if (it.kids) 1 else 0}" }.encode()
        if (profiles.none { it.id == p.pid() }) p[Keys.ACTIVE_PROFILE] = 0
    }

    suspend fun setActiveProfile(id: Int) = store.edit { it[Keys.ACTIVE_PROFILE] = id }

    /** Removes a viewer and everything saved under it. */
    suspend fun deleteProfile(id: Int) = store.edit { p ->
        if (id == 0) return@edit
        val prefix = "p${id}_"
        @Suppress("UNCHECKED_CAST")
        p.asMap().keys.filter { it.name.startsWith(prefix) }.forEach { p.remove(it as Preferences.Key<Any>) }
        p[Keys.PROFILES] = p[Keys.PROFILES].toList().filter { it.substringBefore('\t') != id.toString() }.encode()
        if (p.pid() == id) p[Keys.ACTIVE_PROFILE] = 0
    }

    // ---- Family ----

    val family: Flow<FamilyPrefs> = data.map { p ->
        FamilyPrefs(
            parentPin = p[Keys.PARENT_PIN],
            lockedApps = p[Keys.LOCKED_APPS] ?: emptySet(),
            lockSettings = p[Keys.LOCK_SETTINGS] ?: false,
            dailyLimitMinutes = p[Keys.DAILY_LIMIT] ?: 0,
            bedtimeStart = p[Keys.BEDTIME_START] ?: -1,
            bedtimeEnd = p[Keys.BEDTIME_END] ?: -1,
            usageDay = p[Keys.USAGE_DAY].orEmpty(),
            usageMs = p[Keys.USAGE_MS] ?: 0L,
        )
    }.distinctUntilChanged()

    suspend fun updateFamily(transform: (FamilyPrefs) -> FamilyPrefs) = store.edit { p ->
        val old = FamilyPrefs(
            parentPin = p[Keys.PARENT_PIN],
            lockedApps = p[Keys.LOCKED_APPS] ?: emptySet(),
            lockSettings = p[Keys.LOCK_SETTINGS] ?: false,
            dailyLimitMinutes = p[Keys.DAILY_LIMIT] ?: 0,
            bedtimeStart = p[Keys.BEDTIME_START] ?: -1,
            bedtimeEnd = p[Keys.BEDTIME_END] ?: -1,
            usageDay = p[Keys.USAGE_DAY].orEmpty(),
            usageMs = p[Keys.USAGE_MS] ?: 0L,
        )
        val new = transform(old)
        if (new.parentPin == null) p.remove(Keys.PARENT_PIN) else p[Keys.PARENT_PIN] = new.parentPin
        p[Keys.LOCKED_APPS] = new.lockedApps
        p[Keys.LOCK_SETTINGS] = new.lockSettings
        p[Keys.DAILY_LIMIT] = new.dailyLimitMinutes
        p[Keys.BEDTIME_START] = new.bedtimeStart
        p[Keys.BEDTIME_END] = new.bedtimeEnd
        p[Keys.USAGE_DAY] = new.usageDay
        p[Keys.USAGE_MS] = new.usageMs
    }

    // ---- Glances ----

    val glances: Flow<GlancePrefs> = data.map { p -> glancesOf(p) }.distinctUntilChanged()

    private fun glancesOf(p: Preferences) = GlancePrefs(
            nowPlaying = p[Keys.GLANCE_NOW_PLAYING] ?: false,
            connection = p[Keys.GLANCE_CONNECTION] ?: false,
            scores = p[Keys.GLANCE_SCORES] ?: false,
            league = p[Keys.GLANCE_LEAGUE] ?: "nba",
            team = p[Keys.GLANCE_TEAM].orEmpty(),
            headlines = p[Keys.GLANCE_HEADLINES] ?: false,
            feedUrl = p[Keys.GLANCE_FEED].orEmpty(),
            reminders = p[Keys.REMINDERS].toList().mapNotNull { line ->
                val parts = line.split('\t', limit = 3)
                val id = parts.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
                val at = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
                Reminder(id, parts.getOrNull(2).orEmpty(), at)
            }.sortedBy { it.at },
        )

    /** Reads, changes and writes in one transaction so concurrent edits can't undo each other. */
    suspend fun updateGlances(transform: (GlancePrefs) -> GlancePrefs) {
        store.edit { p ->
            val new = transform(glancesOf(p))
            p[Keys.GLANCE_NOW_PLAYING] = new.nowPlaying
            p[Keys.GLANCE_CONNECTION] = new.connection
            p[Keys.GLANCE_SCORES] = new.scores
            p[Keys.GLANCE_LEAGUE] = new.league
            p[Keys.GLANCE_TEAM] = new.team.clean()
            p[Keys.GLANCE_HEADLINES] = new.headlines
            p[Keys.GLANCE_FEED] = new.feedUrl.clean()
            p[Keys.REMINDERS] = new.reminders.map { "${it.id}\t${it.at}\t${it.text.clean()}" }.encode()
        }
    }

    // ---- Ambient ----

    val ambient: Flow<AmbientPrefs> = data.map { p ->
        AmbientPrefs(
            idleFadeSeconds = p[Keys.IDLE_FADE] ?: 0,
            showClock = p[Keys.AMBIENT_CLOCK] ?: true,
            showWeather = p[Keys.AMBIENT_WEATHER] ?: true,
            style = p[stringPreferencesKey(Keys.AMBIENT_STYLE)].toEnum(AmbientStyle.GALLERY),
            gallerySource = p[stringPreferencesKey(Keys.GALLERY_SOURCE)].toEnum(GallerySource.MUSEUM),
            // A frame saved before "Your TV's Frame" existed (the old Black default) gives way to it once.
            frame = if (p[Keys.GALLERY_FRAME_CHOSEN] == true) p[stringPreferencesKey(Keys.GALLERY_FRAME)].toEnum(FrameStyle.TV) else FrameStyle.TV,
            mat = p[Keys.GALLERY_MAT] ?: false,
            caption = p[Keys.GALLERY_CAPTION] ?: true,
            brightness = p[stringPreferencesKey(Keys.AMBIENT_BRIGHTNESS)].toEnum(ScreensaverBrightness.DIM),
            dimLevel = p[stringPreferencesKey(Keys.AMBIENT_DIM_LEVEL)].toEnum(DimLevel.MEDIUM),
            showNowPlaying = p[Keys.AMBIENT_NOW_PLAYING] ?: false,
        )
    }.distinctUntilChanged()

    suspend fun setAmbient(prefs: AmbientPrefs) = store.edit { p ->
        p[Keys.IDLE_FADE] = prefs.idleFadeSeconds
        p[Keys.AMBIENT_CLOCK] = prefs.showClock
        p[Keys.AMBIENT_WEATHER] = prefs.showWeather
        p[stringPreferencesKey(Keys.AMBIENT_STYLE)] = prefs.style.name
        p[stringPreferencesKey(Keys.GALLERY_SOURCE)] = prefs.gallerySource.name
        p[stringPreferencesKey(Keys.GALLERY_FRAME)] = prefs.frame.name
        p[Keys.GALLERY_FRAME_CHOSEN] = true
        p[Keys.GALLERY_MAT] = prefs.mat
        p[Keys.GALLERY_CAPTION] = prefs.caption
        p[stringPreferencesKey(Keys.AMBIENT_BRIGHTNESS)] = prefs.brightness.name
        p[stringPreferencesKey(Keys.AMBIENT_DIM_LEVEL)] = prefs.dimLevel.name
        p[Keys.AMBIENT_NOW_PLAYING] = prefs.showNowPlaying
    }

    // ---- Remote shortcuts ----

    val remoteShortcuts: Flow<List<RemoteShortcut>> = data.map { p ->
        p[Keys.REMOTE_SHORTCUTS].toList().mapNotNull { line ->
            val parts = line.split('\t')
            val code = parts.getOrNull(0)?.toIntOrNull() ?: return@mapNotNull null
            val action = RemoteAction.entries.firstOrNull { it.name == parts.getOrNull(1) } ?: return@mapNotNull null
            RemoteShortcut(code, action, parts.getOrNull(2)?.ifBlank { null })
        }
    }.distinctUntilChanged()

    suspend fun setRemoteShortcuts(list: List<RemoteShortcut>) = store.edit { p ->
        p[Keys.REMOTE_SHORTCUTS] = list.distinctBy { it.keyCode }
            .map { "${it.keyCode}\t${it.action.name}\t${it.target.orEmpty()}" }.encode()
    }

    // ---- Start-up app ----

    val startup: Flow<StartupPrefs> = data.map { p ->
        StartupPrefs(app = p[Keys.STARTUP_APP], onWake = p[Keys.STARTUP_ON_WAKE] ?: false)
    }.distinctUntilChanged()

    suspend fun setStartup(prefs: StartupPrefs) = store.edit { p ->
        if (prefs.app == null) p.remove(Keys.STARTUP_APP) else p[Keys.STARTUP_APP] = prefs.app
        p[Keys.STARTUP_ON_WAKE] = prefs.onWake
    }

    /** Records [bootCount]; returns true the first time it's seen (i.e. once per boot). */
    suspend fun markBootHandled(bootCount: Int): Boolean {
        var first = false
        store.edit { p ->
            first = p[Keys.STARTUP_BOOT] != bootCount
            p[Keys.STARTUP_BOOT] = bootCount
        }
        return first
    }

    // ---- Stock launcher ----

    /** Every viewer's video wallpaper (each viewer has their own look). */
    suspend fun allVideoUris(): Set<String> = data.first().asMap()
        .filterKeys { it.name == Keys.VIDEO_URI || it.name.endsWith("_${Keys.VIDEO_URI}") }
        .values.mapNotNull { it as? String }.toSet()

    suspend fun stockHomePackage(): String? = data.first()[Keys.STOCK_HOME]

    suspend fun setStockHomePackage(packageName: String) = store.edit { it[Keys.STOCK_HOME] = packageName }

    // ---- Live TV ----

    val tv: Flow<TvPrefs> = data.map { p ->
        TvPrefs(
            manualIps = p[Keys.MANUAL_IPS].toList(),
            // distinct: a stream saved twice would give the settings list two rows with one key.
            customStreams = p[Keys.CUSTOM_STREAMS].toList().distinct().mapNotNull { line ->
                val parts = line.split('\t', limit = 2)
                if (parts.size == 2) CustomStream(parts[0], parts[1]) else null
            },
            playlists = readPlaylists(p),
            lastChannelUrl = p[Keys.LAST_URL],
            lastChannelName = p[Keys.LAST_NAME],
            lastChannelNumber = p[Keys.LAST_NUMBER],
            liveTvOpened = p[Keys.TV_OPENED] ?: false,
            favoriteChannels = p[Keys.FAV_CHANNELS] ?: emptySet(),
            stereoAudio = p[Keys.STEREO_AUDIO] ?: false,
            // 0 is Automatic, including one saved by builds before Automatic existed.
            soundOffsetMs = p[Keys.SOUND_OFFSET]?.takeIf { it != 0 }?.coerceIn(-SOUND_OFFSET_LIMIT_MS, SOUND_OFFSET_LIMIT_MS),
            streamsNoticeAccepted = p[Keys.STREAMS_NOTICE] ?: false,
        )
    }.distinctUntilChanged()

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

    private fun Preferences.byAddress(key: Preferences.Key<String>): Map<String, String> =
        this[key].toList().mapNotNull { line ->
            val parts = line.split('\t', limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()

    private fun readPlaylists(p: Preferences): List<SavedPlaylist> {
        val names = p.byAddress(Keys.PLAYLIST_NAMES)
        val guides = p.byAddress(Keys.PLAYLIST_GUIDES)
        return p[Keys.PLAYLISTS].toList().map { line ->
            // A test build briefly kept "name<TAB>address<TAB>guide" in the list itself.
            val parts = line.split('\t', limit = 3)
            val url = if (parts.size >= 2) parts[1] else line
            SavedPlaylist(
                name = names[url] ?: parts.getOrNull(0)?.takeIf { parts.size >= 2 }.orEmpty(),
                url = url,
                guide = guides[url] ?: parts.getOrNull(2).orEmpty(),
            )
        }.distinctBy { it.url }
    }

    /** Rewrites the playlists: addresses in their list, names and guide addresses beside it. */
    private suspend fun editPlaylists(transform: (List<SavedPlaylist>) -> List<SavedPlaylist>) = store.edit { p ->
        val playlists = transform(readPlaylists(p)).map { SavedPlaylist(it.name.clean(), it.url.clean(), it.guide.clean()) }
            .distinctBy { it.url }
        fun put(key: Preferences.Key<String>, lines: List<String>) {
            if (lines.isEmpty()) p.remove(key) else p[key] = lines.encode()
        }
        put(Keys.PLAYLISTS, playlists.map { it.url })
        put(Keys.PLAYLIST_NAMES, playlists.filter { it.name.isNotBlank() }.map { "${it.url}\t${it.name}" })
        put(Keys.PLAYLIST_GUIDES, playlists.filter { it.guide.isNotBlank() }.map { "${it.url}\t${it.guide}" })
    }

    /** Adds a playlist; one already saved at [SavedPlaylist.url] isn't added twice. */
    suspend fun addPlaylist(playlist: SavedPlaylist) = editPlaylists { list ->
        if (list.any { it.url == playlist.url.clean() }) list else list + playlist
    }

    suspend fun removePlaylist(url: String) = editPlaylists { list -> list.filter { it.url != url } }

    /**
     * Changes the playlist saved at [oldUrl] (name, address and guide) in place, keeping its spot
     * in the list. Refused (false) when another playlist already has the new address.
     */
    suspend fun replacePlaylist(oldUrl: String, new: SavedPlaylist): Boolean {
        var done = false
        editPlaylists { list ->
            if (list.any { it.url != oldUrl && it.url == new.url.clean() }) return@editPlaylists list
            done = true
            list.map { if (it.url == oldUrl) new else it }
        }
        return done
    }

    /** Changes a saved stream's name and address in place, keeping its spot in the list. */
    suspend fun replaceCustomStream(old: CustomStream, new: CustomStream) = editList(Keys.CUSTOM_STREAMS) { list ->
        val oldLine = "${old.name.clean()}\t${old.url.clean()}"
        val newLine = "${new.name.clean()}\t${new.url.clean()}"
        list.map { if (it == oldLine) newLine else it }.distinct()
    }

    suspend fun setLastChannel(number: String, name: String, url: String) = store.edit { p ->
        p[Keys.LAST_URL] = url
        p[Keys.LAST_NAME] = name
        p[Keys.LAST_NUMBER] = number
    }

    suspend fun setStereoAudio(stereo: Boolean) = store.edit { it[Keys.STEREO_AUDIO] = stereo }

    /** Null or 0 goes back to Automatic: no adjustment means the TV's own hardware keeps them together. */
    suspend fun setSoundOffset(ms: Int?) = store.edit {
        if (ms == null || ms == 0) it.remove(Keys.SOUND_OFFSET) else it[Keys.SOUND_OFFSET] = ms.coerceIn(-SOUND_OFFSET_LIMIT_MS, SOUND_OFFSET_LIMIT_MS)
    }

    suspend fun toggleFavoriteChannel(url: String) = store.edit { p ->
        val current = p[Keys.FAV_CHANNELS] ?: emptySet()
        p[Keys.FAV_CHANNELS] = if (url in current) current - url else current + url
    }

    suspend fun setLiveTvOpened() = store.edit { it[Keys.TV_OPENED] = true }

    suspend fun acceptStreamsNotice() = store.edit { it[Keys.STREAMS_NOTICE] = true }

    // ---- Weather ----

    val weather: Flow<WeatherPrefs> = data.map { p ->
        WeatherPrefs(
            place = p[Keys.WEATHER_PLACE],
            lat = p[Keys.WEATHER_LAT] ?: 0.0,
            lon = p[Keys.WEATHER_LON] ?: 0.0,
            fahrenheit = p[Keys.WEATHER_F] ?: defaultFahrenheit(),
            offered = p[Keys.WEATHER_OFFERED] ?: false,
        )
    }.distinctUntilChanged()

    suspend fun markWeatherOffered() = store.edit { it[Keys.WEATHER_OFFERED] = true }

    /** Whether the first-run setup was finished or skipped. */
    suspend fun setupDone(): Boolean = data.first()[Keys.SETUP_DONE] ?: false

    suspend fun markSetupDone() = store.edit { it[Keys.SETUP_DONE] = true }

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

    // ---- Save & Restore ----

    /**
     * Settings that belong to this TV rather than to its setup, so backups never carry them and a
     * restore keeps this TV's own: the parent PIN (a four-digit PIN can't be protected in a file
     * that may end up on a USB stick), the boot counter that makes the start-up app open once per
     * boot (another TV's count would make it open mid-session), and the stock launcher's package.
     */
    private val deviceOnlyKeys: Set<String>
        get() = setOf(Keys.PARENT_PIN.name, Keys.STARTUP_BOOT.name, Keys.STOCK_HOME.name)

    /** Every saved setting except [deviceOnlyKeys] as JSON: {"key": {"t": type, "v": value}}. */
    suspend fun exportJson(): String {
        val root = JSONObject()
        val prefs = JSONObject()
        for ((key, value) in data.first().asMap()) {
            if (key.name in deviceOnlyKeys) continue
            val entry = JSONObject()
            when (value) {
                is String -> entry.put("t", "s").put("v", value)
                is Boolean -> entry.put("t", "b").put("v", value)
                is Int -> entry.put("t", "i").put("v", value)
                is Long -> entry.put("t", "l").put("v", value)
                is Float -> entry.put("t", "f").put("v", value.toDouble())
                is Double -> entry.put("t", "d").put("v", value)
                is Set<*> -> entry.put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
                else -> continue
            }
            prefs.put(key.name, entry)
        }
        root.put("app", "VelaShelf").put("version", 1).put("prefs", prefs)
        return root.toString(2)
    }

    /**
     * Replaces every setting with those in [json], except [deviceOnlyKeys], which keep this TV's
     * values. Throws if it isn't a VelaShelf backup.
     */
    suspend fun importJson(json: String) {
        val root = JSONObject(json)
        require(root.optString("app") == "VelaShelf") { "Not a VelaShelf backup" }
        val prefs = root.getJSONObject("prefs")
        store.edit { p ->
            @Suppress("UNCHECKED_CAST")
            val kept = p.asMap().filterKeys { it.name in deviceOnlyKeys } as Map<Preferences.Key<Any>, Any>
            p.clear()
            kept.forEach { (key, value) -> p[key] = value }
            for (name in prefs.keys()) {
                if (name in deviceOnlyKeys) continue // older backups carried some of them
                val entry = prefs.getJSONObject(name)
                when (entry.optString("t")) {
                    "s" -> p[stringPreferencesKey(name)] = entry.getString("v")
                    "b" -> p[booleanPreferencesKey(name)] = entry.getBoolean("v")
                    "i" -> p[intPreferencesKey(name)] = entry.getInt("v")
                    "l" -> p[longPreferencesKey(name)] = entry.getLong("v")
                    "f" -> p[floatPreferencesKey(name)] = entry.getDouble("v").toFloat()
                    "d" -> p[doublePreferencesKey(name)] = entry.getDouble("v")
                    "ss" -> {
                        val array = entry.getJSONArray("v")
                        p[stringSetPreferencesKey(name)] = (0 until array.length()).map { array.getString(it) }.toSet()
                    }
                }
            }
        }
    }

    private suspend fun editList(
        key: Preferences.Key<String>,
        transform: (List<String>) -> List<String>,
    ) = store.edit { p: MutablePreferences -> p[key] = transform(p[key].toList()).encode() }

    private fun String?.toList(): List<String> =
        if (isNullOrEmpty()) emptyList() else split('\n').filter { it.isNotBlank() }

    private fun List<String>.encode(): String = joinToString("\n")

    private fun String.clean(): String = replace('\n', ' ').replace('\t', ' ').trim()

    private companion object {
    }
}
