package com.example.velashelf.ui.livetv

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import kotlinx.coroutines.launch
import com.example.velashelf.livetv.Channel
import com.example.velashelf.livetv.Programme
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.TvFocus
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.FocusSurface
import com.example.velashelf.ui.theme.OnFocusSurface
import com.example.velashelf.ui.theme.Ink
import com.example.velashelf.ui.theme.LiveRed
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary
import kotlin.math.max
import kotlin.math.min

private val ChannelColumn = 230.dp
private val RowHeight = 70.dp
private const val DP_PER_MINUTE = 4.4f
private const val MINUTE_MS = 60_000L
private const val SLOT_MS = 30 * MINUTE_MS
private const val HOUR_MS = 60 * MINUTE_MS

/** One block in a channel's row: a programme, or a stretch with no guide data ([programme] null). */
private class GuideCell(val programme: Programme?, val start: Long, val end: Long)

private fun widthOf(start: Long, end: Long): Dp = ((end - start) / MINUTE_MS.toFloat() * DP_PER_MINUTE).dp

/** Lays [programmes] out between [from] and [until], filling any gaps so the row has no holes. */
private fun cellsFor(programmes: List<Programme>, from: Long, until: Long): List<GuideCell> {
    val cells = ArrayList<GuideCell>()
    var cursor = from
    for (p in programmes) {
        if (p.end <= cursor || p.start >= until) continue
        val start = max(p.start, cursor)
        if (start > cursor) fillEmpty(cells, cursor, start)
        val end = min(p.end, until)
        if (end > start) cells += GuideCell(p, start, end)
        cursor = max(cursor, end)
    }
    if (cursor < until) fillEmpty(cells, cursor, until)
    return cells
}

/** Empty time becomes blocks of at most an hour, so the row can still be stepped through. */
private fun fillEmpty(cells: MutableList<GuideCell>, from: Long, until: Long) {
    var t = from
    while (t < until) {
        val end = min(until, (t / HOUR_MS + 1) * HOUR_MS)
        cells += GuideCell(null, t, end)
        t = end
    }
}

/**
 * Full-screen programme grid: times across the top, channels down the left, one block per show.
 * OK tunes the focused block's channel. Holding OK, on a show or on the channel name at the far
 * left, opens that channel's options (favorite or not).
 */
