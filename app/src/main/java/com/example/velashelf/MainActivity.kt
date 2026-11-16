package com.example.velashelf

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.ActivityNotFoundException
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import com.example.velashelf.player.AudioMode
import com.example.velashelf.ui.components.LocalWallpaper
import com.example.velashelf.ui.components.WallpaperPaint
import com.example.velashelf.ui.components.drawWallpaper
import com.example.velashelf.ui.settings.AppearanceScreen
import com.example.velashelf.ui.home.HomeActions
import com.example.velashelf.ui.home.HomeScreen
import com.example.velashelf.ui.home.PreviewChannel
import com.example.velashelf.ui.livetv.LiveTvScreen
import com.example.velashelf.ui.settings.LiveTvSettingsScreen
import com.example.velashelf.ui.settings.ManageAppsScreen
import com.example.velashelf.ui.settings.SettingsScreen
import com.example.velashelf.ui.settings.WeatherScreen
import com.example.velashelf.ui.theme.Ink
import com.example.velashelf.ui.theme.VelaShelfTheme

enum class Screen { Home, LiveTv, Settings, ManageApps, LiveTvSettings, Appearance, Weather }

class MainActivity : ComponentActivity() {

    private val viewModel: LauncherViewModel by viewModels()

    /** Simple back stack; Home is always at the bottom and can't be popped (we ARE home). */
    private val backStack = mutableStateListOf(Screen.Home)
    private var lastFocusedId by mutableStateOf<String?>(null)

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = viewModel.reloadApps(invalidateArtwork = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        setContent {
            VelaShelfTheme {
                val home by viewModel.homeState.collectAsStateWithLifecycle()
                val liveTv by viewModel.liveTvState.collectAsStateWithLifecycle()
                val tvPrefs by viewModel.tvPrefs.collectAsStateWithLifecycle()

                fun push(screen: Screen) {
                    if (backStack.last() != screen) backStack.add(screen)
                }

                fun pop() {
                    if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                }

                // Back on Home does nothing: a launcher must never finish itself.
                BackHandler { pop() }

                // Keep the TV awake only while watching Live TV, so the screensaver and sleep
                // timer still work when it sits idle on the Home Screen.
                val watching = backStack.last() == Screen.LiveTv
                DisposableEffect(watching) {
                    if (watching) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
                }

                val previewChannel = tvPrefs.lastChannelUrl
                    // Trust the remembered channel only until the first scan says what really exists.
                    ?.takeIf { url -> !liveTv.hasScanned || liveTv.channels.any { it.url == url } }
                    ?.let { PreviewChannel(tvPrefs.lastChannelNumber.orEmpty(), tvPrefs.lastChannelName.orEmpty(), it) }
                    ?: liveTv.channels.firstOrNull()?.let { PreviewChannel(it.number, it.name, it.url) }

                val look by viewModel.appearance.collectAsStateWithLifecycle()
                val stock by viewModel.stockLauncher.collectAsStateWithLifecycle()
                val photo by viewModel.wallpaperPhoto.collectAsStateWithLifecycle()
                val weather by viewModel.weather.collectAsStateWithLifecycle()
                val weatherPrefs by viewModel.weatherPrefs.collectAsStateWithLifecycle()
                val wallpaper = remember(look.wallpaper, photo) { WallpaperPaint(look.wallpaper.colors, photo) }
                val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
                    if (uri != null) viewModel.setWallpaperPhoto(uri)
                }

                Box(Modifier.fillMaxSize().background(Ink).drawBehind { drawWallpaper(wallpaper, size) }) {
                  CompositionLocalProvider(LocalWallpaper provides wallpaper) {
                    AnimatedContent(
                        targetState = backStack.last(),
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                        label = "screen",
                    ) { screen ->
                        when (screen) {
                            Screen.Home -> HomeScreen(
                                state = home,
                                appsLayout = look.appsLayout,
                                previewChannel = previewChannel,
                                liveTvOpened = tvPrefs.liveTvOpened,
                                weather = weather,
                                loadArtwork = viewModel::artwork,
                                lastFocusedId = lastFocusedId,
                                onFocusedIdChange = { lastFocusedId = it },
                                actions = HomeActions(
                                    onLaunch = { viewModel.launch(it) },
                                    onOpenLiveTv = {
                                        viewModel.markLiveTvOpened()
                                        push(Screen.LiveTv)
                                    },
                                    onOpenSettings = { push(Screen.Settings) },
                                    onManageApps = { push(Screen.ManageApps) },
                                    onTogglePin = { viewModel.togglePin(it) },
                                    onMove = { id, neighborId -> viewModel.move(id, neighborId) },
                                    onHide = { viewModel.setHidden(it, true) },
                                    onAppInfo = { viewModel.openAppInfo(it) },
                                ),
                            )

                            Screen.LiveTv -> LiveTvScreen(
                                state = liveTv,
                                initialUrl = previewChannel?.url,
                                favorites = tvPrefs.favoriteChannels,
                                audioMode = if (tvPrefs.stereoAudio) AudioMode.STEREO else AudioMode.STANDARD,
                                onToggleFavorite = { viewModel.toggleFavoriteChannel(it) },
                                onChannelWatched = { viewModel.onChannelWatched(it) },
                                onBack = { pop() },
                                onOpenSettings = { push(Screen.LiveTvSettings) },
                                onRescan = { viewModel.refreshChannels(rescan = true) },
                            )

                            Screen.Settings -> SettingsScreen(
                                channelSummary = liveTv.status ?: "HDHomeRun, manual tuners and custom streams",
                                appearanceSummary = "${look.appsLayout.title} layout · ${look.wallpaper.title} wallpaper",
                                onManageApps = { push(Screen.ManageApps) },
                                onAppearance = { push(Screen.Appearance) },
                                weatherSummary = weatherPrefs.place ?: "Off · choose a city",
                                onWeather = { push(Screen.Weather) },
                                stockLauncher = stock,
                                onSetStockLauncher = { viewModel.setStockLauncherEnabled(it) },
                                onLiveTvSettings = { push(Screen.LiveTvSettings) },
                                onDefaultHome = { viewModel.openHomeSettings() },
                                onSystemSettings = { viewModel.openSystemSettings() },
                                onResetLayout = { viewModel.resetLayout() },
                            )

                            Screen.ManageApps -> ManageAppsScreen(
                                state = home,
                                loadArtwork = viewModel::artwork,
                                onSetVisible = { app, visible -> viewModel.setHidden(app.id, !visible) },
                            )

                            Screen.LiveTvSettings -> LiveTvSettingsScreen(
                                state = liveTv,
                                prefs = tvPrefs,
                                onScan = { viewModel.refreshChannels(rescan = true) },
                                onAddIp = { viewModel.addManualIp(it) },
                                onRemoveIp = { viewModel.removeManualIp(it) },
                                onAddStream = { name, url -> viewModel.addCustomStream(name, url) },
                                onRemoveStream = { viewModel.removeCustomStream(it) },
                                onAddPlaylist = { viewModel.addPlaylist(it) },
                                onRemovePlaylist = { viewModel.removePlaylist(it) },
                                onStereoAudio = { viewModel.setStereoAudio(it) },
                                onWatch = {
                                    backStack.removeAll { it == Screen.LiveTv }
                                    push(Screen.LiveTv)
                                },
                            )

                            Screen.Weather -> WeatherScreen(
                                prefs = weatherPrefs,
                                current = weather,
                                search = viewModel::searchPlaces,
                                onPick = { viewModel.setWeatherPlace(it) },
                                onFahrenheit = { viewModel.setFahrenheit(it) },
                                onTurnOff = { viewModel.clearWeatherPlace() },
                            )

                            Screen.Appearance -> AppearanceScreen(
                                prefs = look,
                                onLayout = { viewModel.setAppsLayout(it) },
                                onWallpaper = { viewModel.setWallpaper(it) },
                                onChoosePhoto = {
                                    try {
                                        pickPhoto.launch("image/*")
                                        true
                                    } catch (e: ActivityNotFoundException) {
                                        false
                                    }
                                },
                            )
                        }
                    }
                  }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Pressing the remote's Home button while we're already in front returns to the Home Screen.
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) {
            backStack.clear()
            backStack.add(Screen.Home)
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.reloadApps()
        viewModel.refreshStockLauncher()
    }

    override fun onDestroy() {
        unregisterReceiver(packageReceiver)
        super.onDestroy()
    }
}
