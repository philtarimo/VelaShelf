package com.example.velashelf.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Why an app can't be opened right now. */
enum class LaunchBlock { NONE, NEEDS_PIN, BEDTIME, TIME_UP }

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
     * Decides whether [app] may open. A kids viewer is held to bedtime and the daily limit; any
     * viewer needs the PIN for a locked app unless it was unlocked this session ([unlocked]).
     */
    fun check(app: LauncherApp, family: FamilyPrefs, kids: Boolean, unlocked: Set<String>): LaunchBlock {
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
