package com.example.velashelf

import com.example.velashelf.data.ScreensaverBrightness
import com.example.velashelf.ui.components.LocalFocusTint
import com.example.velashelf.ui.settings.LocalSettingsAccent
import com.example.velashelf.ui.settings.settingsAccentFor
import com.example.velashelf.data.AmbientStyle
import com.example.velashelf.ui.settings.SystemSettingsScreen
import com.example.velashelf.ambient.AmbientActivity
import com.example.velashelf.ambient.GalleryLibrary
import com.example.velashelf.ui.settings.GalleryBrowseScreen
import androidx.compose.runtime.mutableIntStateOf
import com.example.velashelf.ui.components.FocusClicks
import com.example.velashelf.ui.components.FocusMotion
import com.example.velashelf.ui.components.FlowWallpaper
import com.example.velashelf.ui.components.moodOf
import com.example.velashelf.data.isLight
import com.example.velashelf.data.DaySegment
import androidx.compose.runtime.produceState
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.PausableMonotonicFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineStart
import com.example.velashelf.ui.components.Access
import com.example.velashelf.ui.components.ReducedMotion
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.data.LaunchBlock
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.MediaItem
import com.example.velashelf.livetv.LiveTvState
import com.example.velashelf.data.Title
import com.example.velashelf.data.Titles
import com.example.velashelf.data.TmdbProxy
import com.example.velashelf.ui.home.ControlPanel
import com.example.velashelf.ui.search.SearchScreen
import com.example.velashelf.ui.titles.TitleScreen
import com.example.velashelf.data.Profile
import com.example.velashelf.data.SettingsStore
import com.example.velashelf.data.Wallpaper
import com.example.velashelf.player.AudioMode
import com.example.velashelf.player.PreviewGuard
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassCard
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.LocalArtEpoch
import com.example.velashelf.ui.components.LocalLook
import com.example.velashelf.ui.components.LocalWallpaper
import com.example.velashelf.ui.components.NoticeDialog
import com.example.velashelf.ui.components.PinDialog
import com.example.velashelf.ui.components.VideoWallpaper
import com.example.velashelf.ui.components.WallpaperPaint
import com.example.velashelf.ui.components.drawWallpaper
import com.example.velashelf.ui.components.drawWallpaperScrim
import com.example.velashelf.ui.home.GlanceStrip
import com.example.velashelf.ui.home.HomeActions
import com.example.velashelf.ui.home.HomeScreen
import com.example.velashelf.ui.home.PreviewChannel
import com.example.velashelf.ui.livetv.LiveTvScreen
import com.example.velashelf.ui.settings.AmbientScreen
import com.example.velashelf.ui.settings.AppearanceScreen
import com.example.velashelf.ui.settings.BackupScreen
import com.example.velashelf.ui.settings.SetupScreen
import com.example.velashelf.ui.settings.ForecastScreen
import com.example.velashelf.ui.settings.GlancesScreen
import com.example.velashelf.ui.settings.HomeRowsScreen
import com.example.velashelf.ui.settings.LiveTvSettingsScreen
import com.example.velashelf.ui.settings.ManageAppsScreen
import com.example.velashelf.ui.settings.RemoteShortcutsScreen
import com.example.velashelf.ui.settings.SettingsScreen
import com.example.velashelf.ui.settings.SettingsSummaries
import com.example.velashelf.ui.settings.StartupScreen
import com.example.velashelf.ui.settings.ViewersScreen
import com.example.velashelf.ui.settings.WeatherScreen
import com.example.velashelf.ui.theme.DaylightPalette
import com.example.velashelf.ui.theme.Ink
import com.example.velashelf.ui.theme.NightPalette
import com.example.velashelf.ui.theme.TextPrimary
import com.example.velashelf.ui.theme.TextSecondary
import com.example.velashelf.ui.theme.ThemeState
import com.example.velashelf.ui.theme.VelaShelfTheme
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

enum class Screen {
    Home, LiveTv, Settings, ManageApps, LiveTvSettings, Appearance, Weather, Forecast,
    HomeRows, Glances, Viewers, Ambient, GalleryBrowse, RemoteShortcuts, Startup, Backup, SystemSettings, MyPhotos,
    Search, Title, Setup,
}

