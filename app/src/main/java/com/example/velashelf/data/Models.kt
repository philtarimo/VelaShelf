package com.example.velashelf.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

const val LIVE_TV_ID = "builtin:livetv"
const val FOLDER_PREFIX = "folder:"

/**
 * A launchable entry on the home screen. [id] is the package name, [LIVE_TV_ID], or
 * [FOLDER_PREFIX] + a folder id for a folder tile (whose apps are in [folderApps]).
 */
data class LauncherApp(
    val id: String,
    val label: String,
    val packageName: String,
    val className: String,
    val isLeanback: Boolean,
    /** When the package was last installed / updated; artwork is reloaded when it changes. */
    val version: Long = 0L,
    val folderApps: List<LauncherApp> = emptyList(),
) {
    val isLiveTv: Boolean get() = id == LIVE_TV_ID
    val isFolder: Boolean get() = id.startsWith(FOLDER_PREFIX)

    /** A real installed package (not Live TV, not a folder). */
    val isInstalledApp: Boolean get() = !isLiveTv && !isFolder

    companion object {
        val LiveTv = LauncherApp(
            id = LIVE_TV_ID,
            label = "Live TV",
            packageName = "",
            className = "",
            isLeanback = true,
        )

        fun folder(folder: Folder, apps: List<LauncherApp>) = LauncherApp(
            id = FOLDER_PREFIX + folder.id,
            label = folder.name,
            packageName = "",
            className = "",
            isLeanback = true,
            folderApps = apps,
        )
    }
}

/**
 * [card] is the full-bleed 16:9 home card composed by [CardArt]; [icon] is the plain app icon;
 * [tint] is the card's signature colour, used for the ambient backdrop and the focus glow.
 * [custom] is true when the card is artwork the user chose for this app.
 */
data class AppArtwork(
    val icon: ImageBitmap?,
    val card: ImageBitmap?,
    val tint: Color? = null,
    val custom: Boolean = false,
)

/** Signature colour of the built-in Live TV tile. */
val LiveTvTint = Color(0xFFE0245E)

/** A user-made group of apps shown as one tile. */
data class Folder(val id: String, val name: String, val apps: List<String>)

/** Persisted home-screen layout (per viewer). */
data class LayoutPrefs(
    val initialized: Boolean = false,
    val pinned: List<String> = emptyList(),
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
    /**
     * For a kids viewer: the only apps on their Home. Anything not listed (including apps
     * installed later) stays off until a parent adds it. Null until the viewer first becomes kids.
     */
    val allowed: Set<String>? = null,
    val folders: List<Folder> = emptyList(),
)

/** How the apps below the Favorites row are arranged. */
enum class AppsLayout(val title: String, val description: String) {
    GRID("Grid", "Five cards per row, lined up with Favorites"),
    LARGE("Large Cards", "Three big cards per row"),
    COMPACT("Compact", "Six smaller cards per row, Favorites too"),
    SHELVES("Shelves", "TV apps and mobile apps in separate scrolling rows"),
    CAROUSEL("Carousel", "One scrolling row of large cards"),
}

/** How each app box is drawn. */
enum class TileStyle(val title: String, val description: String) {
    GLASS("Glass", "Frosted glass in the app's color, with its icon, a soft shine and a light edge"),
    COLOUR("Full Color", "Edge-to-edge cards in each app's own banner art"),
}

/** Outline of app icons on Glass boxes, in folders and in lists. */
enum class IconShape(val title: String) {
    ROUNDED("Rounded"),
    CIRCLE("Circle"),
    SOFT("Soft Square"),
    SQUARE("Square"),
    LEAF("Leaf"),
}

/** How much a box grows when it's focused. */
enum class FocusZoom(val title: String, val scale: Float) {
    NONE("None", 1f),
    GENTLE("Gentle", 1.05f),
    STANDARD("Standard", 1.1f),
    BOLD("Bold", 1.16f),
}

/**
 * How many favorites the glass tray on Home holds: one row, the same boxes as the apps below
 * (Compact six, the others five), shifted by Box Size. More would run past the tray's edge.
 */
fun AppearancePrefs.favoriteSlots(): Int =
    (if (appsLayout == AppsLayout.COMPACT) 6 else 5).plus(boxSize.columnDelta).coerceAtLeast(3)

