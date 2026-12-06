package com.example.velashelf.setup

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * One screen that installs VelaShelf the way an app store does (see setup/build.gradle.kts for
 * why): download the newest release, hand it to Android's installer marked as coming from a store,
 * and offer to remove a VelaShelf that was installed from a file first, since that one stays
 * restricted however it's updated.
 */
class SetupActivity : Activity() {

    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var primary: Button
    private lateinit var secondary: Button

    /** A download or install is under way: the screen shows its progress, not the usual choices. */
    @Volatile private var busy = false

    /** Uninstall was chosen: once VelaShelf is gone, install the new one straight away. */
    private var reinstallAfterUninstall = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = text(34f, Color.WHITE, bold = true)
        body = text(19f, Color.rgb(0xB8, 0xBE, 0xCC))
        primary = button()
        secondary = button()
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            addView(primary)
            addView(secondary, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(20) })
        }
        setContentView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.rgb(0x0E, 0x11, 0x1A))
                setPadding(dp(120), dp(48), dp(120), dp(48))
                addView(title)
                addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16); bottomMargin = dp(36) })
                addView(buttons)
            },
        )
    }

    override fun onResume() {
        super.onResume()
        InstallResult.listener = { showResult() }
        if (showResult()) return
        if (busy) return
        if (reinstallAfterUninstall && installedVersion() == null) {
            reinstallAfterUninstall = false
            install()
        } else {
            reinstallAfterUninstall = false
            refresh()
        }
    }

    /** The usual screen, for whatever state VelaShelf is in. */
    private fun refresh() {
        val version = installedVersion()
        when {
            version == null -> show(
                "Install VelaShelf",
                "Setup downloads the newest VelaShelf and installs it the way an app store does, so VelaShelf can turn on in " +
                    "Accessibility and take over the Home button.",
                "Install VelaShelf" to ::install,
            )
            installedFromFile() -> show(
                "Uninstall VelaShelf First",
                "This VelaShelf ($version) was installed from a file, so Android won't let its Accessibility switch stay on, " +
                    "even after an update. Uninstall it here and Setup installs it again the right way.\n\n" +
                    "To keep your settings, save them first in VelaShelf › Settings › Save & Restore, and restore them afterwards.",
                "Uninstall VelaShelf" to ::uninstall,
                "Open VelaShelf" to ::openVelaShelf,
            )
            else -> show(
                "VelaShelf Is Ready",
                "VelaShelf $version is installed. Open it, then turn it on in Settings › Start-up & Access › Accessibility Service.",
                "Open VelaShelf" to ::openVelaShelf,
                "Install Again" to ::install,
            )
        }
    }

    private fun show(heading: String, text: String, first: Pair<String, () -> Unit>?, second: Pair<String, () -> Unit>? = null) {
        title.text = heading
        body.text = text
        listOf(primary to first, secondary to second).forEach { (button, choice) ->
            button.visibility = if (choice == null) View.GONE else View.VISIBLE
            button.text = choice?.first
            button.setOnClickListener { choice?.second?.invoke() }
        }
        if (first != null) primary.requestFocus()
    }

    // ---- What's on this TV ----

    private fun installedVersion(): String? = runCatching {
        packageManager.getPackageInfo(VELASHELF, 0).versionName ?: "?"
    }.getOrNull()

    /**
     * Android 13 and later restrict an app installed from a file, and an update never lifts that, even
     * one whose source reads as a store. So only Setup's own install, or Google Play's, counts as clean,
     * plus VelaShelf's own updates, which mostly follow a Setup install.
     */
    private fun installedFromFile(): Boolean {
        if (Build.VERSION.SDK_INT < 33) return false
        val source = runCatching { packageManager.getInstallSourceInfo(VELASHELF) }.getOrNull() ?: return false
        return source.installingPackageName !in setOf(packageName, VELASHELF, "com.android.vending")
    }

    // ---- Actions ----

    private fun openVelaShelf() {
        val launch = packageManager.getLeanbackLaunchIntentForPackage(VELASHELF) ?: packageManager.getLaunchIntentForPackage(VELASHELF)
        if (launch != null) startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun uninstall() {
        reinstallAfterUninstall = true
        if (!start(Intent(Intent.ACTION_DELETE, Uri.parse("package:$VELASHELF")))) {
            reinstallAfterUninstall = false
            show("Uninstall VelaShelf First", "Uninstall VelaShelf in Settings › Apps, then come back here.", "Try Again" to ::refresh)
        }
    }

    private fun install() {
        if (Build.VERSION.SDK_INT >= 26 && !packageManager.canRequestPackageInstalls()) {
            val opened = start(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            show(
                "Allow Setup to Install Apps",
                if (opened) "Turn on VelaShelf Setup on the screen that opened, then come back and choose Install."
                else "Allow VelaShelf Setup to install apps in Settings › Apps › Security & Restrictions, then come back and choose Install.",
                "Install VelaShelf" to ::install,
            )
            return
        }
        busy = true
        show("Downloading VelaShelf…", "Finding the newest version.", null)
        Thread {
            val error = runCatching { downloadAndInstall() }.exceptionOrNull()
            if (error != null) runOnUiThread {
                busy = false
                show(
                    "Couldn't Install VelaShelf",
                    "${error.message ?: "Something went wrong."} Check the internet connection and try again.",
                    "Try Again" to ::install,
                    "Back" to ::refresh,
                )
            }
        }.start()
    }

    /** Runs off the main thread. The installer's answer comes back through [InstallResult]. */
    private fun downloadAndInstall() {
        val release = JSONObject(get("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest"))
        val version = release.optString("tag_name").trimStart('v', 'V')
        val assets = release.optJSONArray("assets") ?: throw IllegalStateException("The newest release has no files.")
        val files = (0 until assets.length()).map { assets.getJSONObject(it) }.filter { it.optString("name").endsWith(".apk") }
        // One APK per processor type; the TV lists the types it runs, best first.
        val apk = Build.SUPPORTED_ABIS.firstNotNullOfOrNull { abi -> files.firstOrNull { it.optString("name").endsWith("-$abi.apk") } }
            ?: files.firstOrNull()
            ?: throw IllegalStateException("The newest release has no VelaShelf for this TV.")
        val size = apk.optLong("size")
        val file = File(cacheDir, "velashelf.apk")
        val connection = open(apk.getString("browser_download_url"))
        connection.inputStream.use { input ->
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                var shown = -1
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    total += n
                    val percent = if (size > 0) (total * 100 / size).toInt() else -1
                    if (percent != shown) {
                        shown = percent
                        runOnUiThread { body.text = if (percent >= 0) "VelaShelf $version · $percent%" else "VelaShelf $version" }
                    }
                }
            }
        }
        runOnUiThread { show("Installing VelaShelf…", "Choose Install when Android asks.", null) }

        val installer = packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(VELASHELF)
            // The point of Setup: as a store install, VelaShelf gets no restricted settings.
            if (Build.VERSION.SDK_INT >= 33) setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
            if (Build.VERSION.SDK_INT >= 26) setInstallReason(PackageManager.INSTALL_REASON_USER)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("velashelf.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(this, id, Intent(this, InstallResult::class.java), flags)
                session.commit(status.intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    override fun onPause() {
        super.onPause()
        InstallResult.listener = null
    }

    /** Shows the installer's final answer, left by [InstallResult], if there's one; true when it did. */
    private fun showResult(): Boolean {
        val result = InstallResult.latest ?: return false
        InstallResult.latest = null
        busy = false
        val status = result.status
        File(cacheDir, "velashelf.apk").delete()
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> show(
                "VelaShelf Is Installed",
                "Open VelaShelf, then turn it on in Settings › Start-up & Access › Accessibility Service. " +
                    "This time the switch stays on. You can uninstall VelaShelf Setup afterwards.",
                "Open VelaShelf" to ::openVelaShelf,
            )
            PackageInstaller.STATUS_FAILURE_ABORTED -> refresh()
            else -> {
                val message = result.message
                val conflict = status == PackageInstaller.STATUS_FAILURE_CONFLICT || message?.contains("signature", ignoreCase = true) == true
                show(
                    "Couldn't Install VelaShelf",
                    if (conflict) "The VelaShelf on this TV is signed differently, so Android won't install over it. Uninstall it first."
                    else "Android's installer said: ${message ?: "it didn't work"}.",
                    if (conflict) "Uninstall VelaShelf" to ::uninstall else "Try Again" to ::install,
                    "Back" to ::refresh,
                )
            }
        }
        return true
    }

    // ---- Helpers ----

    private fun start(intent: Intent): Boolean = runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)

    private fun open(url: String): HttpURLConnection {
        var next = url
        // GitHub sends release files from another host; follow it by hand to be safe on every Android.
        repeat(5) {
            val connection = (URL(next).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
                setRequestProperty("User-Agent", "VelaShelf-Setup")
            }
            when (val code = connection.responseCode) {
                in 200..299 -> return connection
                in 300..399 -> next = connection.getHeaderField("Location") ?: throw IllegalStateException("The download moved nowhere.")
                404 -> throw IllegalStateException("No published VelaShelf release was found.")
                else -> throw IllegalStateException("The server answered $code.")
            }
            connection.disconnect()
        }
        throw IllegalStateException("The download kept moving.")
    }

    private fun get(url: String): String = open(url).inputStream.bufferedReader().use { it.readText() }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(color)
        gravity = Gravity.CENTER
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun button() = Button(this).apply {
        isAllCaps = false
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
        setPadding(dp(32), dp(14), dp(32), dp(14))
        val normal = pill(Color.rgb(0x2A, 0x2F, 0x3D))
        val focused = pill(Color.WHITE)
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focused)
            addState(intArrayOf(android.R.attr.state_pressed), focused)
            addState(intArrayOf(), normal)
        }
        setTextColor(
            android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                intArrayOf(Color.rgb(0x10, 0x12, 0x18), Color.WHITE),
            ),
        )
        isFocusable = true
    }

    private fun pill(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(40).toFloat()
    }

    companion object {
        const val VELASHELF = "com.example.velashelf"
    }
}
