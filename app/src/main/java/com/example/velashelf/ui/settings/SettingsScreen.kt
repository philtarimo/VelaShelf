package com.example.velashelf.ui.settings

import androidx.compose.ui.graphics.lerp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.Screen
import com.example.velashelf.data.STREAMS_DISCLAIMER
import com.example.velashelf.data.StockLauncherState
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.NoticeDialog
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.home.tileBorder
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

/** The live one-line summary shown on each Settings tile. */
class SettingsSummaries(
    val channels: String,
    val appearance: String,
    val weather: String,
    val viewers: String,
    val glances: String,
    val rows: String,
    val screensaver: String = "Screensaver and fading Home when idle",
)

/**
 * Each Settings area's colour and icon: on its tile, and again on its own page (header and
 * highlight), so every page is recognisably part of the area it was opened from.
 */
private val accents: Map<Screen, SettingsAccent> = mapOf(
    Screen.ManageApps to SettingsAccent(Color(0xFF5B8CFF), Icons.Filled.Add),
    Screen.Appearance to SettingsAccent(Color(0xFFFF6FA8), Icons.Filled.Edit),
    Screen.HomeRows to SettingsAccent(Color(0xFF2EC4B6), Icons.AutoMirrored.Filled.List),
    Screen.Glances to SettingsAccent(Color(0xFFFFB443), Icons.Filled.Star),
    Screen.Ambient to SettingsAccent(Color(0xFF9B6BFF), Icons.Filled.DateRange),
    Screen.Weather to SettingsAccent(Color(0xFF4FC3F7), Icons.Filled.Place),
    Screen.Viewers to SettingsAccent(Color(0xFF66D17A), Icons.Filled.Face),
    Screen.RemoteShortcuts to SettingsAccent(Color(0xFFFF8A50), Icons.Filled.ThumbUp),
    Screen.LiveTvSettings to SettingsAccent(Color(0xFFFF5D5D), Icons.Filled.PlayArrow),
    Screen.Startup to SettingsAccent(Color(0xFF7C8CFF), Icons.Filled.Lock),
    Screen.Backup to SettingsAccent(Color(0xFF8FA3B8), Icons.Filled.Check),
    Screen.SystemSettings to SettingsAccent(Color(0xFFB0B6C2), Icons.Filled.Build),
)

/** The accent for a Settings page (pages opened from another area take that area's), or null. */
fun settingsAccentFor(screen: Screen): SettingsAccent? = when (screen) {
    Screen.GalleryBrowse, Screen.MyPhotos -> accents[Screen.Ambient]
    Screen.Forecast -> accents[Screen.Weather]
    else -> accents[screen]
}

/** One tile on the Settings page. */
private class Tile(val title: String, val summary: String, val screen: Screen) {
    private val accent get() = accents.getValue(screen)
    val icon: ImageVector get() = accent.icon
    /** Each tile has its own colour, so the page reads at a glance. */
    val tint: Color get() = accent.tint
}

/** The tile last opened, so coming back puts the highlight on it rather than the first. */
private var lastTile = 0

/**
 * Settings: every area of VelaShelf as a tile, all on one screen, in three groups. Each tile shows
 * a live summary of how it's set, so the page is an overview as well as a menu. The system items
 * and the careful ones (reset, uninstall) are on their own page behind the System tile.
 */
