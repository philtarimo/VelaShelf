package com.example.velashelf.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.MediaItem
import com.example.velashelf.data.TvInput
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.RemoteImage
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.FocusGlow
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

private val MediaHeight = 168.dp

/** A scrolling row of shows / films (Up Next or one app's Picks). */
@Composable
internal fun MediaRow(
    items: List<MediaItem>,
    state: LazyListState,
    sidePadding: Dp,
    gap: Dp,
    onOpen: (MediaItem) -> Unit,
    cardHeight: Dp = MediaHeight,
    /** Show the first item as a wide featured card, with its title, episode and progress on it. */
    featureFirst: Boolean = false,
    /** Compact: less room above and below, and the focused card's name and episode on one line (the top shelf). */
    compact: Boolean = false,
    /** What OK does, for the featured card, when it doesn't play the item itself (it opens the app). */
    openHint: String? = null,
    /** Told which card is highlighted, as the viewer moves along the row. */
    onFocusedItem: ((MediaItem) -> Unit)? = null,
    /** A long press on a card (a series or film's own page). */
    onLongPress: ((MediaItem) -> Unit)? = null,
    /** Attached to the first card, for a screen that sends focus straight to it. */
    firstFocus: FocusRequester? = null,
) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth().fadeEnd(state),
        contentPadding = if (compact) ShelfRowPadding(sidePadding) else PaddingValues(horizontal = sidePadding, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        itemsIndexed(items, key = { _, it -> it.id }) { i, item ->
            MediaCard(
                item, cardHeight, featured = featureFirst && i == 0, oneLine = compact, openHint = openHint,
                onFocused = onFocusedItem?.let { { it(item) } }, onClick = { onOpen(item) },
                onLongClick = onLongPress?.let { { it(item) } },
                focus = firstFocus?.takeIf { i == 0 },
            )
        }
    }
}

@Composable
private fun MediaCard(item: MediaItem, height: Dp, featured: Boolean = false, oneLine: Boolean = false, openHint: String? = null, onFocused: (() -> Unit)? = null, onClick: () -> Unit, onLongClick: (() -> Unit)? = null, focus: FocusRequester? = null) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    if (onFocused != null) LaunchedEffect(focused) { if (focused) onFocused() }
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0.0f, label = "mediaLabel")
    val pulse = focusPulse(focused)
    // Posters keep their own shape; anything very tall or very wide is clamped.
    // The featured card is wide whatever the picture's shape (it's cropped to fill).
    val width = if (featured) height * FEATURED_WIDTH else height * item.aspect.coerceIn(0.66f, 1.9f)
    Column(Modifier.width(width)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().height(height).then(if (focus != null) Modifier.focusRequester(focus) else Modifier),
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(LocalLook.current.focusZoom.scale),
            border = tileBorder(),
            glow = TvFocus.glow(22.dp, FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * pulse))),
            colors = ClickableSurfaceDefaults.colors(containerColor = GlassFill, focusedContainerColor = GlassFillFocused),
        ) {
            Box(Modifier.fillMaxSize()) {
                // Title shows through until (or unless) the artwork loads.
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextSecondary,
                    maxLines = 3,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
                RemoteImage(item.imageUri, item.title, Modifier.fillMaxSize())
                if (featured) FeaturedOverlay(item, openHint, Modifier.align(Alignment.BottomStart))
                item.badge?.let { badge ->
                    Text(
                        badge.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(6.dp))
                            .background(Accent)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                val progress = item.progress
                if (progress != null) {
                    Box(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().height(if (featured) 5.dp else 4.dp)
                            .background(Color.Black.copy(alpha = 0.45f)),
                    ) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(LiveRed))
                    }
                }
            }
        }
        // The featured card carries its title on the picture; the others show it when focused.
        if (!featured) Column(Modifier.padding(top = 10.dp).graphicsLayer { alpha = labelAlpha }) {
            if (oneLine) {
                ShelfLabel(item.title, item.subtitle)
            } else {
                Text(item.title, style = MaterialTheme.typography.labelLarge, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                item.subtitle?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Title, episode and a play or resume hint over the bottom of the featured card's picture. */
@Composable
private fun FeaturedOverlay(item: MediaItem, openHint: String?, modifier: Modifier) {
    Column(
        modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f)))
            .padding(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 14.dp),
    ) {
        Text(item.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val line = listOfNotNull(item.subtitle, openHint ?: if (item.progress != null) "Press OK to resume" else "Press OK to play").joinToString("  ·  ")
        Text(line, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** HDMI and other inputs as small glass plates. */
@Composable
internal fun InputsRow(inputs: List<TvInput>, state: LazyListState, sidePadding: Dp, gap: Dp, onOpen: (TvInput) -> Unit) {
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = sidePadding, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        items(inputs, key = { it.id }) { input ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Surface(
                onClick = { onOpen(input) },
                interactionSource = interaction,
                modifier = Modifier.width(220.dp).height(96.dp),
                shape = ClickableSurfaceDefaults.shape(TileShape),
                scale = TvFocus.scale(LocalLook.current.focusZoom.scale),
                border = tileBorder(),
                glow = TvFocus.glow(18.dp, FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * focusPulse(focused)))),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = GlassFill,
                    focusedContainerColor = GlassFillFocused,
                    contentColor = TextPrimary,
                    focusedContentColor = TextPrimary,
                ),
            ) {
                Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(if (input.connected) Accent else TextTertiary),
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(input.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (input.connected) "Signal" else "Nothing connected",
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary,
                        )
                    }
                }
            }
        }
    }
}

