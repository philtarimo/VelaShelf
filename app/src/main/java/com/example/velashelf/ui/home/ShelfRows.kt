package com.example.velashelf.ui.home

import androidx.compose.ui.graphics.painter.Painter
import com.example.velashelf.ui.theme.TextTertiary
import androidx.compose.material.icons.filled.Menu
import com.example.velashelf.ui.components.RemoteImages
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.example.velashelf.livetv.Channel
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.livetv.Programme
import com.example.velashelf.livetv.nowAndNext
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.RemoteImage
import com.example.velashelf.ui.components.TileShape
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.theme.FocusGlow
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassFillFocused
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.delay

/** One channel in the On Now row: what's on it now (when the guide knows) and its logo. */
internal class OnNowItem(val channel: Channel, val now: Programme?, val logo: String?)

/**
 * Room around a top-shelf row: enough above for a card to grow when focused, little below, where
 * the focused card's one-line name sits, with a little air before Favorites.
 */
internal fun ShelfRowPadding(sidePadding: Dp) = PaddingValues(start = sidePadding, end = sidePadding, top = 14.dp, bottom = 14.dp)

/** The focused card's name in the top shelf: the title, then its detail, on one line. */
@Composable
internal fun ShelfLabel(title: String, detail: String?) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(color = TextPrimary)) { append(title) }
            if (!detail.isNullOrBlank()) withStyle(SpanStyle(color = TextSecondary)) { append("  ·  " + detail) }
        },
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/** The first, featured card of a top-shelf row, as a multiple of its height. */
internal const val FEATURED_WIDTH = 2.3f

/** How many channels the On Now row shows: a taste, with the full list a press away in Live TV. */
private const val ON_NOW_LIMIT = 6

/**
 * The channels for On Now: the one playing behind Home first, then the others this viewer watched
 * last, newest first, and only then, to fill the row, the rest in guide order (those with
 * something listed before those without).
 */
internal fun onNowItems(live: LiveTvState, playingUrl: String?, watched: List<String>, time: Long): List<OnNowItem> {
    if (live.channels.isEmpty()) return emptyList()
    val byUrl = live.channels.associateBy { it.url }
    val firsts = (listOfNotNull(playingUrl) + watched).distinct().mapNotNull { byUrl[it] }
    val taken = firsts.mapTo(HashSet()) { it.url }
    val (listed, unlisted) = live.channels.asSequence()
        .filter { it.url !in taken }
        .take(ON_NOW_LIMIT * 4)
        .partition { live.guide[it.url]?.nowAndNext(time)?.first != null }
    return (firsts + listed + unlisted)
        .take(ON_NOW_LIMIT)
        .map { OnNowItem(it, live.guide[it.url]?.nowAndNext(time)?.first, live.logos[it.url]) }
}

