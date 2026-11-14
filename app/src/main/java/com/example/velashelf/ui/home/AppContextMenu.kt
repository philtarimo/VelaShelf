package com.example.velashelf.ui.home

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** tvOS-style long-press menu for a home tile. */
@Composable
fun AppContextMenu(
    app: LauncherApp,
    isPinned: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onHide: () -> Unit,
    onAppInfo: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusSafely() }

        GlassCard(Modifier.width(480.dp), padding = PaddingValues(20.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(app.label, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(
                    when {
                        app.isLiveTv -> "Built-in"
                        app.isLeanback -> "Android TV app"
                        else -> "Mobile app"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                GlassRow(
                    title = if (isPinned) "Remove from Favorites" else "Add to Favorites",
                    icon = Icons.Filled.Star,
                    onClick = onTogglePin,
                    modifier = Modifier.fillMaxWidth().focusRequester(first),
                )
                GlassRow(
                    title = "Move Left",
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    onClick = onMoveLeft,
                    enabled = canMoveLeft,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassRow(
                    title = "Move Right",
                    icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    onClick = onMoveRight,
                    enabled = canMoveRight,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassRow(
                    title = "Hide from Home Screen",
                    icon = Icons.Filled.Close,
                    onClick = onHide,
                    destructive = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassRow(
                    title = "App Info",
                    icon = Icons.Filled.Info,
                    onClick = onAppInfo,
                    enabled = !app.isLiveTv,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
