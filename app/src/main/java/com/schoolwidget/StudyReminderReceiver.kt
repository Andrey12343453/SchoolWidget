package com.schoolwidget

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import org.json.JSONArray

object StudyReminderScheduler {
    private const val ACTION = "com.schoolwidget.ACTION_STUDY_REMINDER"

    private fun pendingIntent(context: Context, id: Long, title: String = "", subject: String = "", at: Long = 0L): PendingIntent {
        val intent = Intent(context, StudyReminderReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("schoolwidget://study-reminder/$id")
            putExtra("id", id)
            putExtra("title", title)
            putExtra("subject", subject)
            putExtra("at", at)
        }
        return PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun schedule(context: Context, id: Long, title: String, subject: String, at: Long) {
        if (at <= System.currentTimeMillis()) return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context, id, title, subject, at)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            } else {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }
    }

    fun cancel(context: Context, id: Long) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(pendingIntent(context, id))
    }

    fun restoreAll(context: Context) {
        val raw = context.getSharedPreferences("school_planner_v1", Context.MODE_PRIVATE)
            .getString("tasks", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                val at = item.optLong("reminderAt", 0L)
                if (!item.optBoolean("done") && at > System.currentTimeMillis()) {
                    schedule(context, item.optLong("id"), item.optString("title"), item.optString("subject"), at)
                }
            }
        } catch (_: Exception) { }
    }
}

class StudyReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            StudyReminderScheduler.restoreAll(context)
            return
        }
        val title = intent.getStringExtra("title").orEmpty().ifBlank { "Домашнее задание" }
        val subject = intent.getStringExtra("subject").orEmpty()
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "study_reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Напоминания об учёбе", NotificationManager.IMPORTANCE_DEFAULT)
                    .apply { description = "Напоминания о домашних заданиях и занятиях" }
            )
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return

        val open = Intent(context, PlannerActivity::class.java)
        val contentIntent = PendingIntent.getActivity(
            context, 9001, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val body = if (subject.isBlank()) title else "$subject: $title"
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            Notification.Builder(context).setPriority(Notification.PRIORITY_DEFAULT)
        }.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Пора заняться домашкой")
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager.notify(intent.getLongExtra("id", System.currentTimeMillis()).hashCode(), notification)
    }
}