/** The 1–2 word heading over the top shelf's row: "On Now", "Jump Back In", or the app's name. */
@Composable
internal fun ShelfHeadline(
    text: String,
    sidePadding: Dp,
    modifier: Modifier = Modifier,
    credit: String? = null,
    /** A data source's logo, before [credit] (TMDB asks for its logo as the credit). */
    creditLogo: Painter? = null,
) {
    val shadow = Shadow(Color.Black.copy(alpha = 0.35f), Offset(0f, 1f), blurRadius = 8f)
    Row(
        modifier.fillMaxWidth().padding(start = sidePadding + 4.dp, end = sidePadding + 4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall.copy(letterSpacing = 0.6.sp, shadow = shadow),
            color = TextSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        // Where the row's data comes from, quietly at the far end.
        if (credit != null || creditLogo != null) {
            Spacer(Modifier.weight(1f))
            if (creditLogo != null) {
                Image(creditLogo, contentDescription = "TMDB", modifier = Modifier.padding(bottom = 3.dp).height(10.dp))
            }
            if (credit != null) {
                Text(
                    (if (creditLogo != null) "  ·  " else "") + credit,
                    style = MaterialTheme.typography.labelSmall.copy(shadow = shadow),
                    color = TextTertiary,
                    maxLines = 1,
                )
            }
        }
    }
}

/** What's on now across the channels, as picture cards; OK tunes straight to that channel. */
@Composable
internal fun OnNowRow(
    items: List<OnNowItem>,
    playingUrl: String?,
    state: LazyListState,
    sidePadding: Dp,
    gap: Dp,
    cardHeight: Dp,
    onWatch: (Channel) -> Unit,
    /** Opens Live TV with every channel and the guide. */
    onAllChannels: () -> Unit,
) {
    // "12 min left" and the progress bars move on while Home is open.
    val time by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    LazyRow(
        state = state,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = ShelfRowPadding(sidePadding),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        itemsIndexed(items, key = { _, it -> it.channel.url }) { i, item ->
            LiveCard(item, time, cardHeight, featured = i == 0, playing = item.channel.url == playingUrl) { onWatch(item.channel) }
        }
        // The row shows only a few; the rest are in Live TV.
        item(key = "all") { AllChannelsCard(cardHeight, onAllChannels) }
    }
}

@Composable
private fun LiveCard(item: OnNowItem, time: Long, height: Dp, featured: Boolean, playing: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val labelAlpha by animateFloatAsState(if (focused) 1f else 0f, label = "liveLabel")
    val pulse = focusPulse(focused)
    val show = item.now
    val channelName = listOf(item.channel.number, item.channel.name).filter { it.isNotBlank() }.joinToString("  ")
    val title = show?.title ?: item.channel.name
    val detail = listOfNotNull(channelName.takeIf { show != null }, show?.let { minutesLeft(it, time) }).joinToString("  ·  ")
    val width = if (featured) height * FEATURED_WIDTH else height * 16f / 9f
    // The logo, when there's no picture of the show, loaded here so the card knows when it's in.
    val context = LocalContext.current
    val logoUrl = item.logo.takeIf { show?.image == null }
    val logo by produceState<ImageBitmap?>(null, logoUrl) { value = logoUrl?.let { RemoteImages.load(context, it) } }
    Column(Modifier.width(width)) {
        Surface(
            onClick = onClick,
            interactionSource = interaction,
            modifier = Modifier.fillMaxWidth().height(height),
            shape = ClickableSurfaceDefaults.shape(TileShape),
            scale = TvFocus.scale(LocalLook.current.focusZoom.scale),
            border = tileBorder(),
            glow = TvFocus.glow(22.dp, FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * pulse))),
            colors = ClickableSurfaceDefaults.colors(containerColor = GlassFill, focusedContainerColor = GlassFillFocused),
        ) {
            Box(Modifier.fillMaxSize()) {
                // The name shows through until (or unless) a picture loads, except on the featured
                // card, which has its title along the bottom already. A show's picture covers it; a
                // logo usually has a transparent background, so the name goes once the logo is in.
                if (!featured && (show?.image != null || logo == null)) CardText(title, Modifier.align(Alignment.Center))
                when {
                    // A picture of the show fills the card.
                    show?.image != null -> RemoteImage(show.image, title, Modifier.fillMaxSize())
                    // Otherwise the channel's logo, whole, on the glass.
                    logo != null -> {
                        Image(
                            logo!!,
                            item.channel.name,
                            // On the featured card the title runs along the bottom, so the logo keeps
                            // to the top right, clear of it.
                            if (featured) {
                                Modifier.align(Alignment.TopEnd).fillMaxWidth(0.4f).fillMaxHeight(0.5f)
                                    .padding(top = 14.dp, end = 16.dp)
                            } else {
                                Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 30.dp)
                            },
                            contentScale = ContentScale.Fit,
                        )
                    }
                    else -> Unit
                }
                // The channel playing behind Home is marked, so the first card reads as "this one".
                Row(Modifier.align(Alignment.TopStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (playing) Badge(live = true, text = "LIVE")
                    if (item.channel.number.isNotBlank()) Badge(live = false, text = item.channel.number)
                }
                if (featured) {
                    Column(
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f)))
                            .padding(start = 18.dp, end = 18.dp, top = 28.dp, bottom = 14.dp),
                    ) {
                        Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        // No "Press OK to watch" here: the line at the top of Home already says it.
                        val line = detail.ifBlank { channelName }
                        Text(line, style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                // How far through the show it is.
                if (show != null) {
                    val progress = ((time - show.start).toFloat() / (show.end - show.start).coerceAtLeast(1)).coerceIn(0f, 1f)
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
        if (!featured) Box(Modifier.padding(top = 10.dp).graphicsLayer { alpha = labelAlpha }) {
            // The badge on the card already names the channel, so the line keeps to the show and its time.
            ShelfLabel(title, show?.let { minutesLeft(it, time) } ?: channelName.takeIf { show != null })
        }
    }
}

/** Shows through until (or unless) a picture loads. */
@Composable
private fun CardText(text: String, modifier: Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        color = TextSecondary,
        maxLines = 3,
        textAlign = TextAlign.Center,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(12.dp),
    )
}

@Composable
private fun Badge(live: Boolean, text: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (live) LiveRed else Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (live) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Color.White))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp), color = Color.White, maxLines = 1)
    }
}

