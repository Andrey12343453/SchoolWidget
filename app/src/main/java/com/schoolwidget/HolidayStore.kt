package com.schoolwidget

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Stores a date range during which lessons are hidden from the widget.
 * The original timetable is never modified.
 */
object HolidayStore {
    private const val PREFS = "school_holidays"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_START = "start_date"
    private const val KEY_END = "end_date"

    fun startDate(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_START, 0)

    fun endDate(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_END, 0)

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun isHoliday(context: Context, date: Calendar = Calendar.getInstance()): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return false
        val start = prefs.getInt(KEY_START, 0)
        val end = prefs.getInt(KEY_END, 0)
        if (start <= 0 || end < start) return false
        val today = dateKey(date)
        return today in start..end
    }

    fun save(context: Context, start: Int, end: Int) {
        require(start > 0 && end >= start) { "Invalid holiday date range" }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_START, start)
            .putInt(KEY_END, end)
            .putBoolean(KEY_ENABLED, true)
            .apply()
    }

    fun disable(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_ENABLED, false)
            .apply()
    }

    fun dateKey(calendar: Calendar): Int =
        calendar.get(Calendar.YEAR) * 10000 +
            (calendar.get(Calendar.MONTH) + 1) * 100 +
            calendar.get(Calendar.DAY_OF_MONTH)

    fun calendarForDateKey(key: Int): Calendar {
        val year = key / 10000
        val month = (key / 100) % 100
        val day = key % 100
        return Calendar.getInstance().apply {
            clear()
            set(year, (month - 1).coerceIn(0, 11), day.coerceIn(1, 31), 12, 0, 0)
        }
    }

    fun formatDate(key: Int): String {
        if (key <= 0) return "Не выбрано"
        val formatter = SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU"))
        return formatter.format(calendarForDateKey(key).time)
    }

    fun rangeLabel(context: Context): String {
        val start = startDate(context)
        val end = endDate(context)
        if (start <= 0 || end < start) return "Даты не заданы"
        return "с ${formatDate(start)} по ${formatDate(end)}"
    }

    fun settingsDescription(context: Context): String {
        if (!isEnabled(context)) return "Выбери даты — расписание сохранится без изменений"
        val today = dateKey(Calendar.getInstance())
        val start = startDate(context)
        val end = endDate(context)
        return when {
            today in start..end -> "Сейчас каникулы · ${rangeLabel(context)}"
            today < start -> "Запланировано · ${rangeLabel(context)}"
            else -> "Каникулы завершились · ${rangeLabel(context)}"
        }
    }

    fun remainingDays(context: Context, now: Calendar = Calendar.getInstance()): Int {
        val end = endDate(context)
        if (end <= 0) return 0
        val todayCalendar = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val endCalendar = calendarForDateKey(end)
        return ((endCalendar.timeInMillis - todayCalendar.timeInMillis) / 86_400_000L)
            .toInt().coerceAtLeast(0)
    }
}
