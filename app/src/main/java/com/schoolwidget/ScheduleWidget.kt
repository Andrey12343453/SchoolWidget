package com.schoolwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.os.Build
import android.content.ComponentName
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetClock.schedule(context)
    }

    override fun onDisabled(context: Context) {
        WidgetClock.cancel(context)
        super.onDisabled(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetClock.schedule(context)
        ids.forEach { updateOne(context, manager, it) }
    }

    companion object {
        private data class Entry(
            val lesson: Lesson,
            val dayOffset: Int,
            val dayNumber: Int
        )

        private val dayNames = arrayOf(
            "", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"
        )

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
                .forEach { updateOne(context, manager, it) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_schedule)
            val now = Calendar.getInstance()
            val actualToday = when (now.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                else -> 7
            }

            // Keep the previous day's widget view overnight; switch to the new
            // day's timetable at 06:00 local time.
            val beforeMorningSwitch = now.get(Calendar.HOUR_OF_DAY) < 6
            val scheduleDay = if (beforeMorningSwitch) {
                if (actualToday == 1) 7 else actualToday - 1
            } else actualToday
            val nowMinutes = if (beforeMorningSwitch) 24 * 60
                else now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val schedule = ScheduleStore.load(context)

            val dateTime = SimpleDateFormat("d MMM · HH:mm", Locale("ru", "RU")).format(now.time)
            views.setTextViewText(R.id.widget_date, "${dayNames[actualToday].uppercase()} · $dateTime")

            var current: Entry? = null
            val future = mutableListOf<Entry>()

            // Show only the selected day's lessons. Tomorrow is not shown
            // after today's timetable has finished.
            val lessons = schedule[scheduleDay].orEmpty().sortedBy { toMinutes(it.start) }
            for (lesson in lessons) {
                val start = toMinutes(lesson.start)
                val end = toMinutes(lesson.end)
                if (nowMinutes >= start && nowMinutes < end) {
                    current = Entry(lesson, 0, scheduleDay)
                } else if (nowMinutes < start) {
                    future.add(Entry(lesson, 0, scheduleDay))
                }
            }

            val main = current ?: future.firstOrNull()
            if (main == null) {
                views.setTextViewText(R.id.widget_title, "РАСПИСАНИЕ")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, "Сегодня занятий больше нет")
                views.setTextViewText(R.id.widget_next_day, if (beforeMorningSwitch) "Новое расписание появится в 06:00" else "Все занятия на сегодня завершены")
                views.setTextViewText(R.id.widget_main_time, "—")
                views.setTextViewText(R.id.widget_countdown, if (beforeMorningSwitch) "Расписание на сегодня — в 06:00" else "Следующее расписание — завтра в 06:00")
                views.setTextViewText(R.id.widget_now_subject, "Занятий на сегодня нет")
                views.setTextViewText(R.id.widget_now_time, "Можно отдыхать")
                views.setTextViewText(R.id.widget_later_subject, "Пока пусто")
                views.setTextViewText(R.id.widget_later_time, "Новых занятий нет")
            } else {
                val lesson = main.lesson
                views.setTextViewText(
                    R.id.widget_title,
                    if (current != null) "ТЕКУЩЕЕ ЗАНЯТИЕ" else "СЛЕДУЮЩИЙ УРОК"
                )
                views.setTextViewText(R.id.widget_icon, iconFor(lesson.subject))
                views.setTextViewText(R.id.widget_next_subject, cleanName(lesson.subject))
                views.setTextViewText(
                    R.id.widget_next_day,
                    if (main.dayOffset == 0) schoolType(lesson.subject)
                    else "${dayNames[main.dayNumber]} · ${schoolType(lesson.subject)}"
                )
                views.setTextViewText(
                    R.id.widget_main_time,
                    "${lesson.start} — ${lesson.end}"
                )

                val countdown = if (current != null) {
                    "идёт ещё ${formatDuration((toMinutes(lesson.end) - nowMinutes).coerceAtLeast(0))}"
                } else if (main.dayOffset == 0) {
                    "через ${formatDuration((toMinutes(lesson.start) - nowMinutes).coerceAtLeast(0))}"
                } else if (main.dayOffset == 1) {
                    "завтра · ${lesson.start}"
                } else {
                    "${dayNames[main.dayNumber]} · ${lesson.start}"
                }
                views.setTextViewText(R.id.widget_countdown, countdown)

                if (current != null) {
                    views.setTextViewText(R.id.widget_now_subject, cleanName(current.lesson.subject))
                    views.setTextViewText(
                        R.id.widget_now_time,
                        "${current.lesson.start} — ${current.lesson.end}"
                    )
                } else {
                    views.setTextViewText(R.id.widget_now_subject, "Свободное время")
                    views.setTextViewText(R.id.widget_now_time, "Занятий сейчас нет")
                }

                val later = if (current != null) future.firstOrNull() else future.getOrNull(1)
                if (later != null) {
                    views.setTextViewText(R.id.widget_later_subject, cleanName(later.lesson.subject))
                    val dayPrefix = if (later.dayOffset == 0) "" else "${dayNames[later.dayNumber]} · "
                    views.setTextViewText(
                        R.id.widget_later_time,
                        "$dayPrefix${later.lesson.start} — ${later.lesson.end}"
                    )
                } else {
                    views.setTextViewText(R.id.widget_later_subject, "На сегодня всё")
                    views.setTextViewText(R.id.widget_later_time, "Больше занятий нет")
                }
            }

            WidgetTheme.apply(context, views)

            // Highlight the current weekday in the seven-dot progress row.
            val dots = (1..7).joinToString("  ") { day ->
                if (day == scheduleDay) "●" else "·"
            }
            views.setTextViewText(R.id.widget_day_dots, dots)

            val openIntent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_next_subject, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_main_time, pendingIntent)
            manager.updateAppWidget(id, views)
        }

        private fun formatDuration(totalMinutes: Int): String {
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            if (hours == 0) return "$minutes ${plural(minutes, "минута", "минуты", "минут")}"
            val hourText = "$hours ${plural(hours, "час", "часа", "часов")}"
            return if (minutes == 0) hourText
            else "$hourText $minutes ${plural(minutes, "минута", "минуты", "минут")}"
        }

        private fun plural(value: Int, one: String, few: String, many: String): String {
            val n = value % 100
            return when {
                n in 11..14 -> many
                value % 10 == 1 -> one
                value % 10 in 2..4 -> few
                else -> many
            }
        }

        private fun toMinutes(time: String): Int {
            val parts = time.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }

        private fun cleanName(subject: String): String =
            subject.removePrefix("♫ ").trim()

        private fun schoolType(subject: String): String =
            if (subject.startsWith("♫")) "Музыкальная школа" else "Школьные занятия"

        private fun iconFor(subject: String): String {
            val value = subject.lowercase(Locale.ROOT)
            return when {
                value.contains("оркестр") || value.contains("сольф") ||
                    value.contains("фортеп") || value.contains("специаль") -> "♫"
                value.contains("истор") -> "🏛"
                value.contains("географ") -> "🌍"
                value.contains("физ") -> "⚛"
                value.contains("мат") || value.contains("алгеб") ||
                    value.contains("геометр") -> "📐"
                value.contains("лит") || value.contains("язык") ||
                    value.contains("р/я") || value == "ря" -> "📖"
                value.contains("биолог") -> "🌿"
                value.contains("информ") -> "💻"
                value.contains("музык") -> "🎵"
                else -> "✦"
            }
        }
    }
}


