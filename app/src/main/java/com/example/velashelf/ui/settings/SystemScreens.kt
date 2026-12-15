package com.example.velashelf.ui.settings

import com.example.velashelf.ui.components.rememberAccessibilityConsent
import com.example.velashelf.data.DimLevel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import com.example.velashelf.ambient.GalleryLibrary
import androidx.compose.material.icons.filled.Face
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import com.example.velashelf.data.ScreensaverBrightness
import androidx.compose.material.icons.filled.Star
import com.example.velashelf.data.TmdbProxy
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Home
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.remote.HomeTakeover
import com.example.velashelf.remote.RemoteKeyService
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.velashelf.ambient.AmbientActivity
import com.example.velashelf.data.AmbientStyle
import com.example.velashelf.data.FrameStyle
import com.example.velashelf.data.GallerySource
import com.example.velashelf.data.HomeRow
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.GlassButton
import com.example.velashelf.ui.components.GlassRow
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import com.example.velashelf.phone.PhoneBackup
import com.example.velashelf.ui.components.ExtraIcons
import com.example.velashelf.ui.components.PhoneLinkDialog

/** Which rows Home shows, and in what order. */
@Composable
fun HomeRowsScreen(vm: LauncherViewModel) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    val content by vm.tvContent.collectAsStateWithLifecycle()
    SettingsPage(
        "Home Rows",
        "Choose what Home shows, and the order. Rows with nothing to show stay out of the way.",
    ) { first ->
        SettingsSection("Rows, top to bottom") {
            rows.order.forEachIndexed { i, row ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassRow(
                        title = row.title,
                        subtitle = row.description + when {
                            row == HomeRow.INPUTS && content.inputs.isEmpty() -> " · No inputs on this device"
                            else -> ""
                        },
                        onClick = {
                            val hidden = if (row in rows.hidden) rows.hidden - row else rows.hidden + row
                            vm.setRows(rows.copy(hidden = hidden))
                        },
                        trailing = { CheckMark(row !in rows.hidden) },
                        modifier = Modifier.weight(1f).then(if (i == 0) Modifier.focusRequester(first) else Modifier),
                    )
                    GlassButton("▲", onClick = { vm.setRows(rows.copy(order = rows.order.moved(i, i - 1))) }, enabled = i > 0, modifier = Modifier.width(72.dp))
                    GlassButton("▼", onClick = { vm.setRows(rows.copy(order = rows.order.moved(i, i + 1))) }, enabled = i < rows.order.lastIndex, modifier = Modifier.width(72.dp))
                }
            }
        }
        SettingsSection("Top shelf, above Favorites") {
            ToggleRow(
                "Shows from Your Apps",
                rows.appShows,
                { vm.setRows(rows.copy(appShows = it)) },
                subtitle = "Continue Watching and suggestions from the highlighted app. Turn off if several people share this viewer." +
                    if (content.needsShell) " Needs Device Access (Start-up & Access)." else "",
            )
            // Only in builds with a TMDB key; without one the feature doesn't exist.
            if (TmdbProxy.available) {
                ToggleRow(
                    "Popular on Your Apps",
                    rows.popularOn,
                    { vm.setRows(rows.copy(popularOn = it)) },
                    subtitle = "What's trending on Netflix, Disney+, Prime Video and other streaming apps in your country, " +
                        "when the highlighted one has no shows of its own. Not shown to kids viewers.",
                )
            }
            ToggleRow(
                "Jump Back In",
                rows.recentApps,
                { vm.setRows(rows.copy(recentApps = it)) },
                subtitle = "The apps you opened last, when there are no shows to show above the highlighted app. Turning it off forgets them.",
            )
            Text(
                "With Live TV highlighted, the shelf shows a few of your channels on now, or your live-TV apps " +
                    "(Pluto TV, Tubi, Plex…) when you have no channels. Other apps fall back to these too.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
            )
            if (TmdbProxy.available) {
                // The notice and logo TMDB's terms ask for (in a credits spot, not on Home), and the
                // credit for JustWatch's availability data.
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(com.example.velashelf.R.drawable.tmdb_logo),
                    contentDescription = "TMDB",
                    modifier = Modifier.padding(top = 4.dp).height(12.dp),
                )
                Text(
                    "Popular titles and images: TMDB. Where to watch: JustWatch. " +
                        "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
        }
    }
}

