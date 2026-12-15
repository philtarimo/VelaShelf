package com.example.velashelf.data

import androidx.core.content.edit
import android.content.Context
import android.util.Log
import dadb.AdbKeyPair
import dadb.Dadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.SocketTimeoutException

data class ShellResult(val exitCode: Int, val output: String) {
    val ok: Boolean get() = exitCode == 0
}

/**
 * Runs shell commands through the TV's own ADB service on localhost. That's how VelaShelf does
 * things only the shell user may: read every app's Up Next / Picks, switch the stock launcher off,
 * and turn on its own media and remote-button access. Needs USB or network debugging switched on,
 * and the TV's "Allow USB debugging?" prompt accepted once.
 *
 * Background features only use it after the user has connected it once ([approved]), so the
 * prompt never pops up out of nowhere.
 */
class DeviceShell(private val context: Context) {

    private val flags = context.getSharedPreferences("device_shell", Context.MODE_PRIVATE)

    /** True once a command has succeeded, i.e. the TV trusts VelaShelf's key. */
    val approved: Boolean get() = flags.getBoolean(KEY_APPROVED, false)

    /** Runs [command]; throws [ShellUnavailable] with a message fit for the user when it can't. */
    suspend fun run(command: String, promptTimeoutMs: Int = PROMPT_TIMEOUT_MS): ShellResult = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                connect(promptTimeoutMs).use { adb ->
                    val result = adb.shell(command)
                    flags.edit { putBoolean(KEY_APPROVED, true) }
                    ShellResult(result.exitCode, result.allOutput)
                }
            } catch (e: Exception) {
                Log.w(TAG, "shell command failed: ${command.take(60)}", e)
                throw ShellUnavailable(describe(e), e)
            }
        }
    }

    /**
     * Runs [command] only if already [approved]; null otherwise or on failure. If the connection
     * fails (debugging switched off, or the TV forgot its "Always allow"), approval is dropped so
     * background refreshes stop reconnecting and the user is offered Connect again, rather than
     * the TV's prompt popping up by itself every few minutes.
     */
    suspend fun runIfApproved(command: String): ShellResult? {
        if (!approved) return null
        return try {
            run(command, promptTimeoutMs = 8_000)
        } catch (e: ShellUnavailable) {
            flags.edit { putBoolean(KEY_APPROVED, false) }
            null
        }
    }

    /**
     * Installs [apk] without a prompt, if already [approved]; false otherwise or on failure.
     * Installing VelaShelf over itself ends this process once it's done.
     */
    suspend fun install(apk: File): Boolean = withContext(Dispatchers.IO) {
        if (!approved) return@withContext false
        lock.withLock {
            runCatching { connect(8_000).use { it.install(apk) is dadb.InstallResult.Success } }
                .onFailure { Log.w(TAG, "install failed", it) }
                .getOrDefault(false)
        }
    }

    private fun connect(promptTimeoutMs: Int): Dadb {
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
        return Dadb.create("127.0.0.1", ADB_PORT, AdbKeyPair.read(privateKey, publicKey), CONNECT_TIMEOUT_MS, promptTimeoutMs)
    }

    private fun describe(e: Exception): String = if (e is SocketTimeoutException) {
        "No answer from ADB. When \"Allow USB debugging?\" appears, tick Always allow and choose Allow, then try again."
    } else {
        // Nothing answered on the debugging port. Wireless debugging (Android 11+, with a pairing
        // code) listens elsewhere and needs pairing first, which VelaShelf can't do yet.
        "Couldn't reach the TV's debugging service. Turn on USB debugging or Network debugging in Developer options (which one " +
            "works depends on the TV), then try again. Wireless debugging, with a pairing code, isn't supported yet: on TVs that " +
            "only offer that, Device Access isn't available, and the rest of VelaShelf works without it."
    }

    companion object {
        private const val TAG = "DeviceShell"
        private const val KEY_APPROVED = "approved"
        private const val ADB_PORT = 5555
        private const val CONNECT_TIMEOUT_MS = 5_000
        private const val PROMPT_TIMEOUT_MS = 45_000

        /** One connection at a time across the whole app. */
        private val lock = Mutex()
    }
}

class ShellUnavailable(message: String, cause: Throwable) : Exception(message, cause)
