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

    /** The viewer agreed to [DISCLOSURE] (Google Play asks for it before the service is turned on). */
    fun disclosureAccepted(context: Context): Boolean = prefs(context).getBoolean(KEY_DISCLOSURE, false)
    fun acceptDisclosure(context: Context) = prefs(context).edit().putBoolean(KEY_DISCLOSURE, true).apply()
    private const val KEY_DISCLOSURE = "disclosure_accepted"

    /** What the service does with Accessibility, shown once before it's first turned on. */
    const val DISCLOSURE =
        "VelaShelf uses Android's Accessibility service for two things only: to notice when the TV's own home screen " +
            "opens, so VelaShelf can open in its place, and to react to the remote buttons you give a job in Remote Shortcuts.\n\n" +
            "It doesn't read what's on screen or anything you type. Nothing it notices is stored, sent anywhere or shared. " +
            "You can turn it off at any time in the TV's Accessibility settings."

    /**
     * VelaShelf's App info page, where Allow restricted settings lives. From Android 13 an app
     * installed from a file (a USB stick, Downloader, a file manager) has "restricted settings":
     * its switch in Accessibility flips straight back off until that is allowed. Apps can't read
     * that state, so VelaShelf offers this once someone comes back with the service still off.
     */
    fun openAppInfo(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        true
    }.getOrDefault(false)

    /** Only an APK installed from a file gets restricted settings; Google Play installs never do. */
    val CAN_BE_RESTRICTED: Boolean = com.example.velashelf.BuildConfig.SIDELOAD

    /** What to tell someone whose switch keeps turning itself off. */
    const val BLOCKED_HELP =
        "If the switch turns itself off, Android is blocking it because VelaShelf was installed from a file. " +
            "Open App Info and choose Allow restricted settings. If your TV has no such option, install VelaShelf Setup " +
            "from the VelaShelf download page and let it reinstall VelaShelf; then the switch stays on."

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