private fun <T> List<T>.moved(from: Int, to: Int): List<T> {
    if (to !in indices) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

private val FADE_CHOICES = listOf(0, 30, 60, 120, 300)

/** The Screensaver card last opened, so coming back from Browse or My Photos puts the highlight on it. */
private var lastAmbientCard = 0

/**
 * The screensaver and Home's idle fade. The things you come here to do (watch it, browse the
 * pictures, add your own photos) are cards at the top; the settings below are grouped by what
 * they change: what it shows, the frame, what's on screen, and when it starts.
 */
@Composable
fun AmbientScreen(vm: LauncherViewModel, onBrowse: () -> Unit = {}, onMyPhotos: () -> Unit = {}) {
    val prefs by vm.ambient.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val changes by GalleryLibrary.changes.collectAsState()
    val photoCount by produceState(0, changes) {
        value = withContext(Dispatchers.IO) {
            GalleryLibrary.folderFor(context, GallerySource.PHOTOS)?.let { GalleryLibrary.pictures(it).size } ?: 0
        }
    }
    // Whether VelaShelf is the TV's screensaver: checked on opening, and after each change here.
    var check by remember { mutableStateOf(0) }
    val isTvScreensaver by produceState<Boolean?>(null, check) { value = vm.isTvScreensaver() }
    var working by remember { mutableStateOf(false) }
    var tvMessage by remember { mutableStateOf<String?>(null) }
    var noSettings by remember { mutableStateOf(false) }
    var noPowerSettings by remember { mutableStateOf(false) }
    val media = rememberMediaAccess(vm)
    val gallery = prefs.style == AmbientStyle.GALLERY

    SettingsPage(
        "Screensaver",
        "A calm full-screen view for when the TV is idle: a framed picture, or your wallpaper drifting slowly. It moves a little so nothing burns into the screen.",
    ) { first ->
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            ShortcutCard(
                "Preview",
                "See the screensaver now · any button to leave",
                Icons.Filled.PlayArrow,
                {
                    lastAmbientCard = 0
                    context.startActivity(Intent(context, AmbientActivity::class.java))
                },
                Modifier.weight(1f).then(if (lastAmbientCard == 0) Modifier.focusRequester(first) else Modifier),
            )
            ShortcutCard(
                "Browse the Gallery",
                "Every collection's pictures · star your favourites",
                Icons.Filled.Star,
                {
                    lastAmbientCard = 1
                    onBrowse()
                },
                Modifier.weight(1f).then(if (lastAmbientCard == 1) Modifier.focusRequester(first) else Modifier),
            )
            ShortcutCard(
                "My Photos",
                when (photoCount) {
                    0 -> "Add your own, from your phone or this TV"
                    1 -> "1 photo · add more from your phone"
                    else -> "$photoCount photos · add more from your phone"
                },
                Icons.Filled.Face,
                {
                    lastAmbientCard = 2
                    onMyPhotos()
                },
                Modifier.weight(1f).then(if (lastAmbientCard == 2) Modifier.focusRequester(first) else Modifier),
            )
        }
        SettingsSection("What It Shows") {
            OptionRow(
                "Style", AmbientStyle.entries, prefs.style, { it.title },
                { s -> vm.setAmbient(prefs.copy(style = s)) },
                describe = { it.description },
            )
            if (gallery) {
                OptionRow(
                    "Pictures", GallerySource.entries, prefs.gallerySource, { it.title },
                    { s -> vm.setAmbient(prefs.copy(gallerySource = s)) },
                    describe = { it.description },
                )
            }
        }
        if (gallery) {
            SettingsSection("The Frame") {
                OptionRow("Frame", FrameStyle.entries, prefs.frame, { it.title }, { f -> vm.setAmbient(prefs.copy(frame = f)) }, describe = { it.description })
                ToggleRow("Mat", prefs.mat, { vm.setAmbient(prefs.copy(mat = it)) }, subtitle = "A slim pale mount between the frame and the picture")
                ToggleRow("Title and Artist", prefs.caption, { vm.setAmbient(prefs.copy(caption = it)) }, subtitle = "A small caption in the corner")
            }
        }
        SettingsSection("On Screen") {
            OptionRow(
                "Brightness", ScreensaverBrightness.entries, prefs.brightness, { it.title },
                { b -> vm.setAmbient(prefs.copy(brightness = b)) },
                describe = { it.description },
            )
            if (prefs.brightness != ScreensaverBrightness.NORMAL) {
                OptionRow(
                    "How Dim", DimLevel.entries, prefs.dimLevel, { it.title },
                    { l -> vm.setAmbient(prefs.copy(dimLevel = l)) },
                    describe = { it.description },
                )
            }
            ToggleRow("Clock", prefs.showClock, { vm.setAmbient(prefs.copy(showClock = it)) }, subtitle = "The time, moving a little with each picture")
            ToggleRow("Weather", prefs.showWeather, { vm.setAmbient(prefs.copy(showWeather = it)) }, subtitle = "Needs a city in Weather settings")
            ToggleRow(
                "Now Playing",
                prefs.showNowPlaying,
                { on ->
                    vm.setAmbient(prefs.copy(showNowPlaying = on))
                    // Like the Glances switch: turning it on asks for media access where it's missing.
                    if (on) media.request()
                },
                subtitle = when {
                    media.on -> "The song or podcast playing (Spotify and others), beside the clock, while it plays"
                    prefs.showNowPlaying -> "Needs media access, below"
                    else -> "Needs media access: turning this on opens the TV's Notification access"
                },
            )
            MediaNeededRows(media, prefs.showNowPlaying)
        }
        SettingsSection("When the TV Is Idle") {
            if (isTvScreensaver == true) {
                ActionRow(
                    if (working) "Working…" else "VelaShelf Is the TV's Screensaver",
                    {
                        if (!working) scope.launch {
                            working = true
                            tvMessage = vm.restoreTvScreensaver()
                            working = false
                            check++
                        }
                    },
                    subtitle = tvMessage ?: "It starts by itself when the TV is idle. Press OK to go back to the TV's own screensaver.",
                    icon = Icons.Filled.Check,
                )
            } else {
                ActionRow(
                    if (working) "Working… the TV may ask to allow it" else "Make It the TV's Screensaver",
                    {
                        if (!working) scope.launch {
                            working = true
                            tvMessage = vm.useAsTvScreensaver()
                            working = false
                            check++
                        }
                    },
                    subtitle = tvMessage
                        ?: "So it starts by itself when the TV is idle, instead of the TV's own. Uses device access, like your shows on Home.",
                    icon = Icons.Filled.Refresh,
                )
                // Only where the TV's Settings really offer the choice (not on Google TV).
                if (vm.tvSettingsCanPickScreensaver) {
                    ActionRow(
                        "Or Choose It in the TV's Settings",
                        { noSettings = !vm.openScreensaverSettings() },
                        subtitle = if (noSettings) "This TV hides its screensaver settings." else "Pick \"VelaShelf Ambient\" under Screen saver",
                        icon = Icons.Filled.Settings,
                    )
                }
            }
            OptionRow(
                "Fade Home When Idle",
                FADE_CHOICES,
                prefs.idleFadeSeconds,
                { s -> if (s == 0) "Off" else if (s < 60) "After $s seconds" else "After ${s / 60} minute${if (s >= 120) "s" else ""}" },
                { vm.setAmbient(prefs.copy(idleFadeSeconds = it)) },
                describe = { if (it == 0) "Home always shows its rows" else "The rows fade out to show the wallpaper; any button brings them back" },
            )
            // The TV's own idle power-off ignores apps keeping the screen on, so the screensaver
            // ends when it does: only the TV's setting can change that.
            ActionRow(
                "Keep the Screensaver On Longer",
                { noPowerSettings = !vm.startSafely(Intent(android.provider.Settings.ACTION_SETTINGS)) },
                subtitle = if (noPowerSettings) {
                    "This TV's Settings couldn't be opened from here. Use the Settings button on the remote."
                } else {
                    "The TV turns itself off after a while with no button presses, screensaver or not. To change that, open the TV's " +
                        "Settings › Power & Energy › Idle TV standby (on some TVs: System › Power › When inactive) and choose a longer time, or Off."
                },
                icon = Icons.Filled.Settings,
            )
        }
    }
}

