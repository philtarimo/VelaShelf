package com.example.velashelf.remote

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.platform.ComposeView
import com.example.velashelf.MainActivity
import com.example.velashelf.ambient.AmbientActivity
import com.example.velashelf.data.RemoteAction
import com.example.velashelf.data.RemoteShortcut
import com.example.velashelf.data.SettingsStore
import com.example.velashelf.ui.components.ComposeOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Remote Shortcuts: watches remote buttons system-wide and turns the ones the user mapped into
 * actions, from any app. It also hosts the Quick Shelf, a small panel drawn over whatever is on
 * screen. Android only lets accessibility services see keys from other apps, hence the type.
 */
class RemoteKeyService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var shortcuts: List<RemoteShortcut> = emptyList()
    private var store: SettingsStore? = null
    /** The family rules, once read; until then shortcuts go through Home to be safe. */
    @Volatile private var family: com.example.velashelf.data.FamilyPrefs? = null
    @Volatile private var kids: Boolean? = null
    private var shelf: ComposeView? = null
    private var shelfOwner: ComposeOwner? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = this
        // The TV sleeping ends any stay on its own home screen: when it wakes, VelaShelf is Home
        // again, however it was woken (its remote, the TV's remote over HDMI, a timer).
        registerReceiver(screenOff, android.content.IntentFilter(Intent.ACTION_SCREEN_OFF))
        // Ask for key events explicitly; some builds ignore the flag from the XML config.
        serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS }
        val store = SettingsStore(this@RemoteKeyService)
        this.store = store
        scope.launch { store.remoteShortcuts.collect { shortcuts = it } }
        scope.launch { store.family.collect { family = it } }
        scope.launch { store.profiles.collect { kids = it.active.kids } }
        // At power-on the TV's own home can appear before Android starts this service, and then
        // no window change follows to catch. Just after boot, the home screen is what's in front.
        if (SystemClock.elapsedRealtime() < BOOT_WINDOW_MS && HomeTakeover.openOnBoot(this)) {
            lastTakeover = SystemClock.uptimeMillis()
            openHome(null, null)
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            lastKey = event.keyCode
            lastKeyAt = SystemClock.uptimeMillis()
            if (com.example.velashelf.BuildConfig.DEBUG && event.keyCode !in ORDINARY_KEYS) {
                android.util.Log.d(TAG, "Button ${KeyEvent.keyCodeToString(event.keyCode)} (${event.keyCode}) scan ${event.scanCode}")
            }
        }
        if (capturing) return false
        val shortcut = shortcuts.firstOrNull { it.keyCode == event.keyCode } ?: return false
        // VelaShelf handles this press, and the TV never sees it: it mustn't count as an app or
        // feature button the TV's own home screen is answering (see takeOverHome).
        lastKey = KeyEvent.KEYCODE_UNKNOWN
        // Swallow both halves of the press; act on release so a held button doesn't repeat.
        if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0) perform(shortcut)
        return true
    }

    private fun perform(shortcut: RemoteShortcut) {
        when (shortcut.action) {
            RemoteAction.QUICK_SHELF -> toggleShelf()
            RemoteAction.AMBIENT -> startActivity(Intent(this, AmbientActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Straight into the app when no family rule could stop it; otherwise through Home,
            // so the PIN, bedtime and kids limits still apply.
            RemoteAction.OPEN_APP -> shortcut.target?.let { if (!openAppDirectly(it)) openHome(MainActivity.EXTRA_LAUNCH, it) }
            RemoteAction.HOME -> openHome(null, null)
            RemoteAction.LIVE_TV -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_LIVE_TV)
            RemoteAction.SETTINGS -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_SETTINGS)
            RemoteAction.SEARCH -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_SEARCH)
            RemoteAction.CONTROL_CENTER -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_CONTROL_CENTER)
        }
    }

    /**
     * Opens [appId] without showing VelaShelf first, so the button doesn't flash Home on its way.
     * Only for grown-up viewers and apps without a PIN lock; false when Home should handle it.
     */
    private fun openAppDirectly(appId: String): Boolean {
        val rules = family ?: return false
        if (kids != false || (rules.parentPin != null && appId in rules.lockedApps)) return false
        val intent = packageManager.getLeanbackLaunchIntentForPackage(appId)
            ?: packageManager.getLaunchIntentForPackage(appId)
            ?: return false
        hideShelf()
        val started = runCatching {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        }.isSuccess
        if (started) {
            // Into Jump Back In once the app covers the screen, as when it's opened from Home.
            scope.launch {
                delay(com.example.velashelf.RECENTS_HOLD_MS)
                store?.noteRecentApp(appId)
            }
        }
        return started
    }

    fun openHome(extra: String?, value: String?) {
        hideShelf()
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (extra != null) {
            intent.putExtra(extra, value)
        } else {
            // Same signal as the remote's own Home button, so Home resets to the Home Screen
            // even from VelaShelf's settings or the guide.
            intent.setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        }
        startActivity(intent)
    }

    private fun toggleShelf() {
        if (shelf != null) hideShelf() else showShelf()
    }

    private fun showShelf() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val owner = ComposeOwner()
        val view = ComposeView(this)
        owner.attachTo(view)
        view.setContent {
            QuickShelf(
                onLaunch = { id -> openHome(MainActivity.EXTRA_LAUNCH, id) },
                onHome = { openHome(null, null) },
                onDismiss = { hideShelf() },
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM }
        runCatching { wm.addView(view, params) }.onFailure { android.util.Log.w("RemoteKeyService", "shelf failed", it) }.onSuccess {
            shelf = view
            shelfOwner = owner
            shelfShownAt = SystemClock.uptimeMillis()
        }
    }

    private var shelfShownAt = 0L

    private fun hideShelf() {
        val view = shelf ?: return
        runCatching { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(view) }
        shelfOwner?.destroy()
        shelf = null
        shelfOwner = null
    }

    /**
     * Another screen came to the front (the remote's Home button, an app starting…): the Quick
     * Shelf belongs to what was on screen when it opened, so it closes. The short grace period
     * ignores the event the shelf's own window may cause as it appears.
     */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        takeOverHome(event)
        if (shelf == null) return
        if (SystemClock.uptimeMillis() - shelfShownAt < SHELF_GRACE_MS) return
        hideShelf()
    }

    /**
     * The TV's own home screen came to the front (Home pressed, an app closed, the TV woke):
     * VelaShelf opens over it, as if it were the default home. See [HomeTakeover].
     */
    private fun takeOverHome(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName || !HomeTakeover.replaceHome(this)) {
            if (pkg == packageName) leftAlone = false
            return
        }
        val cls = event.className?.toString() ?: return
        if (cls !in HomeTakeover.homeActivities(this, pkg)) {
            // Another app came to the front: the TV's home screen was left behind for good.
            if (isApp(pkg)) leftAlone = false
            return
        }
        val now = SystemClock.uptimeMillis()
        if (now - lastTakeover < TAKEOVER_GAP_MS) return
        // App and feature buttons (Netflix, YouTube, Apps, Settings…) are handled by the TV's own
        // home screen, which comes up and then opens what was asked for, or shows its own panel.
        // Covering it then would cancel that, so the TV's home is left alone after such a press,
        // and for as long as the viewer stays in it: until Back or Home, or another app opens.
        if (now - lastKeyAt < SPECIAL_KEY_GRACE_MS && lastKey !in ORDINARY_KEYS) {
            leftAlone = true
            if (com.example.velashelf.BuildConfig.DEBUG) android.util.Log.d(TAG, "Left $pkg/$cls alone after ${KeyEvent.keyCodeToString(lastKey)}")
            return
        }
        if (leftAlone && lastKey !in LEAVE_KEYS) return
        leftAlone = false
        lastTakeover = now
        openHome(null, null)
    }

    /** True while the TV's own home screen is in use after an app or feature button. */
    @Volatile private var leftAlone = false

    private val apps = HashMap<String, Boolean>()

    /** Whether [pkg] is an app the viewer opens, not the keyboard, a volume panel or other system window. */
    private fun isApp(pkg: String): Boolean = apps.getOrPut(pkg) {
        runCatching {
            packageManager.getLeanbackLaunchIntentForPackage(pkg) != null || packageManager.getLaunchIntentForPackage(pkg) != null
        }.getOrDefault(false)
    }

    private var lastTakeover = 0L
    @Volatile private var lastKey = KeyEvent.KEYCODE_UNKNOWN
    @Volatile private var lastKeyAt = 0L

    override fun onInterrupt() = Unit

    private val screenOff = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            leftAlone = false
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenOff) }
        hideShelf()
        scope.cancel()
        if (running === this) running = null
        super.onDestroy()
    }

    companion object {
        /** Set while VelaShelf's own "press a button" screen is listening, so keys pass through. */
        private const val SHELF_GRACE_MS = 800L
        private const val TAKEOVER_GAP_MS = 1_000L
        private const val TAG = "RemoteKeyService"

        /** How long after an app or feature button the TV's own home screen is left alone. */
        private const val SPECIAL_KEY_GRACE_MS = 3_000L

        /**
         * Everyday remote buttons. After these (Back out of an app, Home…) the TV's home screen is
         * still replaced as usual; any other button counts as an app or feature button.
         */
        private val ORDINARY_KEYS = setOf(
            KeyEvent.KEYCODE_UNKNOWN,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_MENU,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_MUTE,
            KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_TV_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_DEL,
        ) + (KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9)
        /** The buttons that mean "leave the TV's own home screen", so VelaShelf steps back in. */
        private val LEAVE_KEYS = setOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BUTTON_B)

        /** A service starting this soon after power-on counts as the TV starting up. */
        private const val BOOT_WINDOW_MS = 120_000L

        @Volatile var capturing = false

        @Volatile var running: RemoteKeyService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            val component = ComponentName(context, RemoteKeyService::class.java)
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            // Entries may be written in full or short ("pkg/.Class") form.
            return enabled.split(':').any { ComponentName.unflattenFromString(it.trim()) == component }
        }
    }
}
