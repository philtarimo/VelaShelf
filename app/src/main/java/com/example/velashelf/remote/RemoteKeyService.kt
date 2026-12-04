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
import kotlinx.coroutines.launch

/**
 * Remote Shortcuts: watches remote buttons system-wide and turns the ones the user mapped into
 * actions, from any app. It also hosts the Quick Shelf, a small panel drawn over whatever is on
 * screen. Android only lets accessibility services see keys from other apps, hence the type.
 */
class RemoteKeyService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    @Volatile private var shortcuts: List<RemoteShortcut> = emptyList()
    private var shelf: ComposeView? = null
    private var shelfOwner: ComposeOwner? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        running = this
        // Ask for key events explicitly; some builds ignore the flag from the XML config.
        serviceInfo = serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS }
        scope.launch { SettingsStore(this@RemoteKeyService).remoteShortcuts.collect { shortcuts = it } }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (capturing) return false
        val shortcut = shortcuts.firstOrNull { it.keyCode == event.keyCode } ?: return false
        // Swallow both halves of the press; act on release so a held button doesn't repeat.
        if (event.action == KeyEvent.ACTION_UP && event.repeatCount == 0) perform(shortcut)
        return true
    }

    private fun perform(shortcut: RemoteShortcut) {
        when (shortcut.action) {
            RemoteAction.QUICK_SHELF -> toggleShelf()
            RemoteAction.AMBIENT -> startActivity(Intent(this, AmbientActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // Everything else goes through Home, so family rules (PIN, bedtime) still apply.
            RemoteAction.OPEN_APP -> shortcut.target?.let { openHome(MainActivity.EXTRA_LAUNCH, it) }
            RemoteAction.HOME -> openHome(null, null)
            RemoteAction.LIVE_TV -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_LIVE_TV)
            RemoteAction.SETTINGS -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_SETTINGS)
            RemoteAction.SEARCH -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_SEARCH)
            RemoteAction.CONTROL_CENTER -> openHome(MainActivity.EXTRA_OPEN, MainActivity.OPEN_CONTROL_CENTER)
        }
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
        if (shelf == null || event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (SystemClock.uptimeMillis() - shelfShownAt < SHELF_GRACE_MS) return
        hideShelf()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        hideShelf()
        scope.cancel()
        if (running === this) running = null
        super.onDestroy()
    }

    companion object {
        /** Set while VelaShelf's own "press a button" screen is listening, so keys pass through. */
        private const val SHELF_GRACE_MS = 800L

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