/** The app to open at start-up, and VelaShelf's access to the TV's system features. */
@Composable
fun StartupScreen(vm: LauncherViewModel) {
    val prefs by vm.startup.collectAsStateWithLifecycle()
    val home by vm.homeState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var shellMessage by remember { mutableStateOf<String?>(null) }
    var serviceMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val apps = home.all.filter { it.isInstalledApp }
    val chosen = apps.firstOrNull { it.id == prefs.app }
    val context = LocalContext.current
    // Re-checked on coming back from Accessibility settings.
    var serviceOn by remember { mutableStateOf(RemoteKeyService.isEnabled(context)) }
    val media = rememberMediaAccess(vm)
    var replaceHome by remember { mutableStateOf(HomeTakeover.replaceHome(context)) }
    var openOnBoot by remember { mutableStateOf(HomeTakeover.openOnBoot(context)) }
    // Went to Accessibility and came back with the service still off: the switch likely flipped back.
    var tried by remember { mutableStateOf(false) }
    var leftForAccessibility by remember { mutableStateOf(false) }
    val stock by vm.stockLauncher.collectAsStateWithLifecycle()
    var confirmDisable by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshStockLauncher()
                serviceOn = RemoteKeyService.isEnabled(context)
                if (leftForAccessibility && !serviceOn && HomeTakeover.CAN_BE_RESTRICTED) tried = true
                leftForAccessibility = false
                if (serviceOn) serviceMessage = null
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val turnOn = rememberAccessibilityConsent {
        leftForAccessibility = true
        scope.launch { serviceMessage = vm.turnOnAccessibility() }
    }
    SettingsPage("Start-up & Access") { first ->
        SettingsSection("Home Button & Start-up") {
            Text(
                "Google TV always opens its own home screen, whatever default you pick. Turn on VelaShelf in Accessibility " +
                    "and VelaShelf opens in its place when you press Home or turn on the TV. No debugging needed, and nothing on screen is read.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
            )
            ActionRow(
                if (serviceOn) "Accessibility Service: On" else "Accessibility Service: Off",
                turnOn,
                subtitle = serviceMessage ?: if (serviceOn) "VelaShelf is on in Accessibility" else "Select to open Accessibility, then turn on VelaShelf",
                icon = if (serviceOn) Icons.Filled.Check else Icons.Filled.Settings,
                modifier = Modifier.focusRequester(first),
            )
            // Android flips the switch back off for apps installed from a file until this is allowed.
            if (!serviceOn && tried) {
                ActionRow(
                    "Allow Restricted Settings",
                    { HomeTakeover.openAppInfo(context) },
                    subtitle = HomeTakeover.BLOCKED_HELP,
                    icon = Icons.Filled.Lock,
                )
            }
            ToggleRow(
                "Replace Google TV Home",
                replaceHome && serviceOn,
                { replaceHome = it; HomeTakeover.setReplaceHome(context, it) },
                subtitle = "The Home button, and closing an app, bring you to VelaShelf",
                enabled = serviceOn,
            )
            ToggleRow(
                "Open When the TV Starts",
                openOnBoot && serviceOn,
                { openOnBoot = it; HomeTakeover.setOpenOnBoot(context, it) },
                subtitle = "VelaShelf comes up after the TV turns on",
                enabled = serviceOn,
            )
        }

        // The alternatives: TVs that honour the default home app, and switching the stock home
        // screen off (no flash of it at all, but it takes Device Access).
        SettingsSection("Other Ways") {
            ActionRow(
                "Default Home App",
                { vm.openHomeSettings() },
                subtitle = "Choose VelaShelf here. Google TV ignores it; other TVs use it",
                icon = Icons.Filled.Home,
            )
            val stockPackage = stock.packageName
            if (stockPackage != null) {
                ActionRow(
                    when {
                        stock.busy -> "Working…"
                        confirmDisable -> "Press OK again to disable"
                        stock.enabled -> "Disable Stock Home Screen"
                        else -> "Enable Stock Home Screen"
                    },
                    {
                        when {
                            !stock.enabled -> vm.setStockLauncherEnabled(true)
                            confirmDisable -> {
                                confirmDisable = false
                                vm.setStockLauncherEnabled(false)
                            }
                            else -> confirmDisable = true
                        }
                    },
                    subtitle = stock.error ?: when {
                        confirmDisable -> "To remove VelaShelf later, use Uninstall VelaShelf in Settings › System, so the TV keeps a home screen"
                        stock.enabled -> "Home goes straight to VelaShelf, with no flash of the stock one. Needs Device Access · $stockPackage"
                        else -> "Off now, so the Home button always opens VelaShelf · $stockPackage"
                    },
                    icon = if (stock.enabled) Icons.Filled.Lock else Icons.Filled.Check,
                    destructive = stock.error != null,
                    enabled = !stock.busy,
                    modifier = Modifier.onFocusChanged { if (!it.isFocused) confirmDisable = false },
                )
            }
        }

        SettingsSection("When the TV Starts") {
            ActionRow(
                "Start-up App",
                { picking = true },
                subtitle = chosen?.label ?: if (prefs.app != null) "That app isn't installed any more" else "None · Home stays on screen",
                icon = Icons.Filled.PlayArrow,
            )
            ToggleRow(
                "Also After Standby",
                prefs.onWake,
                { vm.setStartup(prefs.copy(onWake = it)) },
                subtitle = "Open it again whenever the TV wakes up",
                enabled = prefs.app != null,
            )
        }

        SettingsSection("Media Access") {
            ActionRow(
                if (media.on) "Media Access: On" else "Give Media Access",
                { media.request() },
                subtitle = if (media.on) {
                    "Now Playing on Home and the screensaver can see what's playing and pause it"
                } else {
                    media.message
                        ?: "Opens the TV's Notification access: turn on VelaShelf Now Playing. It only looks at what's playing, never your notifications"
                },
                icon = if (media.on) Icons.Filled.Check else Icons.Filled.PlayArrow,
            )
            MediaBlockedRow(media)
        }

        SettingsSection("Device Access (Optional)") {
            Text(
                "Extras that only the TV's debugging service allows: your apps' shows and Picks above Favorites, making VelaShelf the screensaver " +
                    "on Google TV, and switching the stock home screen off. Everything else works without it.\n\n" +
                    "Turn on USB debugging or Network debugging in Developer options (which one works depends on the TV), then Connect and choose " +
                    "Always allow. TVs that only offer Wireless debugging, with a pairing code, can't use Device Access yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
            )
            ActionRow(
                if (vm.shell.approved) "Connected" else if (busy) "Waiting for the TV…" else "Connect",
                {
                    busy = true
                    scope.launch {
                        shellMessage = vm.connectShell() ?: "Connected. Your apps' shows and Picks will fill in shortly."
                        busy = false
                    }
                },
                subtitle = shellMessage ?: if (vm.shell.approved) "VelaShelf can read your apps' shows and Picks" else "Not connected yet",
                icon = if (vm.shell.approved) Icons.Filled.Check else Icons.Filled.Refresh,
                enabled = !busy,
            )
            if (!vm.shell.approved) {
                ActionRow(
                    "Open Developer Options",
                    { if (!vm.openDeveloperOptions()) shellMessage = DEVELOPER_OPTIONS_LOCKED },
                    subtitle = "Where USB debugging or Network debugging is turned on",
                    icon = Icons.Filled.Settings,
                )
            }
        }
    }

    if (picking) {
        ChoiceDialog(
            title = "Start-up App",
            options = listOf<LauncherApp?>(null) + apps,
            label = { it?.label ?: "None" },
            selected = chosen,
            onDismiss = { picking = false },
            onPick = { app ->
                picking = false
                vm.setStartup(prefs.copy(app = app?.id, onWake = app != null && prefs.onWake))
            },
        )
    }
}

