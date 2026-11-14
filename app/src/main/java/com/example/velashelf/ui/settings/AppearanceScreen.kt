package com.example.velashelf.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppearancePrefs
import com.example.velashelf.data.AppsLayout
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.SectionHeader
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** Pick how the app rows are arranged and what the background looks like. */
@Composable
fun AppearanceScreen(
    prefs: AppearancePrefs,
    onLayout: (AppsLayout) -> Unit,
    onWallpaper: (Wallpaper) -> Unit,
    /** Opens the system image picker; returns false when the device has none. */
    onChoosePhoto: () -> Boolean,
) {
    val first = remember { FocusRequester() }
    var pickerMissing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { first.requestFocusSafely() }

    Column(Modifier.fillMaxSize().padding(top = 48.dp, start = 80.dp, end = 80.dp, bottom = 32.dp)) {
        Text("Appearance", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
        Text(
            "Changes apply to the Home Screen right away.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary,
        )
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
            GlassCard(Modifier.weight(1f), padding = PaddingValues(20.dp)) {
                SectionHeader("App rows", Modifier.padding(start = 12.dp))
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppsLayout.entries.forEachIndexed { i, layout ->
                        GlassRow(
                            title = layout.title,
                            subtitle = layout.description,
                            onClick = { onLayout(layout) },
                            trailing = { CheckMark(prefs.appsLayout == layout) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                        )
                    }
                }
            }
            GlassCard(Modifier.weight(1f), padding = PaddingValues(20.dp)) {
                SectionHeader("Wallpaper", Modifier.padding(start = 12.dp))
                Column(
                    Modifier.verticalScroll(rememberScrollState()).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Wallpaper.entries.forEach { wallpaper ->
                        val isPhoto = wallpaper == Wallpaper.PHOTO
                        GlassRow(
                            title = if (isPhoto) "Choose a Photo…" else wallpaper.title,
                            subtitle = when {
                                !isPhoto -> null
                                pickerMissing -> "No file picker app was found on this device"
                                else -> "Use an image stored on this device"
                            },
                            onClick = {
                                if (isPhoto) pickerMissing = !onChoosePhoto() else onWallpaper(wallpaper)
                            },
                            leading = { Swatch(wallpaper) },
                            trailing = { CheckMark(prefs.wallpaper == wallpaper) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatch(wallpaper: Wallpaper) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .size(width = 52.dp, height = 30.dp)
            .clip(shape)
            .background(Brush.verticalGradient(wallpaper.colors))
            .border(1.dp, GlassStroke, shape)
    )
}
