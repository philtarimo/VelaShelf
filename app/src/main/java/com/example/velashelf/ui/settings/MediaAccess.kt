package com.example.velashelf.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.velashelf.LauncherViewModel
import com.example.velashelf.MEDIA_SETTINGS_OPENED
import com.example.velashelf.remote.HomeTakeover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Media access (for Now Playing) as the screens that ask for it see it: whether it's on, re-checked
 * each time the viewer comes back from the TV's Settings; what to tell them; and whether Android
 * likely blocked the switch (an APK installed from a file, on Android 13 and later).
 */
class MediaAccessState internal constructor(private val vm: LauncherViewModel, private val scope: CoroutineScope) {
    var on by mutableStateOf(vm.nowPlayingSource.hasAccess)
        private set

    /** What happened on the last [request], until access is on. */
    var message by mutableStateOf<String?>(null)
        private set

    /** Went to Notification access and came back still without it, where Android can block the switch. */
    var blocked by mutableStateOf(false)
        private set

    private var leftForSettings = false

    /** A request is under way: a second press would open the TV's page twice. */
    private var asking = false

    /** Turns access on, or opens the TV's Notification access page for the viewer to. */
    fun request() {
        if (on || asking) return
        asking = true
        scope.launch {
            try {
                val result = vm.turnOnMediaAccess()
                leftForSettings = result == MEDIA_SETTINGS_OPENED
                message = result
                on = vm.nowPlayingSource.hasAccess
            } finally {
                asking = false
            }
        }
    }

    internal fun recheck() {
        on = vm.nowPlayingSource.hasAccess
        if (on) {
            message = null
            blocked = false
        } else if (leftForSettings) {
            // Back from Notification access, still off: the "go there" message no longer fits.
            message = MEDIA_STILL_OFF
            if (HomeTakeover.CAN_BE_RESTRICTED) blocked = true
        }
        leftForSettings = false
    }
}

@Composable
fun rememberMediaAccess(vm: LauncherViewModel): MediaAccessState {
    val scope = rememberCoroutineScope()
    val state = remember(vm) { MediaAccessState(vm, scope) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, state) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.recheck()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return state
}

/**
 * Under a Now Playing switch that's on while media access is missing: a row that asks for it
 * (selecting the switch itself would turn it off), then the restricted-settings help where needed.
 */
@Composable
internal fun MediaNeededRows(state: MediaAccessState, switchOn: Boolean) {
    if (state.on || !switchOn) return
    ActionRow(
        "Give Media Access",
        { state.request() },
        subtitle = state.message ?: "Opens the TV's Notification access: turn on VelaShelf Now Playing",
        icon = Icons.Filled.PlayArrow,
    )
    MediaBlockedRow(state)
}

/** Shown under a media access row once Android has likely greyed its switch out. */
@Composable
internal fun MediaBlockedRow(state: MediaAccessState) {
    if (state.on || !state.blocked) return
    val context = LocalContext.current
    ActionRow(
        "Allow Restricted Settings",
        { HomeTakeover.openAppInfo(context) },
        subtitle = MEDIA_BLOCKED_HELP,
        icon = Icons.Filled.Lock,
    )
}

/** What to tell someone whose Notification access switch is greyed out. */
const val MEDIA_BLOCKED_HELP =
    "If VelaShelf Now Playing is grayed out in Notification access, Android is blocking it because VelaShelf was installed " +
        "from a file. Open App Info and choose Allow restricted settings, then try again. If your TV has no such option, install " +
        "VelaShelf Setup from the VelaShelf download page and let it reinstall VelaShelf; then the switch can be turned on."

/** Shown after coming back from Notification access with VelaShelf still off there. */
const val MEDIA_STILL_OFF = "VelaShelf Now Playing is still off. Select this to open Notification access again."
