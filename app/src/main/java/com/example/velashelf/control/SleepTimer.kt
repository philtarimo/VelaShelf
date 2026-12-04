package com.example.velashelf.control

import android.accessibilityservice.AccessibilityService
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.example.velashelf.ambient.AmbientActivity
import com.example.velashelf.data.DeviceShell
import com.example.velashelf.remote.RemoteKeyService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Puts the TV to sleep after a while, whatever is on screen by then. It's an alarm rather than a
 * timer in Home, so it still goes off with Netflix in front, or after Android has closed VelaShelf
 * to make room.
 *
 * Android doesn't let an ordinary app turn the screen off, so it uses the first of these it can:
 *  1. Remote Shortcuts (VelaShelf's remote-button access), which may lock the screen: on a TV that
 *     is sleep;
 *  2. Device Access (the TV's own ADB), which presses the remote's Sleep button;
 *  3. otherwise the screensaver, after which the TV's own sleep setting takes over.
 */
object SleepTimer {
    private const val TAG = "SleepTimer"
    private const val PREFS = "sleep_timer"
    private const val KEY_AT = "at"

    /** The choices, in minutes, that OK cycles through; 0 is off. */
    val choices = listOf(0, 15, 30, 60, 90, 120)

    private val _endsAt = MutableStateFlow<Long?>(null)

    /** When the TV will go to sleep, or null with no timer set. */
    val endsAt: StateFlow<Long?> = _endsAt

    fun init(context: Context) {
        val at = prefs(context).getLong(KEY_AT, 0L)
        _endsAt.value = at.takeIf { it > System.currentTimeMillis() }
    }

    /** Sets the timer to go off in [minutes], or cancels it with 0. */
    fun set(context: Context, minutes: Int) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarms.cancel(pending(context))
        if (minutes <= 0) {
            prefs(context).edit().remove(KEY_AT).apply()
            _endsAt.value = null
            return
        }
        val at = System.currentTimeMillis() + minutes * 60_000L
        // A one-minute window keeps it on time without the exact-alarm permission.
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 60_000L, pending(context))
        prefs(context).edit().putLong(KEY_AT, at).apply()
        _endsAt.value = at
    }

    /** The next choice after the one in force now, for a single button that steps through them. */
    fun next(context: Context) {
        // Rounded up, as shown: a timer just set to 15 has "15 min left" and steps on to 30.
        val left = endsAt.value?.let { ((it - System.currentTimeMillis() + 59_999L) / 60_000L).toInt() } ?: 0
        // From a running timer, the next choice above what's left; past the last, off.
        val nextChoice = if (left <= 0) choices[1] else choices.firstOrNull { it > left } ?: 0
        set(context, nextChoice)
    }

    /** "Off", or "23 min left". */
    fun describe(now: Long = System.currentTimeMillis()): String {
        val at = endsAt.value ?: return "Off"
        val min = ((at - now + 59_999L) / 60_000L).coerceAtLeast(1)
        return if (min >= 60 && min % 60 == 0L) "${min / 60} hr left" else "$min min left"
    }

    internal fun fire(context: Context) {
        prefs(context).edit().remove(KEY_AT).apply()
        _endsAt.value = null
        val service = RemoteKeyService.running
        if (service != null && Build.VERSION.SDK_INT >= 28 && service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) {
            Log.i(TAG, "slept through Remote Shortcuts")
            return
        }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val slept = runCatching { DeviceShell(context).runIfApproved("input keyevent KEYCODE_SLEEP")?.ok == true }.getOrDefault(false)
            if (slept) {
                Log.i(TAG, "slept through Device Access")
            } else {
                Log.i(TAG, "no way to sleep; starting the screensaver")
                runCatching {
                    context.startActivity(Intent(context, AmbientActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, SleepTimerReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

class SleepTimerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        SleepTimer.fire(context.applicationContext)
    }
}
