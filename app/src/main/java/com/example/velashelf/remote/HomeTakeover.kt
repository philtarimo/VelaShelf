package com.example.velashelf.remote

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

/**
 * VelaShelf as the home screen without any debugging: Google TV ignores the default home app
 * setting, so the accessibility service watches for the TV's own home screen coming to the front
 * (the Home button, the TV starting up, an app closing) and brings VelaShelf up in its place.
 * Launchers from the Play Store do it the same way. Both switches are on by default; they only
 * do anything while the service is turned on in Accessibility.
 */
object HomeTakeover {
    private const val PREFS = "home_takeover"
    private const val KEY_REPLACE = "replace_home"
    private const val KEY_BOOT = "open_on_boot"

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Step in whenever the TV's own home screen comes up. */
    fun replaceHome(context: Context): Boolean = prefs(context).getBoolean(KEY_REPLACE, true)
    fun setReplaceHome(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_REPLACE, on).apply()

    /** Open VelaShelf when the TV starts. */
    fun openOnBoot(context: Context): Boolean = prefs(context).getBoolean(KEY_BOOT, true)
    fun setOpenOnBoot(context: Context, on: Boolean) = prefs(context).edit().putBoolean(KEY_BOOT, on).apply()

    /** Settings apps also answer the Home intent, as a fallback home; they are never taken over. */
    private val NEVER = setOf("com.android.tv.settings", "com.android.settings")

    private val cache = HashMap<String, Set<String>>()

    /**
     * The home-screen activities [pkg] offers, by class name (an alias counts by both names).
     * Empty for VelaShelf itself, Settings, and anything that isn't a home app, so only the home
     * screen itself is replaced, not the launcher's other windows (its panels and dialogs).
     */
    @Synchronized
    fun homeActivities(context: Context, pkg: String): Set<String> = cache.getOrPut(pkg) {
        if (pkg == context.packageName || pkg in NEVER) return@getOrPut emptySet()
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg)
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .flatMap { listOfNotNull(it.activityInfo.name, it.activityInfo.targetActivity) }
            .toSet()
    }
}
