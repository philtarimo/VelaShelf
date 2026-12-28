package com.example.velashelf.ui.settings

import com.example.velashelf.premium.LocalPremium
import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.example.velashelf.ui.components.rememberAccessibilityConsent
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.data.FamilyRules
import com.example.velashelf.data.LauncherApp
import com.example.velashelf.data.MAX_PROFILES
import com.example.velashelf.data.Profile
import com.example.velashelf.data.RemoteAction
import com.example.velashelf.data.RemoteShortcut
import com.example.velashelf.remote.RemoteKeyService
import com.example.velashelf.ui.components.ChoiceDialog
import com.example.velashelf.ui.components.GlassDialog
import com.example.velashelf.ui.components.NoticeDialog
import com.example.velashelf.ui.components.PinDialog
import com.example.velashelf.ui.components.TextEntryDialog
import com.example.velashelf.ui.components.requestFocusSafely
import com.example.velashelf.ui.home.AppContextMenu
import com.example.velashelf.ui.home.MenuAction
import com.example.velashelf.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private val LIMITS = listOf(0, 30, 60, 90, 120, 180, 240)

/** Bedtime presets as (start, end) minutes after midnight; (-1, -1) is off. */
private val BEDTIMES = listOf(-1 to -1, 1200 to 420, 1230 to 420, 1260 to 420, 1290 to 420, 1320 to 420, 1380 to 420)

private fun limitLabel(minutes: Int) = when {
    minutes == 0 -> "No limit"
    minutes < 60 -> "$minutes minutes a day"
    minutes % 60 == 0 -> "${minutes / 60} hour${if (minutes > 60) "s" else ""} a day"
    else -> "${minutes / 60} h ${minutes % 60} min a day"
}

private fun bedtimeLabel(range: Pair<Int, Int>) =
    if (range.first < 0) "Off" else "${FamilyRules.formatMinuteOfDay(range.first)} – ${FamilyRules.formatMinuteOfDay(range.second)}"

/** Steps for setting the parent PIN. */
private sealed interface PinStep {
    data object CheckOld : PinStep
    data object Choose : PinStep
    class Confirm(val pin: String) : PinStep
}