/** Save every setting to a file, or bring them back from one. */
@Composable
fun BackupScreen(
    onSave: () -> Boolean,
    onRestore: () -> Boolean,
    status: String?,
    exportJson: suspend () -> String,
    importJson: suspend (String) -> String?,
) {
    var missing by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf<PhoneBackup?>(null) }
    DisposableEffect(phone) {
        val running = phone
        onDispose { running?.stop() }
    }
    SettingsPage(
        "Save & Restore",
        "Keep a copy of VelaShelf's setup (viewers, layouts, looks, glances, shortcuts and Live TV sources) " +
            "on your phone, a USB drive or in cloud storage, and restore it here or on another TV.",
    ) { first ->
        SettingsSection("With Your Phone") {
            ActionRow(
                "Save to or Restore from Your Phone…",
                { phone = PhoneBackup(exportJson, importJson).also { it.start() } },
                subtitle = "Scan a code; no file manager or USB drive needed",
                icon = ExtraIcons.Phone,
                modifier = Modifier.focusRequester(first),
            )
        }
        SettingsSection("With a File") {
            ActionRow(
                "Save Settings to a File…",
                { missing = !onSave() },
                subtitle = "Pictures you chose (wallpaper, app artwork) aren't included",
                icon = Icons.Filled.Check,
            )
            ActionRow(
                "Restore from a File…",
                { missing = !onRestore() },
                subtitle = "Replaces everything set up here now",
                icon = Icons.Filled.Refresh,
                destructive = true,
            )
        }
        val message = if (missing) "No file manager was found on this TV. Install one, or use Your Phone above." else status
        if (message != null) Text(message, style = MaterialTheme.typography.bodyLarge, color = TextSecondary)
    }

    phone?.let { link ->
        val said by link.status.collectAsState()
        PhoneLinkDialog(
            title = "Save & Restore with Your Phone",
            steps = "1. Scan the code with your phone's camera.\n2. Save a backup to the phone, or choose one to restore here.\n" +
                "To copy this setup to another TV, save it here, then open this page on the other TV and restore.",
            address = link.address,
            status = said ?: "Waiting for your phone… It must be on the same Wi-Fi as the TV.",
            done = said != null,
            onClose = { phone = null },
        )
    }
}
