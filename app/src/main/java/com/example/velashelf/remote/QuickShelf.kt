package com.example.velashelf.remote

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.AppRepository
import com.example.velashelf.data.FOLDER_PREFIX
import com.example.velashelf.data.LIVE_TV_ID
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.SettingsStore
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.home.rememberClock
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.LiveTvTileBrush
import com.example.velashelf.ui.theme.VelaShelfTheme
import kotlinx.coroutines.flow.first

/**
 * Quick Shelf: a strip drawn over any app with the clock and your Favorites, so you can jump
 * straight to another app without going Home first. Back closes it.
 */
@Composable
fun QuickShelf(onLaunch: (String) -> Unit, onHome: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repo = remember { AppRepository(context) }
    val apps by produceState<List<LauncherApp>>(emptyList()) {
        val store = SettingsStore(context)
        val layout = store.layout.first()
        val kids = store.profiles.first().active.kids
        val installed = repo.loadInstalledApps().associateBy { it.id } + (LIVE_TV_ID to LauncherApp.LiveTv)
        // A kids viewer only sees their allowed apps; anyone else sees all but what they hid.
        val allowed = layout.allowed ?: setOf(LIVE_TV_ID)
        fun visible(id: String) = if (kids) id in allowed else id !in layout.hidden
        // Favorites in order; a pinned folder contributes the apps inside it.
        val folders = layout.folders.associateBy { FOLDER_PREFIX + it.id }
        value = layout.pinned
            .flatMap { id -> folders[id]?.apps ?: listOf(id) }
            .filter(::visible)
            .distinct()
            .mapNotNull { installed[it] }
            .ifEmpty {
                installed.values
                    .filter { (it.isInstalledApp || (kids && it.isLiveTv)) && visible(it.id) }
                    .sortedBy { !it.isLiveTv }
                    .take(8)
            }
    }
    val first = remember { FocusRequester() }
    LaunchedEffect(apps.isNotEmpty()) { first.requestFocusSafely() }
    val clock = rememberClock()

    VelaShelfTheme {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.72f), 0.3f to Color.Black.copy(alpha = 0.9f), 1f to Color.Black.copy(alpha = 0.95f)))
                .onPreviewKeyEvent {
                    if (it.type == KeyEventType.KeyUp && (it.key == Key.Back || it.key == Key.Escape)) {
                        onDismiss()
                        true
                    } else {
                        false
                    }
                }
                .padding(start = 56.dp, end = 56.dp, top = 48.dp, bottom = 40.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(Modifier.width(170.dp)) {
                    Text(clock.time + (clock.period?.let { " $it" } ?: ""), style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text(clock.date, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.padding(top = 12.dp))
                    GlassButton("Home", onClick = onHome, icon = Icons.Filled.Home)
                }
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 8.dp),
                ) {
                    itemsIndexed(apps, key = { _, app -> app.id }) { i, app ->
                        ShelfTile(app, repo, { onLaunch(app.id) }, if (i == 0) Modifier.focusRequester(first) else Modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShelfTile(app: LauncherApp, repo: AppRepository, onClick: () -> Unit, modifier: Modifier) {
    val art by produceState<AppArtwork?>(null, app.id) { value = repo.artwork(app) }
    Column(modifier.width(200.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(1.08f),
            border = TvFocus.border(),
            glow = TvFocus.glow(18.dp, art?.tint?.copy(alpha = 0.6f) ?: Color.White.copy(alpha = 0.4f)),
            colors = ClickableSurfaceDefaults.colors(containerColor = GlassFill, focusedContainerColor = GlassFillFocused),
        ) {
            val card = art?.card
            if (app.isLiveTv) {
                Box(Modifier.fillMaxSize().background(LiveTvTileBrush), contentAlignment = Alignment.Center) {
                    Text("Live TV", style = MaterialTheme.typography.titleLarge, color = Color.White)
                }
            } else if (card != null) {
                Image(card, app.label, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    art?.icon?.let { Image(it, app.label, Modifier.fillMaxHeight(0.5f).aspectRatio(1f).clip(RoundedCornerShape(22))) }
                }
            }
        }
        Text(app.label, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    }
}