/** Box size: shifts how many boxes fit on a row. */
enum class BoxSize(val title: String, val columnDelta: Int) {
    SMALL("Small", 1),
    MEDIUM("Medium", 0),
    LARGE("Large", -1),
}

/** Where Home shows the time. The large time and date live on the Ambient screen. */
enum class HomeClock(val title: String, val description: String) {
    CORNER("In the Top Bar", "A small time beside Search, your viewer and Settings"),
    HEADING("With the Date", "Time and date on one line above the app name"),
    TOP_ROW("Only on the Top Row", "Hidden while you browse; shows when you move up to Settings"),
    OFF("Off", "No clock on Home"),
}

/** Where the top bar (weather, time, Search, the viewer and Settings) sits on Home. */
enum class TopBarPosition(val title: String, val description: String) {
    RIGHT("Top Right", "In the corner, out of the way"),
    CENTER("Top Center", "In the middle, above the rows"),
    LEFT("Top Left", "In the corner; the date and Live TV line move to the right"),
}

/** What fills the top of Home behind the rows: pictures of what's highlighted, or just the wallpaper. */
enum class BackdropMode(val title: String, val description: String) {
    EVERYTHING("Everything", "The highlighted app's color or show, the highlighted card's picture, and Live TV"),
    LIVE_TV("Live TV Only", "A muted live picture while Live TV is highlighted; the wallpaper otherwise"),
    OFF("Off", "Always the wallpaper. Lightest on slower TV boxes"),
}

enum class ThemeMode(val title: String, val description: String) {
    NIGHT("Night", "Dark glass and light text"),
    DAYLIGHT("Daylight", "Bright glass and dark text, for sunny rooms"),
    AUTO("Automatic", "Daylight from 7 AM to 6 PM, Night the rest of the time"),
}

/** Light colours now? Automatic follows [DaySegment]. */
fun ThemeMode.isLight(segment: DaySegment = DaySegment.now()): Boolean = when (this) {
    ThemeMode.NIGHT -> false
    ThemeMode.DAYLIGHT -> true
    ThemeMode.AUTO -> segment == DaySegment.DAY
}

/**
 * The part of the day, for the wallpaper's time-of-day mood and the Automatic theme. It only
 * changes a few times a day, so watching it costs nothing.
 */
enum class DaySegment {
    DAWN, DAY, DUSK, NIGHT;

    companion object {
        fun now(): DaySegment = when (java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..6 -> DAWN
            in 7..17 -> DAY
            in 18..19 -> DUSK
            else -> NIGHT
        }
    }
}

/**
 * Home background. [colors] is a top-to-bottom gradient, drawn on its own for the presets and as
 * the backdrop under a picture or video for the others.
 */
enum class Wallpaper(val title: String, val colors: List<Color>) {
    MIDNIGHT("Midnight", listOf(Color(0xFF1B1E26), Color(0xFF0C0D11), Color(0xFF07080B))),
    AURORA("Aurora", listOf(Color(0xFF0F4543), Color(0xFF12233F), Color(0xFF090B14))),
    SUNSET("Sunset", listOf(Color(0xFF6A2A48), Color(0xFF2A1638), Color(0xFF0B0812))),
    OCEAN("Ocean", listOf(Color(0xFF0E427A), Color(0xFF0A1F3D), Color(0xFF050B18))),
    FOREST("Forest", listOf(Color(0xFF1F4A36), Color(0xFF10241C), Color(0xFF060B09))),
    EMBER("Ember", listOf(Color(0xFF6A3018), Color(0xFF2A1410), Color(0xFF0B0707))),
    /** Soft colours drifting slowly over a deep background (drawn by [FlowWallpaper]). */
    FLOW("Flowing Colors", listOf(Color(0xFF15183A), Color(0xFF0C0E24), Color(0xFF06070F))),
    PHOTO("Your Photo", MIDNIGHT_COLORS),
    VIDEO("Your Video", MIDNIGHT_COLORS),
    DAILY("Picture of the Day", MIDNIGHT_COLORS),
    SUBREDDIT("From Reddit", MIDNIGHT_COLORS);

    val isPreset: Boolean get() = ordinal <= EMBER.ordinal

    /** Shows a downloaded picture that changes on a schedule. */
    val isOnline: Boolean get() = this == DAILY || this == SUBREDDIT