@Composable
internal fun GuideGrid(
    channels: List<Channel>,
    currentUrl: String,
    favorites: Set<String>,
    guide: Map<String, List<Programme>>,
    now: Long,
    formatTime: (Long) -> String,
    onSelect: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
) {
    // The grid starts at the last half hour and runs to the end of the guide data (3 to 12 hours).
    val from = remember { now / SLOT_MS * SLOT_MS }
    val until = remember(guide) {
        val last = guide.values.maxOfOrNull { list -> list.maxOfOrNull { it.end } ?: 0L } ?: 0L
        val rounded = (last + SLOT_MS - 1) / SLOT_MS * SLOT_MS
        rounded.coerceIn(from + 3 * HOUR_MS, from + 12 * HOUR_MS)
    }
    // Starred channels first, each group in channel order. Starring or un-starring a channel shows
    // its star at once, but it only moves once focus goes to another channel: moving it while it
    // has focus would carry focus off to the top, away from the channels still to be starred.
    var shownFavorites by remember { mutableStateOf(favorites) }
    val ordered = remember(channels, shownFavorites) {
        channels.filter { it.url in shownFavorites } + channels.filter { it.url !in shownFavorites }
    }
    val currentRow = ordered.indexOfFirst { it.url == currentUrl }.coerceAtLeast(0)

    val scroll = rememberScrollState()
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentRow - 2).coerceAtLeast(0))
    val startFocus = remember { FocusRequester() }
    var focusedChannel by remember { mutableStateOf<Channel?>(null) }
    var focusedCell by remember { mutableStateOf<GuideCell?>(null) }
    var options by remember { mutableStateOf<Channel?>(null) }
    LaunchedEffect(Unit) { startFocus.requestFocusSafely() }
    val reorderScope = rememberCoroutineScope()
    // Called as focus lands on [channel]: catches the order up, unless it's the channel just changed.
    // The row being focused stays at the same height on screen: left alone, the list would keep
    // whichever row was at its top in view, and when that's the one moving it would follow it away.
    fun settleOrder(channel: Channel) {
        if (shownFavorites == favorites) return
        val changed = (shownFavorites - favorites) + (favorites - shownFavorites)
        if (channel.url in changed) return
        val layout = listState.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.key == channel.url }
        shownFavorites = favorites
        if (row == null) return
        // Held where it is, but never partly off screen: at an edge, the list would have been
        // scrolling it into view for this same press.
        val lastFit = (layout.viewportEndOffset - layout.afterContentPadding - row.size).coerceAtLeast(0)
        val offset = row.offset.coerceIn(0, lastFit)
        val newOrder = channels.filter { it.url in favorites } + channels.filter { it.url !in favorites }
        val index = newOrder.indexOfFirst { it.url == channel.url }
        if (index >= 0) reorderScope.launch { listState.scrollToItem(index, -offset) }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(Ink.copy(alpha = 0.95f))
            .padding(start = 48.dp, end = 48.dp, top = 36.dp),
    ) {
        // What the focused block is.
        Row(Modifier.fillMaxWidth().height(112.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                val channel = focusedChannel
                val cell = focusedCell
                Text(
                    channel?.let { listOf(it.number, it.name).filter { s -> s.isNotBlank() }.joinToString("  ") }.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary,
                    maxLines = 1,
                )
                Text(
                    cell?.programme?.title ?: if (cell != null) "No guide information" else "",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cell != null) {
                    Text(
                        listOfNotNull(
                            "${formatTime(cell.programme?.start ?: cell.start)} – ${formatTime(cell.programme?.end ?: cell.end)}",
                            cell.programme?.subtitle,
                        ).joinToString("  ·  "),
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Guide", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                Text(
                    "OK watch  ·  Hold OK for options and favorites  ·  Back close",
                    style = MaterialTheme.typography.labelMedium,
                    color = TextTertiary,
                )
            }
        }

        // Time ruler; scrolls with the rows below.
        Row(Modifier.fillMaxWidth().height(30.dp)) {
            Spacer(Modifier.width(ChannelColumn))
            Row(Modifier.weight(1f).horizontalScroll(scroll, enabled = false)) {
                var t = from
                while (t < until) {
                    Text(
                        formatTime(t),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (t <= now && now < t + SLOT_MS) TextPrimary else TextSecondary,
                        modifier = Modifier.width(widthOf(t, t + SLOT_MS)).padding(start = 6.dp),
                        maxLines = 1,
                    )
                    t += SLOT_MS
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 40.dp),
        ) {
            items(ordered, key = { it.url }) { channel ->
                val playing = channel.url == currentUrl
                val cells = remember(guide[channel.url], from, until) {
                    cellsFor(guide[channel.url].orEmpty(), from, until)
                }
                val startIndex = cells.indexOfFirst { it.start <= now && now < it.end }.coerceAtLeast(0)
                Row(Modifier.fillMaxWidth().height(RowHeight)) {
                    ChannelCell(
                        channel,
                        playing,
                        favorite = channel.url in favorites,
                        onClick = { onSelect(channel) },
                        onLongClick = { options = channel },
                        onFocused = {
                            settleOrder(channel)
                            focusedChannel = channel
                            focusedCell = cells.getOrNull(startIndex)
                        },
                    )
                    Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(scroll)) {
                        Row(
                            Modifier.fillMaxHeight().drawWithContent {
                                drawContent()
                                // "Now" line.
                                val x = widthOf(from, now).toPx()
                                drawLine(LiveRed, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
                            },
                        ) {
                            cells.forEachIndexed { i, cell ->
                                ProgrammeCell(
                                    cell = cell,
                                    airing = cell.start <= now && now < cell.end,
                                    formatTime = formatTime,
                                    onClick = { onSelect(channel) },
                                    onLongClick = { options = channel },
                                    onFocused = {
                                        settleOrder(channel)
                                        focusedChannel = channel
                                        focusedCell = cell
                                    },
                                    modifier = if (playing && i == startIndex) Modifier.focusRequester(startFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    options?.let { channel ->
        ChannelOptionsDialog(
            channel = channel,
            favorite = channel.url in favorites,
            onToggleFavorite = { onToggleFavorite(channel) },
            onDismiss = { options = null },
            onWatch = {
                options = null
                onSelect(channel)
            },
        )
    }
}

/** The channel's name at the left of its row: OK watches it, holding OK opens its options. */
@Composable
private fun ChannelCell(
    channel: Channel,
    playing: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
) {
    Box(Modifier.width(ChannelColumn).fillMaxHeight().padding(end = 8.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = Modifier.fillMaxSize().onFocusChanged { if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            scale = TvFocus.scale(1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TextPrimary.copy(alpha = if (playing) 0.14f else 0.05f),
                contentColor = TextPrimary,
                focusedContainerColor = FocusSurface,
                focusedContentColor = OnFocusSurface,
            ),
        ) {
            val content = LocalContentColor.current
            Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val star: @Composable () -> Unit = {
                        Icon(Icons.Filled.Star, contentDescription = "Favorite", tint = content, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                    }
                    if (channel.number.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(channel.number, style = MaterialTheme.typography.titleMedium, color = content)
                            Spacer(Modifier.width(8.dp))
                            if (favorite) star()
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // No number to sit beside: the star goes in front of the name.
                        if (favorite && channel.number.isBlank()) star()
                        Text(
                            channel.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = content.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (playing) Box(Modifier.size(9.dp).clip(CircleShape).background(LiveRed))
            }
        }
    }
}

@Composable
private fun ProgrammeCell(
    cell: GuideCell,
    airing: Boolean,
    formatTime: (Long) -> String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val width = widthOf(cell.start, cell.end)
    Box(Modifier.width(width).fillMaxHeight().padding(end = 4.dp)) {
        Surface(
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier.fillMaxSize().onFocusChanged { if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(12.dp)),
            // No zoom: neighbouring blocks sit edge to edge.
            scale = TvFocus.scale(1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = TextPrimary.copy(alpha = if (airing) 0.16f else 0.07f),
                contentColor = TextPrimary,
                focusedContainerColor = FocusSurface,
                focusedContentColor = OnFocusSurface,
            ),
        ) {
            val content = LocalContentColor.current
            Column(
                Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    cell.programme?.title ?: "No information",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (cell.programme != null) content else content.copy(alpha = 0.45f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (cell.programme != null && width > 110.dp) {
                    Text(
                        "${formatTime(cell.programme.start)} – ${formatTime(cell.programme.end)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = content.copy(alpha = 0.65f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** What holding OK on a channel offers: star or un-star it, and (from the guide) watch it. */
@Composable
internal fun ChannelOptionsDialog(
    channel: Channel,
    favorite: Boolean,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit,
    onWatch: (() -> Unit)? = null,
    /** While watching: lines the sound up with the picture. */
    onSoundSync: (() -> Unit)? = null,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocusSafely() }
    GlassDialog(
        title = listOf(channel.number, channel.name).filter { it.isNotBlank() }.joinToString("  "),
        onDismiss = onDismiss,
        message = if (favorite) {
            "In your favorites, at the top of the guide."
        } else {
            "Favorites sit at the top of the guide and come first when you surf."
        },
        width = if (onSoundSync != null) 780 else 640,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassButton(
                if (favorite) "Remove from Favorites" else "Add to Favorites",
                icon = Icons.Filled.Star,
                onClick = {
                    onToggleFavorite()
                    onDismiss()
                },
                modifier = Modifier.focusRequester(first),
            )
            if (onWatch != null) GlassButton("Watch", onClick = onWatch)
            if (onSoundSync != null) GlassButton("Sound Sync", onClick = onSoundSync)
            GlassButton("Cancel", onClick = onDismiss)
        }
    }
}
