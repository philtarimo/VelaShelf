package com.example.velashelf.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.velashelf.ui.theme.FocusGlow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.LiveTvTileBrush
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

@Composable
fun AppTile(
    app: LauncherApp,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, label = "labelAlpha")
    val artwork by produceState<AppArtwork?>(null, app.id, app.version) { value = loadArtwork(app) }
    val tint = artwork?.tint

    // A band of light sweeps across the card once each time it gains focus.
    val sheen = remember { Animatable(SHEEN_DONE) }
    LaunchedEffect(focused) {
        if (focused) {
            sheen.snapTo(SHEEN_START)
            sheen.animateTo(SHEEN_DONE, tween(durationMillis = 850, easing = FastOutSlowInEasing))
        } else {
            sheen.snapTo(SHEEN_DONE)
        }
    }

    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            interactionSource = interaction,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .focusRequester(focusRequester)
                .onFocusChanged { if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(1.1f),
            border = TvFocus.border(),
            // The focused card glows in its own colour rather than plain white.
            glow = TvFocus.glow(26.dp, tint?.copy(alpha = 0.55f) ?: FocusGlow),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassFill,
                focusedContainerColor = GlassFillFocused,
                contentColor = TextPrimary,
                focusedContentColor = TextPrimary,
            ),
        ) {
            Box(
                Modifier.fillMaxSize().drawWithContent {
                    drawContent()
                    // Read only while drawing, so the sweep never recomposes the tile.
                    val p = sheen.value
                    if (p < SHEEN_DONE) {
                        val x = p * size.width
                        val band = size.width * 0.32f
                        drawRect(
                            Brush.linearGradient(
                                0f to Color.Transparent,
                                0.5f to Color.White.copy(alpha = 0.26f),
                                1f to Color.Transparent,
                                start = Offset(x - band, 0f),
                                end = Offset(x + band, size.height),
                            )
                        )
                    }
                },
            ) {
                when {
                    app.isLiveTv -> LiveTvTileContent()
                    else -> AppTileContent(app, artwork)
                }
            }
        }
        Text(
            app.label,
            modifier = Modifier
                .padding(top = 14.dp)
                .graphicsLayer { alpha = labelAlpha },
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private const val SHEEN_START = -0.4f
private const val SHEEN_DONE = 1.4f

@Composable
private fun AppTileContent(app: LauncherApp, artwork: AppArtwork?) {
    val card = artwork?.card
    when {
        // Full-bleed colour card composed by CardArt (banner, or icon flooded edge to edge).
        card != null -> Image(
            bitmap = card,
            contentDescription = app.label,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        // Artwork loaded but the app ships none at all: fall back to its name.
        artwork != null -> Box(Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.Center) {
            Text(
                app.label,
                style = MaterialTheme.typography.titleMedium,
                color = TextSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun LiveTvTileContent() {
    Box(Modifier.fillMaxSize().background(LiveTvTileBrush), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(TextPrimary))
                Spacer(Modifier.width(8.dp))
                Text("LIVE", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
            }
            Spacer(Modifier.height(4.dp))
            Text("Live TV", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
        }
    }
}

@Composable
fun ManageAppsTile(onClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, label = "manageLabel")
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(),
            border = TvFocus.border(),
            glow = TvFocus.glow(),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassFill.copy(alpha = 0.06f),
                focusedContainerColor = GlassFillFocused,
                contentColor = TextSecondary,
                focusedContentColor = TextPrimary,
            ),
        ) {
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(34.dp))
                // Small tiles have no room for the caption; the name still shows below on focus.
                if (!compact) Text("Add / Manage", style = MaterialTheme.typography.labelMedium)
            }
        }
        Text(
            if (compact) "Manage" else "Add / Manage Apps",
            modifier = Modifier.padding(top = 14.dp).graphicsLayer { alpha = labelAlpha },
            style = MaterialTheme.typography.labelLarge,
            color = TextPrimary,
            maxLines = 1,
        )
    }
}
