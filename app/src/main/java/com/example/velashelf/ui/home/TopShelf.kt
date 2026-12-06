package com.example.velashelf.ui.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.TopBarPosition
import com.example.velashelf.player.PlaybackStatus
import com.example.velashelf.player.VlcVideo
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.Scrim
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

data class PreviewChannel(val number: String, val name: String, val url: String)

/**
 * The slim row at the top of Home: the status row on the right and, on the left, the time (when
 * the Home Clock is set to Top Left) and the Live TV line while Live TV is highlighted.
 *
 * Apps get no preview of their own here: their tile already shows their name and art. Only Live
 * TV, which has a live picture worth showing, gets one, as [LiveBackdrop] behind the rows.
 */
@Composable
fun HomeHeader(
    headingClock: Boolean,
    channel: PreviewChannel?,
    liveActive: Boolean,
    liveStatus: PlaybackStatus,
    /** The preview of this channel is off because it crashed the app last time. */
    previewPaused: Boolean,
    /** OK would open this channel: true on the Live TV tile, not on a card in On Now, which tunes its own. */
    okWatches: Boolean = true,
    statusBar: @Composable BoxScope.() -> Unit,
    modifier: Modifier = Modifier,
    /** Where the top bar sits; the date and Live TV line keep to the side it leaves free. */
    topBar: TopBarPosition = TopBarPosition.RIGHT,
) {
    Box(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        // Kept clear of the top bar so a long channel name can't run under it: on the left beside a
        // bar on the right, on the right beside a bar on the left, and to the left third beside one
        // in the middle.
        val placement = when (topBar) {
            TopBarPosition.RIGHT -> Modifier.align(Alignment.TopStart).fillMaxWidth(0.62f).padding(start = 60.dp, top = 44.dp)
            TopBarPosition.CENTER -> Modifier.align(Alignment.TopStart).fillMaxWidth(0.34f).padding(start = 60.dp, top = 44.dp)
            TopBarPosition.LEFT -> Modifier.align(Alignment.TopEnd).fillMaxWidth(0.62f).padding(end = 60.dp, top = 44.dp)
        }
        Column(
            placement,
            horizontalAlignment = if (topBar == TopBarPosition.LEFT) Alignment.End else Alignment.Start,
        ) {
            if (headingClock) HeadingClock()
            // Its space is kept whenever there's a channel to show, so the rows below don't move
            // as Live TV is highlighted and left.
            if (channel != null) {
                val alpha by animateFloatAsState(if (liveActive) 1f else 0f, tween(300), label = "liveLine")
                LiveLine(
                    channel,
                    liveStatus,
                    previewPaused,
                    okWatches,
                    Modifier.padding(top = if (headingClock) 8.dp else 0.dp).graphicsLayer { this.alpha = alpha },
                )
            }
        }
        statusBar()
    }
}

/** The time and date on one quiet line, level with the status row. */
@Composable
private fun HeadingClock() {
    val clock = rememberClock()
    Text(
        clock.time + (clock.period?.let { " $it" } ?: "") + "  ·  " + clock.date,
        style = MaterialTheme.typography.titleMedium.copy(shadow = TextShadow),
        color = TextPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** "● LIVE  4.1 WRAL · Press OK to watch", or how tuning is going. */
@Composable
private fun LiveLine(channel: PreviewChannel, status: PlaybackStatus, paused: Boolean, okWatches: Boolean, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(LiveRed))
        Spacer(Modifier.width(8.dp))
        Text("LIVE", style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 2.sp, shadow = TextShadow), color = LiveRed)
        Spacer(Modifier.width(12.dp))
        val name = listOf(channel.number, channel.name).filter { it.isNotBlank() }.joinToString("  ")
        val ok = if (okWatches) "Press OK to watch" else null
        val hint = when {
            paused -> listOfNotNull("Preview paused", ok).joinToString(" · ")
            status == PlaybackStatus.Buffering -> "Tuning…"
            status == PlaybackStatus.Error -> "Signal unavailable"
            else -> ok
        }
        Text(
            name,
            style = MaterialTheme.typography.titleMedium.copy(shadow = TextShadow),
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (hint != null) Text(
            "  ·  $hint",
            style = MaterialTheme.typography.titleMedium.copy(shadow = TextShadow),
            color = TextSecondary,
            maxLines = 1,
        )
    }
}