/** Something waiting on the parent PIN, or a message about why it can't happen. */
private class Gate(val block: LaunchBlock, val title: String, val onUnlocked: () -> Unit)

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    /** Simple back stack; Home is always at the bottom and can't be popped (we ARE home). */
    private val backStack = mutableStateListOf(Screen.Home)
    private var lastFocusedId by mutableStateOf<String?>(null)

    /** Last remote press, for Home's idle fade; [idle] is true while Home is faded out. */
    private var lastInput by mutableLongStateOf(System.currentTimeMillis())

    // Counts presses of the remote's Home button while Home is already in front (they end Move mode).
    private var homePresses by mutableIntStateOf(0)
    private var idle by mutableStateOf(false)

    /** A request from a remote shortcut (open Live TV, launch an app…) still to be handled. */
    private var pendingRequest by mutableStateOf<Pair<String, String>?>(null)

    /** An app button pressed on Home that VelaShelf should open the app for (or ask which app). */
    private var appButton by mutableStateOf<Int?>(null)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = viewModel.reloadApps(invalidateArtwork = true)
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_ON -> viewModel.handleWake()
                Intent.ACTION_SCREEN_OFF -> viewModel.handleScreenOff()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Before anything can start a preview: notices if the last one took the app down.
        PreviewGuard.init(this)
        com.example.velashelf.control.SleepTimer.init(this)

        ContextCompat.registerReceiver(
            this,
            packageReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_PACKAGE_ADDED)
                addAction(Intent.ACTION_PACKAGE_REMOVED)
                addAction(Intent.ACTION_PACKAGE_CHANGED)
                addAction(Intent.ACTION_PACKAGE_REPLACED)
                addDataScheme("package")
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        viewModel.handleBoot()
        readRequest(intent)

        // Apply the saved theme before the first frame, so Daylight doesn't flash dark. The
        // settings file is tiny; the timeout only guards against a stuck disk.
        runBlocking { withTimeoutOrNull(400.milliseconds) { SettingsStore(this@MainActivity).appearance.first() } }?.let { look ->
            ThemeState.palette = if (look.themeMode.isLight()) DaylightPalette else NightPalette
            ReducedMotion.on = look.reduceMotion
            Access.boldFocus = look.boldFocus
        }
        // The window's own recomposer, carrying ReducedMotion, so Reduce Motion reaches every
        // animation (dialogs included) without each one having to ask.
        // Like the one Compose would make, it stops taking frames while VelaShelf is out of sight,
        // so Home's animations (Flowing Colours…) don't run behind the app being watched.
        val ui = AndroidUiDispatcher.CurrentThread
        val frames = PausableMonotonicFrameClock(ui[MonotonicFrameClock]!!)
        val recomposerContext = ui + frames + ReducedMotion
        val recomposer = Recomposer(recomposerContext)
        lifecycleScope.launch(recomposerContext, start = CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        lifecycle.addObserver(
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_START -> frames.resume()
                    Lifecycle.Event.ON_STOP -> frames.pause()
                    Lifecycle.Event.ON_DESTROY -> recomposer.cancel()
                    else -> Unit
                }
            },
        )
        setContent(parent = recomposer) {
            val look by viewModel.appearance.collectAsStateWithLifecycle()
            LaunchedEffect(look.reduceMotion, look.boldFocus) {
                ReducedMotion.on = look.reduceMotion
                Access.boldFocus = look.boldFocus
            }
            // Larger Text: the same scale Android's own font size setting uses, on top of it.
            val density = LocalDensity.current
            val scaled = remember(density, look.largerText) {
                if (look.largerText) Density(density.density, density.fontScale * 1.2f) else density
            }
            CompositionLocalProvider(LocalDensity provides scaled) { Root() }
        }
    }

    @Composable
    private fun Root() {
        val vm = viewModel
        val home by vm.homeState.collectAsStateWithLifecycle()
        val liveTv by vm.liveTvState.collectAsStateWithLifecycle()
        val tvPrefs by vm.tvPrefs.collectAsStateWithLifecycle()
        val look by vm.appearance.collectAsStateWithLifecycle()
        val accent by vm.accent.collectAsStateWithLifecycle()
        val stock by vm.stockLauncher.collectAsStateWithLifecycle()
        val uninstallCancelled by vm.uninstallCancelled.collectAsStateWithLifecycle()
        val photo by vm.wallpaperPhoto.collectAsStateWithLifecycle()
        val weather by vm.weather.collectAsStateWithLifecycle()
        val weatherPrefs by vm.weatherPrefs.collectAsStateWithLifecycle()
        val rows by vm.rows.collectAsStateWithLifecycle()
        val recentApps by vm.recentApps.collectAsStateWithLifecycle()
        val recentChannels by vm.recentChannels.collectAsStateWithLifecycle()
        // A channel chosen in On Now, for Live TV to open on instead of the last one watched.
        var tuneUrl by remember { mutableStateOf<String?>(null) }
        val tvContent by vm.tvContent.collectAsStateWithLifecycle()
        val profiles by vm.profiles.collectAsStateWithLifecycle()
        val family by vm.family.collectAsStateWithLifecycle()
        val glancePrefs by vm.glances.collectAsStateWithLifecycle()
        val ambientPrefs by vm.ambient.collectAsStateWithLifecycle()
        val nowPlaying by vm.nowPlayingSource.state.collectAsStateWithLifecycle()
        val games by vm.games.collectAsStateWithLifecycle()
        val headlines by vm.headlines.collectAsStateWithLifecycle()
        val connection by vm.connection.collectAsStateWithLifecycle()
        val dueReminder by vm.dueReminder.collectAsStateWithLifecycle()
        val artEpoch by vm.artEpoch.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        // The part of the day: checked each minute, but it only changes a few times a day, so it
        // only redraws Home then (for the Automatic theme and the wallpaper's mood).
        val daySegment by produceState(DaySegment.now()) {
            while (true) {
                delay(1.minutes)
                value = DaySegment.now()
            }
        }
        val light = look.themeMode.isLight(daySegment)
        SideEffect {
            ThemeState.palette = if (light) DaylightPalette else NightPalette
            ThemeState.accent = accent
        }

        var gate by remember { mutableStateOf<Gate?>(null) }
        var pinFor by remember { mutableStateOf<Gate?>(null) }
        var choosingProfile by remember { mutableStateOf(false) }
        var shellBusy by remember { mutableStateOf(false) }
        var shellError by remember { mutableStateOf<String?>(null) }
        var artFor by remember { mutableStateOf<String?>(null) }
        var backupStatus by remember { mutableStateOf<String?>(null) }
        // The series or film whose page is open (Screen.Title), and whether the control panel is up.
        var titleShown by remember { mutableStateOf<Title?>(null) }
        var controlCenter by remember { mutableStateOf(false) }
        val watchlist by vm.watchlist.collectAsStateWithLifecycle()
        val kids = profiles.active.kids
        // Settings need the PIN for a kids viewer, or when the parent chose to lock them.
        val settingsLocked = family.parentPin != null && (kids || family.lockSettings)

        fun push(screen: Screen) {
            if (backStack.last() != screen) backStack.add(screen)
        }

        fun pop() {
            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        }

        fun withPin(title: String, action: () -> Unit) {
            if (family.parentPin == null) action() else pinFor = Gate(LaunchBlock.NEEDS_PIN, title, action)
        }

        fun openSettings(screen: Screen = Screen.Settings) {
            if (settingsLocked) withPin("Settings are locked") { push(screen) } else push(screen)
        }

        fun explain(block: LaunchBlock, title: String, unlock: () -> Unit) {
            when (block) {
                LaunchBlock.NONE -> Unit
                LaunchBlock.NEEDS_PIN -> pinFor = Gate(block, "$title is locked", unlock)
                else -> gate = Gate(block, title, unlock)
            }
        }

        fun launch(app: LauncherApp) = explain(vm.launch(app), app.label) { vm.launchUnlocked(app) }

        fun openMedia(item: MediaItem) = explain(vm.openMedia(item), item.title) { vm.openMediaNow(item) }

        fun openTitlePage(title: Title) {
            titleShown = title
            backStack.removeAll { it == Screen.Title }
            push(Screen.Title)
        }

        // A fresh install opens on setup, once.
        LaunchedEffect(Unit) { if (Screen.Setup !in backStack && vm.setupNeeded()) push(Screen.Setup) }

        fun openSearch() {
            backStack.removeAll { it == Screen.Search || it == Screen.Title }
            push(Screen.Search)
        }

        /** Live TV follows the same rules as apps: PIN lock, kids bedtime and daily limit. */
        fun openLiveTv(replaceStack: Boolean = false, channelUrl: String? = null) {
            val go = {
                tuneUrl = channelUrl
                vm.markLiveTvOpened()
                if (replaceStack) backStack.removeAll { it != Screen.Home }
                backStack.removeAll { it == Screen.LiveTv }
                push(Screen.LiveTv)
            }
            when (val block = vm.checkLaunch(LauncherApp.LiveTv)) {
                LaunchBlock.NONE -> go()
                else -> explain(block, "Live TV") {
                    vm.unlock(LauncherApp.LiveTv.id)
                    go()
                }
            }
        }

        fun switchProfile(profile: Profile) {
            if (profile.id == profiles.activeId) return
            // Leaving a kids viewer needs the parent PIN.
            if (kids) withPin("Switch viewer") { vm.switchProfile(profile.id) } else vm.switchProfile(profile.id)
            lastFocusedId = null
        }

        // ---- Pickers and permissions ----

        val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) vm.setWallpaperPhoto(uri)
        }
        var videoProblem by remember { mutableStateOf(false) }
        fun useVideo(uri: android.net.Uri?) {
            if (uri != null) scope.launch { videoProblem = !vm.setWallpaperVideo(uri) }
        }
        val pickVideoDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { useVideo(it) }
        val pickVideo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { useVideo(it) }
        // Photos for the Gallery's My Photos, picked on the TV (a USB stick, Downloads, Drive…).
        val photoScope = rememberCoroutineScope()
        val pickGalleryPhotos = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
            if (uris.isNotEmpty()) photoScope.launch { GalleryLibrary.importUris(this@MainActivity, uris) }
        }
        val pickArt = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val id = artFor
            artFor = null
            if (uri != null && id != null) vm.setCustomArt(id, uri)
        }
        val saveBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) scope.launch {
                backupStatus = if (vm.exportSettings(uri)) "Saved." else "That file couldn't be written."
            }
        }
        val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) scope.launch {
                backupStatus = vm.importSettings(uri)?.let { "Couldn't restore: $it" } ?: "Restored. Everything is back as it was saved."
            }
        }
        val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

        fun tryLaunch(block: () -> Unit): Boolean = try {
            block()
            true
        } catch (_: ActivityNotFoundException) {
            false
        }

        fun requestPermission(permission: String): Boolean {
            if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) return true
            askPermission.launch(permission)
            return false
        }

        // ---- Remote-shortcut requests ----

        val request = pendingRequest
        LaunchedEffect(request, home.loaded) {
            val (kind, value) = request ?: return@LaunchedEffect
            if (!home.loaded) return@LaunchedEffect
            pendingRequest = null
            when (kind) {
                EXTRA_OPEN -> when (value) {
                    OPEN_LIVE_TV -> openLiveTv(replaceStack = true)
                    OPEN_SETTINGS -> {
                        backStack.removeAll { it != Screen.Home }
                        openSettings()
                    }
                    OPEN_SEARCH -> {
                        backStack.removeAll { it != Screen.Home }
                        openSearch()
                    }
                    OPEN_CONTROL_CENTER -> {
                        backStack.removeAll { it != Screen.Home }
                        controlCenter = true
                    }
                }
                EXTRA_LAUNCH -> home.all.firstOrNull { it.id == value }?.let { app ->
                    if (app.isLiveTv) openLiveTv() else launch(app)
                }
            }
        }

        // Keep the TV awake only while watching Live TV, so the screensaver and sleep
        // timer still work when it sits idle on the Home Screen.
        val screen = backStack.last()
        val watching = screen == Screen.LiveTv
        DisposableEffect(watching) {
            if (watching) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        // Live TV time counts towards a kids viewer's daily limit like any app, but only while
        // it's really on screen: standby or another app in front pauses the count.
        val lifecycleState by lifecycle.currentStateFlow.collectAsState()
        val countingLiveTv = watching && lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
        DisposableEffect(countingLiveTv) {
            val started = System.currentTimeMillis()
            onDispose { if (countingLiveTv) vm.recordWatchTime(started, System.currentTimeMillis()) }
        }

        // Idle fade on Home.
        LaunchedEffect(lastInput, ambientPrefs.idleFadeSeconds, screen) {
            idle = false
            val seconds = ambientPrefs.idleFadeSeconds
            if (seconds <= 0 || screen != Screen.Home) return@LaunchedEffect
            delay(seconds.seconds)
            idle = true
        }

        val previewChannel = tvPrefs.lastChannelUrl
            // Trust the remembered channel only until the first scan says what really exists.
            ?.takeIf { url -> !liveTv.hasScanned || liveTv.channels.any { it.url == url } }
            ?.let { PreviewChannel(tvPrefs.lastChannelNumber.orEmpty(), tvPrefs.lastChannelName.orEmpty(), it) }
            ?: liveTv.channels.firstOrNull()?.let { PreviewChannel(it.number, it.name, it.url) }

        val wallpaper = remember(look.wallpaper, photo, look.dim, light, daySegment) {
            WallpaperPaint(look.wallpaper.colors, photo, look.dim / 100f, light, mood = moodOf(daySegment, light))
        }
        val video = look.videoUri.takeIf { look.wallpaper == Wallpaper.VIDEO }

        VelaShelfTheme {
            BackHandler { pop() }

            Box(
                Modifier
                    .fillMaxSize()
                    // Sees every press before the focused item does (focus is always inside).
                    .onPreviewKeyEvent {
                        FocusMotion.note(it.nativeKeyEvent)
                        if (look.clickSounds && !watching) FocusClicks.play(it.nativeKeyEvent)
                        noteKey(it.nativeKeyEvent)
                    }
                    .background(Ink)
                    .drawBehind { drawWallpaper(wallpaper, size) },
            ) {
                if (video != null && !watching) {
                    VideoWallpaper(video, Modifier.fillMaxSize())
                    Canvas(Modifier.fillMaxSize()) { drawWallpaperScrim(wallpaper, size, hasPicture = true) }
                }
                if (look.wallpaper == Wallpaper.FLOW && !watching) FlowWallpaper(Modifier.fillMaxSize())
                CompositionLocalProvider(
                    LocalWallpaper provides wallpaper,
                    LocalLook provides look,
                    LocalArtEpoch provides artEpoch,
                ) {
                    AnimatedContent(
                        targetState = screen,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                        label = "screen",
                    ) { target ->
                        // Each Settings page wears its area's colour: header icon and row highlight.
                        val accent = settingsAccentFor(target)
                        CompositionLocalProvider(
                            LocalSettingsAccent provides accent,
                            LocalFocusTint provides accent?.tint,
                        ) {
                        when (target) {
                            Screen.Home -> HomeScreen(
                                homePresses = homePresses,
                                liveTv = liveTv,
                                recentApps = recentApps,
                                recentChannels = recentChannels,
                                watchlist = if (kids) emptyList() else watchlist,
                                state = home,
                                rows = rows,
                                tvContent = tvContent,
                                shellBusy = shellBusy,
                                previewChannel = previewChannel,
                                weather = weather,
                                profile = profiles.active.takeIf { profiles.profiles.size > 1 || it.kids },
                                glances = GlanceStrip(
                                    nowPlaying = nowPlaying.takeIf { glancePrefs.nowPlaying },
                                    onPlayPause = { vm.nowPlayingSource.playPause() },
                                    games = games,
                                    headlines = headlines,
                                    connection = connection,
                                ),
                                lockedApps = if (family.parentPin != null) family.lockedApps else emptySet(),
                                restricted = kids,
                                idle = idle,
                                loadArtwork = vm::artwork,
                                lastFocusedId = lastFocusedId,
                                onFocusedIdChange = { lastFocusedId = it },
                                actions = HomeActions(
                                    onLaunch = { launch(it) },
                                    onOpenLiveTv = { openLiveTv() },
                                    // The gear opens the control panel; Settings is at its foot.
                                    onOpenSettings = { controlCenter = true },
                                    onSearch = { openSearch() },
                                    onOpenTitle = { item -> Titles.find(item.id)?.let { openTitlePage(it) } },
                                    onPlayTitle = { item, app ->
                                        val title = Titles.find(item.id)
                                        if (title == null) launch(app)
                                        else explain(vm.openTitle(title, app), app.label) { vm.openTitleNow(title, app) }
                                    },
                                    onManageApps = { openSettings(Screen.ManageApps) },
                                    onTogglePin = { vm.togglePin(it) },
                                    onReorder = { ids -> vm.reorder(ids) },
                                    onHide = { vm.setHidden(it, true) },
                                    onAppInfo = { vm.openAppInfo(it) },
                                    // Behind the parent PIN like changing an app's lock: for locked apps,
                                    // and for any app while Settings are locked.
                                    onUninstall = { app ->
                                        if (family.parentPin != null && (app.id in family.lockedApps || settingsLocked)) {
                                            withPin("Uninstall ${app.label}") { vm.uninstall(app) }
                                        } else {
                                            vm.uninstall(app)
                                        }
                                    },
                                    uninstallKind = { vm.uninstallKind(it) },
                                    onCreateFolder = { vm.createFolder(it) },
                                    onAddToFolder = { app, folder -> vm.addToFolder(app, folder) },
                                    onRemoveFromFolder = { vm.removeFromFolder(it) },
                                    onRenameFolder = { folder, name -> vm.renameFolder(folder, name) },
                                    onDeleteFolder = { vm.deleteFolder(it) },
                                    onChangeArt = { id ->
                                        artFor = id
                                        if (!tryLaunch { pickArt.launch("image/*") }) artFor = null
                                    },
                                    onResetArt = { vm.clearCustomArt(it) },
                                    hasCustomArt = { vm.hasCustomArt(it) },
                                    onToggleLock = { id ->
                                        if (family.parentPin == null) {
                                            gate = Gate(LaunchBlock.NEEDS_PIN, "Set a parent PIN first") { push(Screen.Viewers) }
                                        } else {
                                            withPin("Change app lock") { vm.toggleAppLock(id) }
                                        }
                                    },
                                    onOpenMedia = { openMedia(it) },
                                    onOpenInput = { input -> explain(vm.openInput(input), input.label) { vm.openInputNow(input) } },
                                    onWatchChannel = { channel -> openLiveTv(channelUrl = channel.url) },
                                    onConnectShell = {
                                        shellBusy = true
                                        scope.launch {
                                            shellError = vm.connectShell()
                                            shellBusy = false
                                        }
                                    },
                                    onWeather = { push(Screen.Forecast) },
                                    onProfile = { choosingProfile = true },
                                ),
                            )

                            Screen.LiveTv -> LiveTvScreen(
                                state = liveTv,
                                initialUrl = tuneUrl ?: previewChannel?.url,
                                favorites = tvPrefs.favoriteChannels,
                                audioMode = if (tvPrefs.stereoAudio) AudioMode.STEREO else AudioMode.STANDARD,
                                soundOffsetMs = tvPrefs.soundOffsetMs,
                                onSoundOffset = { vm.setSoundOffset(it) },
                                onToggleFavorite = { vm.toggleFavoriteChannel(it) },
                                onChannelWatched = { vm.onChannelWatched(it) },
                                onBack = { pop() },
                                onOpenSettings = { openSettings(Screen.LiveTvSettings) },
                                onRescan = { vm.refreshChannels(rescan = true) },
                            )

                            Screen.Search -> {
                                // Only what this viewer has on Home (a kids viewer: what a parent allowed).
                                val visible = (home.dock + home.grid).flatMap { if (it.isFolder) it.folderApps else listOf(it) }.distinctBy { it.id }
                                SearchScreen(
                                    apps = visible,
                                    liveTv = if (visible.any { it.isLiveTv }) liveTv else LiveTvState(),
                                    titlesOn = !kids && TmdbProxy.available,
                                    watchlist = if (kids) emptyList() else watchlist,
                                    lockedApps = if (family.parentPin != null) family.lockedApps else emptySet(),
                                    loadArtwork = vm::artwork,
                                    onLaunch = { app -> if (app.isLiveTv) openLiveTv() else launch(app) },
                                    onWatchChannel = { channel -> openLiveTv(channelUrl = channel.url) },
                                    onOpenTitle = { openTitlePage(it) },
                                )
                            }

                            Screen.Title -> titleShown?.let { title ->
                                TitleScreen(
                                    title = title,
                                    saved = watchlist.any { it.title.key == title.key },
                                    findApps = vm::appsFor,
                                    onOpen = { app -> explain(vm.openTitle(title, app), app.label) { vm.openTitleNow(title, app) } },
                                    onToggleSaved = { packages -> vm.toggleWatchlist(title, packages) },
                                )
                            }

                            Screen.Settings -> SettingsScreen(
                                summaries = SettingsSummaries(
                                    channels = liveTv.status ?: "HDHomeRun, manual tuners and custom streams",
                                    appearance = "${look.themeMode.title} · ${look.tileStyle.title} boxes · ${look.wallpaper.title}",
                                    weather = weatherPrefs.place ?: "Off · choose a city",
                                    viewers = "${profiles.profiles.size} viewer${if (profiles.profiles.size > 1) "s" else ""} · " +
                                        if (family.parentPin != null) "PIN set" else "No PIN",
                                    glances = listOfNotNull(
                                        "Now Playing".takeIf { glancePrefs.nowPlaying },
                                        "Connection".takeIf { glancePrefs.connection },
                                        "Scores".takeIf { glancePrefs.scores },
                                        "Headlines".takeIf { glancePrefs.headlines },
                                    ).joinToString(" · ").ifBlank { "None on · reminders too" },
                                    rows = rows.visible.joinToString(" · ") { it.title },
                                    screensaver = listOfNotNull(
                                        ambientPrefs.style.title,
                                        ambientPrefs.gallerySource.title.takeIf { ambientPrefs.style == AmbientStyle.GALLERY },
                                        if (ambientPrefs.brightness == ScreensaverBrightness.NORMAL) ambientPrefs.brightness.title
                                        else "${ambientPrefs.brightness.title} (${ambientPrefs.dimLevel.title})",
                                    ).joinToString(" · "),
                                ),
                                onOpen = { push(it) },
                            )

                            Screen.SystemSettings -> SystemSettingsScreen(
                                stockLauncher = stock,
                                onUninstall = { vm.uninstallVelaShelf() },
                                uninstallCancelled = uninstallCancelled,
                                onUninstallCancelledAnswer = { vm.answerUninstallCancelled(it) },
                                onResumed = { vm.onSettingsResumed() },
                                onSystemSettings = { vm.openSystemSettings() },
                                onResetLayout = { vm.resetLayout() },
                                onRunSetup = { push(Screen.Setup) },
                            )

                            Screen.Setup -> SetupScreen(vm, onFinish = {
                                backStack.clear()
                                backStack.add(Screen.Home)
                            })

                            Screen.ManageApps -> ManageAppsScreen(
                                state = home,
                                loadArtwork = vm::artwork,
                                onSetVisible = { app, visible -> vm.setHidden(app.id, !visible) },
                            )

                            Screen.LiveTvSettings -> LiveTvSettingsScreen(
                                state = liveTv,
                                prefs = tvPrefs,
                                onScan = { vm.refreshChannels(rescan = true) },
                                onAddIp = { vm.addManualIp(it) },
                                onRemoveIp = { vm.removeManualIp(it) },
                                onAddStream = { name, url -> vm.addCustomStream(name, url) },
                                onRemoveStream = { vm.removeCustomStream(it) },
                                onAddPlaylist = { name, url, guide -> vm.addPlaylist(name, url, guide) },
                                onRemovePlaylist = { vm.removePlaylist(it) },
                                onEditStream = { old, name, url -> vm.editCustomStream(old, name, url) },
                                onEditPlaylist = { oldUrl, name, url, guide -> vm.editPlaylist(oldUrl, name, url, guide) },
                                onStereoAudio = { vm.setStereoAudio(it) },
                                onResetSoundSync = { vm.setSoundOffset(null) },
                                onWatch = { openLiveTv() },
                                onAcceptNotice = { vm.acceptStreamsNotice() },
                            )

                            Screen.Weather -> WeatherScreen(
                                prefs = weatherPrefs,
                                current = weather,
                                search = vm::searchPlaces,
                                onPick = { vm.setWeatherPlace(it) },
                                onFahrenheit = { vm.setFahrenheit(it) },
                                onTurnOff = { vm.clearWeatherPlace() },
                            )

                            Screen.Forecast -> ForecastScreen(vm, onOpenWeatherSettings = { openSettings(Screen.Weather) })

                            Screen.Appearance -> AppearanceScreen(
                                vm = vm,
                                onChoosePhoto = { tryLaunch { pickPhoto.launch("image/*") } },
                                onChooseVideo = {
                                    // A document can be reopened after a restart; fall back to a one-off pick.
                                    tryLaunch { pickVideoDocument.launch(arrayOf("video/*")) } || tryLaunch { pickVideo.launch("video/*") }
                                },
                            )

                            Screen.HomeRows -> HomeRowsScreen(vm)
                            Screen.Glances -> GlancesScreen(
                                vm = vm,
                                requestBluetooth = {
                                    Build.VERSION.SDK_INT < 31 || requestPermission(Manifest.permission.BLUETOOTH_CONNECT)
                                },
                                requestNotifications = {
                                    if (Build.VERSION.SDK_INT >= 33) requestPermission(Manifest.permission.POST_NOTIFICATIONS)
                                },
                            )
                            Screen.Viewers -> ViewersScreen(vm)
                            Screen.Ambient -> AmbientScreen(vm, onBrowse = { push(Screen.GalleryBrowse) }, onMyPhotos = { push(Screen.MyPhotos) })
                            Screen.MyPhotos -> GalleryBrowseScreen(
                                vm,
                                onAddFromTv = { tryLaunch { pickGalleryPhotos.launch("image/*") } },
                                onPreview = { startActivity(Intent(this@MainActivity, AmbientActivity::class.java)) },
                                photosOnly = true,
                            )
                            Screen.GalleryBrowse -> GalleryBrowseScreen(
                                vm,
                                onAddFromTv = { tryLaunch { pickGalleryPhotos.launch("image/*") } },
                                onPreview = { startActivity(Intent(this@MainActivity, AmbientActivity::class.java)) },
                            )
                            Screen.RemoteShortcuts -> RemoteShortcutsScreen(vm)
                            Screen.Startup -> StartupScreen(vm)
                            Screen.Backup -> BackupScreen(
                                onSave = { tryLaunch { saveBackup.launch("VelaShelf-backup.json") } },
                                onRestore = { tryLaunch { openBackup.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
                                status = backupStatus,
                                exportJson = vm::exportSettingsJson,
                                importJson = vm::importSettingsJson,
                            )
                        }
                        }
                    }
                }

                // A due reminder slides in at the top of Home and leaves on its own.
                AnimatedVisibility(
                    visible = dueReminder != null && screen == Screen.Home,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 28.dp),
                ) {
                    val reminder = dueReminder
                    if (reminder != null) {
                        LaunchedEffect(reminder.id) {
                            delay(1.minutes)
                            vm.removeReminder(reminder.id)
                        }
                        GlassCard(padding = PaddingValues(horizontal = 28.dp, vertical = 14.dp)) {
                            Text("Reminder", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                            Text(reminder.text, style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        }
                    }
                }
            }

            // ---- Dialogs ----

            LaunchedEffect(controlCenter) { vm.controlCenterOpen.value = controlCenter }
            if (controlCenter) {
                ControlPanel(
                    restricted = kids,
                    inputs = tvContent.inputs,
                    nowPlaying = nowPlaying,
                    appName = vm::appName,
                    onPlayPause = { vm.nowPlayingSource.playPause() },
                    onNext = { vm.nowPlayingSource.next() },
                    onPrevious = { vm.nowPlayingSource.previous() },
                    onDismiss = { controlCenter = false },
                    onScreensaver = { startActivity(Intent(this@MainActivity, AmbientActivity::class.java)) },
                    onInput = { input -> explain(vm.openInput(input), input.label) { vm.openInputNow(input) } },
                    onSystemPage = { page -> if (settingsLocked) withPin("TV Settings are locked") { vm.openSystemPage(page) } else vm.openSystemPage(page) },
                    onSettings = { openSettings() },
                )
            }

            if (choosingProfile) {
                val manage = Profile(-1, "Manage Viewers…", 0)
                ChoiceDialog(
                    title = "Who's Watching?",
                    options = profiles.profiles + manage,
                    label = { it.name },
                    subtitle = { if (it === manage) null else if (it.kids) "Kids" else null },
                    selected = profiles.active,
                    onDismiss = { choosingProfile = false },
                    onPick = { profile ->
                        choosingProfile = false
                        if (profile === manage) openSettings(Screen.Viewers) else switchProfile(profile)
                    },
                )
            }

            // An app button (Netflix, YouTube…) pressed on Home that has no job yet: ask once
            // which app it's for, then it opens that app from anywhere (a Remote Shortcut).
            appButton?.let { code ->
                val shortcuts by vm.remoteShortcuts.collectAsStateWithLifecycle()
                val mapped = shortcuts.firstOrNull { it.keyCode == code }
                when {
                    // Shortcuts already work without the service only from here: do the job.
                    mapped != null -> SideEffect {
                        appButton = null
                        when (mapped.action) {
                            com.example.velashelf.data.RemoteAction.OPEN_APP -> mapped.target?.let { pendingRequest = EXTRA_LAUNCH to it }
                            com.example.velashelf.data.RemoteAction.LIVE_TV -> pendingRequest = EXTRA_OPEN to OPEN_LIVE_TV
                            com.example.velashelf.data.RemoteAction.SETTINGS -> pendingRequest = EXTRA_OPEN to OPEN_SETTINGS
                            com.example.velashelf.data.RemoteAction.SEARCH -> pendingRequest = EXTRA_OPEN to OPEN_SEARCH
                            com.example.velashelf.data.RemoteAction.CONTROL_CENTER -> pendingRequest = EXTRA_OPEN to OPEN_CONTROL_CENTER
                            com.example.velashelf.data.RemoteAction.AMBIENT -> startActivity(Intent(this@MainActivity, AmbientActivity::class.java))
                            // Already on Home; and the Quick Shelf is for over other apps, drawn by
                            // the Accessibility service, so on Home there's nothing to show.
                            com.example.velashelf.data.RemoteAction.HOME, com.example.velashelf.data.RemoteAction.QUICK_SHELF -> Unit
                        }
                    }
                    // Kids, or Settings behind the PIN: buttons are set up by a grown-up in Settings.
                    kids || settingsLocked -> SideEffect { appButton = null }
                    else -> ChoiceDialog(
                        title = "Which app is this button for?",
                        options = home.all.filter { it.isInstalledApp },
                        label = { it.label },
                        onDismiss = { appButton = null },
                        onPick = { app ->
                            appButton = null
                            vm.setRemoteShortcuts(
                                shortcuts.filter { it.keyCode != code } +
                                    com.example.velashelf.data.RemoteShortcut(code, com.example.velashelf.data.RemoteAction.OPEN_APP, app.id),
                            )
                            launch(app)
                        },
                    )
                }
            }

            pinFor?.let { pending ->
                PinDialog(pending.title, "Enter the parent PIN.", onDismiss = { pinFor = null }) { pin ->
                    vm.verifyPin(pin).also { ok ->
                        if (ok) {
                            pinFor = null
                            pending.onUnlocked()
                        }
                    }
                }
            }

            gate?.let { blocked ->
                val message = when (blocked.block) {
                    LaunchBlock.BEDTIME -> "It's bedtime, so apps won't open until morning."
                    LaunchBlock.TIME_UP -> "Today's screen time is used up. It resets tomorrow."
                    LaunchBlock.NOT_ON_HOME -> "${blocked.title} isn't on ${profiles.active.name}'s Home. A parent can add it in Settings › Apps."
                    else -> "A parent PIN protects app locks and kids viewers. Set one in Viewers & Family."
                }
                GlassDialog(
                    title = when (blocked.block) {
                        LaunchBlock.BEDTIME -> "Bedtime"
                        LaunchBlock.TIME_UP -> "Time's Up"
                        LaunchBlock.NOT_ON_HOME -> "Not Available"
                        else -> blocked.title
                    },
                    onDismiss = { gate = null },
                    message = message,
                ) {
                    androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        GlassButton("OK", onClick = { gate = null })
                        if (blocked.block == LaunchBlock.NEEDS_PIN) {
                            GlassButton("Open Viewers & Family", onClick = {
                                gate = null
                                blocked.onUnlocked()
                            })
                        } else if (family.parentPin != null) {
                            GlassButton("Parent Override", onClick = {
                                gate = null
                                pinFor = Gate(LaunchBlock.NEEDS_PIN, "Parent override", blocked.onUnlocked)
                            })
                        }
                    }
                }
            }

            shellError?.let { NoticeDialog("Couldn't Connect", it) { shellError = null } }

            if (videoProblem) {
                NoticeDialog(
                    "Video Not Kept",
                    "That video couldn't be read, or it's larger than 400 MB. Try a shorter clip.",
                ) { videoProblem = false }
            }

            // Weather isn't offered at start-up: it stays off until a city is picked in Settings › Weather.
        }
    }

    /**
     * Any remote press counts as activity; the first press after Home faded only wakes it.
     * Returns true when the press was used up waking Home.
     */
    private fun noteKey(event: KeyEvent): Boolean {
        lastInput = System.currentTimeMillis()
        // The remote's Search button on Home opens VelaShelf's search (on TVs that pass it to apps
        // rather than straight to their assistant).
        if (event.keyCode == KeyEvent.KEYCODE_SEARCH && backStack.lastOrNull() == Screen.Home) {
            idle = false
            if (event.action == KeyEvent.ACTION_UP) pendingRequest = EXTRA_OPEN to OPEN_SEARCH
            return true
        }
        // The TV's own home opens the app behind an app button; on VelaShelf's Home, VelaShelf does.
        // Game controllers send the generic BUTTON_n codes too; only remotes count here.
        val fromController = event.isFromSource(android.view.InputDevice.SOURCE_GAMEPAD) ||
            event.isFromSource(android.view.InputDevice.SOURCE_JOYSTICK)
        // Any other mapped button too, while the Shortcuts service is off (when it's on, the service
        // takes the press before it gets here, and does the job from anywhere).
        val mappedHere = com.example.velashelf.remote.RemoteKeyService.running == null &&
            viewModel.remoteShortcuts.value.any { it.keyCode == event.keyCode }
        if ((event.keyCode in APP_BUTTONS || mappedHere) && !fromController && backStack.lastOrNull() == Screen.Home) {
            idle = false
            if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0) appButton = event.keyCode
            return true
        }
        if (!idle) return false
        if (event.action == KeyEvent.ACTION_UP) idle = false
        return true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing the remote's Home button while we're already in front returns to the Home Screen.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            backStack.clear()
            backStack.add(Screen.Home)
            homePresses++
        }
        readRequest(intent)
    }

    private fun readRequest(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_OPEN)?.let { pendingRequest = EXTRA_OPEN to it }
        intent.getStringExtra(EXTRA_LAUNCH)?.let { pendingRequest = EXTRA_LAUNCH to it }
        intent.removeExtra(EXTRA_OPEN)
        intent.removeExtra(EXTRA_LAUNCH)
    }

    override fun onResume() {
        super.onResume()
        lastInput = System.currentTimeMillis()
        viewModel.onHomeResumed()
    }

    override fun onPause() {
        viewModel.onHomePaused()
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        unregisterReceiver(screenReceiver)
        super.onDestroy()
    }

    companion object {
        /** Extras remote shortcuts use to ask Home to do something. */
        const val EXTRA_OPEN = "com.example.velashelf.OPEN"
        const val EXTRA_LAUNCH = "com.example.velashelf.LAUNCH"
        const val OPEN_LIVE_TV = "live_tv"
        const val OPEN_SETTINGS = "settings"
        const val OPEN_SEARCH = "search"
        const val OPEN_CONTROL_CENTER = "control_center"

        /**
         * Key codes Android gives remote buttons made for one app: VIDEO_APP_1-8 (289-296),
         * FEATURED_APP_1-4 (312-315), DEMO_APP_1-4 (316-319) and the generic BUTTON_1-16
         * (188-203). Which app each one means is up to the TV maker, so VelaShelf asks.
         */
        private val APP_BUTTONS: Set<Int> = (289..296).toSet() + (312..319) + (188..203)
    }
}
