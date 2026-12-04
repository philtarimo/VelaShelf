package com.example.velashelf.ui.home

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import com.example.velashelf.ui.components.FocusMotion
import com.example.velashelf.ui.components.focusStroke
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.LiveTvTint
import com.example.velashelf.data.TileStyle
import com.example.velashelf.ui.components.LocalArtEpoch
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.toShape
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.FocusGlow
import com.example.velashelf.ui.theme.FocusSurface
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.LiveTvTileBrush
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary

/** Hairline rim that is brightest along the top, like light catching the edge of a glass pane. */
private val LightEdge = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.34f),
    0.5f to Color.White.copy(alpha = 0.10f),
    1f to Color.White.copy(alpha = 0.05f),
)

/** Glass colour used until an app's own tint has loaded (or when it has none). */
private val NeutralGlass = Color(0xFF8A9BB8)

@Composable
internal fun tileBorder() = ClickableSurfaceDefaults.border(
    border = Border(BorderStroke(1.dp, LightEdge), shape = TileShape),
    focusedBorder = Border(focusStroke(), shape = TileShape),
)

/**
 * 0..1: the focused box's glow swells once as focus lands, then holds still. It deliberately
 * doesn't keep breathing: a glow that changes every frame rebuilds the tile and redraws its
 * blurred glow 60 times a second for as long as Home is open, which TV sticks can't spare.
 */
@Composable
internal fun focusPulse(focused: Boolean): Float {
    val pulse by animateFloatAsState(
        targetValue = if (focused) 1f else 0f,
        animationSpec = tween(if (focused) 600 else 0, easing = FastOutSlowInEasing),
        label = "focusPulse",
    )
    return pulse
}

/** Loads [app]'s artwork, reloading when the app updates or the icon pack / custom art changes. */
@Composable
internal fun rememberArtwork(app: LauncherApp, loadArtwork: suspend (LauncherApp) -> AppArtwork): AppArtwork? {
    val epoch = LocalArtEpoch.current
    val artwork by produceState<AppArtwork?>(null, app.id, app.version, app.label, epoch) { value = loadArtwork(app) }
    return artwork
}

