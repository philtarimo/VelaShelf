package com.example.velashelf.ui.home

import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.platform.LocalContext
import com.example.velashelf.data.PopularOn
import com.example.velashelf.data.Titles
import com.example.velashelf.data.WatchItem
import com.example.velashelf.data.toMediaItem
import com.example.velashelf.data.LiveTvApps
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.produceState
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.livetv.Channel
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.velashelf.ui.theme.GlassPanel
import androidx.compose.material.icons.filled.Menu
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawscope.translate
import com.example.velashelf.ui.components.SmoothCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import kotlin.time.Duration.Companion.milliseconds
import com.example.velashelf.R
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.AppArtwork
import com.example.velashelf.data.AppsLayout
import com.example.velashelf.data.Folder
import com.example.velashelf.data.HomeClock
import com.example.velashelf.data.TopBarPosition
import com.example.velashelf.player.PlaybackStatus
import com.example.velashelf.player.PreviewGuard
import com.example.velashelf.data.HomeRow
import com.example.velashelf.data.HomeState
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.MediaItem
import com.example.velashelf.data.PicksChannel
import com.example.velashelf.data.Profile
import com.example.velashelf.data.RowsPrefs
import com.example.velashelf.data.TvContentState
import com.example.velashelf.data.TvInput
import com.example.velashelf.data.WeatherNow
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.TextEntryDialog
import com.example.velashelf.ui.components.bleedHorizontal
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.theme.Accent
import com.example.velashelf.ui.theme.GlassFill
import com.example.velashelf.ui.theme.GlassStroke
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

private const val PreviewTries = 3 // the last channel watched and two more
private const val DeadPreviewMemoryMs = 15 * 60_000L // then the last channel is tried again

private fun Channel.asPreview() = PreviewChannel(number, name, url)

private val SidePadding = 56.dp
private val ColumnGap = 28.dp
private val ShelfCardHeight = 132.dp // a little shorter than the media rows, so the shelf fits above Favorites
private val ShelfHeight = 222.dp // the heading, cards, their focus room, the one-line name under the focused one and a little air

// On a TV's usual 960 dp width these leave the next card peeking about a quarter in at the right
// edge: plainly part of the row, so it reads as one that scrolls, without looking squeezed.
private val ShelfGap = 24.dp // wide enough that a focused card, which grows, doesn't touch its neighbours
private val RecentTileHeight = 144.dp // Jump Back In: three apps and a quarter of the fourth
private val TrayOverhang = 20.dp // how far the favorites tray extends past the cards
private val TrayPadding = 12.dp // tray space above and below the cards
private const val DEFAULT_FOCUS = "__default__"

// Whether the start-up animation has played in this run of the app.
private var introPlayed = false
private const val FAVORITES = "dock"

/** A titled run of apps. Grid layouts have one; Shelves has one per app type. */
private class Section(val key: String, val title: String, val apps: List<LauncherApp>)

/** Where a tile sits: its row ([FAVORITES] or a section key) and its position in that row. */
private class Location(val row: String, val index: Int, val sectionIndex: Int)

private data class FocusTarget(
    val id: String,
    val expectFavorite: Boolean? = null,
    val expectIndex: Int? = null,
    val landed: Boolean = false,
)

/**
 * Move mode for one app: its row's order (as ids) while it's being rearranged.
 *
 * [group] is who it may trade places with: favorites stay among favorites and other apps among
 * other apps (they share a row when the Favorites row is hidden), and in Shelves TV apps stay
 * among TV apps. [done] is set once OK is pressed: the new order stays on screen until the
 * saved one arrives, so nothing jumps back for a moment.
 */
private class MoveState(
    val appId: String,
    val inDock: Boolean,
    val order: List<String>,
    val group: Set<String>,
    val done: Boolean = false,
) {
    /** [apps] in this order; as they are if the row changed underneath (an app installed). */
    fun arrange(apps: List<LauncherApp>): List<LauncherApp> {
        val byId = apps.associateBy { it.id }
        val arranged = order.mapNotNull { byId[it] }
        return if (arranged.size == apps.size) arranged else apps
    }

    /** Moved [steps] places along its group (negative is back), others shifting to make room. */
    fun shift(steps: Int): MoveState {
        val slots = order.indices.filter { order[it] in group }
        val ids = slots.map { order[it] }
        val from = ids.indexOf(appId)
        val to = (from + steps).coerceIn(0, ids.lastIndex)
        if (from < 0 || to == from) return this
        val moved = ids.toMutableList().apply { add(to, removeAt(from)) }
        val next = order.toMutableList()
        slots.forEachIndexed { i, slot -> next[slot] = moved[i] }
        return MoveState(appId, inDock, next, group)
    }

    fun finished() = MoveState(appId, inDock, order, group, done = true)
}

/** What the top shelf holds for the highlighted favorite. */
private sealed interface ShelfContent {
    /** Nothing: the wallpaper (or Live TV's picture) has the space. */
    data object None : ShelfContent

    /** What's on now across the channels: for Live TV, and for other apps with nothing of their own to show. */
    data object OnNow : ShelfContent

    /** The app's own shows: Continue Watching first, then its suggestions. */
    data class Shows(val appId: String) : ShelfContent

    /** What.s popular on the app.s streaming service, from TMDB, when it has no shows of its own. */
    data class Popular(val appId: String) : ShelfContent

    /** Jump Back In: the apps opened last. */
    data object Recents : ShelfContent

    /** No channels: the free live-TV apps installed (Pluto TV, Tubi, Plex…) instead. */
    data object LiveApps : ShelfContent

}

/** One item of the Home grid, in display order. */
private sealed interface Entry {
    val key: String
    val fullWidth: Boolean get() = true

    data object Hero : Entry { override val key = "header" }
    data object Shelf : Entry { override val key = "shelf" }
    data object Favorites : Entry { override val key = FAVORITES }
    class Title(override val key: String, val text: String) : Entry
    class SectionRowEntry(val section: Section) : Entry { override val key = section.key }
    class SectionTile(val app: LauncherApp, val section: Section, val index: Int) : Entry {
        override val key = app.id
        override val fullWidth = false
    }
    data object Manage : Entry {
        override val key = "manage"
        override val fullWidth = false
    }
    class Media(override val key: String, val items: List<MediaItem>) : Entry
    data object Inputs : Entry { override val key = "inputs" }
}

