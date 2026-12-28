package com.example.velashelf.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.premium.PremiumState
import com.example.velashelf.ui.theme.TextSecondary

/** Everything Premium adds, for the sheet and for Settings › Premium. */
internal val PremiumFeatures = listOf(
    "Carved frames for the screensaver: black, white, walnut and oak",
    "Every gallery collection: Impressionists, Landscapes, Japanese Prints, Space, Seasonal and your Favorites",
    "A video as your wallpaper",
    "More than one viewer, each with their own Home",
    "M3U playlists in Live TV (free for your first 7 days)",
)

/** "One payment, everything unlocked": the price as Google Play gives it, or the plain words until it does. */
internal fun premiumPriceLine(state: PremiumState): String =
    (state.price?.let { "$it once" } ?: "One payment") + ", and every Premium feature is yours, on every TV signed in to your Google account."

/**
 * Offers Premium when the viewer picks something that needs it ([feature] names it; blank from
 * the Get Premium button in Settings). Buying opens
 * Google Play's own purchase sheet; Premium unlocks the moment Google confirms it.
 */
@Composable
fun PremiumSheet(feature: String, state: PremiumState, onBuy: () -> Unit, onDismiss: () -> Unit) {
    val buy = remember { FocusRequester() }
    val notNow = remember { FocusRequester() }
    // A disabled button can't hold focus: with a purchase waiting, Not Now has it.
    LaunchedEffect(state.pending) { (if (state.pending) notNow else buy).requestFocusSafely() }
    // Pressed while Google Play couldn't sell it yet (offline, or not signed in to Play): say so.
    var tried by remember { mutableStateOf(false) }
    GlassDialog(
        title = if (feature.isBlank()) "VelaShelf Premium" else "$feature is part of VelaShelf Premium",
        onDismiss = onDismiss,
        message = premiumPriceLine(state),
        width = 680,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PremiumFeatures.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium, color = TextSecondary) }
            }
            if (state.pending) {
                Text("Your purchase is waiting for payment. Premium unlocks as soon as Google Play confirms it.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            if (tried && !state.canBuy && !state.pending) {
                Text("Google Play can't be reached right now. Check this TV is online and signed in to Google Play, then try again.", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassButton(
                    state.price?.let { "Get Premium · $it" } ?: "Get Premium",
                    onClick = {
                        tried = true
                        onBuy()
                    },
                    modifier = Modifier.focusRequester(buy),
                    icon = Icons.Filled.Star,
                    enabled = !state.pending,
                )
                GlassButton("Not Now", onClick = onDismiss, modifier = Modifier.focusRequester(notNow))
            }
        }
    }
}
