package com.example.velashelf.setup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * Android's installer reports here: show its confirmation screen, then leave the final answer
 * where Setup picks it up when it's on screen. Starting Setup from here instead would be a
 * background activity start, which Android 10 and later may block.
 */
class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
            else intent.getParcelableExtra(Intent.EXTRA_INTENT)
            confirm?.let { runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
            return
        }
        latest = Result(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        listener?.invoke()
    }

    data class Result(val status: Int, val message: String?)

    companion object {
        /** The newest answer Setup hasn't shown yet. */
        @Volatile var latest: Result? = null

        /** Setup, while it's on screen. Receivers run on the main thread, so it's called there. */
        var listener: (() -> Unit)? = null
    }
}
