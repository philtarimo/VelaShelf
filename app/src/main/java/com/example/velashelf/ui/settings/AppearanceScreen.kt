package com.example.velashelf.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.data.AppsLayout
import com.example.velashelf.data.BoxSize
import com.example.velashelf.data.FocusZoom
import com.example.velashelf.data.IconPackInfo
import com.example.velashelf.data.BackdropMode
import com.example.velashelf.data.HomeClock
import com.example.velashelf.data.IconShape
import com.example.velashelf.data.ThemeMode
import com.example.velashelf.data.TileStyle
import com.example.velashelf.data.TopBarPosition
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.TextEntryDialog
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.TextSecondary

private val ROTATE_CHOICES = listOf(15, 30, 60, 180, 360, 1440)
private val DIM_CHOICES = listOf(0, 15, 30, 45, 60, 75)
private const val DEFAULT_SUBREDDIT = "EarthPorn"

private fun rotateLabel(minutes: Int) = when {
    minutes < 60 -> "Every $minutes minutes"
    minutes == 60 -> "Every hour"
    minutes < 1440 -> "Every ${minutes / 60} hours"
    else -> "Once a day"
}

/** How Home looks: theme, boxes, icons and wallpaper. Applies to the current viewer. */
@Composable
fun AppearanceScreen(
    vm: LauncherViewModel,
    /** Open the system pickers; each returns false when the device has none. */
    onChoosePhoto: () -> Boolean,
    onChooseVideo: () -> Boolean,
) {
    val look by vm.appearance.collectAsStateWithLifecycle()
    val caption by vm.wallpaperCaption.collectAsStateWithLifecycle()
    var pickerMissing by remember { mutableStateOf(false) }
    var editSubreddit by remember { mutableStateOf(false) }
    val packs = remember { listOf<IconPackInfo?>(null) + vm.iconPacks() }

    SettingsPage("Appearance", "Changes apply to the Home Screen right away, for the current viewer.") { first ->
        // Several settings at once, to start from; each can still be changed below.
        SettingsSection("Ready-Made Looks") {
            LookPicker(look, { preset -> vm.updateLook { preset.applyTo(it) } }, firstFocus = first)
        }
        SettingsSection("Theme") {
            OptionRow(
                "Look", ThemeMode.entries, look.themeMode, { it.title },
                onPick = { m -> vm.updateLook { it.copy(themeMode = m) } },
                describe = { it.description },
            )
            ToggleRow(
                "Colours from Wallpaper",
                look.matchWallpaper,
                { on -> vm.updateLook { it.copy(matchWallpaper = on) } },
                subtitle = "Tints focus glow, panels and highlights with a colour picked from your wallpaper",
            )
        }

        SettingsSection("Top Bar") {
            OptionRow(
                "Position", TopBarPosition.entries, look.topBarPosition, { it.title },
                onPick = { t -> vm.updateLook { it.copy(topBarPosition = t) } },
                describe = { it.description },
            )
        }

        SettingsSection("Clock") {
            OptionRow(
                "Home Clock", HomeClock.entries, look.homeClock, { it.title },
                onPick = { c -> vm.updateLook { it.copy(homeClock = c) } },
                describe = { it.description },
            )
        }

        SettingsSection("Backdrop") {
            OptionRow(
                "Behind the Top of Home", BackdropMode.entries, look.backdrop, { it.title },
                onPick = { b -> vm.updateLook { it.copy(backdrop = b) } },
                describe = { it.description },
            )
        }

        SettingsSection("Accessibility") {
            ToggleRow(
                "Larger Text",
                look.largerText,
                { on -> vm.updateLook { it.copy(largerText = on) } },
                subtitle = "Makes words bigger on every screen",
            )
            ToggleRow(
                "Bold Focus",
                look.boldFocus,
                { on -> vm.updateLook { it.copy(boldFocus = on) } },
                subtitle = "A thick outline around whatever is selected, easier to follow from the sofa",
            )
            ToggleRow(
                "Reduce Motion",
                look.reduceMotion,
                { on -> vm.updateLook { it.copy(reduceMotion = on) } },
                subtitle = "No zooms, slides or fades; things change in place",
            )
        }

        SettingsSection("Boxes & Rows") {
            OptionRow("App Rows", AppsLayout.entries, look.appsLayout, { it.title }, { l -> vm.updateLook { it.copy(appsLayout = l) } }, describe = { it.description })
            OptionRow("Box Style", TileStyle.entries, look.tileStyle, { it.title }, { s -> vm.updateLook { it.copy(tileStyle = s) } }, describe = { it.description })
            OptionRow("Box Size", BoxSize.entries, look.boxSize, { it.title }, { s -> vm.updateLook { it.copy(boxSize = s) } })
            OptionRow("Focus Zoom", FocusZoom.entries, look.focusZoom, { it.title }, { z -> vm.updateLook { it.copy(focusZoom = z) } }, describe = { "${((it.scale - 1f) * 100).toInt()}% larger when selected" })
            ToggleRow(
                "Navigation Sounds",
                look.clickSounds,
                { on -> vm.updateLook { it.copy(clickSounds = on) } },
                subtitle = "A soft tick when you move or select with the remote",
            )
            OptionRow("Icon Shape", IconShape.entries, look.iconShape, { it.title }, { s -> vm.updateLook { it.copy(iconShape = s) } })
            Text(
                "Shapes app icons on Glass boxes, on cards for phone apps, in folders and in lists. Full Colour boxes of TV apps show the app's own banner, so those don't change.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
            )
            OptionRow(
                "Icon Pack",
                packs,
                packs.firstOrNull { it?.packageName == look.iconPack },
                { it?.label ?: "Apps' own icons" },
                { pack -> vm.updateLook { it.copy(iconPack = pack?.packageName) } },
                describe = { if (it == null) "No icon pack" else null },
            )
            if (packs.size == 1) {
                Text(
                    "Icon packs made for phone launchers (Nova, ADW and similar) work here once installed.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        SettingsSection("Wallpaper") {
            Wallpaper.entries.forEach { wallpaper ->
                GlassRow(
                    title = when (wallpaper) {
                        Wallpaper.PHOTO -> "Choose a Photo…"
                        Wallpaper.VIDEO -> "Choose a Video…"
                        else -> wallpaper.title
                    },
                    subtitle = when (wallpaper) {
                        Wallpaper.PHOTO, Wallpaper.VIDEO -> if (pickerMissing) "No file picker app was found on this device" else "From this device or a connected drive"
                        Wallpaper.FLOW -> "Soft colours drifting slowly behind Home"
                        Wallpaper.DAILY -> "A different featured photo from Wikimedia Commons"
                        Wallpaper.SUBREDDIT -> if (look.subreddit.equals(DEFAULT_SUBREDDIT, ignoreCase = true)) "Nature photos from Reddit" else "Top pictures from r/${look.subreddit}"
                        else -> null
                    },
                    onClick = {
                        when (wallpaper) {
                            Wallpaper.PHOTO -> pickerMissing = !onChoosePhoto()
                            Wallpaper.VIDEO -> pickerMissing = !onChooseVideo()
                            else -> vm.updateLook { it.copy(wallpaper = wallpaper) }
                        }
                    },
                    leading = { Swatch(wallpaper) },
                    trailing = { CheckMark(look.wallpaper == wallpaper) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        SettingsSection("Wallpaper Options") {
            if (look.wallpaper == Wallpaper.SUBREDDIT) {
                ActionRow("Subreddit", { editSubreddit = true }, subtitle = if (look.subreddit.equals(DEFAULT_SUBREDDIT, ignoreCase = true)) "Nature photos (the default)" else "r/${look.subreddit}")
            }
            if (look.wallpaper.isOnline) {
                OptionRow("Change Picture", ROTATE_CHOICES, look.rotateMinutes, ::rotateLabel, { m -> vm.updateLook { it.copy(rotateMinutes = m) } })
                ActionRow("Next Picture Now", { vm.nextOnlineWallpaper() }, subtitle = caption ?: "Fetching…", icon = Icons.Filled.Refresh)
            }
            OptionRow("Blur", listOf(0, 1, 2, 3), look.blur, { listOf("Off", "Light", "Medium", "Strong")[it] }, { b -> vm.updateLook { it.copy(blur = b) } }, enabled = look.wallpaper.hasImage)
            OptionRow(
                if (look.themeMode == ThemeMode.DAYLIGHT) "Soften" else "Dim",
                DIM_CHOICES,
                DIM_CHOICES.minByOrNull { kotlin.math.abs(it - look.dim) } ?: 45,
                { if (it == 0) "Off" else "$it%" },
                { d -> vm.updateLook { it.copy(dim = d) } },
            )
        }
    }

    if (editSubreddit) {
        TextEntryDialog(
            title = "Subreddit",
            initial = look.subreddit,
            placeholder = "e.g. wallpaper, CozyPlaces, Outdoors",
            message = "Pictures come from the week's top landscape posts. Adult-flagged posts are skipped.",
            onDismiss = { editSubreddit = false },
            onSave = { name ->
                editSubreddit = false
                val clean = name.trim().removePrefix("r/").removePrefix("/r/")
                if (clean.isNotBlank()) vm.updateLook { it.copy(subreddit = clean) }
            },
        )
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