class HomeActions(
    val onLaunch: (LauncherApp) -> Unit,
    val onOpenLiveTv: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onSearch: () -> Unit,
    /** Opens a series or film's own page (a long press on one in the top shelf). */
    val onOpenTitle: (MediaItem) -> Unit,
    /** Opens a series or film in one of the viewer's apps (its search for it, where the app takes one). */
    val onPlayTitle: (MediaItem, LauncherApp) -> Unit,
    val onManageApps: () -> Unit,
    val onTogglePin: (String) -> Unit,
    /** Saves a whole row's new order (the end of Move mode). */
    val onReorder: (List<String>) -> Unit,
    val onHide: (String) -> Unit,
    val onAppInfo: (LauncherApp) -> Unit,
    val onUninstall: (LauncherApp) -> Unit,
    /** What Uninstall can do for an app: remove it, only its updates (it came with the TV), or nothing. */
    val uninstallKind: (LauncherApp) -> com.example.velashelf.data.UninstallKind,
    /** Makes a folder holding the app; returns the folder tile's id. */
    val onCreateFolder: (String) -> String,
    val onAddToFolder: (appId: String, folderId: String) -> Unit,
    val onRemoveFromFolder: (String) -> Unit,
    val onRenameFolder: (folderId: String, name: String) -> Unit,
    val onDeleteFolder: (String) -> Unit,
    val onChangeArt: (String) -> Unit,
    val onResetArt: (String) -> Unit,
    val hasCustomArt: (String) -> Boolean,
    val onToggleLock: (String) -> Unit,
    val onOpenMedia: (MediaItem) -> Unit,
    val onOpenInput: (TvInput) -> Unit,
    val onConnectShell: () -> Unit,
    /** Tunes straight to a channel from On Now. */
    val onWatchChannel: (Channel) -> Unit,
    val onWeather: () -> Unit,
    val onProfile: () -> Unit,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    state: HomeState,
    rows: RowsPrefs,
    tvContent: TvContentState,
    shellBusy: Boolean,
    previewChannel: PreviewChannel?,
    weather: WeatherNow?,
    profile: Profile?,
    glances: GlanceStrip,
    lockedApps: Set<String>,
    /** Kids viewer: editing actions (hide, uninstall, folders…) are left out of the menu. */
    restricted: Boolean,
    idle: Boolean,
    loadArtwork: suspend (LauncherApp) -> AppArtwork,
    lastFocusedId: String?,
    /** Times the remote's Home button was pressed while Home was in front; a press ends Move mode. */
    homePresses: Int = 0,
    /** Channels and guide, for On Now in the top shelf while Live TV is highlighted. */
    liveTv: LiveTvState = LiveTvState(),
    /** This viewer's recently opened app ids, newest first (Jump Back In). */
    recentApps: List<String> = emptyList(),
    /** This viewer's recently watched channels (stream URLs), newest first: On Now leads with them. */
    recentChannels: List<String> = emptyList(),
    /** This viewer's saved series and films (empty for kids viewers). */
    watchlist: List<WatchItem> = emptyList(),
    onFocusedIdChange: (String) -> Unit,
    actions: HomeActions,
) {
    val look = LocalLook.current
    val appsLayout = look.appsLayout
    val scope = rememberCoroutineScope()
    val gridState = rememberLazyGridState()
    val dockState = rememberLazyListState()
    val rowStates = remember { mutableMapOf<String, LazyListState>() }
    fun rowState(key: String) = rowStates.getOrPut(key) { LazyListState() }
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    val settingsFocus = remember { FocusRequester() }
    fun requesterFor(id: String) = requesters.getOrPut(id) { FocusRequester() }

    val visibleRows = rows.visible
    val showFavorites = HomeRow.FAVORITES in visibleRows
    val scrollingRows = appsLayout == AppsLayout.SHELVES || appsLayout == AppsLayout.CAROUSEL
    val delta = look.boxSize.columnDelta
    val columns = when (appsLayout) {
        AppsLayout.LARGE -> 3
        AppsLayout.COMPACT -> 6
        else -> 5
    }.plus(delta).coerceAtLeast(2)
    // Favorites share the apps' columns where the two are close (Grid, Compact), so every box
    // lines up with the one below it. Large Cards keeps bigger apps under them on purpose.
    // It's also how many favorites there can be, so the tray never runs past its edge.
    val favoriteColumns = state.favoriteSlots
    // Move mode: the app being moved and the row's order as it's being rearranged. Home shows
    // that order straight away; it's only saved when the viewer presses OK.
    var moving by remember { mutableStateOf<MoveState?>(null) }
    val dockApps = moving?.takeIf { it.inDock }?.arrange(state.dock) ?: state.dock
    // With Favorites turned off, pinned apps join the others rather than vanishing.
    val baseGrid = if (showFavorites) state.grid else state.dock + state.grid
    val gridApps = moving?.takeIf { !it.inDock }?.arrange(baseGrid) ?: baseGrid
    val sections = remember(gridApps, appsLayout) {
        when (appsLayout) {
            AppsLayout.SHELVES -> listOf(
                Section("row:tv", "TV Apps", gridApps.filter { it.isLeanback }),
                Section("row:mobile", "Mobile Apps", gridApps.filter { !it.isLeanback }),
            )
            else -> listOf(Section("row:all", "Apps", gridApps))
        }.filter { it.apps.isNotEmpty() }
    }

    val plan: List<Entry> = remember(sections, visibleRows, tvContent, scrollingRows, restricted) {
        buildList {
            add(Entry.Hero)
            for (row in visibleRows) when (row) {
                HomeRow.FAVORITES -> {
                    // The top shelf: the highlighted favorite's own shows, just above Favorites.
                    add(Entry.Shelf)
                    add(Entry.Favorites)
                }
                HomeRow.APPS -> {
                    for (section in sections) {
                        if (scrollingRows) {
                            add(Entry.SectionRowEntry(section))
                        } else {
                            // No "Apps" heading: like the favorites tray above, the grid speaks for
                            // itself. Shelves keeps its headings, which tell its two rows apart.
                            if (sections.size > 1) add(Entry.Title(section.key + ":title", section.title))
                            section.apps.forEachIndexed { i, app -> add(Entry.SectionTile(app, section, i)) }
                        }
                    }
                    if (!scrollingRows || sections.isEmpty()) add(Entry.Manage)
                }
                HomeRow.PICKS -> tvContent.picks.forEach { channel: PicksChannel ->
                    add(Entry.Title("picks:${channel.id}:title", channel.name))
                    add(Entry.Media("picks:${channel.id}", channel.items))
                }
                HomeRow.INPUTS -> if (tvContent.inputs.isNotEmpty()) {
                    add(Entry.Title("inputs:title", "Inputs"))
                    add(Entry.Inputs)
                }
            }
        }
    }
    val favoritesIndex = plan.indexOf(Entry.Favorites)
    // Favorites with only the header and the top shelf above them.
    val favoritesAtTop = favoritesIndex >= 0 &&
        plan.subList(0, favoritesIndex).all { it == Entry.Hero || it == Entry.Shelf }
    // Whether the Favorites tray fits on screen under the header and shelf; null until seen. It
    // depends on the rows and on how tall the header is (glances add a line), so it's re-learnt
    // when those change.
    val headerShape = listOf(glances.nowPlaying != null, glances.games.isNotEmpty(), glances.headlines.isNotEmpty(), glances.connection != null)
    var fitsAtTop by remember(plan, headerShape) { mutableStateOf<Boolean?>(null) }
    // The top of Home (header, shelf, favorites) is on screen, rather than scrolled away to the apps.
    val topInView by remember(favoritesIndex) {
        derivedStateOf { gridState.firstVisibleItemIndex <= favoritesIndex.coerceAtLeast(0) }
    }

    // ---- Move mode ----

    /** Scrolls so the app being moved stays in view as it slides along. */
    suspend fun keepInView(m: MoveState) {
        // Positions come from the move's own order: this runs before Home has redrawn with it.
        // Then wait for the redraw, so what's on screen is the new arrangement.
        withFrameNanos { }
        withFrameNanos { }
        val id = m.appId
        if (m.inDock) {
            val index = m.order.indexOf(id).takeIf { it >= 0 } ?: return
            val shown = dockState.layoutInfo.visibleItemsInfo
            if (shown.none { it.key == id } || shown.first().key == id || shown.last().key == id) {
                dockState.animateScrollToItem((index - 1).coerceAtLeast(0))
            }
            return
        }
        // Which section it's in doesn't change while it moves (it only trades places within it).
        val section = sections.firstOrNull { s -> s.apps.any { it.id == id } } ?: return
        val members = section.apps.map { it.id }.toSet()
        val inSection = m.order.filter { it in members }.indexOf(id).takeIf { it >= 0 } ?: return
        if (scrollingRows) {
            val row = rowState(section.key)
            val shown = row.layoutInfo.visibleItemsInfo
            if (shown.none { it.key == id } || shown.first().key == id || shown.last().key == id) {
                row.animateScrollToItem((inSection - 1).coerceAtLeast(0))
            }
        } else {
            if (gridState.layoutInfo.visibleItemsInfo.none { it.key == id }) {
                val first = plan.indexOfFirst { it is Entry.SectionTile && it.section.key == section.key }.takeIf { it >= 0 } ?: return
                gridState.animateScrollToItem((first + inSection - columns).coerceAtLeast(0))
            }
        }
    }

    /** While moving, the arrows move the app, OK keeps the new place and Back puts it back. */
    fun moveKey(event: androidx.compose.ui.input.key.KeyEvent): Boolean {
        val m = moving?.takeUnless { it.done } ?: return false
        val key = event.nativeKeyEvent
        // Up and down only make sense in the grid; Favorites and shelves are single rows.
        val rows = if (m.inDock || scrollingRows) 0 else columns
        val step = when (key.keyCode) {
            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> -1
            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 1
            android.view.KeyEvent.KEYCODE_DPAD_UP -> -rows
            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> rows
            else -> null
        }
        when {
            step != null -> if (key.action == android.view.KeyEvent.ACTION_DOWN && step != 0) {
                val next = m.shift(step)
                moving = next
                scope.launch { keepInView(next) }
            }
            key.keyCode == android.view.KeyEvent.KEYCODE_DPAD_CENTER || key.keyCode == android.view.KeyEvent.KEYCODE_ENTER ->
                if (key.action == android.view.KeyEvent.ACTION_UP) {
                    actions.onReorder(m.order)
                    moving = m.finished()
                }
            // Back, or what stands for it on a game controller (B) or a keyboard (Esc).
            key.keyCode == android.view.KeyEvent.KEYCODE_BACK || key.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_B ||
                key.keyCode == android.view.KeyEvent.KEYCODE_ESCAPE ->
                if (key.action == android.view.KeyEvent.ACTION_UP) moving = null
            // Anything else (volume, play/pause…) works as usual and doesn't end the move. Leaving
            // Home ends it below.
            else -> return false
        }
        return true
    }

    // Leaving Home (another app, a screen of VelaShelf's, the TV sleeping) or pressing the
    // remote's Home button ends a move without saving, so Home never comes back half in it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && moving?.done == false) moving = null
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(homePresses) {
        if (moving?.done == false) moving = null
    }
    // An app installed, updated or removed mid-move changes the row underneath it; the move
    // ends quietly rather than carrying on with a list that no longer matches the screen.
    LaunchedEffect(state.dock, baseGrid) {
        val m = moving?.takeUnless { it.done } ?: return@LaunchedEffect
        val ids = (if (m.inDock) state.dock else baseGrid).map { it.id }.toSet()
        if (ids != m.order.toSet()) moving = null
    }

    // After OK, the new order stays on screen until the saved order reaches Home (or a moment
    // passes, if the save was refused), so the app doesn't jump back and forth.
    LaunchedEffect(moving?.done, state) {
        val m = moving?.takeIf { it.done } ?: return@LaunchedEffect
        val current = (if (m.inDock) state.dock else if (showFavorites) state.grid else state.dock + state.grid).map { it.id }
        if (current == m.order) {
            moving = null
            return@LaunchedEffect
        }
        delay(2.seconds)
        moving = null
    }

    fun locate(id: String): Location? {
        if (showFavorites) {
            val favorite = state.dock.indexOfFirst { it.id == id }
            if (favorite >= 0) return Location(FAVORITES, favorite, -1)
        }
        sections.forEachIndexed { s, section ->
            val i = section.apps.indexOfFirst { it.id == id }
            if (i >= 0) return Location(section.key, i, s)
        }
        return null
    }

    var menuApp by remember { mutableStateOf<LauncherApp?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var folderMenuApp by remember { mutableStateOf<LauncherApp?>(null) }
    var pickFolderFor by remember { mutableStateOf<LauncherApp?>(null) }
    var renameFolder by remember { mutableStateOf<LauncherApp?>(null) }
    // Tile that should own focus. After a favorite / move edit the DataStore write lands
    // asynchronously, so we wait until the tile shows up where we expect it, and ignore the focus
    // Compose hands to some other tile while the old one is disposed. Once landed, any user focus
    // change clears it.
    var pendingFocus by remember {
        mutableStateOf<FocusTarget?>(FocusTarget(lastFocusedId ?: DEFAULT_FOCUS))
    }

    // Live TV highlighted: its live picture shows behind the top of Home.
    var liveTvFocused by remember { mutableStateOf(false) }
    var liveStatus by remember { mutableStateOf(PlaybackStatus.Idle) }
    // Channels that wouldn't play behind Home lately, and when. The picture moves on from them.
    var deadPreviews by remember { mutableStateOf(emptyMap<String, Long>()) }
    // The channel behind Home: the last one watched, or, while that one has no signal, the next of
    // the viewer's recent channels, then the guide's first. Only a few are tried, so a dead aerial
    // doesn't send the tuner through every channel; after that the line says "Signal unavailable".
    val livePreview: PreviewChannel? = run {
        val now = System.currentTimeMillis()
        val dead = deadPreviews.filterValues { now - it < DeadPreviewMemoryMs }.keys
        val byUrl = liveTv.channels.associateBy { it.url }
        val tries = (sequenceOf(previewChannel) + recentChannels.asSequence().map { byUrl[it]?.asPreview() } + liveTv.channels.asSequence().map { it.asPreview() })
            .filterNotNull()
            .distinctBy { it.url }
            .take(PreviewTries)
            .toList()
        tries.firstOrNull { it.url !in dead } ?: tries.lastOrNull()
    }
    // Observed, so it clears as soon as the channel has played properly full screen.
    val previewPaused = livePreview?.url?.let { PreviewGuard.isBlocked(it) } == true
    var statusFocused by remember { mutableStateOf(false) }

    // Top shelf: the last highlighted favorite's own shows (part-way ones first, then its picks).
    // It stays on that app while the viewer moves up into the shelf itself.
    var shelfAppId by remember { mutableStateOf(lastFocusedId) }
    val shelfApp = state.dock.firstOrNull { it.id == shelfAppId } ?: state.dock.firstOrNull()
    fun shelfItemsFor(app: LauncherApp?): List<MediaItem> {
        val pkg = app?.packageName
        if (pkg.isNullOrEmpty() || app.isFolder || app.isLiveTv) return emptyList()
        return (tvContent.upNext.filter { it.packageName == pkg } +
            tvContent.picks.filter { it.packageName == pkg }.flatMap { it.items })
            .distinctBy { it.id }
            .take(12)
    }
    val openFolder = (state.dock + state.grid).firstOrNull { it.id == openFolderId }

    fun tileFocused(id: String) {
        val pending = pendingFocus
        if (pending != null && pending.landed && pending.id != id) pendingFocus = null
        onFocusedIdChange(id)
    }

    // The user moved to something that isn't an app tile (settings gear, Add / Manage, a show):
    // stop holding focus on the last tile, or the next app install would pull focus back to it.
    val releaseOnFocus = Modifier.onFocusChanged {
        if (it.hasFocus && pendingFocus?.landed == true) pendingFocus = null
    }

    val density = LocalDensity.current
    /**
     * Brings the Favorites tray fully on screen. Right under the header, that means scrolling to
     * the top so the header shows too. With a row above it (Up Next), the tray may not fit with
     * everything above, so it's brought up to sit at the bottom of the screen with what's above in view.
     */
    suspend fun showFavoritesRow(animate: Boolean = false) {
        if (favoritesIndex < 0) return
        fun trayFits(): Boolean {
            val info = gridState.layoutInfo
            val tray = info.visibleItemsInfo.firstOrNull { it.key == FAVORITES }
            return tray != null && tray.offset.y >= 0 && tray.offset.y + tray.size.height <= info.viewportSize.height
        }
        val viewport = gridState.layoutInfo.viewportSize.height
        // At the top, the header and shelf show too, but only if the tray still fits under them
        // (a taller header, with glances, can push it over the edge). Once known not to fit, the
        // top isn't tried again, or every move along Favorites would bounce the screen.
        if (favoritesAtTop && fitsAtTop != false) {
            val atTop = gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0
            if (!atTop) if (animate) gridState.animateScrollToItem(0) else gridState.scrollToItem(0)
            fitsAtTop = trayFits()
            if (fitsAtTop == true) return
        } else if (trayFits()) {
            return
        }
        gridState.scrollToItem(favoritesIndex)
        val placed = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == FAVORITES } ?: return
        val room = viewport - placed.offset.y - placed.size.height - with(density) { 16.dp.roundToPx() }
        if (room > 0) gridState.scrollBy(-room.toFloat())
    }

    LaunchedEffect(pendingFocus, state, appsLayout, plan) {
        val request = pendingFocus ?: return@LaunchedEffect
        if (!state.loaded) return@LaunchedEffect
        val found = locate(request.id)
        val waiting =
            // A tile we expect to appear (e.g. a folder just made) isn't on screen yet…
            (found == null && request.expectFavorite != null && !request.landed) ||
                // …or it is, but the edit hasn't reached the screen yet.
                (found != null && ((request.expectFavorite != null && request.expectFavorite != (found.row == FAVORITES)) ||
                    (request.expectIndex != null && request.expectIndex != found.index)))
        if (waiting) {
            // Any state change restarts this effect. If none comes (the edit did nothing),
            // stop expecting and just put focus back on the tile, or the nearest one.
            delay(3.seconds)
            pendingFocus = FocusTarget(request.id)
            return@LaunchedEffect
        }
        val target = request.id.takeIf { found != null }
            ?: state.dock.firstOrNull()?.takeIf { showFavorites }?.id
            ?: sections.firstOrNull()?.apps?.firstOrNull()?.id
            ?: run {
                // No tiles at all (every row turned off): settings is the one place left to go.
                if (settingsFocus.requestFocusSafely()) pendingFocus = null
                return@LaunchedEffect
            }
        val place = found ?: locate(target) ?: return@LaunchedEffect
        when {
            place.row == FAVORITES -> {
                if (dockState.layoutInfo.visibleItemsInfo.none { it.key == target }) dockState.scrollToItem(place.index)
                showFavoritesRow()
            }
            scrollingRows -> {
                if (gridState.layoutInfo.visibleItemsInfo.none { it.key == place.row }) {
                    gridState.scrollToItem(plan.indexOfFirst { it.key == place.row }.coerceAtLeast(0))
                }
                val row = rowState(place.row)
                if (row.layoutInfo.visibleItemsInfo.none { it.key == target }) row.scrollToItem(place.index)
            }
            gridState.layoutInfo.visibleItemsInfo.none { it.key == target } ->
                gridState.scrollToItem(plan.indexOfFirst { it.key == target }.coerceAtLeast(0))
        }
        if (requesterFor(target).requestFocusSafely()) {
            pendingFocus = FocusTarget(target, landed = true)
        }
    }

    fun onTileClick(app: LauncherApp) {
        when {
            app.isFolder -> openFolderId = app.id
            // OK watches the channel the line names, which is another one while the last has no signal.
            app.isLiveTv -> livePreview?.takeIf { it.url != previewChannel?.url }
                ?.let { stand -> liveTv.channels.firstOrNull { it.url == stand.url } }
                ?.let(actions.onWatchChannel)
                ?: actions.onOpenLiveTv()
            else -> actions.onLaunch(app)
        }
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
                    shelfAppId = app.id
                    // Favorites at the top show with the header and top shelf above them. Below
                    // another row they may not fit together, and the usual scrolling keeps the card in view.
                    if (favoritesAtTop) scope.launch { showFavoritesRow(animate = true) }
                }
                tileFocused(app.id)
            },
            focusRequester = requesterFor(app.id),
            modifier = modifier.then(if (app.isLiveTv) Modifier.onFocusChanged { liveTvFocused = it.hasFocus } else Modifier),
            locked = app.id in lockedApps,
            lifted = moving?.let { it.appId == app.id && !it.done } == true,
        )
    }

    // On TVs Compose pins the focused item 30% down its scroll container, which would push the
    // header off screen as soon as a favorite is focused. Scroll only as far as needed instead,
    // keeping room below the card for its name.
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
    val allTiles = state.dock + state.grid

    // ---- What the top shelf shows for the highlighted favorite ----
    // Recently opened apps that are still on Home for this viewer (folders' apps included).
    val recents = remember(recentApps, allTiles, rows.recentApps) {
        if (!rows.recentApps) return@remember emptyList()
        val byId = (allTiles + allTiles.flatMap { it.folderApps }).associateBy { it.id }
        recentApps.mapNotNull { byId[it] }.distinctBy { it.id }
    }
    // On Now, worked out again each minute and whenever the guide or channels change.
    val minute by produceState(System.currentTimeMillis() / 60_000L) {
        while (true) {
            delay(15_000)
            value = System.currentTimeMillis() / 60_000L
        }
    }
    val onNow = remember(liveTv, livePreview?.url, recentChannels, minute) {
        onNowItems(liveTv, livePreview?.url, recentChannels, minute * 60_000L)
    }
    // Free live-TV apps installed, for when there are no channels of VelaShelf's own.
    val context = LocalContext.current
    // Only apps on this viewer's Home (folders included): hidden apps stay hidden, and a kids
    // viewer only sees what a parent allowed.
    val liveApps = remember(allTiles) { LiveTvApps.find(context, allTiles + allTiles.flatMap { it.folderApps }) }
    // Other apps fall back to channels only when Live TV itself is on this viewer's Home.
    val liveOnHome = allTiles.any { it.isLiveTv }
    // "Popular on …" for the streaming apps on Home (favourites first), fetched ahead so the shelf
    // can switch to it at once; an app with nothing of its own can show another's. Not for kids
    // viewers: what's trending isn't chosen for them.
    val popularWanted = rows.popularOn && !restricted
    val popularPackages = remember(allTiles, popularWanted) {
        if (!popularWanted) emptyList()
        else (allTiles + allTiles.flatMap { it.folderApps }).map { it.packageName }.filter { PopularOn.supports(it) }.distinct()
    }
    val popular by produceState(emptyMap<String, List<MediaItem>>(), popularPackages) {
        while (popularPackages.isNotEmpty()) {
            value = popularPackages.associateWith { PopularOn.popular(it) }.filterValues { it.isNotEmpty() }
            delay(60 * 60_000L) // what's popular changes slowly; each service is cached for hours
        }
        value = emptyMap()
    }
    // Saved titles lead the row of the apps that carry them; known to [Titles] so a card can open its page.
    val saved = remember(watchlist) { watchlist.onEach { Titles.remember(it.title) } }
    fun savedFor(packageName: String?): List<MediaItem> =
        if (packageName == null) emptyList() else saved.filter { packageName in it.packages }.map { it.toMediaItem(packageName) }
    val shelfContent: ShelfContent = run {
        // For any other app, the first of: its own shows, what's popular on it, what's on TV now,
        // what's popular on another of the viewer's streaming apps, the apps opened last, and the
        // live-TV apps installed. Jump Back In comes late because its app tiles mostly repeat
        // Favorites just below; it's there for when nothing else is (offline, kids viewers).
        // Never a "Connect" prompt: device access lives in Settings.
        val app = shelfApp
        val ownShelf = app != null && !app.isFolder
        val otherPopular = popularPackages.firstOrNull { it != app?.packageName && popular[it] != null }
            ?.let { pkg -> allTiles.firstOrNull { it.packageName == pkg } ?: allTiles.flatMap { it.folderApps }.firstOrNull { it.packageName == pkg } }
        when {
            app?.isLiveTv == true -> when {
                onNow.isNotEmpty() -> ShelfContent.OnNow
                liveApps.isNotEmpty() -> ShelfContent.LiveApps
                else -> ShelfContent.None
            }
            ownShelf && rows.appShows && !tvContent.needsShell && shelfItemsFor(app).isNotEmpty() -> ShelfContent.Shows(app!!.id)
            ownShelf && (popular[app!!.packageName] != null || savedFor(app.packageName).isNotEmpty()) -> ShelfContent.Popular(app.id)
            liveOnHome && onNow.isNotEmpty() -> ShelfContent.OnNow
            otherPopular != null -> ShelfContent.Popular(otherPopular.id)
            recents.isNotEmpty() -> ShelfContent.Recents
            liveApps.isNotEmpty() -> ShelfContent.LiveApps
            else -> ShelfContent.None
        }
    }
    /** A top-shelf row of app tiles under a heading: Jump Back In, or the live-TV apps. */
    @Composable
    fun AppShelfRow(stateKey: String, headline: String, apps: List<LauncherApp>) {
        Column {
            ShelfHeadline(headline, SidePadding)
            val shelfRowState = rowState(stateKey)
            LazyRow(
                state = shelfRowState,
                modifier = Modifier.fillMaxWidth().fadeEnd(shelfRowState),
                contentPadding = ShelfRowPadding(SidePadding),
                horizontalArrangement = Arrangement.spacedBy(ShelfGap),
            ) {
                items(apps, key = { it.id }) { app ->
                    AppTile(
                        app = app,
                        loadArtwork = loadArtwork,
                        onClick = { onTileClick(app) },
                        onLongClick = {},
                        onFocused = {},
                        focusRequester = remember { FocusRequester() },
                        modifier = Modifier.width(RecentTileHeight * 16f / 9f),
                        locked = app.id in lockedApps,
                    )
                }
            }
        }
    }

    // Live TV's picture stays on while the viewer is anywhere in On Now, not just on its tile.
    // A row whose order changed (the app just opened, the channel just watched, now first) starts
    // again from the left, rather than keeping a scroll that could leave the newest off screen.
    LaunchedEffect(recents.firstOrNull()?.id) { rowState("shelf:recents").scrollToItem(0) }
    LaunchedEffect(onNow.firstOrNull()?.channel?.url) { rowState("shelf:onnow").scrollToItem(0) }
    var shelfFocused by remember { mutableStateOf(false) }
    // The show or film highlighted in the top shelf, for the picture behind Home; null outside it.
    var shelfItem by remember { mutableStateOf<MediaItem?>(null) }
    val liveShown = liveTvFocused || (shelfFocused && shelfContent == ShelfContent.OnNow)

    val ambientApp =allTiles.firstOrNull { it.id == lastFocusedId } ?: state.dock.firstOrNull()
    var ambientTarget by remember { mutableStateOf(Color.Transparent) }
    LaunchedEffect(ambientApp?.id) {
        val app = ambientApp ?: return@LaunchedEffect
        ambientTarget = if (app.isFolder) Accent else loadArtwork(app).tint ?: Color.Transparent
    }
    val ambient = animateColorAsState(ambientTarget, tween(durationMillis = 700), label = "ambient")
    // Idle: the rows fade away so the wallpaper (or video) has the screen to itself.
    val contentAlpha by animateFloatAsState(if (idle) 0f else 1f, tween(if (idle) 1600 else 250), label = "idle")

    // Start-up animation: once, when the TV has just been turned on. Android can also restart the
    // launcher later (on a low-memory stick, after a big game); replaying the logo then would look
    // like a crash, so it's skipped unless the TV booted in the last few minutes.
    val intro = remember {
        if (android.os.SystemClock.elapsedRealtime() > 4 * 60_000L) introPlayed = true
        Animatable(if (introPlayed) 1f else 0f)
    }
    LaunchedEffect(state.loaded) {
        if (!state.loaded || introPlayed) return@LaunchedEffect
        introPlayed = true
        delay(350.milliseconds)
        intro.animateTo(1f, tween(1300, easing = FastOutSlowInEasing))
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().onPreviewKeyEvent { moveKey(it) }.graphicsLayer { alpha = contentAlpha }.drawBehind {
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
        val contentWidth = maxWidth - SidePadding * 2
        val favoriteWidth = (contentWidth - ColumnGap * (favoriteColumns - 1)) / favoriteColumns
        // Carousel shows three big cards with the fourth peeking in.
        val rowTileWidth: Dp =
            if (appsLayout == AppsLayout.CAROUSEL) (contentWidth - ColumnGap * 3) / (3.3f - delta * 0.6f) else favoriteWidth

        // The highlighted favorite's picture fills the screen behind everything, as long as the
        // top of Home is in view (scrolled down to the apps, the wallpaper takes over again).
        // In the top shelf, the highlighted show or film's own picture takes over.
        HomeBackdrop(
            mode = look.backdrop,
            art = shelfApp?.let { BackdropArt(it, shelfItem?.takeIf { shelfFocused }) },
            // Only with the Favorites row on Home: its highlighted app is what the picture is of.
            artActive = !idle && topInView && favoritesIndex >= 0,
            // Its own shows first, then (not for kids viewers: [popular] is empty for them) what's popular on it.
            showArtFor = { app ->
                shelfItemsFor(app).firstOrNull()?.imageUri ?: popular[app.packageName]?.firstOrNull()?.imageUri
            },
            loadArtwork = loadArtwork,
            channel = livePreview,
            // Not while Home has faded to the wallpaper: nobody would see it.
            liveActive = liveShown && !idle && !previewPaused,
            onLiveStatus = { status ->
                liveStatus = status
                // No signal: next time round (straight away) the picture moves on to another channel.
                if (status == PlaybackStatus.Error) livePreview?.let { deadPreviews = deadPreviews + (it.url to System.currentTimeMillis()) }
            },
            liveModifier = Modifier.fillMaxWidth().height(maxHeight * 0.62f),
        )

        LazyVerticalGrid(
            columns = androidx.compose.foundation.lazy.grid.GridCells.Fixed(columns),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = SidePadding, end = SidePadding, bottom = 64.dp),
            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(plan, key = { _, it -> it.key }, span = { _, it -> if (it.fullWidth) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { index, entry ->
              // On the first Home of the day's start-up, the rows rise into place one after another.
              Box(
                  Modifier.graphicsLayer {
                      // Each row starts a little after the one above, and every row ends fully
                      // opaque. (Rows further down were once left at 80-90%: a see-through item is
                      // drawn in its own rectangular layer, which cut the focus glow off square
                      // and made a focused box look rectangular.)
                      val start = index.coerceAtMost(8) * 0.06f
                      val t = ((intro.value - start) / (1f - 8 * 0.06f)).coerceIn(0f, 1f)
                      alpha = t
                      translationY = (1f - t) * 28.dp.toPx()
                  },
              ) {
                when (entry) {
                    Entry.Hero -> HomeHeader(
                        headingClock = look.homeClock == HomeClock.HEADING,
                        topBar = look.topBarPosition,
                        // Only with a Live TV tile on Home; otherwise its line would just leave a gap.
                        channel = livePreview?.takeIf { allTiles.any { it.isLiveTv } },
                        liveActive = liveShown,
                        liveStatus = liveStatus,
                        previewPaused = previewPaused,
                        okWatches = liveTvFocused,
                        modifier = Modifier.bleedHorizontal(SidePadding),
                        statusBar = {
                            StatusBar(
                                onSettings = actions.onOpenSettings,
                                onSearch = actions.onSearch,
                                settingsFocus = settingsFocus,
                                weather = weather,
                                onWeather = actions.onWeather,
                                profile = profile,
                                onProfile = actions.onProfile,
                                glances = glances,
                                position = look.topBarPosition,
                                showClock = when (look.homeClock) {
                                    HomeClock.CORNER -> true
                                    // Out of the way while browsing; back once the viewer moves up here.
                                    HomeClock.TOP_ROW -> statusFocused
                                    else -> false
                                },
                                keepClockSpace = look.homeClock == HomeClock.TOP_ROW,
                                modifier = releaseOnFocus
                                    .onFocusChanged { statusFocused = it.hasFocus }
                                    .align(
                                        when (look.topBarPosition) {
                                            TopBarPosition.RIGHT -> Alignment.TopEnd
                                            TopBarPosition.CENTER -> Alignment.TopCenter
                                            TopBarPosition.LEFT -> Alignment.TopStart
                                        },
                                    )
                                    .padding(top = 32.dp, start = SidePadding + 4.dp, end = SidePadding + 4.dp),
                            )
                        },
                    )

                    // Always the same height, so the rows below don't move as favorites change.
                    Entry.Shelf -> Box(
                        Modifier.fillMaxWidth().bleedHorizontal(SidePadding).height(ShelfHeight).then(releaseOnFocus).onFocusChanged {
                            shelfFocused = it.hasFocus
                            if (!it.hasFocus) shelfItem = null
                        },
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        // Keyed by what the shelf shows rather than by the app, so moving between
                        // favorites that all show Jump Back In doesn't fade it out and back.
                        Crossfade(targetState = shelfContent, animationSpec = tween(300), label = "shelf") { content ->
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
                                when (content) {
                                    ShelfContent.None -> Unit
                                    ShelfContent.OnNow -> Column {
                                        ShelfHeadline("On Now", SidePadding)
                                        OnNowRow(
                                            onNow,
                                            // Marked LIVE only while it really is playing behind Home.
                                            livePreview?.url?.takeIf { liveShown && liveStatus == PlaybackStatus.Playing },
                                            rowState("shelf:onnow"), SidePadding, ShelfGap,
                                            ShelfCardHeight, actions.onWatchChannel,
                                            onAllChannels = actions.onOpenLiveTv,
                                        )
                                    }
                                    is ShelfContent.Popular -> {
                                        val app = (state.dock + state.grid).firstOrNull { it.id == content.appId }
                                        val mine = savedFor(app?.packageName)
                                        val trending = popular[app?.packageName].orEmpty()
                                        val items = (mine + trending).distinctBy { it.id }
                                        val label = app?.label.orEmpty()
                                        Column {
                                            // JustWatch asks for its credit where its data shows; TMDB is credited in Settings.
                                            ShelfHeadline(
                                                when {
                                                    mine.isEmpty() -> "Popular on $label"
                                                    trending.isEmpty() -> "Your Watchlist on $label"
                                                    else -> "Your Watchlist · Popular on $label"
                                                },
                                                SidePadding,
                                                credit = "Where to watch: JustWatch",
                                            )
                                            MediaRow(
                                                items, rowState("shelf:popular:${content.appId}"), SidePadding, ShelfGap,
                                                // OK finds the title in the app; holding OK opens its own page.
                                                { item -> if (app != null) actions.onPlayTitle(item, app) },
                                                ShelfCardHeight, featureFirst = true, compact = true,
                                                openHint = "OK to open in $label · hold for more",
                                                onFocusedItem = { shelfItem = it },
                                                onLongPress = actions.onOpenTitle,
                                            )
                                        }
                                    }
                                    ShelfContent.LiveApps -> AppShelfRow("shelf:liveapps", "Live TV Apps", liveApps)
                                    is ShelfContent.Shows -> {
                                        val app = (state.dock + state.grid).firstOrNull { it.id == content.appId }
                                        // Worked out per side of the fade, so the app fading out keeps its own shows.
                                        val items = remember(app?.packageName, tvContent) { shelfItemsFor(app) }
                                        Column {
                                            ShelfHeadline(app?.label.orEmpty(), SidePadding)
                                            MediaRow(
                                                items, rowState("shelf:${content.appId}"), SidePadding, ShelfGap,
                                                actions.onOpenMedia, ShelfCardHeight, featureFirst = true, compact = true,
                                                onFocusedItem = { shelfItem = it },
                                            )
                                        }
                                    }
                                    ShelfContent.Recents -> AppShelfRow("shelf:recents", "Jump Back In", recents)
                                }
                            }
                        }
                    }

                    // No heading: the glass tray at the top is plainly the favorites.
                    // With none chosen the empty tray stays, holding a hint, so Home keeps its shape
                    // (Settings › Home Rows turns the row off for anyone who'd rather not see it).
                    Entry.Favorites -> Box(Modifier.fillMaxWidth().bleedHorizontal(SidePadding)) {
                        val emptyTray = state.dock.isEmpty() && state.loaded
                        val trayDp = favoriteWidth * 9f / 16f + TrayPadding * 2
                        LazyRow(
                            state = dockState,
                            // The favorites sit in a translucent glass tray.
                            // The tray's outline is worked out once per size, not on every frame.
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                                .then(if (emptyTray) Modifier.height(trayDp + 36.dp) else Modifier)
                                .drawWithCache {
                                val inset = (SidePadding - TrayOverhang).toPx()
                                // Wrap the cards only; the focused card's name appears just below the tray.
                                val trayHeight = (favoriteWidth * 9f / 16f + TrayPadding * 2).toPx()
                                // Continuous corners like the boxes, and concentric with theirs: the
                                // box radius plus the tray's padding, so the curves run parallel.
                                val tray = SmoothCornerShape.smoothRect(
                                    size.width - inset * 2, trayHeight, (16.dp + TrayPadding).toPx(),
                                )
                                val edge = Stroke(1.dp.toPx())
                                onDrawBehind {
                                    if (!state.loaded) return@onDrawBehind
                                    translate(left = inset) {
                                        drawPath(tray, GlassFill)
                                        drawPath(tray, GlassStroke, style = edge)
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = SidePadding, vertical = TrayPadding),
                            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
                        ) {
                            itemsIndexed(dockApps, key = { _, app -> app.id }) { _, app ->
                                Tile(app, Modifier.width(favoriteWidth), isFavorite = true)
                            }
                        }
                        if (emptyTray) {
                            Box(
                                Modifier.padding(top = 8.dp).height(trayDp).padding(start = SidePadding + 24.dp, end = SidePadding),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    "No favorites yet. Hold OK on any app and choose Add to Favorites.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = TextTertiary,
                                )
                            }
                        }
                    }

                    is Entry.Title -> RowTitle(entry.text, Modifier.bleedHorizontal(SidePadding))

                    is Entry.SectionRowEntry -> Column(Modifier.fillMaxWidth().bleedHorizontal(SidePadding)) {
                        if (sections.size > 1) RowTitle(entry.section.title)
                        LazyRow(
                            state = rowState(entry.section.key),
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = SidePadding, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(ColumnGap),
                        ) {
                            itemsIndexed(entry.section.apps, key = { _, app -> app.id }) { _, app ->
                                Tile(app, Modifier.width(rowTileWidth))
                            }
                            // The last shelf ends with the Add / Manage tile.
                            if (entry.section == sections.last()) {
                                item(key = "manage") {
                                    ManageAppsTile(
                                        onClick = actions.onManageApps,
                                        modifier = releaseOnFocus.width(rowTileWidth),
                                    )
                                }
                            }
                        }
                    }

                    is Entry.SectionTile -> Tile(entry.app, Modifier.padding(vertical = 4.dp))

                    Entry.Manage -> ManageAppsTile(
                        onClick = actions.onManageApps,
                        compact = columns >= 6,
                        modifier = releaseOnFocus.padding(vertical = 12.dp),
                    )

                    is Entry.Media -> Column(Modifier.fillMaxWidth().bleedHorizontal(SidePadding).then(releaseOnFocus)) {
                        MediaRow(entry.items, rowState(entry.key), SidePadding, ColumnGap / 2, actions.onOpenMedia)
                    }

                    Entry.Inputs -> Column(Modifier.fillMaxWidth().bleedHorizontal(SidePadding).then(releaseOnFocus)) {
                        InputsRow(tvContent.inputs, rowState("inputs"), SidePadding, ColumnGap / 2, actions.onOpenInput)
                    }
                }
              }
            }
        }

        // Move mode's hint, at the top of the screen where it covers nothing (the apps are below).
        if (moving?.done == false) {
            Box(Modifier.fillMaxSize().padding(top = 40.dp), contentAlignment = Alignment.TopCenter) {
                Text(
                    "Use the arrows to move it  ·  OK to finish  ·  Back to cancel",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(GlassPanel.copy(alpha = 0.9f))
                        .padding(horizontal = 28.dp, vertical = 12.dp),
                )
            }
        }

        // Start-up: the VelaShelf mark on black, giving way to Home as its rows rise in.
        val splash = 1f - (intro.value * 3f).coerceAtMost(1f)
        if (splash > 0f) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { alpha = splash }.background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                // The icon's two layers drawn directly: the app icon itself is an adaptive icon
                // from Android 8, which Compose can't draw as a single picture.
                // Launchers show the middle two thirds of an adaptive icon, so the layers are drawn
                // half as large again and cropped to the box, the way the icon looks everywhere else.
                Box(Modifier.size(150.dp).clip(RoundedCornerShape(34.dp)), contentAlignment = Alignment.Center) {
                    Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = Modifier.requiredSize(225.dp))
                    Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = Modifier.requiredSize(225.dp))
                }
            }
        }
      }
    }

    // ---- Long-press menus and folder dialogs ----

    menuApp?.let { app ->
        val place = locate(app.id)
        val isFavorite = place?.row == FAVORITES
        val row = when {
            place == null -> emptyList()
            isFavorite -> state.dock
            else -> sections[place.sectionIndex].apps
        }
        val index = place?.index ?: -1
        val dockIds = state.dock.map { it.id }.toSet()
        // Pinned even when the Favorites row is turned off (pinned apps then sit among Apps).
        val isPinned = app.id in dockIds
        fun close(focus: FocusTarget? = FocusTarget(app.id)) {
            menuApp = null
            if (focus != null) pendingFocus = focus
        }
        val list = buildList {
            // One row of favorites: with every box taken, say so rather than add one off the tray.
            if (!isPinned && state.favoritesFull) {
                add(MenuAction("Favorites Full: Remove One First", Icons.Filled.Star, enabled = false) {})
            } else add(MenuAction(if (isPinned) "Remove from Favorites" else "Add to Favorites", Icons.Filled.Star) {
                actions.onTogglePin(app.id)
                // With the Favorites row hidden the tile doesn't change rows, so don't wait for it to.
                close(FocusTarget(app.id, expectFavorite = if (showFavorites) !isPinned else null))
            })
            // Move mode: the tile lifts and the arrows slide it, any distance, until OK.
            // Who it can trade places with: favorites among favorites, other apps among other
            // apps, and in Shelves TV apps among TV apps. Move is only offered if that's anyone.
            val moveList = if (isFavorite) state.dock else baseGrid
            val moveGroup = moveList.filter { other ->
                (other.id in dockIds) == isPinned &&
                    (isFavorite || appsLayout != AppsLayout.SHELVES || other.isLeanback == app.isLeanback)
            }.map { it.id }.toSet()
            add(MenuAction("Move", Icons.Filled.Menu, enabled = moveGroup.size > 1) {
                moving = MoveState(app.id, inDock = isFavorite, order = moveList.map { it.id }, group = moveGroup)
                close()
            })
            if (!restricted) {
                if (app.isFolder) {
                    add(MenuAction("Rename Folder", Icons.Filled.Edit) {
                        renameFolder = app
                        close(null)
                    })
                    add(MenuAction("Ungroup Folder", Icons.Filled.Close, destructive = true) {
                        actions.onDeleteFolder(app.id.removePrefix(com.example.velashelf.data.FOLDER_PREFIX))
                        close(FocusTarget(app.folderApps.firstOrNull()?.id ?: DEFAULT_FOCUS))
                    })
                } else {
                    add(MenuAction("Add to Folder…", Icons.AutoMirrored.Filled.List) {
                        pickFolderFor = app
                        close(null)
                    })
                    if (app.isInstalledApp) {
                        add(MenuAction("Choose Artwork…", Icons.Filled.Edit) {
                            actions.onChangeArt(app.id)
                            close()
                        })
                        if (actions.hasCustomArt(app.id)) {
                            add(MenuAction("Use Original Artwork", Icons.Filled.Refresh) {
                                actions.onResetArt(app.id)
                                close()
                            })
                        }
                    }
                    add(MenuAction(if (app.id in lockedApps) "Remove PIN Lock" else "Lock with PIN", Icons.Filled.Lock) {
                        actions.onToggleLock(app.id)
                        close()
                    })
                    add(MenuAction("Hide from Home Screen", Icons.Filled.Close, destructive = true) {
                        val neighbor = row.getOrNull(index + 1) ?: row.getOrNull(index - 1)
                        actions.onHide(app.id)
                        close(FocusTarget(neighbor?.id ?: DEFAULT_FOCUS))
                    })
                    if (app.isInstalledApp) {
                        add(MenuAction("App Info", Icons.Filled.Info) {
                            close()
                            actions.onAppInfo(app)
                        })
                        // Apps that came with the TV can't be removed, only their updates.
                        when (actions.uninstallKind(app)) {
                            com.example.velashelf.data.UninstallKind.APP -> add(MenuAction("Uninstall", Icons.Filled.Delete, destructive = true) {
                                close()
                                actions.onUninstall(app)
                            })
                            com.example.velashelf.data.UninstallKind.UPDATES -> add(MenuAction("Uninstall Updates", Icons.Filled.Delete, destructive = true) {
                                close()
                                actions.onUninstall(app)
                            })
                            com.example.velashelf.data.UninstallKind.NONE -> Unit
                        }
                    }
                }
            }
        }
        AppContextMenu(
            title = app.label,
            subtitle = when {
                app.isFolder -> "Folder · ${app.folderApps.size} apps"
                app.isLiveTv -> "Built-in"
                app.isLeanback -> "Android TV app"
                else -> "Mobile app"
            },
            actions = list,
            onDismiss = { close() },
        )
    }

    openFolder?.let { folder ->
        FolderDialog(
            folder = folder,
            loadArtwork = loadArtwork,
            lockedApps = lockedApps,
            onLaunch = { app ->
                openFolderId = null
                if (app.isLiveTv) actions.onOpenLiveTv() else actions.onLaunch(app)
            },
            onLongPress = { app -> folderMenuApp = app },
            onDismiss = {
                openFolderId = null
                pendingFocus = FocusTarget(folder.id)
            },
        )
    }

    folderMenuApp?.let { app ->
        AppContextMenu(
            title = app.label,
            subtitle = "In ${openFolder?.label ?: "a folder"}",
            actions = buildList {
                if (!restricted) {
                    add(MenuAction("Take Out of Folder", Icons.Filled.Close) {
                        actions.onRemoveFromFolder(app.id)
                        folderMenuApp = null
                    })
                }
                add(MenuAction(if (app.id in lockedApps) "Remove PIN Lock" else "Lock with PIN", Icons.Filled.Lock, enabled = !restricted) {
                    actions.onToggleLock(app.id)
                    folderMenuApp = null
                })
                if (app.isInstalledApp) {
                    add(MenuAction("App Info", Icons.Filled.Info) {
                        folderMenuApp = null
                        actions.onAppInfo(app)
                    })
                }
            },
            onDismiss = { folderMenuApp = null },
        )
    }

    pickFolderFor?.let { app ->
        val newFolder = Folder("__new__", "New Folder", emptyList())
        ChoiceDialog(
            title = "Add ${app.label} to…",
            options = listOf(newFolder) + state.folders,
            label = { it.name },
            subtitle = { if (it === newFolder) "Make a folder with this app" else "${it.apps.size} apps" },
            onDismiss = { pickFolderFor = null },
            onPick = { folder ->
                pickFolderFor = null
                pendingFocus = if (folder === newFolder) {
                    // The new folder takes the app's place, in Favorites or among the apps.
                    val wasFavorite = locate(app.id)?.row == FAVORITES
                    FocusTarget(actions.onCreateFolder(app.id), expectFavorite = wasFavorite)
                } else {
                    val tileId = com.example.velashelf.data.FOLDER_PREFIX + folder.id
                    actions.onAddToFolder(app.id, folder.id)
                    FocusTarget(tileId, expectFavorite = locate(tileId)?.row == FAVORITES)
                }
            },
        )
    }

    renameFolder?.let { folder ->
        TextEntryDialog(
            title = "Rename Folder",
            initial = folder.label,
            placeholder = "Folder name",
            onDismiss = { renameFolder = null },
            onSave = { name ->
                actions.onRenameFolder(folder.id.removePrefix(com.example.velashelf.data.FOLDER_PREFIX), name)
                renameFolder = null
                pendingFocus = FocusTarget(folder.id)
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
