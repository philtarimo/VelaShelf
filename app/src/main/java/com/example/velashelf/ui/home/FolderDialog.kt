package com.example.velashelf.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** An open folder: its apps in a glass panel over Home. */
@Composable
fun FolderDialog(
    folder: LauncherApp,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    lockedApps: Set<String>,
    onLaunch: (LauncherApp) -> Unit,
    onLongPress: (LauncherApp) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val requesters = remember(folder.folderApps) { folder.folderApps.map { FocusRequester() } }
        LaunchedEffect(requesters) { requesters.firstOrNull()?.requestFocusSafely() }
        val columns = if (folder.folderApps.size <= 4) folder.folderApps.size.coerceAtLeast(2) else 4
        GlassCard(Modifier.width((columns * 200 + 90).dp), padding = PaddingValues(28.dp)) {
            Text(folder.label, style = MaterialTheme.typography.displaySmall, color = TextPrimary)
            Text(
                "${folder.folderApps.size} apps · Hold OK on one for more",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            Spacer(Modifier.height(20.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                modifier = Modifier.heightIn(max = 330.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(12.dp),
            ) {
                itemsIndexed(folder.folderApps, key = { _, app -> app.id }) { i, app ->
                    AppTile(
                        app = app,
                        loadArtwork = loadArtwork,
                        onClick = { onLaunch(app) },
                        onLongClick = { onLongPress(app) },
                        onFocused = {},
                        // One per app, remembered together with the list above.
                        focusRequester = requesters[i],
                        locked = app.id in lockedApps,
                    )
                }
            }
        }
    }
}