    /** Draws a still picture over the gradient. */
    val hasImage: Boolean get() = this == PHOTO || isOnline
}

private val MIDNIGHT_COLORS = listOf(Color(0xFF1B1E26), Color(0xFF0C0D11), Color(0xFF07080B))

/** Persisted look of the Home Screen (per viewer). [photoStamp] changes whenever a new photo is saved. */
data class AppearancePrefs(
    val appsLayout: AppsLayout = AppsLayout.GRID,
    val wallpaper: Wallpaper = Wallpaper.MIDNIGHT,
    val photoStamp: Long = 0L,
    val tileStyle: TileStyle = TileStyle.COLOUR,
    val iconShape: IconShape = IconShape.ROUNDED,
    val focusZoom: FocusZoom = FocusZoom.STANDARD,
    val boxSize: BoxSize = BoxSize.MEDIUM,
    val themeMode: ThemeMode = ThemeMode.NIGHT,
    /** Tint focus, panels and highlights with a colour taken from the wallpaper. */
    val matchWallpaper: Boolean = true,
    /** Package of the icon pack to draw icons from, or null for the apps' own icons. */
    val iconPack: String? = null,
    /** Video wallpaper: a content:// document or http(s) URL. */
    val videoUri: String? = null,
    val subreddit: String = "EarthPorn",
    /** How often an online wallpaper changes, in minutes. */
    val rotateMinutes: Int = 60,
    /** 0 (sharp) to 3 (very soft). */
    val blur: Int = 0,
    /** How much the wallpaper is darkened (or lightened in Daylight), 0-80 %. */
    val dim: Int = 45,
    val homeClock: HomeClock = HomeClock.CORNER,
    val topBarPosition: TopBarPosition = TopBarPosition.RIGHT,
    val backdrop: BackdropMode = BackdropMode.EVERYTHING,
    /** A soft tick when moving and selecting with the remote. */
    val clickSounds: Boolean = false,
    /** Accessibility: bigger text everywhere. */
    val largerText: Boolean = false,
    /** Accessibility: no zooms, slides or fades. */
    val reduceMotion: Boolean = false,
    /** Accessibility: a thick outline on whatever is selected. */
    val boldFocus: Boolean = false,
)

/**
 * A ready-made look: several Appearance settings chosen to go together, applied at once (in
 * Setup, or Appearance › Ready-Made Looks). It sets only how Home is laid out and drawn; the
 * viewer's own photo, video, icon pack, sounds and accessibility choices are kept, and every
 * setting stays changeable afterwards.
 */
enum class LookPreset(
    val title: String,
    val description: String,
    val appsLayout: AppsLayout,
    val tileStyle: TileStyle,
    val wallpaper: Wallpaper,
    val themeMode: ThemeMode,
    val focusZoom: FocusZoom,
    val dim: Int,
    val homeClock: HomeClock,
    val backdrop: BackdropMode,
) {
    CINEMA(
        "Cinema", "One row of big cards over a new photo every day",
        AppsLayout.CAROUSEL, TileStyle.COLOUR, Wallpaper.DAILY, ThemeMode.NIGHT, FocusZoom.BOLD, 50, HomeClock.HEADING, BackdropMode.EVERYTHING,
    ),
    GLASS(
        "Glass", "Frosted glass boxes over slowly drifting color",
        AppsLayout.GRID, TileStyle.GLASS, Wallpaper.FLOW, ThemeMode.NIGHT, FocusZoom.STANDARD, 30, HomeClock.CORNER, BackdropMode.EVERYTHING,
    ),
    EASY(
        "Easy View", "Three large cards per row, easy to see from the sofa",
        AppsLayout.LARGE, TileStyle.COLOUR, Wallpaper.OCEAN, ThemeMode.NIGHT, FocusZoom.BOLD, 40, HomeClock.HEADING, BackdropMode.EVERYTHING,
    ),
    MINIMAL(
        "Minimal", "Small cards on a plain dark background; quickest on slower boxes",
        AppsLayout.COMPACT, TileStyle.COLOUR, Wallpaper.MIDNIGHT, ThemeMode.NIGHT, FocusZoom.GENTLE, 45, HomeClock.CORNER, BackdropMode.OFF,
    ),
    DAYLIGHT(
        "Daylight", "Bright glass and dark text over a daily photo, for sunny rooms",
        AppsLayout.GRID, TileStyle.GLASS, Wallpaper.DAILY, ThemeMode.DAYLIGHT, FocusZoom.STANDARD, 35, HomeClock.CORNER, BackdropMode.EVERYTHING,
    ),
    ;

    /**
     * This look applied to [look]. With [keepWallpaper] the viewer's own wallpaper stays, with its
     * dim (for someone who chose their own photo or video). Blur and Colours from Wallpaper are
     * always the viewer's own.
     */
    fun applyTo(look: AppearancePrefs, keepWallpaper: Boolean = false): AppearancePrefs {
        val laidOut = look.copy(
            appsLayout = appsLayout, tileStyle = tileStyle, themeMode = themeMode,
            focusZoom = focusZoom, homeClock = homeClock, backdrop = backdrop,
        )
        return if (keepWallpaper) laidOut else laidOut.copy(wallpaper = wallpaper, dim = dim)
    }

    /** Whether [look] is this one as applied (the viewer hasn't changed its main parts since). */
    fun matches(look: AppearancePrefs) = look.appsLayout == appsLayout && look.tileStyle == tileStyle &&
        look.wallpaper == wallpaper && look.themeMode == themeMode
}

