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
        if (ids.isEmpty()) return
        val schedule = ScheduleStore.load(context)
        ids.forEach { updateOne(context, manager, it, schedule) }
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
            val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
            if (ids.isEmpty()) return
            // Parse and sort the timetable once per refresh, not once per widget instance.
            val schedule = ScheduleStore.load(context)
            ids.forEach { updateOne(context, manager, it, schedule) }
        }

        private fun updateOne(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            schedule: Map<Int, List<Lesson>>
        ) {
            val widgetPrefs = context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
            val focusStyle = widgetPrefs.getString("widget_style", "classic") == "focus"
            val views = RemoteViews(context.packageName, if (focusStyle) R.layout.widget_schedule_focus else R.layout.widget_schedule)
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
            val dateTime = SimpleDateFormat("d MMM · HH:mm", Locale("ru", "RU")).format(now.time)
            views.setTextViewText(R.id.widget_date, "${dayNames[actualToday].uppercase()} · $dateTime")

            var current: Entry? = null
            val future = mutableListOf<Entry>()

            // Show only the selected day's lessons. Tomorrow is not shown
            // after today's timetable has finished.
            val allLessons = schedule[scheduleDay].orEmpty()
            val lessons = allLessons.filter { it.start.isNotBlank() && it.end.isNotBlank() }.sortedBy { toMinutes(it.start) }
            for (lesson in lessons) {
                val start = toMinutes(lesson.start)
                val end = toMinutes(lesson.end)
                if (nowMinutes >= start && nowMinutes < end) {
                    current = Entry(lesson, 0, scheduleDay)
                } else if (nowMinutes < start) {
                    future.add(Entry(lesson, 0, scheduleDay))
                }
            }

            // Classic widget behavior: highlight the lesson happening now.
            // When no lesson is active, highlight the next upcoming lesson.
            val main = current ?: future.firstOrNull()
            if (main == null && allLessons.isNotEmpty() && lessons.isEmpty()) {
                views.setTextViewText(R.id.widget_title, "РАСПИСАНИЕ НАЙДЕНО")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, cleanName(allLessons.first().subject))
                views.setTextViewText(R.id.widget_next_day, "Укажи время уроков в приложении")
                views.setTextViewText(R.id.widget_main_time, "Время не указано")
                views.setTextViewText(R.id.widget_countdown, "Открой расписание, чтобы заполнить время")
                views.setTextViewText(R.id.widget_now_subject, "Уроки добавлены")
                views.setTextViewText(R.id.widget_now_time, "Время пока не указано")
                views.setTextViewText(R.id.widget_later_subject, allLessons.getOrNull(1)?.let { cleanName(it.subject) } ?: "Расписание")
                views.setTextViewText(R.id.widget_later_time, "Заполни время в приложении")
            } else if (main == null && lessons.isNotEmpty()) {
                // All lessons for today have finished: show a clear rest state.
                views.setTextViewText(R.id.widget_title, "ОТДЫХАЕМ")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, "Отдыхаем")
                views.setTextViewText(R.id.widget_next_day, "На сегодня занятия закончились")
                views.setTextViewText(R.id.widget_main_time, "—")
                views.setTextViewText(R.id.widget_countdown, "Можно отдыхать!")
                views.setTextViewText(R.id.widget_now_subject, "Отдыхаем")
                views.setTextViewText(R.id.widget_now_time, "Занятий больше нет")
                views.setTextViewText(R.id.widget_later_subject, "Свободное время")
                views.setTextViewText(R.id.widget_later_time, "До завтра!")
            } else if (main == null) {
                views.setTextViewText(R.id.widget_title, "РАСПИСАНИЕ ПУСТОЕ")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, "Добавь первое занятие")
                views.setTextViewText(R.id.widget_next_day, "Твои уроки появятся здесь")
                views.setTextViewText(R.id.widget_main_time, "—")
                views.setTextViewText(R.id.widget_countdown, "Открой приложение и добавь уроки")
                views.setTextViewText(R.id.widget_now_subject, "Пока нет занятий")
                views.setTextViewText(R.id.widget_now_time, "Расписание ещё не заполнено")
                views.setTextViewText(R.id.widget_later_subject, "Свободное время")
                views.setTextViewText(R.id.widget_later_time, "Добавь занятия на неделю")
            } else {
                val lesson = main.lesson
                views.setTextViewText(
                    R.id.widget_title,
                    if (current != null) "ТЕКУЩЕЕ ЗАНЯТИЕ" else "СЛЕДУЮЩИЙ УРОК"
                )
                views.setTextViewText(R.id.widget_icon, iconFor(lesson.subject))
                views.setTextViewText(R.id.widget_next_subject, cleanName(lesson.subject))
                views.setTextViewText(R.id.widget_next_day, schoolType(lesson.subject))
                views.setTextViewText(R.id.widget_main_time, "${lesson.start} — ${lesson.end}")

                val countdown = if (current != null) {
                    "ОСТАЛОСЬ ${formatShortDuration((toMinutes(lesson.end) - nowMinutes).coerceAtLeast(0))}"
                } else {
                    "ЧЕРЕЗ ${formatShortDuration((toMinutes(lesson.start) - nowMinutes).coerceAtLeast(0))}"
                }
                views.setTextViewText(R.id.widget_countdown, countdown)

                views.setTextViewText(
                    R.id.widget_now_subject,
                    current?.let { cleanName(it.lesson.subject) } ?: "Свободное время"
                )
                views.setTextViewText(
                    R.id.widget_now_time,
                    current?.let { "до ${it.lesson.end}" + it.lesson.cabinet.takeIf { room -> room.isNotBlank() }?.let { room -> " · каб. $room" }.orEmpty() } ?: "Занятий сейчас нет"
                )

                val later = future.getOrNull(if (current != null) 0 else 1)
                if (later != null) {
                    views.setTextViewText(R.id.widget_later_subject, cleanName(later.lesson.subject))
                    views.setTextViewText(
                        R.id.widget_later_time,
                        "${later.lesson.start} — ${later.lesson.end}" + later.lesson.cabinet.takeIf { room -> room.isNotBlank() }?.let { room -> " · каб. $room" }.orEmpty()
                    )
                } else {
                    views.setTextViewText(R.id.widget_later_subject, "На сегодня всё")
                    views.setTextViewText(R.id.widget_later_time, "Больше занятий нет")
                }
            }

            val cabinet = main?.lesson?.cabinet.orEmpty()
            views.setTextViewText(R.id.widget_cabinet, if (cabinet.isBlank()) "" else "каб. $cabinet")
            views.setViewVisibility(R.id.widget_cabinet, if (cabinet.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)

            WidgetTheme.apply(context, views)
            if (focusStyle) {
                views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_emerald_bg_glass)
                views.setInt(R.id.widget_side_panel, "setBackgroundResource", R.drawable.widget_emerald_panel_glass)
                views.setViewVisibility(R.id.widget_side_panel, android.view.View.VISIBLE)
                views.setViewVisibility(R.id.widget_date, android.view.View.VISIBLE)
                views.setTextViewText(R.id.widget_date, dayNames[scheduleDay])
                views.setTextViewText(R.id.widget_next_day, dayNames[scheduleDay])
                val upcoming = if (current != null) future else future.drop(1)
                val upcomingText = upcoming.take(5).joinToString("\n") { entry ->
                    val item = entry.lesson
                    val room = item.cabinet.takeIf { it.isNotBlank() }?.let { " · каб. $it" }.orEmpty()
                    "${iconFor(item.subject)} ${cleanName(item.subject)}\n${item.start}$room"
                }.ifBlank { "Больше уроков сегодня нет" }
                views.setTextViewText(R.id.widget_upcoming_list, upcomingText)
                views.setViewVisibility(R.id.widget_countdown, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_day_dots, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_icon, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_now_subject, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_now_time, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_later_subject, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_later_time, android.view.View.GONE)
            }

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

        private fun formatShortDuration(totalMinutes: Int): String {
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            return when {
                hours > 0 && minutes > 0 -> "${hours} ч ${minutes} мин"
                hours > 0 -> "${hours} ч"
                else -> "${minutes} мин"
            }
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
        // Do not keep a minute-by-minute alarm running when no widget is installed.
        val widgetIds = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
        if (widgetIds.isEmpty()) {
            cancel(context)
            return
        }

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
