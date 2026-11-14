package com.example.velashelf.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.SocketTimeoutException

/** The device's built-in home screen, which outranks VelaShelf for the Home button while enabled. */
data class StockLauncherState(
    val packageName: String? = null,
    val enabled: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
)

/**
 * Turns the stock launcher off / on. Android only lets the shell user do that, so this connects
 * to the device's own ADB service on localhost and runs the same `pm` command you would type from
 * a computer. Needs USB / network debugging switched on in Developer options.
 */
class StockLauncher(private val context: Context, private val store: SettingsStore) {

    private val pm: PackageManager = context.packageManager

    /** Finds the stock launcher and reports whether it is currently enabled. */
    suspend fun find(): StockLauncherState = withContext(Dispatchers.IO) {
        val remembered = store.stockHomePackage()
        val candidates = (listOfNotNull(remembered) + systemHomeApps() + KNOWN).distinct()
        val pkg = candidates.firstOrNull { isInstalled(it) } ?: return@withContext StockLauncherState()
        StockLauncherState(packageName = pkg, enabled = isEnabled(pkg))
    }

    /** Runs the change and returns the resulting state, with [StockLauncherState.error] on failure. */
    suspend fun setEnabled(packageName: String, enable: Boolean): StockLauncherState = withContext(Dispatchers.IO) {
        val command = if (enable) "pm enable $packageName" else "pm disable-user --user 0 $packageName"
        val error = runCatching {
            connect().use { adb ->
                val result = adb.shell(command)
                if (result.exitCode != 0) result.allOutput.trim().ifEmpty { "Command failed" } else null
            }
        }.getOrElse {
            Log.w(TAG, "adb command failed", it)
            if (it is SocketTimeoutException) {
                "No answer from ADB. When \"Allow USB debugging?\" appears, tick Always allow and " +
                    "choose Allow, then try again."
            } else {
                "Couldn't reach ADB on this device. Turn on USB debugging (or Network debugging) in " +
                    "Developer options, then try again."
            }
        }
        val nowEnabled = isEnabled(packageName)
        // Remember it: once disabled, the package no longer shows up as a Home app.
        if (error == null) runCatching { store.setStockHomePackage(packageName) }
        // Older Android versions report success even when pm refused, so check the result too.
        val failure = error ?: "This device didn't allow the change.".takeIf { nowEnabled != enable }
        StockLauncherState(packageName, enabled = nowEnabled, error = failure)
    }

    private fun connect(): Dadb {
        // Kept out of Android's cloud / device-transfer backups: this key grants shell access.
        val privateKey = File(context.noBackupFilesDir, "adbkey")
        val publicKey = File(context.noBackupFilesDir, "adbkey.pub")
        // Move a key made by an earlier build so the TV's "Always allow" still applies.
        for (target in listOf(privateKey, publicKey)) {
            val old = File(context.filesDir, target.name)
            if (old.exists() && !(!target.exists() && old.renameTo(target))) old.delete()
        }
        if (!privateKey.exists() || !publicKey.exists()) AdbKeyPair.generate(privateKey, publicKey)
        // The read timeout is how long the user gets to answer the "Allow USB debugging?" prompt.
        return Dadb.create(
            "127.0.0.1", ADB_PORT, AdbKeyPair.read(privateKey, publicKey),
            CONNECT_TIMEOUT_MS, PROMPT_TIMEOUT_MS,
        )
    }

    /** Pre-installed apps (other than Settings' fallback) that answer the Home button. */
    private fun systemHomeApps(): List<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val handlers = if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return handlers.mapNotNull { it.activityInfo }
            .filter { it.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0 }
            .map { it.packageName }
            .filter { it != context.packageName && it !in FALLBACKS }
    }

    private fun isInstalled(pkg: String): Boolean = runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess

    private fun isEnabled(pkg: String): Boolean = when (runCatching { pm.getApplicationEnabledSetting(pkg) }.getOrNull()) {
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED -> false
        else -> true
    }

    private companion object {
        const val TAG = "StockLauncher"
        const val ADB_PORT = 5555
        const val CONNECT_TIMEOUT_MS = 5_000
        const val PROMPT_TIMEOUT_MS = 45_000
        val KNOWN = listOf(
            "com.google.android.apps.tv.launcherx", // Google TV
            "com.google.android.tvlauncher", // Android TV
        )
        val FALLBACKS = setOf("com.android.tv.settings", "com.android.settings")
    }
}
