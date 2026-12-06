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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Hands an APK to Android's installer, which shows its own confirmation (with the app's name) on
 * the TV. Used by Software Update and by "Install an App from Your Phone".
 */
object ApkInstaller {
    private const val TAG = "ApkInstaller"
    internal const val EXTRA_JOB = "com.example.velashelf.INSTALL_JOB"

    /** What Android's installer last said, per job ("update", "phone"). */
    data class Answer(val job: String, val status: Int, val message: String?) {
        val installed: Boolean get() = status == PackageInstaller.STATUS_SUCCESS
        val cancelled: Boolean get() = status == PackageInstaller.STATUS_FAILURE_ABORTED
    }

    private val _answer = MutableStateFlow<Answer?>(null)
    val answer: StateFlow<Answer?> = _answer

    /** True when Android lets VelaShelf install apps (the viewer allows it once). */
    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Opens Android's "install unknown apps" switch for VelaShelf. */
    fun askToAllow(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    /** Starts installing [apk]; false if Android's installer wouldn't take it. Call off the main thread. */
    fun install(context: Context, apk: File, job: String): Boolean {
        _answer.value = null
        val installer = context.packageManager.packageInstaller
        var id = -1
        return runCatching {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            // Like a store: apps installed this way keep Accessibility and other restricted settings usable.
            if (Build.VERSION.SDK_INT >= 33) params.setPackageSource(PackageInstaller.PACKAGE_SOURCE_STORE)
            id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("app.apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val status = PendingIntent.getBroadcast(
                    context,
                    job.hashCode(),
                    Intent(context, UpdateReceiver::class.java).putExtra(EXTRA_JOB, job),
                    flags,
                )
                session.commit(status.intentSender)
            }
            true
        }.getOrElse {
            Log.w(TAG, "install failed", it)
            // A half-written session would hold its copy of the app in Android's staging area.
            if (id >= 0) runCatching { installer.abandonSession(id) }
            false
        }
    }

    internal fun answered(context: Context, job: String, status: Int, message: String?) {
        _answer.value = Answer(job, status, message)
        if (job == JOB_UPDATE) Updater.get(context).installerAnswered(status, message)
    }

    const val JOB_UPDATE = "update"
    const val JOB_PHONE = "phone"
}

/** Android's installer reports here: it may need the viewer to confirm, or say how it went. */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            }
            else -> ApkInstaller.answered(
                context.applicationContext,
                intent.getStringExtra(ApkInstaller.EXTRA_JOB) ?: ApkInstaller.JOB_UPDATE,
                status,
                intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
            )
        }
    }
}
