package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ScheduleStore {
    private const val PREFS = "school_widget_prefs"
    private const val KEY = "schedule_json"

    private val bellTimes = listOf(
        "09:00" to "09:45", "09:55" to "10:40", "11:00" to "11:45",
        "12:05" to "12:50", "13:10" to "13:55", "14:05" to "14:50",
        "15:00" to "15:45"
    )

    // Transcribed from the user's timetable photo. Printed abbreviations are preserved.
    private val defaultSubjects = mapOf(
        1 to listOf("ВД / РоВ", "АЯ", "РЯ", "География", "Литература", "Физ-ра", "История"),
        2 to listOf("ИЗО", "Информатика", "Алгебра", "Труд", "Труд", "РЯ", "ЗаУчМат"),
        3 to listOf("История", "Алгебра", "Геометрия", "ВИС", "АЯ", "РЯ", "Физика"),
        4 to listOf("Биология", "География", "Физ-ра", "История", "АЯ", "ОРФ", "Р-МГ"),
        5 to listOf("Литература", "Геометрия", "РЯ", "Музыка", "Физика", "Алгебра")
    )

    private fun defaultSchedule(): MutableMap<Int, MutableList<Lesson>> {
        val result = mutableMapOf<Int, MutableList<Lesson>>()
        for (day in 1..7) {
            val subjects = defaultSubjects[day].orEmpty()
            result[day] = subjects.mapIndexed { index, subject ->
                Lesson(subject, bellTimes[index].first, bellTimes[index].second)
            }.toMutableList()
        }
        return result
    }

    fun load(context: Context): MutableMap<Int, MutableList<Lesson>> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null) ?: return defaultSchedule()
        val result = mutableMapOf<Int, MutableList<Lesson>>()
        for (day in 1..7) result[day] = mutableListOf()
        try {
            val root = JSONObject(raw)
            for (day in 1..7) {
                val arr = root.optJSONArray(day.toString()) ?: JSONArray()
                val lessons = mutableListOf<Lesson>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    lessons.add(Lesson(item.optString("subject"), item.optString("start"), item.optString("end")))
                }
                result[day] = lessons.sortedBy { it.start }.toMutableList()
            }
        } catch (_: Exception) {
            return defaultSchedule()
        }
        return result
    }

    fun save(context: Context, data: Map<Int, List<Lesson>>) {
        val root = JSONObject()
        for (day in 1..7) {
            val arr = JSONArray()
            (data[day] ?: emptyList()).sortedBy { it.start }.forEach { lesson ->
                arr.put(JSONObject().put("subject", lesson.subject).put("start", lesson.start).put("end", lesson.end))
            }
            root.put(day.toString(), arr)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, root.toString()).apply()
        ScheduleWidget.updateAll(context)
    }
}
