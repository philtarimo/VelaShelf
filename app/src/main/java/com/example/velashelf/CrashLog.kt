package com.example.velashelf

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Starts the crash log before anything else in VelaShelf runs. */
class VelaShelfApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
    }

    /**
     * A launcher stays in memory behind every app the viewer opens, so what it holds there comes
     * out of what that app (a 4K stream, a game) has to work with. Pictures are the bulk of it.
     */
    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level < ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) return
        com.example.velashelf.ui.home.Softened.clear()
        com.example.velashelf.ui.components.RemoteImages.trim(severe = level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)
    }
}

/**
 * VelaShelf is sideloaded, so no store collects its crashes. This keeps the last one on the TV
 * (never sent anywhere), so Settings › System can say it happened and show the details, on the
 * TV or on a phone, for whoever is fixing it.
 */
object CrashLog {
    data class Crash(val at: Long, val text: String, val count: Int) {
        /** The first line that says what went wrong, e.g. "IllegalStateException: …". */
        val summary: String get() = text.lineSequence().firstOrNull { it.startsWith("Exception:") }?.removePrefix("Exception:")?.trim()?.take(120) ?: "Unknown error"
    }

    private const val PREFS = "crash_log"

    private fun file(context: Context) = File(context.filesDir, "last-crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { save(app, thread, error) }.onFailure { Log.e("CrashLog", "couldn't save the crash", it) }
            // Android's own handling still follows (the process ends as it always would).
            previous?.uncaughtException(thread, error)
        }
    }

    private fun save(context: Context, thread: Thread, error: Throwable) {
        val now = System.currentTimeMillis()
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val root = generateSequence(error) { it.cause }.last()
        val text = buildString {
            appendLine("Exception: ${root.javaClass.simpleName}: ${root.message.orEmpty()}")
            appendLine("When: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(now))}")
            @Suppress("DEPRECATION")
            val code = if (Build.VERSION.SDK_INT >= 28) info?.longVersionCode else info?.versionCode?.toLong()
            appendLine("VelaShelf: ${info?.versionName} ($code)")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(Log.getStackTraceString(error).take(60_000))
        }
        // Written straight away: the process is about to end.
        file(context).writeText(text)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putLong("at", now).putInt("count", prefs.getInt("count", 0) + 1).commit()
    }

    /** The last crash, or null when there's none (or it was cleared). */
    fun last(context: Context): Crash? {
        val f = file(context)
        if (!f.exists()) return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return runCatching { Crash(prefs.getLong("at", f.lastModified()), f.readText(), prefs.getInt("count", 1)) }.getOrNull()
    }

    fun clear(context: Context) {
        file(context).delete()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
