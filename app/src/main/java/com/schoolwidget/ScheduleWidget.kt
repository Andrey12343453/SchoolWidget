package com.schoolwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateOne(context, manager, it) }
    }

    companion object {
        private val lines = intArrayOf(
            R.id.line1, R.id.line2, R.id.line3, R.id.line4, R.id.line5,
            R.id.line6, R.id.line7, R.id.line8, R.id.line9
        )

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
                .forEach { updateOne(context, manager, it) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, id: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_schedule)
            val calendar = Calendar.getInstance()
            val day = when (calendar.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                else -> 7
            }
            val names = arrayOf(
                "", "Понедельник", "Вторник", "Среда",
                "Четверг", "Пятница", "Суббота", "Воскресенье"
            )
            val date = SimpleDateFormat("d MMM", Locale("ru")).format(calendar.time)
            views.setTextViewText(R.id.widget_date, "${names[day]}, $date")

            val lessons = ScheduleStore.load(context)[day].orEmpty().sortedBy { it.start }
            lines.forEachIndexed { index, viewId ->
                val lesson = lessons.getOrNull(index)
                val line = lesson?.let { "${it.start}  ${it.subject}" } ?: ""
                views.setTextViewText(viewId, line)
            }

            val nowMinutes = calendar.get(Calendar.HOUR_OF_DAY) * 60 +
                calendar.get(Calendar.MINUTE)
            val next = lessons.firstOrNull { nowMinutes < toMinutes(it.end) }

            if (next == null) {
                views.setTextViewText(
                    R.id.widget_next_subject,
                    if (lessons.isEmpty()) "Сегодня свободно" else "Занятия закончились"
                )
                views.setTextViewText(R.id.widget_countdown, if (lessons.isEmpty()) "—" else "✓")
                views.setTextViewText(R.id.widget_countdown_label, "на сегодня")
            } else {
                val start = toMinutes(next.start)
                val end = toMinutes(next.end)
                views.setTextViewText(R.id.widget_next_subject, next.subject.removePrefix("♫ "))
                if (nowMinutes < start) {
                    views.setTextViewText(R.id.widget_countdown, "${start - nowMinutes} мин")
                    views.setTextViewText(R.id.widget_countdown_label, "до начала")
                } else {
                    views.setTextViewText(R.id.widget_countdown, "СЕЙЧАС")
                    views.setTextViewText(R.id.widget_countdown_label, "ещё ${end - nowMinutes} мин")
                }
            }

            val openIntent = Intent(context, MainActivity::class.java)
            val pendingIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_title, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_next_subject, pendingIntent)
            manager.updateAppWidget(id, views)
        }

        private fun toMinutes(time: String): Int {
            val parts = time.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }
    }
}