private fun minutesLeft(show: Programme, time: Long): String? {
    val left = ((show.end - time) / 60_000L).toInt()
    return when {
        left <= 0 -> null
        left < 60 -> "$left min left"
        else -> "${left / 60} h ${left % 60} min left"
    }
}

/**
 * The last card of Jump Back In while device access isn't connected: a quiet way in to seeing the
 * highlighted app's shows here instead.
 */
@Composable
internal fun ConnectShowsCard(height: Dp, busy: Boolean, onConnect: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        // Stays enabled while waiting: a disabled card can't keep the focus, which would jump elsewhere.
        onClick = { if (!busy) onConnect() },
        interactionSource = interaction,
        modifier = Modifier.width(height * 1.5f).height(height),
        shape = ClickableSurfaceDefaults.shape(TileShape),
        scale = TvFocus.scale(LocalLook.current.focusZoom.scale),
        border = tileBorder(),
        glow = TvFocus.glow(18.dp, FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * focusPulse(focused)))),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassFill.copy(alpha = GlassFill.alpha * 0.6f),
            focusedContainerColor = GlassFillFocused,
            contentColor = TextSecondary,
            focusedContentColor = TextPrimary,
        ),
    ) {
        Column(
            Modifier.fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(6.dp))
            Text(
                if (busy) "Waiting for the TV…" else "See your shows here",
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
            if (!busy) Text("Connect", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        }
    }
}

/** The last card of On Now: every channel, in Live TV (the guide is a press away there). */
@Composable
private fun AllChannelsCard(height: Dp, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Surface(
        onClick = onClick,
        interactionSource = interaction,
        modifier = Modifier.width(height * 1.2f).height(height),
        shape = ClickableSurfaceDefaults.shape(TileShape),
        scale = TvFocus.scale(LocalLook.current.focusZoom.scale),
        border = tileBorder(),
        glow = TvFocus.glow(18.dp, FocusGlow.copy(alpha = FocusGlow.alpha * (0.55f + 0.45f * focusPulse(focused)))),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = GlassFill.copy(alpha = GlassFill.alpha * 0.6f),
            focusedContainerColor = GlassFillFocused,
            contentColor = TextSecondary,
            focusedContentColor = TextPrimary,
        ),
    ) {
        Column(
            Modifier.fillMaxSize().padding(14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.Menu, contentDescription = null, modifier = Modifier.size(26.dp))
            Spacer(Modifier.height(6.dp))
            Text("All Channels", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 1)
            Text("in Live TV", style = MaterialTheme.typography.labelMedium, color = TextSecondary, maxLines = 1)
        }
    }
}
