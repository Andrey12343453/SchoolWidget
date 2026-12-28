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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object LessonStartReminderScheduler {
    private const val ACTION = "com.schoolwidget.ACTION_LESSON_START_REMINDER"
    private const val PREFS = "school_lesson_notifications"
    private const val IDS = "scheduled_ids"

    private fun mondayKey(date: Calendar): String {
        val monday = (date.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
        }
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(monday.time)
    }

    private fun pending(context: Context, token: String, subject: String = "", start: String = ""): PendingIntent {
        val intent = Intent(context, LessonStartReminderReceiver::class.java).apply {
            action = ACTION
            data = Uri.parse("schoolwidget://lesson-start/$token")
            putExtra("token", token)
            putExtra("subject", subject)
            putExtra("start", start)
        }
        return PendingIntent.getBroadcast(context, token.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun refresh(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        prefs.getStringSet(IDS, emptySet()).orEmpty().forEach { alarm.cancel(pending(context, it)) }
        prefs.edit().remove(IDS).apply()
        if (!prefs.getBoolean("enabled", false)) return

        val requestedMinutes = prefs.getInt("minutes", 2)
        val allowedMinutes = if (PremiumManager.isActive(context)) setOf(1, 2, 5, 10) else setOf(1, 2)
        val minutesBefore = requestedMinutes.takeIf { it in allowedMinutes } ?: 2
        val college = context.getSharedPreferences("school_study_mode", Context.MODE_PRIVATE)
            .getBoolean("college_mode", false)
        val scheduled = mutableSetOf<String>()
        for (offset in 0..13) {
            val date = (Calendar.getInstance()).apply {
                add(Calendar.DAY_OF_MONTH, offset)
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (HolidayStore.isHoliday(context, date)) continue
            val day = when (date.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1; Calendar.TUESDAY -> 2; Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4; Calendar.FRIDAY -> 5; Calendar.SATURDAY -> 6
                else -> 7
            }
            val schedule = if (college) CollegeScheduleStore.load(context, mondayKey(date))
                else ScheduleStore.load(context)
            val activeWeekType=context.getSharedPreferences("school_study_mode",Context.MODE_PRIVATE)
                .getString("week_type","numerator") ?: "numerator"
            schedule[day].orEmpty().forEachIndexed { index, lesson ->
                if (lesson.status=="cancelled" || (activeWeekType!="all" && lesson.weekType!="all" && lesson.weekType!=activeWeekType)) return@forEachIndexed
                if (lesson.start.isBlank()) return@forEachIndexed
                val parts = lesson.start.split(":")
                if (parts.size != 2) return@forEachIndexed
                val hour = parts[0].toIntOrNull() ?: return@forEachIndexed
                val minute = parts[1].toIntOrNull() ?: return@forEachIndexed
                val startAt = (date.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                }.timeInMillis
                val notifyAt = startAt - minutesBefore * 60_000L
                if (notifyAt <= System.currentTimeMillis()) return@forEachIndexed
                val token = "$startAt-$day-$index"
                val pi = pending(context, token, lesson.subject, lesson.start)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
                        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, notifyAt, pi)
                    } else alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, notifyAt, pi)
                } catch (_: SecurityException) {
                    alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, notifyAt, pi)
                }
                scheduled.add(token)
            }
        }
        prefs.edit().putStringSet(IDS, scheduled).apply()
    }
}

class LessonStartReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED) {
            LessonStartReminderScheduler.refresh(context)
            return
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = "lesson_start_reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                channel, "Начало уроков", NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Напоминания перед началом занятий" })
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return
        val subject = intent.getStringExtra("subject").orEmpty().ifBlank { "Следующий урок" }
        val start = intent.getStringExtra("start").orEmpty()
        val open = PendingIntent.getActivity(context, 7711, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val body = if (start.isBlank()) "Скоро начинается занятие" else "Начало в $start"
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(context, channel)
            else Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
        manager.notify(intent.getStringExtra("token").orEmpty().hashCode(),
            notification.setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("Скоро начинается урок: $subject")
                .setContentText(body).setAutoCancel(true).setContentIntent(open).build())
    }
}
