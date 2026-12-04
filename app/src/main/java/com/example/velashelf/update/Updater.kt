package com.example.velashelf.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.edit
import com.example.velashelf.BuildConfig
import com.example.velashelf.data.DeviceShell
import com.example.velashelf.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** A newer VelaShelf, from the GitHub releases of [Updater.REPO]. */
data class Release(val version: String, val notes: String?, val apkUrl: String, val size: Long, val fileId: Long = 0L) {
    /** This exact file: GitHub gives every upload its own id, even one replacing another of the same name. */
    val fileKey: String get() = "$version/$fileId/$apkUrl"
}

sealed interface UpdateState {
    /** Not checked yet, or the check is off in this build. */
    data object Unknown : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val percent: Int) : UpdateState
    /** Handed to Android's installer, which asks the viewer to confirm. */
    data object Installing : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

/**
 * VelaShelf is sideloaded, so nothing updates it. This looks for a newer release on GitHub (at
 * most once a day by itself, or when asked), and installs it:
 *  - silently through Device Access (the TV's own ADB) when that's connected;
 *  - otherwise through Android's installer, which asks the viewer to confirm.
 * Only the release list is fetched until the viewer chooses Install.
 */
class Updater(private val context: Context) {

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Unknown)
    val state: StateFlow<UpdateState> = _state

    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)

    val enabled: Boolean get() = REPO.isNotBlank()

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /** Checks if it's been a day since the last check. */
    suspend fun checkDaily() {
        if (System.currentTimeMillis() - prefs.getLong(KEY_CHECKED, 0L) > 24 * 60 * 60_000L) check(quiet = true)
    }

    /** Looks for a newer release. [quiet] checks keep a failure to themselves. */
    suspend fun check(quiet: Boolean = false) {
        if (!enabled) return
        val busy = _state.value
        if (busy is UpdateState.Downloading || busy == UpdateState.Installing || busy == UpdateState.Checking) return
        _state.value = UpdateState.Checking
        _state.value = withContext(Dispatchers.IO) {
            runCatching {
                val body = Http.getString(
                    "https://api.github.com/repos/$REPO/releases/latest",
                    headers = mapOf("Accept" to "application/vnd.github+json"),
                )
                prefs.edit { putLong(KEY_CHECKED, System.currentTimeMillis()) }
                val json = JSONObject(body)
                val version = json.optString("tag_name").trimStart('v', 'V')
                val assets = json.optJSONArray("assets")
                val files = (0 until (assets?.length() ?: 0)).mapNotNull { assets?.optJSONObject(it) }
                // One APK per processor type; take the one this TV runs best.
                val apk = pickApk(files.map { it.optString("name") }, Build.SUPPORTED_ABIS.toList())?.let(files::get)
                if (apk == null || !isNewer(version, currentVersion)) {
                    UpdateState.UpToDate
                } else {
                    val release = Release(
                        version, json.optString("body").trim().ifBlank { null }, apk.optString("browser_download_url"), apk.optLong("size"),
                        fileId = apk.optLong("id"),
                    )
                    // This very file was downloaded once and found to be signed differently: say
                    // so again rather than fetch it all over to fail the same way. A file put up
                    // again in its place (to fix the signing) has a new id and is tried afresh.
                    if (release.fileKey == prefs.getString(KEY_WRONG_KEY, null)) UpdateState.Failed(WRONG_KEY_MESSAGE)
                    else UpdateState.Available(release)
                }
            }.getOrElse {
                Log.d(TAG, "check failed: ${it.message}")
                when {
                    quiet -> UpdateState.Unknown
                    // No releases yet, or the repository isn't public.
                    it.message?.contains("HTTP 404") == true -> UpdateState.Failed("No published VelaShelf releases were found.")
                    else -> UpdateState.Failed("Couldn't check for updates. Check the internet connection and try again.")
                }
            }
        }
    }

    // Downloads carry on when the viewer leaves Settings.
    private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    fun installInBackground(release: Release) {
        scope.launch { install(release) }
    }

    /** The release handed to the installer, to offer again if it fails. */
    @Volatile private var installing: Release? = null

    /** Downloads [release] and installs it. */
    suspend fun install(release: Release) {
        installing = release
        val file = File(context.cacheDir, "update.apk")
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                _state.value = UpdateState.Downloading(release, 0)
                Http.stream(release.apkUrl, timeoutMs = 30_000) { input ->
                    file.outputStream().use { out ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            total += n
                            if (release.size > 0) _state.value = UpdateState.Downloading(release, (total * 100 / release.size).toInt().coerceIn(0, 100))
                        }
                    }
                }
                true
            }.onFailure { Log.w(TAG, "download failed", it) }.getOrDefault(false)
        }
        if (!ok) {
            _state.value = UpdateState.Failed("The download didn't finish. Check the internet connection and try again.", release)
            return
        }
        if (!sameSigner(file)) {
            // Android would refuse it anyway, with a message nobody could act on.
            file.delete()
            prefs.edit { putString(KEY_WRONG_KEY, release.fileKey) }
            _state.value = UpdateState.Failed(WRONG_KEY_MESSAGE)
            return
        }
        _state.value = UpdateState.Installing
        // With Device Access this ends VelaShelf and the TV brings the new one straight back.
        if (DeviceShell(context).install(file)) return
        installWithPrompt(file, release)
    }

    private suspend fun installWithPrompt(file: File, release: Release) = withContext(Dispatchers.IO) {
        if (!ApkInstaller.allowed(context)) {
            // Android asks once whether VelaShelf may install apps.
            ApkInstaller.askToAllow(context)
            _state.value = UpdateState.Failed("Allow VelaShelf to install apps on the screen that opened, then choose Install again.", release)
            return@withContext
        }
        if (!ApkInstaller.install(context, file, ApkInstaller.JOB_UPDATE)) {
            _state.value = UpdateState.Failed("Android's installer didn't take the update.", release)
        }
    }

    /** True when [apk] is signed by the same key as the installed VelaShelf (or it can't be told). */
    @Suppress("DEPRECATION")
    private fun sameSigner(apk: File): Boolean = runCatching {
        val pm = context.packageManager
        fun certs(info: android.content.pm.PackageInfo?): Set<String>? =
            if (Build.VERSION.SDK_INT >= 28) info?.signingInfo?.let { s -> (if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory) }?.map { it.toCharsString() }?.toSet()
            else info?.signatures?.map { it.toCharsString() }?.toSet()
        val flags = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES else android.content.pm.PackageManager.GET_SIGNATURES
        val mine = certs(pm.getPackageInfo(context.packageName, flags)) ?: return@runCatching true
        val theirs = certs(pm.getPackageArchiveInfo(apk.path, flags)) ?: return@runCatching true
        // A rotated key keeps the old one in its history, so any shared certificate will do.
        mine.any { it in theirs }
    }.getOrDefault(true)

    internal fun installerAnswered(status: Int, message: String?) {
        if (status == PackageInstaller.STATUS_SUCCESS) return
        val release = installing
        _state.value = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) UpdateState.Unknown
        else UpdateState.Failed("The update wasn't installed${message?.let { ": $it" } ?: "."}", release)
    }

    companion object {
        private const val TAG = "Updater"
        private const val KEY_CHECKED = "checked"
        /** The release file ([Release.fileKey]) last refused for being signed with another key. */
        private const val KEY_WRONG_KEY = "wrong_key_file"
        private const val WRONG_KEY_MESSAGE =
            "This update is signed with a different key from the VelaShelf on this TV, so Android won't install it over this one. " +
                "Uninstall VelaShelf and install the new version by hand (your setup can be saved first in Save & Restore)."

        /** The GitHub repository whose releases carry VelaShelf's APK; blank turns updates off. */
        val REPO: String = BuildConfig.UPDATE_REPO

        /** One for the whole app, so Settings and the installer's answer see the same state. */
        @Volatile private var instance: Updater? = null
        fun get(context: Context): Updater = instance ?: synchronized(this) {
            instance ?: Updater(context.applicationContext).also { instance = it }
        }

        /**
         * Which of a release's files to install: the APK built for this TV's preferred processor
         * type ([abis], best first, as Build.SUPPORTED_ABIS lists them), named like
         * "VelaShelf-1.4-arm64-v8a.apk"; else one built for every type; else none.
         */
        fun pickApk(names: List<String>, abis: List<String>): Int? {
            fun isApk(name: String) = name.endsWith(".apk", ignoreCase = true)
            // The name without ".apk", however it's capitalised; null when it isn't an APK.
            fun stem(name: String) = if (isApk(name)) name.dropLast(4) else null
            fun builtFor(name: String, abi: String) = stem(name)?.endsWith("-$abi", ignoreCase = true) == true
            for (abi in abis) {
                val i = names.indexOfFirst { builtFor(it, abi) }
                if (i >= 0) return i
            }
            val known = listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64", "armeabi")
            return names.indexOfFirst { name -> isApk(name) && known.none { builtFor(name, it) } }.takeIf { it >= 0 }
        }

        /** True when [candidate] ("1.10") is a later version than [current] ("1.9"). */
        fun isNewer(candidate: String, current: String): Boolean {
            val a = candidate.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val b = current.split('.', '-').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
