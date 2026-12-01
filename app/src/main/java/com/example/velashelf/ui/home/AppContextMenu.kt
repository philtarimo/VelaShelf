package com.example.velashelf.ui.home

import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import android.view.KeyEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** One line in a long-press menu. */
class MenuAction(
    val title: String,
    val icon: ImageVector,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/** Long-press menu for a home tile (an app, Live TV or a folder). */
@Composable
fun AppContextMenu(
    title: String,
    subtitle: String,
    actions: List<MenuAction>,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusSafely() }

        // The menu opens while OK is still held down from the long press. Letting go of it (and
        // the repeats some remotes send while it's held) must not count as choosing the first
        // item, so OK only works here once it has been pressed afresh.
        var okReady by remember { mutableStateOf(false) }
        val guard = Modifier.onPreviewKeyEvent { event ->
            val key = event.nativeKeyEvent
            val ok = key.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || key.keyCode == KeyEvent.KEYCODE_ENTER ||
                key.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
            if (!ok || okReady) return@onPreviewKeyEvent false
            if (key.action == KeyEvent.ACTION_DOWN && key.repeatCount == 0) {
                okReady = true
                false
            } else {
                true // swallowed: the tail end of the long press
            }
        }

        GlassCard(Modifier.width(500.dp).then(guard), padding = PaddingValues(20.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(title, style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val firstEnabled = actions.indexOfFirst { it.enabled }
                actions.forEachIndexed { i, action ->
                    GlassRow(
                        title = action.title,
                        icon = action.icon,
                        onClick = action.onClick,
                        enabled = action.enabled,
                        destructive = action.destructive,
                        modifier = Modifier.fillMaxWidth().then(if (i == firstEnabled) Modifier.focusRequester(first) else Modifier),
                    )
                }
            }
        }
    }
}
