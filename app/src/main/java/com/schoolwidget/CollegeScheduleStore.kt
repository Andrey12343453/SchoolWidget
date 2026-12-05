package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object CollegeScheduleStore {
    private const val PREFS = "school_college_weekly_schedules"

    fun load(context: Context, weekKey: String): MutableMap<Int, MutableList<Lesson>> {
        val result = (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(weekKey, null) ?: return result
        return try {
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
                    if (subject.isNotEmpty()) lessons.add(Lesson(subject, start, end, cabinet))
                }
                result[day] = lessons.sortedBy { it.start.isBlank() }.sortedBy { it.start }.toMutableList()
            }
            result
        } catch (_: Exception) {
            (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
        }
    }

    fun save(context: Context, weekKey: String, data: Map<Int, List<Lesson>>) {
        val root = JSONObject()
        for (day in 1..7) {
            val arr = JSONArray()
            (data[day] ?: emptyList()).forEach { lesson ->
                arr.put(JSONObject()
                    .put("subject", lesson.subject)
                    .put("start", lesson.start)
                    .put("end", lesson.end)
                    .put("cabinet", lesson.cabinet))
            }
            root.put(day.toString(), arr)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(weekKey, root.toString()).commit()
    }
}