/** The rows Home can show, in the order the user picked. */
enum class HomeRow(val title: String, val description: String) {
    FAVORITES("Favorites", "Your pinned apps"),
    APPS("Apps", "Everything else you've installed"),
    INPUTS("Inputs", "HDMI and other TV inputs"),
    PICKS("Picks", "Suggestions your apps publish to the TV"),
}

/**
 * Favorites lead. There is no separate Up Next row: a highlighted favorite's own shows (part-way
 * ones first) appear above Favorites, in the top shelf.
 */
val DEFAULT_ROW_ORDER = listOf(HomeRow.FAVORITES, HomeRow.APPS, HomeRow.INPUTS, HomeRow.PICKS)

data class RowsPrefs(
    val order: List<HomeRow> = DEFAULT_ROW_ORDER,
    val hidden: Set<HomeRow> = emptySet(),
    /** The top shelf shows the highlighted app's shows (Continue Watching and suggestions). */
    val appShows: Boolean = true,
    /** The top shelf shows what.s popular on a streaming app (TMDB) when it has no shows of its own. */
    val popularOn: Boolean = true,
    /** The top shelf shows Jump Back In, the apps opened last, when there are no shows. */
    val recentApps: Boolean = true,
) {
    val visible: List<HomeRow> get() = order.filter { it !in hidden }
}

/** Someone who uses this TV. Each viewer has their own Home layout and look. */
data class Profile(val id: Int, val name: String, val color: Int, val kids: Boolean = false)

data class ProfilesState(val profiles: List<Profile> = listOf(DEFAULT_PROFILE), val activeId: Int = 0) {
    val active: Profile get() = profiles.firstOrNull { it.id == activeId } ?: profiles.first()
}

val DEFAULT_PROFILE = Profile(id = 0, name = "Me", color = 0)
const val MAX_PROFILES = 4

/** How far Live TV's Sound Sync goes either way, and the size of one press. */
const val SOUND_OFFSET_LIMIT_MS = 500
const val SOUND_OFFSET_STEP_MS = 25

/** Sound Sync as it's shown: "Automatic", "Sound 100 ms earlier", "Sound 50 ms later" or "No adjustment". */
fun soundSyncLabel(ms: Int?): String = when {
    ms == null -> "Automatic"
    ms < 0 -> "Sound ${-ms} ms earlier"
    ms > 0 -> "Sound $ms ms later"
    else -> "No adjustment"
}

/** Parental controls: the parent PIN, locked apps, and limits for kids viewers. */
data class FamilyPrefs(
    val parentPin: String? = null,
    val lockedApps: Set<String> = emptySet(),
    /** Ask for the PIN before opening Settings. */
    val lockSettings: Boolean = false,
    /** Minutes of app time a kids viewer gets per day; 0 means no limit. */
    val dailyLimitMinutes: Int = 0,
    /** Bedtime window as minutes after midnight; -1 when off. May wrap past midnight. */
    val bedtimeStart: Int = -1,
    val bedtimeEnd: Int = -1,
    /** App time used today ([usageDay] is yyyy-MM-dd). */
    val usageDay: String = "",
    val usageMs: Long = 0L,
)

