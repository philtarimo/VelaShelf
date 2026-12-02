package com.example.velashelf.player

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Keeps one bad stream from crash-looping Home.
 *
 * libVLC can abort the whole process on some streams (an internal assertion in its HLS code).
 * Home starts on Live TV and plays its preview straight away, so after such a crash Android
 * restarts the launcher, which plays the same stream and crashes again, leaving the TV stuck.
 *
 * So before a preview starts, the channel is written down (synchronously, so it's on disk before
 * libVLC can fail), and it's crossed off again whenever the preview stops normally. Finding it
 * still there at start-up means the last attempt took the app down: that channel's preview stays
 * off until it has played properly full screen, which the viewer starts on purpose.
 */
object PreviewGuard {
    private const val TRYING = "trying"
    private const val BLOCKED = "blocked"

    private var prefs: SharedPreferences? = null

    // Mirrors the saved list as state, so Home updates the moment a channel is allowed again.
    private var blockedNow by mutableStateOf<Set<String>>(emptySet())

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences("preview_guard", Context.MODE_PRIVATE)
        prefs = p
        val crashed = p.getString(TRYING, null)
        if (crashed != null) {
            // Stopped mid-preview. Only a crash counts: an app update, a force stop or the system
            // freeing memory also end the process there, and shouldn't switch the preview off.
            val edit = p.edit().remove(TRYING)
            if (lastExitWasCrash(context)) edit.putStringSet(BLOCKED, blocked(p) + crashed)
            edit.commit()
        }
        blockedNow = blocked(p)
    }

    fun isBlocked(url: String): Boolean = url in blockedNow

    /** A preview of [url] is about to start. Written synchronously on purpose. */
    internal fun starting(url: String) {
        prefs?.edit()?.putString(TRYING, url)?.commit()
    }

    /** The preview of [url] stopped normally, so it didn't crash the app. */
    internal fun survived(url: String) {
        val p = prefs ?: return
        if (p.getString(TRYING, null) == url) p.edit().remove(TRYING).apply()
    }

    /** [url] played full screen and was left normally: its preview may run again. */
    internal fun allow(url: String) {
        val p = prefs ?: return
        val blocked = blocked(p)
        if (url in blocked) {
            p.edit().putStringSet(BLOCKED, blocked - url).apply()
            blockedNow = blocked - url
        }
    }

    /**
     * Why the app last stopped, from Android 11, which records it. Before that there's no telling,
     * so any stop mid-preview is taken as a crash, the safe side for a crash loop.
     */
    private fun lastExitWasCrash(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 30) return true
        val am = context.getSystemService(ActivityManager::class.java) ?: return true
        val last = runCatching { am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() }
            .getOrNull() ?: return true
        return last.reason in setOf(
            ApplicationExitInfo.REASON_CRASH,
            ApplicationExitInfo.REASON_CRASH_NATIVE,
            ApplicationExitInfo.REASON_ANR,
            ApplicationExitInfo.REASON_SIGNALED,
            ApplicationExitInfo.REASON_UNKNOWN,
        )
    }

    private fun blocked(p: SharedPreferences): Set<String> = p.getStringSet(BLOCKED, null).orEmpty().toSet()
}
