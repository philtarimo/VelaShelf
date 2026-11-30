package com.example.velashelf.data

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** Why an app can't be opened right now. */
enum class LaunchBlock {
    NONE,
    NEEDS_PIN,
    BEDTIME,
    TIME_UP,

    /** A kids viewer asked for an app that isn't on their Home. */
    NOT_ON_HOME,
}

/**
 * The parent PIN is stored as a salted PBKDF2 hash, never as the digits. (A four-digit PIN can
 * still be brute-forced from the hash, which is why backups leave it out entirely.)
 */
object PinHash {
    private const val PREFIX = "pbkdf2$"
    private const val ITERATIONS = 10_000

    fun hash(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        return PREFIX + encode(salt) + "$" + encode(derive(pin, salt))
    }

    fun matches(pin: String, stored: String): Boolean {
        // PINs saved by earlier versions were plain digits.
        if (!stored.startsWith(PREFIX)) return MessageDigest.isEqual(pin.toByteArray(), stored.toByteArray())
        val parts = stored.removePrefix(PREFIX).split('$')
        if (parts.size != 2) return false
        val salt = runCatching { Base64.decode(parts[0], Base64.NO_WRAP) }.getOrNull() ?: return false
        val expected = runCatching { Base64.decode(parts[1], Base64.NO_WRAP) }.getOrNull() ?: return false
        return MessageDigest.isEqual(derive(pin, salt), expected)
    }

    fun isHashed(stored: String) = stored.startsWith(PREFIX)

    private fun derive(pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, 256))
            .encoded

    private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
}

object FamilyRules {

    fun today(now: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(now))

    fun usedTodayMs(family: FamilyPrefs, now: Long = System.currentTimeMillis()): Long =
        if (family.usageDay == today(now)) family.usageMs else 0L

    fun minutesLeft(family: FamilyPrefs): Int? {
        if (family.dailyLimitMinutes <= 0) return null
        val left = family.dailyLimitMinutes - (usedTodayMs(family) / 60_000L).toInt()
        return left.coerceAtLeast(0)
    }

    fun inBedtime(family: FamilyPrefs, now: Long = System.currentTimeMillis()): Boolean {
        val start = family.bedtimeStart
        val end = family.bedtimeEnd
        if (start < 0 || end < 0 || start == end) return false
        val c = Calendar.getInstance().apply { timeInMillis = now }
        val minute = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return if (start < end) minute in start until end else minute >= start || minute < end
    }

    /**
     * Decides whether [app] may open. A kids viewer only gets apps on their Home (not in
     * [hidden]) and is held to bedtime and the daily limit; any viewer needs the PIN for a locked
     * app unless it was unlocked this session ([unlocked]).
     */
    fun check(
        app: LauncherApp,
        family: FamilyPrefs,
        kids: Boolean,
        hidden: Set<String>,
        unlocked: Set<String>,
    ): LaunchBlock {
        if (kids && app.id !in unlocked) {
            if (app.id in hidden) return LaunchBlock.NOT_ON_HOME
        }
        if (kids) {
            if (inBedtime(family)) return LaunchBlock.BEDTIME
            if (minutesLeft(family) == 0) return LaunchBlock.TIME_UP
        }
        if (family.parentPin != null && app.id in family.lockedApps && app.id !in unlocked) return LaunchBlock.NEEDS_PIN
        return LaunchBlock.NONE
    }

    fun formatMinuteOfDay(minute: Int): String {
        val c = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minute / 60)
            set(Calendar.MINUTE, minute % 60)
        }
        return SimpleDateFormat("h:mm a", Locale.getDefault()).format(c.time)
    }
}