/** A reminder shown on Home and as a notification at [at] (epoch ms). */
data class Reminder(val id: Long, val text: String, val at: Long)

/** Small live panels ("glances") shown along the top of Home. */
data class GlancePrefs(
    val nowPlaying: Boolean = false,
    val connection: Boolean = false,
    val scores: Boolean = false,
    /** Key into the scores sources, e.g. "nba". */
    val league: String = "nba",
    /** Team abbreviation to follow, e.g. "LAL"; blank shows all games. */
    val team: String = "",
    val headlines: Boolean = false,
    val feedUrl: String = "",
    val reminders: List<Reminder> = emptyList(),
)

/** Ambient: the screensaver and Home's idle fade. */
data class AmbientPrefs(
    /** Fade Home's rows away after this many idle seconds to show the wallpaper; 0 is off. */
    val idleFadeSeconds: Int = 0,
    val showClock: Boolean = true,
    val showWeather: Boolean = true,
    val style: AmbientStyle = AmbientStyle.GALLERY,
    val gallerySource: GallerySource = GallerySource.MUSEUM,
    val frame: FrameStyle = FrameStyle.TV,
    /** A pale card around the picture, inside the frame, as in a gallery. */
    val mat: Boolean = false,
    /** Title and artist in a corner. */
    val caption: Boolean = true,
    /** How bright the screen is while the screensaver shows; the TV's own setting is untouched. */
    val brightness: ScreensaverBrightness = ScreensaverBrightness.DIM,
    /** How much darker the screensaver is when dimmed (by Dim, or Dim at Night after dark). */
    val dimLevel: DimLevel = DimLevel.MEDIUM,
    /** The song or podcast playing (Spotify and the like), beside the clock. Needs media access. */
    val showNowPlaying: Boolean = false,
)

/**
 * How dark Dim is. [shade] is the black laid over the picture, which works on every TV; [brightness]
 * is the screen brightness asked of the TV, which only some honour. Deep stops at 65%: darker than
 * that, paintings turn muddy.
 */
enum class DimLevel(val title: String, val description: String, val shade: Float, val brightness: Float) {
    SOFT("Soft", "A little darker, for a lit room", 0.30f, 0.40f),
    MEDIUM("Medium", "Clearly darker, but every picture still reads well", 0.45f, 0.25f),
    DEEP("Deep", "Much darker, a soft glow for a dark room at night", 0.65f, 0.12f),
}

enum class ScreensaverBrightness(val title: String, val description: String) {
    NORMAL("Normal", "The screen stays as bright as you've set it"),
    DIM("Dim", "Dimmer whenever the screensaver shows"),
    NIGHT("Dim at Night", "Dimmer from 8 pm to 5 am, as bright as you've set it by day"),
}

enum class AmbientStyle(val title: String, val description: String) {
    DRIFT("Drifting Wallpaper", "Your wallpaper drifting slowly, with a large clock"),
    GALLERY("Gallery", "Paintings and photos filling the screen, changing every few minutes"),
}

enum class GallerySource(val title: String, val description: String) {
    MUSEUM("Famous Paintings", "Highlights of the Art Institute of Chicago, the Met in New York and the Cleveland Museum of Art"),
    IMPRESSIONISTS("Impressionists", "Light and color: Monet, Renoir, Pissarro, Sargent and their circle"),
    LANDSCAPES("Landscapes", "Mountains, rivers and open country"),
    JAPANESE_PRINTS("Japanese Prints", "Woodblock prints by Hokusai, Hiroshige and other masters, from three museums"),
    SPACE("Space", "Nebulas, galaxies and Earth from orbit, from NASA"),
    SEASONAL("Seasonal", "Paintings that follow the time of year: winter snow, spring flowers, summer seas, autumn"),
    FAVOURITES("My Favorites", "Only the pictures you've starred in Browse the Gallery"),
    PHOTOS("My Photos", "Your own photos, added from this TV or sent from your phone"),
    WALLPAPER("Your Wallpaper", "The picture you chose for Home"),
}

