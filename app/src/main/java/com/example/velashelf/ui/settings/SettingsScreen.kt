package com.example.velashelf.ui.settings

import androidx.compose.material.icons.filled.Delete
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.Screen
import com.example.velashelf.data.STREAMS_DISCLAIMER
import com.example.velashelf.data.StockLauncherState
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.NoticeDialog
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** One-line summaries shown under each settings entry. */
class SettingsSummaries(
    val channels: String,
    val appearance: String,
    val weather: String,
    val viewers: String,
    val glances: String,
    val rows: String,
)

@Composable
fun SettingsScreen(
    summaries: SettingsSummaries,
    onOpen: (Screen) -> Unit,
    stockLauncher: StockLauncherState,
    onSetStockLauncher: (Boolean) -> Unit,
    /** Uninstall VelaShelf, switching the stock home screen back on first. */
    onUninstall: () -> Unit = {},
    /** The uninstall prompt was cancelled after the stock home screen was switched back on. */
    uninstallCancelled: Boolean = false,
    onUninstallCancelledAnswer: (switchOffAgain: Boolean) -> Unit = {},
    onResumed: () -> Unit = {},
    onDefaultHome: () -> Unit,
    onSystemSettings: () -> Unit,
    onResetLayout: () -> Unit,
) {
    val first = remember { FocusRequester() }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDisable by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    // Coming back from Android's uninstall prompt means it was cancelled.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) onResumed()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Row(
        Modifier.fillMaxSize().padding(horizontal = 80.dp, vertical = 56.dp),
        horizontalArrangement = Arrangement.spacedBy(64.dp),
    ) {
        Column(Modifier.weight(0.7f).fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text("Settings", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
            Spacer(Modifier.height(12.dp))
            Text(
                "Make Home yours: what it shows, how it looks, who's watching, and what your remote can do.",
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
            )
        }
        Box(Modifier.weight(1.3f).fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    SectionHeader("Home", Modifier.padding(start = 16.dp, top = 6.dp))
                    Entry("Add / Manage Apps", "Choose which apps appear on Home", Icons.Filled.Add, Modifier.focusRequester(first)) { onOpen(Screen.ManageApps) }
                    Entry("Appearance", summaries.appearance, Icons.Filled.Edit) { onOpen(Screen.Appearance) }
                    Entry("Home Rows", summaries.rows, Icons.AutoMirrored.Filled.List) { onOpen(Screen.HomeRows) }
                    Entry("Glances", summaries.glances, Icons.Filled.Star) { onOpen(Screen.Glances) }
                    Entry("Weather", summaries.weather, Icons.Filled.Place) { onOpen(Screen.Weather) }
                    Entry("Ambient", "Screensaver and fading Home when idle", Icons.Filled.DateRange) { onOpen(Screen.Ambient) }

                    SectionHeader("People", Modifier.padding(start = 16.dp, top = 12.dp))
                    Entry("Viewers & Family", summaries.viewers, Icons.Filled.Face) { onOpen(Screen.Viewers) }

                    SectionHeader("TV", Modifier.padding(start = 16.dp, top = 12.dp))
                    Entry("Live TV Settings", summaries.channels, Icons.Filled.PlayArrow) { onOpen(Screen.LiveTvSettings) }
                    Entry("Remote Shortcuts", "Give spare remote buttons a job", Icons.Filled.ThumbUp) { onOpen(Screen.RemoteShortcuts) }
                    Entry("Start-up & Access", "Start-up app, and device access for your shows and more", Icons.Filled.Lock) { onOpen(Screen.Startup) }
                    Entry("Save & Restore", "Back up this setup to a file", Icons.Filled.Check) { onOpen(Screen.Backup) }

                    SectionHeader("System", Modifier.padding(start = 16.dp, top = 12.dp))
                    Entry("Default Home App", "Make VelaShelf your permanent launcher", Icons.Filled.Home, onClick = onDefaultHome)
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
                                confirmDisable ->
                                    "To remove VelaShelf later, use Uninstall VelaShelf below, so the TV keeps a home screen"
                                stockLauncher.enabled ->
                                    "On now, so the Home button opens it instead of VelaShelf · $stockPackage"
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
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (uninstallCancelled) {
                        GlassRow(
                            title = "Switch the Stock Home Screen Off Again",
                            subtitle = "You cancelled the uninstall. It was switched back on in case VelaShelf was removed",
                            icon = Icons.Filled.Check,
                            onClick = { onUninstallCancelledAnswer(true) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        GlassRow(
                            title = "Keep It On",
                            subtitle = "The Home button opens the stock home screen",
                            icon = Icons.Filled.Home,
                            onClick = { onUninstallCancelledAnswer(false) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Entry("Android Settings", "Network, display, sound and accounts", Icons.Filled.Settings, onClick = onSystemSettings)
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
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Entry("About VelaShelf", "Your own streams, credits and data sources", Icons.Filled.Info) { showAbout = true }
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
            "Weather by Open-Meteo.com · Pictures from Wikimedia Commons and Reddit · Scores from ESPN. " +
            "Outfit typeface under the SIL Open Font License.",
        onDismiss,
    )
}

@Composable
private fun Entry(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    GlassRow(title = title, subtitle = subtitle, icon = icon, onClick = onClick, modifier = modifier.fillMaxWidth())
}