/**
 * A muted live picture of the last channel, shown behind the top of Home while Live TV is
 * highlighted. It sits behind the rows rather than above them, so nothing moves when it comes and
 * goes, and it fades into the wallpaper at the bottom.
 */
@Composable
fun LiveBackdrop(
    channel: PreviewChannel?,
    active: Boolean,
    onStatus: (PlaybackStatus) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Shown and hidden outright rather than through AnimatedVisibility: inside it, the player's
    // TextureView never got a usable size and the picture stayed blank. Only the darkening layer
    // fades in, and the video itself is transparent until its first frame.
    if (active && channel != null) Box(modifier) {
        // Debounce so moving across Live TV doesn't tune the tuner on every pass.
        var playUrl by remember { mutableStateOf<String?>(null) }
        var shown by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        LaunchedEffect(channel.url) {
            failed = false
            shown = true
            delay(450.milliseconds)
            playUrl = channel.url
        }
        // Next time starts from "Press OK to watch", not from how the last tune ended.
        DisposableEffect(Unit) { onDispose { onStatus(PlaybackStatus.Idle) } }
        // A channel that won't play leaves the wallpaper showing (the line above says "Signal
        // unavailable") rather than a black band, and lets go of the player and the tuner.
        if (!failed) {
            val scrimAlpha by animateFloatAsState(if (shown) 1f else 0f, tween(400), label = "backdrop")
            Box(Modifier.fillMaxSize().fadeBottom()) {
                VlcVideo(
                    url = playUrl,
                    muted = true,
                    fillScreen = true,
                    useTextureView = true,
                    onStatus = { status ->
                        onStatus(status)
                        if (status == PlaybackStatus.Error) failed = true
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                // Keeps the rows and text on top readable over a bright picture, in either theme.
                Box(
                    Modifier.fillMaxSize().graphicsLayer { alpha = scrimAlpha }.background(
                        Brush.verticalGradient(0f to Scrim.copy(alpha = 0.6f), 0.5f to Scrim.copy(alpha = 0.35f), 1f to Scrim.copy(alpha = 0.2f))
                    )
                )
            }
        }
    }
}

private val TextShadow = Shadow(Color.Black.copy(alpha = 0.3f), Offset(0f, 1f), blurRadius = 8f)

/** Fades a layer out towards its bottom edge, so it melts into the wallpaper with no seam. */
/**
 * A scrolling row whose last card dissolves into the screen's right edge, instead of being cut
 * off there, while there's more to scroll to. At the end of the row the fade lifts, so the last
 * card shows whole.
 *
 * The fade is drawn in a layer of its own, and a layer is clipped to its bounds, which would cut
 * off the glow and zoom of a highlighted card. So the layer reaches [bleed] above and below the
 * row, without the row taking up any more room.
 */
@Composable
internal fun Modifier.fadeEnd(state: androidx.compose.foundation.lazy.LazyListState, width: androidx.compose.ui.unit.Dp = 120.dp, bleed: androidx.compose.ui.unit.Dp = 32.dp): Modifier {
    val strength by animateFloatAsState(if (state.canScrollForward) 1f else 0f, tween(250), label = "fadeEnd")
    return this
        .layout { measurable, constraints ->
            val b = bleed.roundToPx()
            val placeable = measurable.measure(
                constraints.copy(maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + 2 * b else constraints.maxHeight),
            )
            layout(placeable.width, (placeable.height - 2 * b).coerceAtLeast(0)) { placeable.place(0, -b) }
        }
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val s = strength
            if (s <= 0f) return@drawWithContent
            val w = width.toPx().coerceAtMost(size.width)
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Black,
                    1f to Color.Black.copy(alpha = 1f - s),
                    startX = size.width - w,
                    endX = size.width,
                ),
                topLeft = Offset(size.width - w, 0f),
                size = androidx.compose.ui.geometry.Size(w, size.height),
                blendMode = BlendMode.DstIn,
            )
        }
        .padding(vertical = bleed)
}

internal fun Modifier.fadeBottom(): Modifier = this
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            Brush.verticalGradient(0.55f to Color.Black, 1f to Color.Transparent),
            blendMode = BlendMode.DstIn,
        )
    }
