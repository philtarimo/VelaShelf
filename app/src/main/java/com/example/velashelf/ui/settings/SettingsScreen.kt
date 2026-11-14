package com.example.velashelf.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import com.example.velashelf.data.StockLauncherState
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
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
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    channelSummary: String,
    appearanceSummary: String,
    onManageApps: () -> Unit,
    onAppearance: () -> Unit,
    weatherSummary: String,
    onWeather: () -> Unit,
    stockLauncher: StockLauncherState,
    onSetStockLauncher: (Boolean) -> Unit,
    onLiveTvSettings: () -> Unit,
    onDefaultHome: () -> Unit,
    onSystemSettings: () -> Unit,
    onResetLayout: () -> Unit,
) {
    val first = remember { FocusRequester() }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmDisable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    Row(
        Modifier.fillMaxSize().padding(horizontal = 80.dp, vertical = 64.dp),
        horizontalArrangement = Arrangement.spacedBy(64.dp),
    ) {
        Column(Modifier.weight(0.8f).fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text("Settings", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
            Spacer(Modifier.height(12.dp))
            Text(
                "Customize your Home Screen, Live TV sources and system options.",
                style = MaterialTheme.typography.bodyLarge,
                color = TextSecondary,
            )
        }
        Box(Modifier.weight(1.2f).fillMaxSize(), contentAlignment = Alignment.Center) {
            GlassCard(Modifier.fillMaxWidth()) {
                // Scrolls: six rows don't fit a 1080p screen at once.
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    GlassRow(
                        title = "Add / Manage Apps",
                        subtitle = "Choose which apps appear on the Home Screen",
                        icon = Icons.Filled.Add,
                        onClick = onManageApps,
                        modifier = Modifier.fillMaxWidth().focusRequester(first),
                    )
                    GlassRow(
                        title = "Appearance",
                        subtitle = appearanceSummary,
                        icon = Icons.Filled.Edit,
                        onClick = onAppearance,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassRow(
                        title = "Weather",
                        subtitle = weatherSummary,
                        icon = Icons.Filled.Place,
                        onClick = onWeather,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassRow(
                        title = "Live TV Settings",
                        subtitle = channelSummary,
                        icon = Icons.Filled.PlayArrow,
                        onClick = onLiveTvSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassRow(
                        title = "Default Home App",
                        subtitle = "Make VelaShelf your permanent launcher",
                        icon = Icons.Filled.Home,
                        onClick = onDefaultHome,
                        modifier = Modifier.fillMaxWidth(),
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
                                confirmDisable ->
                                    "If VelaShelf is ever removed, re-enable it from a computer with adb"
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
                    GlassRow(
                        title = "Android Settings",
                        subtitle = "Network, display, sound and accounts",
                        icon = Icons.Filled.Settings,
                        onClick = onSystemSettings,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassRow(
                        title = if (confirmReset) "Press OK again to reset" else "Reset Home Layout",
                        subtitle = "Restore favorites, order and hidden apps to defaults",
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
                }
            }
        }
    }
}