/** Keeps the launcher widget synchronized with the phone's local clock. */
object WidgetClock {
    private const val ACTION_MINUTE_TICK = "com.schoolwidget.ACTION_MINUTE_TICK"
    private const val INTERVAL = 60_000L

    fun schedule(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ClockUpdateReceiver::class.java).setAction(ACTION_MINUTE_TICK)
        val pending = PendingIntent.getBroadcast(
            context, 7102, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextMinute = ((System.currentTimeMillis() / INTERVAL) + 1) * INTERVAL
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarm.canScheduleExactAlarms()) {
            // Android batches inexact repeating alarms, which can make the clock lag.
            alarm.setInexactRepeating(AlarmManager.RTC, nextMinute, INTERVAL, pending)
        } else {
            // Non-wakeup exact alarm: updates every minute while the device is awake.
            alarm.setExact(AlarmManager.RTC, nextMinute, pending)
        }
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ClockUpdateReceiver::class.java).setAction(ACTION_MINUTE_TICK)
        val pending = PendingIntent.getBroadcast(
            context, 7102, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarm.cancel(pending)
        pending.cancel()
    }

    fun isMinuteAction(action: String?): Boolean = action == ACTION_MINUTE_TICK
}

class ClockUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (WidgetClock.isMinuteAction(intent.action) ||
            intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
            intent.action == Intent.ACTION_DATE_CHANGED ||
            intent.action == Intent.ACTION_BOOT_COMPLETED
        ) {
            ScheduleWidget.updateAll(context)
            WidgetClock.schedule(context)
        }
    }
}