/** Viewers (each with their own Home) and parental controls. */
@Composable
fun ViewersScreen(vm: LauncherViewModel) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val family by vm.family.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<Profile?>(null) }
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var adding by remember { mutableStateOf(false) }
    var pinStep by remember { mutableStateOf<PinStep?>(null) }
    var removePin by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }

    SettingsPage(
        "Viewers & Family",
        "Each viewer gets their own Favorites, folders, rows and look. Kids viewers only see the apps you allow (new apps stay off until you add them), within the limits below.",
    ) { first ->
        SettingsSection("Viewers") {
            profiles.profiles.forEachIndexed { i, profile ->
                ActionRow(
                    profile.name,
                    { menuFor = profile },
                    subtitle = listOfNotNull(
                        if (profile.kids) "Kids" else "Standard",
                        "Watching now".takeIf { profile.id == profiles.activeId },
                    ).joinToString(" · "),
                    icon = if (profile.kids) Icons.Filled.Face else Icons.Filled.Person,
                    modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                )
            }
            if (profiles.profiles.size < MAX_PROFILES) {
                // The first viewer is free; more need Premium (viewers already made stay).
                val premium = LocalPremium.current
                val needsPremium = !premium.owned && profiles.profiles.isNotEmpty()
                ActionRow(
                    if (needsPremium) "Add a Viewer  ★" else "Add a Viewer",
                    { if (needsPremium) premium.ask("Another viewer") else adding = true },
                    icon = Icons.Filled.Add,
                )
            }
        }

        SettingsSection("Parent PIN") {
            ActionRow(
                if (family.parentPin == null) "Set a PIN" else "Change PIN",
                { pinStep = if (family.parentPin == null) PinStep.Choose else PinStep.CheckOld },
                subtitle = "Needed to unlock locked apps, leave a kids viewer and change these settings",
                icon = Icons.Filled.Lock,
            )
            if (family.parentPin != null) {
                ActionRow("Remove PIN", { removePin = true }, subtitle = "Also unlocks every locked app", icon = Icons.Filled.Delete, destructive = true)
            }
            ToggleRow(
                "Lock Settings",
                family.lockSettings,
                { on -> vm.updateFamily { it.copy(lockSettings = on) } },
                subtitle = "Ask for the PIN before Settings opens",
                enabled = family.parentPin != null,
            )
            Text(
                "Locked apps: ${family.lockedApps.size}. Lock any app from its long-press menu on Home.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        SettingsSection("Kids Viewers") {
            OptionRow("Daily Screen Time", LIMITS, family.dailyLimitMinutes, ::limitLabel, { m -> vm.updateFamily { it.copy(dailyLimitMinutes = m) } })
            OptionRow(
                "Bedtime",
                BEDTIMES,
                BEDTIMES.firstOrNull { it.first == family.bedtimeStart && it.second == family.bedtimeEnd } ?: (-1 to -1),
                ::bedtimeLabel,
                { range -> vm.updateFamily { it.copy(bedtimeStart = range.first, bedtimeEnd = range.second) } },
                describe = { if (it.first < 0) "Apps open at any time" else "Apps won't open in this window" },
            )
            val usedMin = (FamilyRules.usedTodayMs(family) / 60_000L).toInt()
            ActionRow(
                "Used Today: $usedMin min",
                { vm.updateFamily { it.copy(usageMs = 0L, usageDay = FamilyRules.today()) } },
                subtitle = (FamilyRules.minutesLeft(family)?.let { "$it min left today · " } ?: "") + "Press OK to give back today's time",
                icon = Icons.Filled.Refresh,
            )
            Text(
                "Time counts while a kids viewer is in an app opened from VelaShelf. The limit and bedtime stop new apps opening; an app already playing isn't cut off.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    menuFor?.let { profile ->
        AppContextMenu(
            title = profile.name,
            subtitle = if (profile.kids) "Kids viewer" else "Viewer",
            actions = buildList {
                add(MenuAction("Switch to ${profile.name}", Icons.Filled.Person, enabled = profile.id != profiles.activeId) {
                    menuFor = null
                    vm.switchProfile(profile.id)
                })
                add(MenuAction("Rename", Icons.Filled.Edit) {
                    menuFor = null
                    renaming = profile
                })
                add(MenuAction(if (profile.kids) "Make a Standard Viewer" else "Make a Kids Viewer", Icons.Filled.Face, enabled = profile.id != 0) {
                    menuFor = null
                    vm.setKids(profile.id, !profile.kids)
                    if (!profile.kids) {
                        notice = "${profile.name} now only sees the apps you allow, starting with Live TV (or the apps already left on their Home). " +
                            "Apps installed later stay off until you add them: switch to ${profile.name}, then use Settings › Apps." +
                            if (family.parentPin == null) " Set a parent PIN too, so they can't simply switch back." else ""
                    }
                })
                add(MenuAction("Change Color", Icons.Filled.Settings) {
                    menuFor = null
                    vm.updateProfile(profile.id) { it.copy(color = (it.color + 1) % LauncherViewModel.PROFILE_COLORS) }
                })
                if (profile.id != 0) {
                    add(MenuAction("Delete Viewer", Icons.Filled.Delete, destructive = true) {
                        menuFor = null
                        vm.deleteProfile(profile.id)
                    })
                }
            },
            onDismiss = { menuFor = null },
        )
    }

    renaming?.let { profile ->
        TextEntryDialog("Rename Viewer", profile.name, onDismiss = { renaming = null }, onSave = { name ->
            renaming = null
            if (name.isNotBlank()) vm.updateProfile(profile.id) { it.copy(name = name.trim()) }
        })
    }

    if (adding) {
        TextEntryDialog("New Viewer", "", placeholder = "Name", onDismiss = { adding = false }, onSave = { name ->
            adding = false
            vm.addProfile(name, kids = false)
        }, message = "You can make them a kids viewer afterwards.")
    }

    when (val step = pinStep) {
        PinStep.CheckOld -> PinDialog("Current PIN", "Enter the PIN you use now.", { pinStep = null }) { pin ->
            vm.verifyPin(pin).also { if (it) pinStep = PinStep.Choose }
        }
        PinStep.Choose -> PinDialog("Choose a PIN", "Four digits. Keep it from the kids.", { pinStep = null }) { pin ->
            pinStep = PinStep.Confirm(pin)
            true
        }
        is PinStep.Confirm -> PinDialog("Enter It Again", null, { pinStep = null }) { pin ->
            if (pin == step.pin) {
                vm.setParentPin(pin)
                pinStep = null
                notice = "PIN saved."
                true
            } else {
                false
            }
        }
        null -> Unit
    }

    if (removePin) {
        PinDialog("Remove PIN", "Enter the PIN to remove it.", { removePin = false }) { pin ->
            vm.verifyPin(pin).also {
                if (it) {
                    vm.updateFamily { f -> f.copy(parentPin = null, lockedApps = emptySet(), lockSettings = false) }
                    removePin = false
                }
            }
        }
    }

    notice?.let { NoticeDialog("Viewers & Family", it) { notice = null } }
}

/** Human name for a remote key code, e.g. KEYCODE_PROG_RED → "Prog Red". */
internal fun keyName(code: Int): String =
    KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").split('_')
        .joinToString(" ") { part -> part.lowercase().replaceFirstChar { it.uppercase() } }

/** Keys that drive VelaShelf itself and can't be remapped. */
private val RESERVED = setOf(
    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME,
    KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
    KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_ESCAPE,
    // Back and select on some remotes and controllers, and backspace when typing a PIN or a name.
    KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_DEL,
)

/**
 * Buttons that can be given a job, but then stop doing their usual one in every app while
 * Shortcuts is on: what they do now, to say so before the job is chosen.
 */
private fun usualJob(code: Int): String? = when (code) {
    KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
    KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND -> "controls what's playing"
    KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN -> "changes channel"
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> "types numbers and picks channels"
    KeyEvent.KEYCODE_MENU -> "opens menus in apps"
    KeyEvent.KEYCODE_SEARCH -> "opens search"
    else -> null
}

/** Map remote buttons to things VelaShelf can do from anywhere. */
@Composable
fun RemoteShortcutsScreen(vm: LauncherViewModel) {
    val shortcuts by vm.remoteShortcuts.collectAsStateWithLifecycle()
    val home by vm.homeState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var capturing by remember { mutableStateOf(false) }
    var capturedKey by remember { mutableStateOf<Int?>(null) }
    var pickAppFor by remember { mutableStateOf<Int?>(null) }
    // A button that normally does something, waiting for "use it anyway".
    var warnFor by remember { mutableStateOf<Int?>(null) }
    // The shortcut whose row was pressed once: a second press removes it.
    var removing by remember { mutableStateOf<Int?>(null) }
    // Where focus goes after a shortcut is removed, since the row it was on goes away.
    val addRow = remember { FocusRequester() }
    var removedCount by remember { mutableStateOf(0) }
    LaunchedEffect(removedCount) { if (removedCount > 0) addRow.requestFocusSafely() }
    var serviceMessage by remember { mutableStateOf<String?>(null) }
    val serviceOn = RemoteKeyService.isEnabled(context)
    val apps = home.all.filter { it.isInstalledApp }
    val turnOn = rememberAccessibilityConsent {
        scope.launch {
            serviceMessage = vm.enableRemoteService()
            if (serviceMessage != null && !vm.openAccessibilitySettings()) {
                serviceMessage += " (This TV has no Accessibility settings screen.)"
            }
        }
    }

    SettingsPage(
        "Remote Shortcuts",
        "Give spare remote buttons (color keys, a bookmark or app button, Info…) a job: open an app, Live TV, the Quick Shelf or Ambient, from inside any app.",
    ) { first ->
        SettingsSection("Service") {
            ActionRow(
                if (serviceOn) "Shortcuts Are On" else "Turn On Shortcuts",
                turnOn,
                subtitle = serviceMessage ?: if (serviceOn) {
                    "VelaShelf only reacts to the buttons listed below"
                } else {
                    "Until it's on, the buttons below only work on VelaShelf's Home. Uses Device Access, or the TV's Accessibility settings"
                },
                icon = if (serviceOn) Icons.Filled.Check else Icons.Filled.Settings,
                modifier = Modifier.focusRequester(first),
            )
        }
        SettingsSection("Buttons") {
            ActionRow(
                "Add a Shortcut", { capturing = true }, subtitle = "Then press the button you want to use", icon = Icons.Filled.Add,
                modifier = Modifier.focusRequester(addRow),
            )
            shortcuts.forEach { shortcut ->
                val target = if (shortcut.action == RemoteAction.OPEN_APP) apps.firstOrNull { it.id == shortcut.target }?.label ?: shortcut.target else null
                val confirming = removing == shortcut.keyCode
                ActionRow(
                    if (confirming) "Press OK again to remove ${keyName(shortcut.keyCode)}" else keyName(shortcut.keyCode),
                    {
                        if (confirming) {
                            removing = null
                            vm.setRemoteShortcuts(shortcuts - shortcut)
                            removedCount++
                        } else {
                            removing = shortcut.keyCode
                        }
                    },
                    subtitle = (target?.let { "Open $it" } ?: shortcut.action.title) + if (confirming) "" else " · Press OK to remove",
                    icon = Icons.Filled.Delete,
                    destructive = confirming,
                    // Moving away disarms it, so a later single OK never removes it.
                    modifier = Modifier.onFocusChanged { if (!it.hasFocus && removing == shortcut.keyCode) removing = null },
                )
            }
        }
    }

    if (capturing) {
        KeyCaptureDialog(
            onDismiss = { capturing = false },
            onKey = { code ->
                capturing = false
                if (usualJob(code) != null) warnFor = code else capturedKey = code
            },
        )
    }
    warnFor?.let { code ->
        GlassDialog(
            "Use ${keyName(code)}?",
            { warnFor = null },
            "${keyName(code)} normally ${usualJob(code)}. With a shortcut, it does the new job instead, in every app, " +
                "as long as Shortcuts is on.",
        ) {
            androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)) {
                val choose = remember { FocusRequester() }
                LaunchedEffect(Unit) { choose.requestFocusSafely() }
                com.example.velashelf.ui.components.GlassButton(
                    "Choose Another Button",
                    onClick = {
                        warnFor = null
                        capturing = true
                    },
                    modifier = Modifier.focusRequester(choose),
                )
                com.example.velashelf.ui.components.GlassButton(
                    "Use It Anyway",
                    onClick = {
                        warnFor = null
                        capturedKey = code
                    },
                )
            }
        }
    }
    capturedKey?.let { code ->
        ChoiceDialog(
            title = "${keyName(code)} should…",
            options = RemoteAction.entries,
            label = { it.title },
            subtitle = {
                when (it) {
                    RemoteAction.QUICK_SHELF -> "A strip of your Favorites over whatever's playing"
                    RemoteAction.AMBIENT -> "The clock-and-wallpaper screen"
                    RemoteAction.SEARCH -> "Apps, channels, series and films"
                    RemoteAction.CONTROL_CENTER -> "Sleep timer, screensaver, inputs and TV settings"
                    else -> null
                }
            },
            onDismiss = { capturedKey = null },
            onPick = { action ->
                capturedKey = null
                if (action == RemoteAction.OPEN_APP) {
                    pickAppFor = code
                } else {
                    vm.setRemoteShortcuts(shortcuts.filter { it.keyCode != code } + RemoteShortcut(code, action))
                }
            },
        )
    }
    pickAppFor?.let { code ->
        ChoiceDialog(
            title = "Open which app?",
            options = apps,
            label = { it.label },
            onDismiss = { pickAppFor = null },
            onPick = { app: LauncherApp ->
                pickAppFor = null
                vm.setRemoteShortcuts(shortcuts.filter { it.keyCode != code } + RemoteShortcut(code, RemoteAction.OPEN_APP, app.id))
            },
        )
    }
}

/** Waits for the next remote button that isn't one VelaShelf needs for navigation. */
@Composable
private fun KeyCaptureDialog(onDismiss: () -> Unit, onKey: (Int) -> Unit) {
    val focus = remember { FocusRequester() }
    var rejected by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { focus.requestFocusSafely() }
    DisposableEffect(Unit) {
        RemoteKeyService.capturing = true
        onDispose { RemoteKeyService.capturing = false }
    }
    GlassDialog(
        "Press a Button",
        onDismiss,
        rejected ?: "Press the remote button to map. Back cancels.",
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .focusRequester(focus)
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyUp) return@onPreviewKeyEvent true
                    val code = event.nativeKeyEvent.keyCode
                    when (code) {
                        KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE -> onDismiss()
                        in RESERVED -> rejected = "${keyName(code)} is needed to move around, so it can't be used. Try another button."
                        else -> onKey(code)
                    }
                    true
                }
                .focusable(),
        )
    }
}