@Composable
fun AppTile(
    app: LauncherApp,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
    /** Being moved (Move mode): it lifts and wobbles gently until it's put down. */
    lifted: Boolean = false,
) {
    val look = LocalLook.current
    val lift by animateFloatAsState(if (lifted) 1f else 0f, tween(220), label = "lift")
    val wobble = if (lifted) {
        rememberInfiniteTransition(label = "wobble").animateFloat(
            initialValue = -1.6f,
            targetValue = 1.6f,
            animationSpec = infiniteRepeatable(tween(260, easing = LinearEasing), RepeatMode.Reverse),
            label = "wobble",
        )
    } else {
        null
    }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, label = "labelAlpha")
    val artwork = rememberArtwork(app, loadArtwork)
    val tint = artwork?.tint ?: if (app.isFolder) Accent else null
    val glowColor = tint?.copy(alpha = 0.6f) ?: FocusGlow
    val pulse = focusPulse(focused)

    // A band of light sweeps across the card once each time it gains focus, the same way the
    // viewer moved; and the card swings in slightly from that side before settling flat.
    val sheen = remember { Animatable(SHEEN_DONE) }
    val tilt = remember { Animatable(0f) }
    var sweepLeft by remember { mutableStateOf(false) }
    LaunchedEffect(focused) {
        if (focused) {
            val direction = if (FocusMotion.viewerMoved) FocusMotion.direction else 0
            sweepLeft = direction < 0
            sheen.snapTo(SHEEN_START)
            launch { sheen.animateTo(SHEEN_DONE, tween(durationMillis = 850, easing = FastOutSlowInEasing)) }
            tilt.snapTo(direction * 7f)
            tilt.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 260f))
        } else {
            sheen.snapTo(SHEEN_DONE)
            tilt.snapTo(0f)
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
                .onFocusChanged { if (it.isFocused) onFocused() }
                // Read only while drawing, so the swing never recomposes the tile.
                .graphicsLayer {
                    rotationY = tilt.value
                    cameraDistance = 14f * density
                    // Lifted a little above the others while being moved, with a gentle wobble.
                    val grow = 1f + 0.06f * lift
                    scaleX = grow
                    scaleY = grow
                    rotationZ = (wobble?.value ?: 0f) * lift
                },
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(look.focusZoom.scale),
            border = tileBorder(),
            // The focused card glows in its own colour rather than plain white, pulsing gently.
            glow = TvFocus.glow(26.dp, glowColor.copy(alpha = glowColor.alpha * (0.55f + 0.45f * pulse))),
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
                        val x = (if (sweepLeft) 1f - p else p) * size.width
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
                    app.isFolder -> GlassTileContent(tint, focused) { FolderContent(app, loadArtwork) }
                    // A picture the user chose always shows edge to edge.
                    artwork?.custom == true -> AppTileContent(app, artwork)
                    look.tileStyle == TileStyle.GLASS -> GlassTileContent(tint ?: if (app.isLiveTv) LiveTvTint else null, focused) {
                        if (app.isLiveTv) LiveTvLabel(TextPrimary) else GlassAppContent(app, artwork)
                    }
                    app.isLiveTv -> LiveTvTileContent()
                    else -> AppTileContent(app, artwork)
                }
                if (locked) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = "Locked",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).size(16.dp),
                    )
                }
            }
        }
        Text(
            app.label,
            modifier = Modifier
                .padding(top = 10.dp)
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

/**
 * Frosted-glass box: a translucent wash of the app's colour, a diagonal reflection across the
 * upper-left, and [content] (usually the app icon) centred on top.
 */
@Composable
private fun GlassTileContent(tint: Color?, focused: Boolean, content: @Composable () -> Unit) {
    val base = tint ?: NeutralGlass
    val strength = if (focused) 1f else 0.72f
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    0f to base.copy(alpha = 0.46f * strength),
                    1f to base.copy(alpha = 0.14f * strength),
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            )
            .drawWithContent {
                drawContent()
                // Reflection: a soft band that ends in a crisp diagonal, as on a pane of glass.
                drawRect(
                    Brush.linearGradient(
                        0f to Color.White.copy(alpha = 0.20f),
                        0.42f to Color.White.copy(alpha = 0.05f),
                        0.43f to Color.Transparent,
                        start = Offset.Zero,
                        end = Offset(size.width * 0.7f, size.height),
                    )
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun GlassAppContent(app: LauncherApp, artwork: AppArtwork?) {
    val icon = artwork?.icon
    when {
        icon != null -> Image(
            bitmap = icon,
            contentDescription = app.label,
            // Clipped so old square "plate" icons don't read as hard-edged white boxes.
            modifier = Modifier.fillMaxHeight(0.52f).aspectRatio(1f).clip(LocalLook.current.iconShape.toShape()),
        )
        artwork != null -> Text(
            app.label,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(10.dp),
        )
    }
}

/** A folder: up to four of its apps' icons in a 2×2 grid. */
@Composable
private fun FolderContent(folder: LauncherApp, loadArtwork: suspend (LauncherApp) -> AppArtwork) {
    val shape = LocalLook.current.iconShape.toShape()
    Column(
        Modifier.fillMaxHeight(0.74f).aspectRatio(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        folder.folderApps.take(4).chunked(2).forEach { pair ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                pair.forEach { app ->
                    key(app.id) {
                        val art = rememberArtwork(app, loadArtwork)
                        Box(Modifier.fillMaxHeight().aspectRatio(1f).clip(shape)) {
                            when {
                                app.isLiveTv -> Box(Modifier.fillMaxSize().background(LiveTvTileBrush))
                                art?.icon != null -> Image(art.icon, app.label, Modifier.fillMaxSize())
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveTvTileContent() {
    Box(Modifier.fillMaxSize().background(LiveTvTileBrush), contentAlignment = Alignment.Center) {
        LiveTvLabel(Color.White)
    }
}

@Composable
private fun LiveTvLabel(color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(8.dp))
            Text("LIVE", style = MaterialTheme.typography.labelMedium, color = color)
        }
        Spacer(Modifier.height(4.dp))
        Text("Live TV", style = MaterialTheme.typography.titleLarge, color = color)
    }
}

@Composable
fun ManageAppsTile(onClick: () -> Unit, modifier: Modifier = Modifier, compact: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, label = "manageLabel")
    val pulse = focusPulse(focused)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(LocalLook.current.focusZoom.scale.coerceAtMost(1.08f)),
            border = tileBorder(),
            glow = TvFocus.glow(color = FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * pulse))),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = GlassFill.copy(alpha = GlassFill.alpha * 0.6f),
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