enum class FrameStyle(val title: String, val description: String) {
    /** No frame drawn: the picture fills the screen and the TV's own bezel is the frame. */
    TV("Your TV's Frame", "No frame drawn: the picture fills the screen, framed by your TV"),
    BLACK("Black", "Satin black lacquer, carved with a cove and bead, mitred at the corners, round the edge of the screen"),
    WHITE("White", "Warm painted white, carved with a cove and bead, mitred at the corners, round the edge of the screen"),
    WOOD("Walnut", "Dark oiled walnut, carved with a cove and bead, mitred at the corners, round the edge of the screen"),
    OAK("Oak", "Honey oak, carved with a cove and bead, mitred at the corners, round the edge of the screen"),
    // "No Frame" (a smaller picture on a dark wall) became the same as Your TV's Frame once every
    // picture filled the screen; a saved "NONE" reads as TV.
}

enum class RemoteAction(val title: String) {
    OPEN_APP("Open an app"),
    HOME("Go to Home"),
    LIVE_TV("Live TV"),
    QUICK_SHELF("Quick Shelf"),
    AMBIENT("Ambient screen"),
    SETTINGS("VelaShelf Settings"),
    SEARCH("Search"),
    CONTROL_CENTER("Control Center"),
}

/** A remote button mapped to an action. [target] is the package for [RemoteAction.OPEN_APP]. */
data class RemoteShortcut(val keyCode: Int, val action: RemoteAction, val target: String? = null)

/** What Uninstall can do for an app: remove it, only remove its updates (it came with the TV), or nothing. */
enum class UninstallKind { APP, UPDATES, NONE }

/** An app to open automatically when the TV boots (and optionally when it wakes). */
data class StartupPrefs(val app: String? = null, val onWake: Boolean = false)

/**
 * Shown wherever the user adds their own streams or playlists: VelaShelf is a player only.
 */
const val STREAMS_DISCLAIMER =
    "This app does not provide, host, or endorse any media content. You must supply your own streams " +
        "and are solely responsible for ensuring you have the legal right to access and view them."

data class CustomStream(val name: String, val url: String)

/**
 * An M3U playlist the viewer added. [name] is blank for one saved before playlists had names.
 * [guide] is a programme guide (XMLTV) address the viewer gave; blank means use the guides the
 * playlist names itself.
 */
data class SavedPlaylist(val name: String, val url: String, val guide: String = "") {
    val title: String get() = name.ifBlank { "M3U Playlist" }
}

/** Persisted Live TV configuration. */
data class TvPrefs(
    val manualIps: List<String> = emptyList(),
    val customStreams: List<CustomStream> = emptyList(),
    val playlists: List<SavedPlaylist> = emptyList(),
    val lastChannelUrl: String? = null,
    val lastChannelName: String? = null,
    val lastChannelNumber: String? = null,
    /** True once the user has opened Live TV; the Home hero stops prompting to set it up. */
    val liveTvOpened: Boolean = false,
    /** Stream URLs of the channels the user starred. */
    val favoriteChannels: Set<String> = emptySet(),
    /** Mix Live TV audio down to stereo through OpenSL ES instead of AudioTrack. */
    val stereoAudio: Boolean = false,
    /**
     * Live TV's sound against its picture, in milliseconds: below 0 the sound comes earlier (for
     * lips ahead of the voice), above 0 later. For a delay the TV doesn't report to apps, such as a
     * soundbar's, so it stays the same for every channel. Null is Automatic: the TV's own hardware
     * keeps them together (tunneled playback), and nothing has been set by hand. Never 0: Sound Sync
     * left at "No adjustment" is Automatic.
     */
    val soundOffsetMs: Int? = null,
    /** True once the user has acknowledged [STREAMS_DISCLAIMER] (asked before the first stream or playlist). */
    val streamsNoticeAccepted: Boolean = false,
)

/** What the home screen renders. [dock] and [grid] may contain folder tiles. */
data class HomeState(
    val loaded: Boolean = false,
    val dock: List<LauncherApp> = emptyList(),
    val grid: List<LauncherApp> = emptyList(),
    /** Every launchable app (Live TV included, folders excluded). */
    val all: List<LauncherApp> = emptyList(),
    val hidden: Set<String> = emptySet(),
    val folders: List<Folder> = emptyList(),
    /** How many favorites fit the tray in one row (see [AppearancePrefs.favoriteSlots]). */
    val favoriteSlots: Int = 5,
) {
    /** The tray has a box for every favorite already: Add to Favorites has to wait. */
    val favoritesFull: Boolean get() = dock.size >= favoriteSlots
}