@Composable
fun SettingsScreen(summaries: SettingsSummaries, onOpen: (Screen) -> Unit) {
    val groups = listOf(
        "Make It Yours" to listOf(
            Tile("Apps", "Choose which apps appear on Home", Screen.ManageApps),
            Tile("Appearance", summaries.appearance, Screen.Appearance),
            Tile("Home Rows", summaries.rows, Screen.HomeRows),
            Tile("Glances", summaries.glances, Screen.Glances),
        ),
        "Around the House" to listOf(
            Tile("Screensaver", summaries.screensaver, Screen.Ambient),
            Tile("Weather", summaries.weather, Screen.Weather),
            Tile("Viewers & Family", summaries.viewers, Screen.Viewers),
            Tile("Remote Shortcuts", "Give spare remote buttons a job", Screen.RemoteShortcuts),
        ),
        "TV & System" to listOf(
            Tile("Live TV", summaries.channels, Screen.LiveTvSettings),
            Tile("Start-up & Access", "Start-up app, and device access for your shows", Screen.Startup),
            Tile("Save & Restore", "Back up this setup to a file", Screen.Backup),
            Tile("System", "Default home app, Android settings, reset, about", Screen.SystemSettings),
        ),
    )
    val requesters = remember { List(12) { FocusRequester() } }
    LaunchedEffect(Unit) { requesters[lastTile.coerceIn(0, 11)].requestFocusSafely() }

    Column(Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 30.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge, color = TextPrimary)
            Spacer(Modifier.width(20.dp))
            Text(
                "What Home shows, how it looks, who's watching, and what your remote can do",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        groups.forEachIndexed { g, (name, tiles) ->
            Text(
                name.uppercase(),
                style = MaterialTheme.typography.labelMedium,
                color = TextTertiary,
                modifier = Modifier.padding(start = 4.dp, top = if (g == 0) 0.dp else 14.dp, bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                tiles.forEachIndexed { i, tile ->
                    val index = g * 4 + i
                    SettingsTile(tile, Modifier.weight(1f).focusRequester(requesters[index])) {
                        lastTile = index
                        onOpen(tile.screen)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTile(tile: Tile, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val glow by animateFloatAsState(if (focused) 1f else 0f, label = "tileGlow")
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = modifier.height(104.dp),
        shape = ClickableSurfaceDefaults.shape(TileShape),
        scale = TvFocus.scale(1.05f),
        border = tileBorder(),
        // The highlighted tile glows in its own colour.
        glow = TvFocus.glow(22.dp, tile.tint.copy(alpha = 0.35f + 0.25f * glow)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassFill,
            // Highlighted: a deep wash of the tile's own colour, so white text stays crisp on it.
            focusedContainerColor = lerp(Color(0xFF1B1F2A), tile.tint, 0.28f),
            contentColor = TextPrimary,
            focusedContentColor = Color.White,
        ),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).clip(CircleShape).background(tile.tint.copy(alpha = if (focused) 0.32f else 0.2f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(tile.icon, contentDescription = null, tint = tile.tint, modifier = Modifier.size(18.dp)) }
                Spacer(Modifier.width(10.dp))
                Text(tile.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                tile.summary,
                style = MaterialTheme.typography.bodySmall,
                color = if (focused) Color.White.copy(alpha = 0.82f) else TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * System: the TV-level choices (default home app, the stock home screen, Android's settings) and
 * About, then the careful ones on their own (reset this viewer's layout, uninstall VelaShelf).
 */
@Composable
fun SystemSettingsScreen(
    stockLauncher: StockLauncherState,
    onSetStockLauncher: (Boolean) -> Unit,
    /** Uninstall VelaShelf, switching the stock home screen back on first. */
    onUninstall: () -> Unit,
    /** The uninstall prompt was cancelled after the stock home screen was switched back on. */
    uninstallCancelled: Boolean,
    onUninstallCancelledAnswer: (switchOffAgain: Boolean) -> Unit,
    onResumed: () -> Unit,
    onDefaultHome: () -> Unit,
    onSystemSettings: () -> Unit,
    onResetLayout: () -> Unit,
) {
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDisable by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    // Coming back from Android's uninstall prompt means it was cancelled.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) onResumed() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    SettingsPage("System", "How VelaShelf sits on this TV, and the occasional careful step.") { first ->
        if (uninstallCancelled) {
            SettingsSection("The Uninstall Was Cancelled") {
                GlassRow(
                    title = "Switch the Stock Home Screen Off Again",
                    subtitle = "It was switched back on in case VelaShelf was removed",
                    icon = Icons.Filled.Check,
                    onClick = { onUninstallCancelledAnswer(true) },
                    modifier = Modifier.fillMaxWidth().focusRequester(first),
                )
                GlassRow(
                    title = "Keep It On",
                    subtitle = "The Home button opens the stock home screen",
                    icon = Icons.Filled.Home,
                    onClick = { onUninstallCancelledAnswer(false) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        SettingsSection("Home Screen") {
            GlassRow(
                title = "Default Home App",
                subtitle = "Make VelaShelf your permanent launcher",
                icon = Icons.Filled.Home,
                onClick = onDefaultHome,
                modifier = Modifier.fillMaxWidth().then(if (uninstallCancelled) Modifier else Modifier.focusRequester(first)),
            )
            val stockPackage = stockLauncher.packageName
            if (stockPackage != null) {
                GlassRow(
                    title = when {
                        stockLauncher.busy -> "Working…"
                        confirmDisable -> "Press OK again to disable"
                        stockLauncher.enabled -> "Disable Stock Home Screen"
                        else -> "Enable Stock Home Screen"
                    },
                    subtitle = stockLauncher.error ?: when {
                        confirmDisable -> "To remove VelaShelf later, use Uninstall VelaShelf below, so the TV keeps a home screen"
                        stockLauncher.enabled -> "On now, so the Home button opens it instead of VelaShelf · $stockPackage"
                        else -> "Off now, so the Home button always opens VelaShelf · $stockPackage"
                    },
                    icon = if (stockLauncher.enabled) Icons.Filled.Lock else Icons.Filled.Check,
                    enabled = !stockLauncher.busy,
                    destructive = stockLauncher.error != null,
                    onClick = {
                        when {
                            !stockLauncher.enabled -> onSetStockLauncher(true)
                            confirmDisable -> {
                                confirmDisable = false
                                onSetStockLauncher(false)
                            }
                            else -> confirmDisable = true
                        }
                    },
                    modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) confirmDisable = false },
                )
            }
        }
        SettingsSection("This TV") {
            GlassRow(
                title = "Android Settings",
                subtitle = "Network, display, sound and accounts",
                icon = Icons.Filled.Settings,
                onClick = onSystemSettings,
                modifier = Modifier.fillMaxWidth(),
            )
            GlassRow(
                title = "About VelaShelf",
                subtitle = "Your own streams, credits and data sources",
                icon = Icons.Filled.Info,
                onClick = { showAbout = true },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SettingsSection("Careful") {
            GlassRow(
                title = if (confirmReset) "Press OK again to reset" else "Reset Home Layout",
                subtitle = "Restore this viewer's favorites, order, folders and hidden apps",
                icon = Icons.Filled.Refresh,
                destructive = true,
                onClick = {
                    if (confirmReset) {
                        onResetLayout()
                        confirmReset = false
                    } else {
                        confirmReset = true
                    }
                },
                modifier = Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) confirmReset = false },
            )
            GlassRow(
                title = "Uninstall VelaShelf",
                subtitle = if (stockLauncher.packageName != null && !stockLauncher.enabled)
                    "Switches the stock home screen back on first, so the TV always has a home screen"
                else "Opens Android's uninstall prompt",
                icon = Icons.Filled.Delete,
                destructive = true,
                enabled = !stockLauncher.busy,
                onClick = onUninstall,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showAbout) AboutDialog { showAbout = false }
}

/** VelaShelf's position on streams, plus credits for the free services it uses. */
@Composable
private fun AboutDialog(onDismiss: () -> Unit) {
    NoticeDialog(
        "About VelaShelf",
        STREAMS_DISCLAIMER + "\n\n" +
            "Weather by Open-Meteo.com · Art from the Art Institute of Chicago, the Metropolitan Museum of Art " +
            "and the Cleveland Museum of Art (open access) · Space photos from NASA · Popular titles from TMDB, " +
            "where to watch from JustWatch · Pictures from Wikimedia Commons and Reddit · Scores from ESPN. " +
            "Outfit typeface under the SIL Open Font License.",
        onDismiss,
    )
}
