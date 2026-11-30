package com.example.velashelf.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The device's built-in home screen, which outranks VelaShelf for the Home button while enabled. */
data class StockLauncherState(
    val packageName: String? = null,
    val enabled: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
)

/**
 * Turns the stock launcher off / on. Android only lets the shell user do that, so this runs the
 * same `pm` command you would type from a computer, through [DeviceShell].
 */
class StockLauncher(
    private val context: Context,
    private val store: SettingsStore,
    private val shell: DeviceShell,
) {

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
        val error = try {
            val result = shell.run(command)
            if (!result.ok) result.output.trim().ifEmpty { "Command failed" } else null
        } catch (e: ShellUnavailable) {
            e.message
        }
        val nowEnabled = isEnabled(packageName)
        // Remember it: once disabled, the package no longer shows up as a Home app.
        if (error == null) runCatching { store.setStockHomePackage(packageName) }
        // Older Android versions report success even when pm refused, so check the result too.
        val failure = error ?: "This device didn't allow the change.".takeIf { nowEnabled != enable }
        StockLauncherState(packageName, enabled = nowEnabled, error = failure)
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
        val KNOWN = listOf(
            "com.google.android.apps.tv.launcherx", // Google TV
            "com.google.android.tvlauncher", // Android TV
        )
        val FALLBACKS = setOf("com.android.tv.settings", "com.android.settings")
    }
}
