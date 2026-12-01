package com.example.velashelf.glance

import android.Manifest
import android.app.AlarmManager
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.velashelf.MainActivity
import com.example.velashelf.R
import com.example.velashelf.data.Reminder

/**
 * Schedules reminders with AlarmManager. A one-minute delivery window keeps them on time without
 * the exact-alarm permission. When one fires, [ReminderReceiver] posts a notification; Home also
 * shows a banner for any reminder that's due.
 */
object ReminderScheduler {
    private const val CHANNEL = "reminders"

    fun sync(context: Context, reminders: List<Reminder>, previous: List<Reminder>) {
        val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        for (gone in previous.filter { old -> reminders.none { it.id == old.id } }) {
            alarms.cancel(pending(context, gone))
        }
        val now = System.currentTimeMillis()
        for (reminder in reminders.filter { it.at > now }) {
            alarms.setWindow(AlarmManager.RTC_WAKEUP, reminder.at, 60_000L, pending(context, reminder))
        }
    }

    private fun pending(context: Context, reminder: Reminder): PendingIntent = PendingIntent.getBroadcast(
        context,
        reminder.id.toInt(),
        Intent(context, ReminderReceiver::class.java)
            .putExtra(ReminderReceiver.EXTRA_ID, reminder.id)
            .putExtra(ReminderReceiver.EXTRA_TEXT, reminder.text),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    fun notify(context: Context, id: Long, text: String) {
        val manager = NotificationManagerCompat.from(context)
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH)
            )
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_velashelf)
            .setContentTitle("Reminder")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Without the permission (Android 13+) the reminder still shows on Home, just not as a notification.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        runCatching { manager.notify(id.toInt(), notification) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val text = intent.getStringExtra(EXTRA_TEXT) ?: return
        ReminderScheduler.notify(context, intent.getLongExtra(EXTRA_ID, 0L), text)
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TEXT = "text"
    }
}
