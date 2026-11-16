package com.example.velashelf.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

const val LIVE_TV_ID = "builtin:livetv"

/** A launchable entry on the home screen. [id] is the package name, or [LIVE_TV_ID]. */
data class LauncherApp(
    val id: String,
    val label: String,
    val packageName: String,
    val className: String,
    val isLeanback: Boolean,
    /** When the package was last installed / updated; artwork is reloaded when it changes. */
    val version: Long = 0L,
) {
    val isLiveTv: Boolean get() = id == LIVE_TV_ID

    companion object {
        val LiveTv = LauncherApp(
            id = LIVE_TV_ID,
            label = "Live TV",
            packageName = "",
            className = "",
            isLeanback = true,
        )
    }
}

/**
 * [card] is the full-bleed 16:9 home card composed by [CardArt]; [icon] is the plain app icon;
 * [tint] is the card's signature colour, used for the ambient backdrop and the focus glow.
 */
data class AppArtwork(val icon: ImageBitmap?, val card: ImageBitmap?, val tint: Color? = null)

/** Signature colour of the built-in Live TV tile. */
val LiveTvTint = Color(0xFFE0245E)

/** Persisted home-screen layout. */
data class LayoutPrefs(
    val initialized: Boolean = false,
    val pinned: List<String> = emptyList(),
    val order: List<String> = emptyList(),
    val hidden: Set<String> = emptySet(),
)

/** How the apps below the Favorites row are arranged. */
enum class AppsLayout(val title: String, val description: String) {
    GRID("Grid", "Six cards per row, lined up with Favorites"),
    LARGE("Large Cards", "Three big cards per row"),
    COMPACT("Compact", "Eight small cards per row"),
    SHELVES("Shelves", "TV apps and mobile apps in separate scrolling rows"),
    CAROUSEL("Carousel", "One scrolling row of large cards"),
}

/** Home background. [colors] is a top-to-bottom gradient; [PHOTO] draws the user's image over it. */
enum class Wallpaper(val title: String, val colors: List<Color>) {
    MIDNIGHT("Midnight", listOf(Color(0xFF1B1E26), Color(0xFF0C0D11), Color(0xFF07080B))),
    AURORA("Aurora", listOf(Color(0xFF0F4543), Color(0xFF12233F), Color(0xFF090B14))),
    SUNSET("Sunset", listOf(Color(0xFF6A2A48), Color(0xFF2A1638), Color(0xFF0B0812))),
    OCEAN("Ocean", listOf(Color(0xFF0E427A), Color(0xFF0A1F3D), Color(0xFF050B18))),
    FOREST("Forest", listOf(Color(0xFF1F4A36), Color(0xFF10241C), Color(0xFF060B09))),
    EMBER("Ember", listOf(Color(0xFF6A3018), Color(0xFF2A1410), Color(0xFF0B0707))),
    PHOTO("Your Photo", listOf(Color(0xFF1B1E26), Color(0xFF0C0D11), Color(0xFF07080B))),
}

/** Persisted look of the Home Screen. [photoStamp] changes whenever a new photo is saved. */
data class AppearancePrefs(
    val appsLayout: AppsLayout = AppsLayout.GRID,
    val wallpaper: Wallpaper = Wallpaper.MIDNIGHT,
    val photoStamp: Long = 0L,
)

data class CustomStream(val name: String, val url: String)

/** Persisted Live TV configuration. */
data class TvPrefs(
    val manualIps: List<String> = emptyList(),
    val customStreams: List<CustomStream> = emptyList(),
    val playlists: List<String> = emptyList(),
    val lastChannelUrl: String? = null,
    val lastChannelName: String? = null,
    val lastChannelNumber: String? = null,
    /** True once the user has opened Live TV; the Home hero stops prompting to set it up. */
    val liveTvOpened: Boolean = false,
    /** Stream URLs of the channels the user starred. */
    val favoriteChannels: Set<String> = emptySet(),
    /** Mix Live TV audio down to stereo through OpenSL ES instead of AudioTrack. */
    val stereoAudio: Boolean = false,
)

/** What the home screen renders. */
data class HomeState(
    val loaded: Boolean = false,
    val dock: List<LauncherApp> = emptyList(),
    val grid: List<LauncherApp> = emptyList(),
    val all: List<LauncherApp> = emptyList(),
    val hidden: Set<String> = emptySet(),
)
