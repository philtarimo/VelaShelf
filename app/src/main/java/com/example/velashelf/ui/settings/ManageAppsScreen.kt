package com.example.velashelf.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.HomeState
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.LocalArtEpoch
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.toShape
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** Checklist of every installed TV + sideloaded mobile app; toggles Home Screen visibility. */
@Composable
fun ManageAppsScreen(
    state: HomeState,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    onSetVisible: (LauncherApp, Boolean) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(state.loaded) { if (state.loaded) first.requestFocusSafely() }
    val shown = state.all.count { it.id !in state.hidden }

    Column(Modifier.fillMaxSize().padding(top = 56.dp, start = 80.dp, end = 80.dp)) {
        Text("Add / Manage Apps", style = MaterialTheme.typography.displaySmall, color = TextPrimary)
        Text(
            "$shown of ${state.all.size} apps shown on Home. Press OK to toggle. Long-press a Home tile to add it to Favorites or reorder.",
            style = MaterialTheme.typography.bodyLarge,
            color = TextSecondary,
        )
        Spacer(Modifier.height(24.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp, start = 8.dp, end = 8.dp),
        ) {
            itemsIndexed(state.all, key = { _, app -> app.id }) { i, app ->
                val visible = app.id !in state.hidden
                GlassRow(
                    title = app.label,
                    subtitle = when {
                        app.isLiveTv -> "Built-in · Live TV"
                        app.isLeanback -> "Android TV app"
                        else -> "Mobile app (sideloaded / phone)"
                    },
                    onClick = { onSetVisible(app, !visible) },
                    leading = { AppIcon(app, loadArtwork) },
                    trailing = { CheckMark(visible) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                )
            }
        }
    }
}

@Composable
private fun AppIcon(app: LauncherApp, loadArtwork: suspend (LauncherApp) -> AppArtwork) {
    val artwork by produceState<AppArtwork?>(null, app.id, app.version, LocalArtEpoch.current) { value = loadArtwork(app) }
    Box(
        Modifier.size(44.dp).clip(LocalLook.current.iconShape.toShape()).background(GlassFill),
        contentAlignment = Alignment.Center,
    ) {
        val icon = artwork?.icon
        when {
            app.isLiveTv -> Box(Modifier.size(14.dp).clip(CircleShape).background(LiveRed))
            icon != null -> Image(icon, contentDescription = null, modifier = Modifier.fillMaxSize().padding(4.dp))
        }
    }
}

@Composable
internal fun CheckMark(checked: Boolean) {
    val content = LocalContentColor.current
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(if (checked) content else Color.Transparent)
            .then(
                if (checked) Modifier else Modifier.background(content.copy(alpha = 0.15f), CircleShape)
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Shown",
                tint = if (content.luminanceIsDark()) Color.White else Color.Black,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun Color.luminanceIsDark(): Boolean = (0.299f * red + 0.587f * green + 0.114f * blue) < 0.5f
