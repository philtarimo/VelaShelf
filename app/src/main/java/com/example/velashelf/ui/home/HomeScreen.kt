package com.example.velashelf.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassStroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.AppsLayout
import com.example.velashelf.data.HomeState
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.ui.components.bleedHorizontal
import com.example.velashelf.ui.components.requestFocusSafely
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.TextTertiary

private val SidePadding = 56.dp
private val ColumnGap = 28.dp
private val TrayOverhang = 20.dp // how far the favorites tray extends past the cards
private val TrayPadding = 12.dp // tray space above and below the cards
private const val FAVORITE_COLUMNS = 6
private const val SECTIONS_START = 2 // hero and favorites come first
private const val DEFAULT_FOCUS = "__default__"
private const val FAVORITES = "dock"

/** A titled run of apps below Favorites. Grid layouts have one; Shelves has one per app type. */
private class Section(val key: String, val title: String, val apps: List<LauncherApp>)

/** Where a tile sits: its row ([FAVORITES] or a section key) and its position in that row. */
private class Location(val row: String, val index: Int, val sectionIndex: Int)

private data class FocusTarget(
    val id: String,
    val expectFavorite: Boolean? = null,
    val expectIndex: Int? = null,
    val landed: Boolean = false,
)

class HomeActions(
    val onLaunch: (LauncherApp) -> Unit,
    val onOpenLiveTv: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onManageApps: () -> Unit,
    val onTogglePin: (String) -> Unit,
    /** Swap an app with the neighbouring app (second id) in its row. */
    val onMove: (String, String) -> Unit,
    val onHide: (String) -> Unit,
    val onAppInfo: (LauncherApp) -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: HomeState,
    appsLayout: AppsLayout,
    previewChannel: PreviewChannel?,
    liveTvOpened: Boolean,
    weather: WeatherNow?,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    lastFocusedId: String?,
    onFocusedIdChange: (String) -> Unit,
    actions: HomeActions,
) {
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val dockState = rememberLazyListState()
    val rowStates = remember { mutableMapOf<String, LazyListState>() }
    fun rowState(key: String) = rowStates.getOrPut(key) { LazyListState() }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requesterFor(id: String) = requesters.getOrPut(id) { FocusRequester() }

    val scrollingRows = appsLayout == AppsLayout.SHELVES || appsLayout == AppsLayout.CAROUSEL
    val columns = when (appsLayout) {
        AppsLayout.LARGE -> 3
        AppsLayout.COMPACT -> 8
        else -> 6
    }
    val sections = remember(state.grid, appsLayout) {
        when (appsLayout) {
            AppsLayout.SHELVES -> listOf(
                Section("row:tv", "TV Apps", state.grid.filter { it.isLeanback }),
                Section("row:mobile", "Mobile Apps", state.grid.filter { !it.isLeanback }),
            )
            else -> listOf(Section("row:all", "All Apps", state.grid))
        }.filter { it.apps.isNotEmpty() }
    }

    fun locate(id: String): Location? {
        val favorite = state.dock.indexOfFirst { it.id == id }
        if (favorite >= 0) return Location(FAVORITES, favorite, -1)
        sections.forEachIndexed { s, section ->
            val i = section.apps.indexOfFirst { it.id == id }
            if (i >= 0) return Location(section.key, i, s)
        }
        return null
    }

    var heroId by remember { mutableStateOf(lastFocusedId) }
    var menuApp by remember { mutableStateOf<LauncherApp?>(null) }
    // Tile that should own focus. After a favorite / move edit the DataStore write lands
    // asynchronously, so we wait until the tile shows up where we expect it, and ignore the focus
    // Compose hands to some other tile while the old one is disposed. Once landed, any user focus
    // change clears it.
    var pendingFocus by remember {
        mutableStateOf<FocusTarget?>(FocusTarget(lastFocusedId ?: DEFAULT_FOCUS))
    }

    val heroApp = state.dock.firstOrNull { it.id == heroId } ?: state.dock.firstOrNull()

    fun tileFocused(id: String) {
        val pending = pendingFocus
        if (pending != null && pending.landed && pending.id != id) pendingFocus = null
        onFocusedIdChange(id)
    }

    // The user moved to something that isn't an app tile (settings gear, Add / Manage): stop
    // holding focus on the last tile, or the next app install would pull focus back to it.
    val releaseOnFocus = Modifier.onFocusChanged {
        if (it.hasFocus && pendingFocus?.landed == true) pendingFocus = null
    }

    LaunchedEffect(pendingFocus, state, appsLayout) {
        val request = pendingFocus ?: return@LaunchedEffect
        if (!state.loaded) return@LaunchedEffect
        val found = locate(request.id)
        if (found != null) {
            val stale = (request.expectFavorite != null && request.expectFavorite != (found.row == FAVORITES)) ||
                (request.expectIndex != null && request.expectIndex != found.index)
            if (stale) return@LaunchedEffect // state hasn't caught up with the edit yet
        }
        val target = request.id.takeIf { found != null }
            ?: state.dock.firstOrNull()?.id
            ?: state.grid.firstOrNull()?.id
            ?: return@LaunchedEffect
        val place = found ?: locate(target) ?: return@LaunchedEffect
        when {
            place.row == FAVORITES -> {
                if (dockState.layoutInfo.visibleItemsInfo.none { it.key == target }) dockState.scrollToItem(place.index)
                if (gridState.firstVisibleItemIndex > 1) gridState.scrollToItem(0)
            }
            scrollingRows -> {
                if (gridState.layoutInfo.visibleItemsInfo.none { it.key == place.row }) {
                    gridState.scrollToItem(SECTIONS_START + place.sectionIndex)
                }
                val row = rowState(place.row)
                if (row.layoutInfo.visibleItemsInfo.none { it.key == target }) row.scrollToItem(place.index)
            }
            // Grid layouts: the section's title is one item, then its tiles.
            gridState.layoutInfo.visibleItemsInfo.none { it.key == target } ->
                gridState.scrollToItem(SECTIONS_START + 1 + place.index)
        }
        if (requesterFor(target).requestFocusSafely()) {
            pendingFocus = FocusTarget(target, landed = true)
        }
    }

    fun onTileClick(app: LauncherApp) {
        if (app.isLiveTv) actions.onOpenLiveTv() else actions.onLaunch(app)
    }

    @Composable
    fun Tile(app: LauncherApp, modifier: Modifier, isFavorite: Boolean = false) {
        AppTile(
            app = app,
            loadArtwork = loadArtwork,
            onClick = { onTileClick(app) },
            onLongClick = { menuApp = app },
            onFocused = {
                if (isFavorite) {
                    heroId = app.id
                    // Favorites always show with the full hero above them.
                    scope.launch { gridState.animateScrollToItem(0) }
                }
                tileFocused(app.id)
            },
            focusRequester = requesterFor(app.id),
            modifier = modifier,
        )
    }

    // On TVs Compose pins the focused item 30% down its scroll container, which would push the
    // hero off screen as soon as a favorite is focused. Scroll only as far as needed instead,
    // keeping room below the card for its name.
    val density = LocalDensity.current
    val bringIntoView = remember(density) {
        val before = with(density) { 24.dp.toPx() }
        val after = with(density) { 56.dp.toPx() }
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val start = offset - before
                val end = offset + size + after
                return when {
                    start >= 0f && end <= containerSize -> 0f
                    start < 0f && end > containerSize -> 0f
                    start < 0f -> start
                    else -> end - containerSize
                }
            }
        }
    }

    // Ambient light: the screen glows softly in the colours of whatever app is focused, fading
    // from one to the next as you move. It stays put while the rows scroll underneath.
    val ambientApp = state.all.firstOrNull { it.id == lastFocusedId } ?: heroApp
    var ambientTarget by remember { mutableStateOf(Color.Transparent) }
    LaunchedEffect(ambientApp?.id) {
        val app = ambientApp ?: return@LaunchedEffect
        ambientTarget = loadArtwork(app).tint ?: Color.Transparent
    }
    val ambient = animateColorAsState(ambientTarget, tween(durationMillis = 700), label = "ambient")

    BoxWithConstraints(
        Modifier.fillMaxSize().drawBehind {
            val glow = ambient.value
            if (glow.alpha > 0f) {
                drawRect(
                    Brush.radialGradient(
                        0f to glow.copy(alpha = glow.alpha * 0.40f),
                        0.55f to glow.copy(alpha = glow.alpha * 0.12f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.78f, -size.height * 0.08f),
                        radius = size.width * 0.78f,
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        0f to glow.copy(alpha = glow.alpha * 0.14f),
                        1f to Color.Transparent,
                        center = Offset(size.width * 0.04f, size.height),
                        radius = size.width * 0.5f,
                    )
                )
            }
        },
    ) {
      CompositionLocalProvider(LocalBringIntoViewSpec provides bringIntoView) {
        val heroHeight = maxHeight * 0.45f
        val contentWidth = maxWidth - SidePadding * 2
        val favoriteWidth = (contentWidth - ColumnGap * (FAVORITE_COLUMNS - 1)) / FAVORITE_COLUMNS
        // Carousel shows three big cards with the fourth peeking in.
        val rowTileWidth: Dp =
            if (appsLayout == AppsLayout.CAROUSEL) (contentWidth - ColumnGap * 3) / 3.3f else favoriteWidth

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = SidePadding, end = SidePadding, bottom = 64.dp),
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "hero", span = { GridItemSpan(maxLineSpan) }) {
                TopShelf(
                    app = heroApp,
                    height = heroHeight,
                    previewChannel = previewChannel,
                    liveTvOpened = liveTvOpened,
                    loadArtwork = loadArtwork,
                    modifier = Modifier.bleedHorizontal(SidePadding),
                    statusBar = {
                        StatusBar(
                            onSettings = actions.onOpenSettings,
                            weather = weather,
                            // The idle Live TV hero shows its own large clock.
                            showClock = !(heroApp?.isLiveTv == true && previewChannel == null && liveTvOpened),
                            modifier = releaseOnFocus
                                .align(Alignment.TopEnd)
                                .padding(top = 32.dp, end = SidePadding + 8.dp),
                        )
                    },
                )
            }

            item(key = FAVORITES, span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.fillMaxWidth().bleedHorizontal(SidePadding)) {
                    RowTitle("Favorites")
                    if (state.dock.isEmpty() && state.loaded) {
                        Text(
                            "Long-press any app and choose Add to Favorites.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextTertiary,
                            modifier = Modifier.padding(start = SidePadding + 4.dp, top = 12.dp, bottom = 20.dp),
                        )
                    }
                    LazyRow(
                        state = dockState,
                        // tvOS-style dock: the favorites sit in a translucent glass tray.
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).drawBehind {
                            if (state.dock.isEmpty()) return@drawBehind
                            val inset = (SidePadding - TrayOverhang).toPx()
                            // Wrap the cards only; the focused card's name appears just below the tray.
                            val trayHeight = (favoriteWidth * 9f / 16f + TrayPadding * 2).toPx()
                            val area = Size(size.width - inset * 2, trayHeight)
                            val radius = CornerRadius(28.dp.toPx())
                            drawRoundRect(GlassFill, Offset(inset, 0f), area, radius)
                            drawRoundRect(GlassStroke, Offset(inset, 0f), area, radius, style = Stroke(1.dp.toPx()))
                        },
                        contentPadding = PaddingValues(horizontal = SidePadding, vertical = TrayPadding),
                        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
                    ) {
                        itemsIndexed(state.dock, key = { _, app -> app.id }) { _, app ->
                            Tile(app, Modifier.width(favoriteWidth), isFavorite = true)
                        }
                    }
                }
            }

            sections.forEach { section ->
                if (scrollingRows) {
                    item(key = section.key, span = { GridItemSpan(maxLineSpan) }) {
                        Column(Modifier.fillMaxWidth().bleedHorizontal(SidePadding)) {
                            RowTitle(section.title)
                            LazyRow(
                                state = rowState(section.key),
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = SidePadding, vertical = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(ColumnGap),
                            ) {
                                itemsIndexed(section.apps, key = { _, app -> app.id }) { _, app ->
                                    Tile(app, Modifier.width(rowTileWidth))
                                }
                            }
                        }
                    }
                } else {
                    item(key = section.key, span = { GridItemSpan(maxLineSpan) }) {
                        RowTitle(section.title, Modifier.bleedHorizontal(SidePadding))
                    }
                    itemsIndexed(section.apps, key = { _, app -> app.id }) { _, app ->
                        Tile(app, Modifier.padding(vertical = 12.dp))
                    }
                }
            }

            item(key = "manage") {
                ManageAppsTile(
                    onClick = actions.onManageApps,
                    compact = appsLayout == AppsLayout.COMPACT,
                    modifier = releaseOnFocus
                        .padding(vertical = 12.dp)
                        .then(if (scrollingRows) Modifier.width(favoriteWidth) else Modifier),
                )
            }
        }
      }
    }

    menuApp?.let { app ->
        val place = locate(app.id)
        val isFavorite = place?.row == FAVORITES
        val row = when {
            place == null -> emptyList()
            isFavorite -> state.dock
            else -> sections[place.sectionIndex].apps
        }
        val index = place?.index ?: -1
        AppContextMenu(
            app = app,
            isPinned = isFavorite,
            canMoveLeft = index > 0,
            canMoveRight = index in 0 until row.lastIndex,
            onDismiss = {
                menuApp = null
                pendingFocus = FocusTarget(app.id)
            },
            onTogglePin = {
                actions.onTogglePin(app.id)
                menuApp = null
                pendingFocus = FocusTarget(app.id, expectFavorite = !isFavorite)
            },
            onMoveLeft = {
                actions.onMove(app.id, row[index - 1].id)
                menuApp = null
                pendingFocus = FocusTarget(app.id, expectFavorite = isFavorite, expectIndex = index - 1)
            },
            onMoveRight = {
                actions.onMove(app.id, row[index + 1].id)
                menuApp = null
                pendingFocus = FocusTarget(app.id, expectFavorite = isFavorite, expectIndex = index + 1)
            },
            onHide = {
                val neighbor = row.getOrNull(index + 1) ?: row.getOrNull(index - 1)
                actions.onHide(app.id)
                menuApp = null
                pendingFocus = FocusTarget(neighbor?.id ?: DEFAULT_FOCUS)
            },
            onAppInfo = {
                menuApp = null
                pendingFocus = FocusTarget(app.id)
                actions.onAppInfo(app)
            },
        )
    }
}

/** Row heading. Rows bleed past the grid's side padding, so the title re-applies it. */
@Composable
private fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        color = TextPrimary.copy(alpha = 0.86f),
        modifier = modifier.fillMaxWidth().padding(start = SidePadding + 4.dp, top = 8.dp),
    )
}
