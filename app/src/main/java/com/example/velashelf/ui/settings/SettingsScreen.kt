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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.velashelf.CrashLog
import com.example.velashelf.phone.PhoneText
import com.example.velashelf.ui.components.ExtraIcons
import com.example.velashelf.ui.components.PhoneLinkDialog
import com.example.velashelf.update.UpdateState
import com.example.velashelf.update.Updater
import kotlinx.coroutines.launch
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
    val context = LocalContext.current
    val update by Updater.get(context).state.collectAsState()
    val crashed = remember { CrashLog.last(context) != null }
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
            Tile("Save & Restore", "Back up this setup to a file or your phone", Screen.Backup),
            Tile(
                "System",
                when {
                    update is UpdateState.Available -> "VelaShelf ${(update as UpdateState.Available).release.version} is ready to install"
                    crashed -> "VelaShelf closed unexpectedly · details here"
                    else -> "Default home app, updates, reset, about"
                },
                Screen.SystemSettings,
            ),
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
    onRunSetup: () -> Unit = {},
) {
    val context = LocalContext.current
    var crash by remember { mutableStateOf(CrashLog.last(context)) }
    var crashHere by remember { mutableStateOf(false) }
    var crashPhone by remember { mutableStateOf<PhoneText?>(null) }
    DisposableEffect(crashPhone) {
        val running = crashPhone
        onDispose { running?.stop() }
    }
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
        crash?.let { last ->
            SettingsSection("VelaShelf Closed Unexpectedly") {
                val whenText = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(last.at))
                GlassRow(
                    title = "Show the Details on Your Phone",
                    subtitle = "$whenText · ${last.summary}" + if (last.count > 1) " · ${last.count} times so far" else "",
                    icon = ExtraIcons.Phone,
                    onClick = { crashPhone = PhoneText("VelaShelf crash report", "velashelf-crash.txt") { last.text }.also { it.start() } },
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassRow(
                    title = "Show the Details Here",
                    subtitle = "What went wrong, for whoever is fixing it",
                    icon = Icons.Filled.Info,
                    onClick = { crashHere = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassRow(
                    title = "Clear",
                    subtitle = "Forget this report",
                    icon = Icons.Filled.Check,
                    onClick = {
                        CrashLog.clear(context)
                        crash = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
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
            SoftwareUpdateRow()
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
            GlassRow(
                title = "Run Setup Again",
                subtitle = "Name, favorites, weather, home app and Device Access, one page each",
                icon = Icons.Filled.Home,
                onClick = onRunSetup,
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
    crash?.let { last ->
        if (crashHere) NoticeDialog("What Went Wrong", last.text.lineSequence().take(18).joinToString("\n")) { crashHere = false }
    }
    crashPhone?.let { link ->
        val opened by link.opened.collectAsState()
        PhoneLinkDialog(
            title = "Crash Report on Your Phone",
            steps = "1. Scan the code with your phone's camera.\n2. Copy or save the report, and send it to whoever is fixing VelaShelf.",
            address = link.address,
            status = if (opened) "Open on your phone." else "Waiting for your phone… It must be on the same Wi-Fi as the TV.",
            done = opened,
            onClose = { crashPhone = null },
        )
    }
}

/**
 * VelaShelf's version, and a newer one when there is: OK checks, then downloads and installs.
 * Hidden in builds without an update source.
 */
@Composable
private fun SoftwareUpdateRow() {
    val updater = Updater.get(LocalContext.current)
    if (!updater.enabled) return
    val state by updater.state.collectAsState()
    val scope = rememberCoroutineScope()
    // Opening System checks quietly, so it says whether there's an update without being asked.
    LaunchedEffect(Unit) { if (state == UpdateState.Unknown) updater.check(quiet = true) }
    val current = updater.currentVersion
    val (title, subtitle) = when (val s = state) {
        UpdateState.Unknown -> "Software Update" to "VelaShelf $current · OK to check for a newer version"
        UpdateState.Checking -> "Software Update" to "Checking…"
        UpdateState.UpToDate -> "Software Update" to "VelaShelf $current is up to date"
        is UpdateState.Available -> "Install VelaShelf ${s.release.version}" to
            listOfNotNull("You have $current", s.release.size.takeIf { it > 0 }?.let { "${it / (1024 * 1024)} MB" }, s.release.notes?.lineSequence()?.firstOrNull()?.take(80))
                .joinToString(" · ")
        is UpdateState.Downloading -> "Downloading VelaShelf ${s.release.version}" to "${s.percent}%"
        UpdateState.Installing -> "Installing…" to "VelaShelf restarts by itself, or Android asks you to confirm"
        is UpdateState.Failed -> (if (s.release != null) "Try the Update Again" else "Software Update") to s.message
    }
    GlassRow(
        title = title,
        subtitle = subtitle,
        icon = Icons.Filled.Refresh,
        enabled = state !is UpdateState.Downloading && state != UpdateState.Installing && state != UpdateState.Checking,
        onClick = {
            when (val s = state) {
                is UpdateState.Available -> updater.installInBackground(s.release)
                is UpdateState.Failed -> s.release?.let { updater.installInBackground(it) } ?: scope.launch { updater.check() }
                else -> scope.launch { updater.check() }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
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
