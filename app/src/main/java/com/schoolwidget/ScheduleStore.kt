package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ScheduleStore {
    private const val PREFS = "school_widget_prefs"
    private const val KEY = "schedule_json"

    // A fresh installation starts with an entirely empty timetable.
    // Existing users keep their saved schedule when they update the app.
    fun load(context: Context): MutableMap<Int, MutableList<Lesson>> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null)

        if (raw.isNullOrBlank()) {
            val empty = emptySchedule()
            save(context, empty.mapValues { it.value.toList() })
            return empty
        }

        val result = emptySchedule()
        try {
            val root = JSONObject(raw)
            for (day in 1..7) {
                val arr = root.optJSONArray(day.toString()) ?: JSONArray()
                val lessons = mutableListOf<Lesson>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val subject = item.optString("subject", "").trim()
                    val start = item.optString("start", "")
                    val end = item.optString("end", "")
                    val cabinet = item.optString("cabinet", "")
                    if (subject.isNotEmpty() && ((start.isBlank() && end.isBlank()) || (isValidTime(start) && isValidTime(end)))) {
                        lessons.add(Lesson(subject, start, end, cabinet))
                    }
                }
                result[day] = lessons.sortedWith(compareBy<Lesson> { it.start.isBlank() }.thenBy { it.start }).toMutableList()
            }
        } catch (_: Exception) {
            return emptySchedule()
        }
        return result
    }

    private fun emptySchedule(): MutableMap<Int, MutableList<Lesson>> =
        (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()

    private fun isValidTime(value: String): Boolean =
        Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(value)

    fun save(context: Context, data: Map<Int, List<Lesson>>) {
        val root = JSONObject()
        for (day in 1..7) {
            val arr = JSONArray()
            (data[day] ?: emptyList()).sortedWith(compareBy<Lesson> { it.start.isBlank() }.thenBy { it.start }).forEach { lesson ->
                arr.put(
                    JSONObject()
                        .put("subject", lesson.subject)
                        .put("start", lesson.start)
                        .put("end", lesson.end)
                        .put("cabinet", lesson.cabinet)
                )
            }
            root.put(day.toString(), arr)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, root.toString())
            .commit()
        ScheduleWidget.updateAll(context)
    }
}
