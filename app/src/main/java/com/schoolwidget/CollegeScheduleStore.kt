package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object CollegeScheduleStore {
    private const val PREFS = "school_college_weekly_schedules"
    private const val BACKUP_SUFFIX = "__backup_v1"

    fun load(context: Context, weekKey: String): MutableMap<Int, MutableList<Lesson>> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(weekKey, null)
        raw?.let { parse(it)?.let { data -> return data } }

        // Each calendar week has its own recovery copy, so one damaged week
        // cannot erase the schedules of other weeks.
        val backupRaw = prefs.getString(weekKey + BACKUP_SUFFIX, null)
        backupRaw?.let { parse(it)?.let { data ->
            prefs.edit().putString(weekKey, it).commit()
            return data
        } }

        return emptySchedule()
    }

    private fun parse(raw: String): MutableMap<Int, MutableList<Lesson>>? {
        return try {
            val root = JSONObject(raw)
            val result = emptySchedule()
            for (day in 1..7) {
                val arr = root.optJSONArray(day.toString()) ?: JSONArray()
                val lessons = mutableListOf<Lesson>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val subject = item.optString("subject", "").trim()
                    val start = item.optString("start", "")
                    val end = item.optString("end", "")
                    val cabinet = item.optString("cabinet", "")
                    val weekType = item.optString("weekType", "all").takeIf { it in setOf("all", "numerator", "denominator") } ?: "all"
                    val status = item.optString("status", "normal").takeIf { it in setOf("normal", "cancelled", "room_changed") } ?: "normal"
                    val statusNote = item.optString("statusNote", "")
                    if (subject.isNotEmpty() &&
                        ((start.isBlank() && end.isBlank()) || (isValidTime(start) && isValidTime(end)))) {
                        lessons.add(Lesson(subject, start, end, cabinet, weekType, status, statusNote))
                    }
                }
                result[day] = lessons.sortedWith(compareBy<Lesson> { it.start.isBlank() }.thenBy { it.start }).toMutableList()
            }
            result
        } catch (_: Exception) {
            null
        }
    }

    private fun emptySchedule(): MutableMap<Int, MutableList<Lesson>> =
        (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()

    private fun isValidTime(value: String): Boolean =
        Regex("^([01]?[0-9]|2[0-3]):[0-5][0-9]$").matches(value)

    private fun serialize(data: Map<Int, List<Lesson>>): String {
        val root = JSONObject()
        for (day in 1..7) {
            val arr = JSONArray()
            (data[day] ?: emptyList()).sortedWith(compareBy<Lesson> { it.start.isBlank() }.thenBy { it.start }).forEach { lesson ->
                arr.put(JSONObject()
                    .put("subject", lesson.subject)
                    .put("start", lesson.start)
                    .put("end", lesson.end)
                    .put("cabinet", lesson.cabinet)
                    .put("weekType", lesson.weekType)
                    .put("status", lesson.status)
                    .put("statusNote", lesson.statusNote))
            }
            root.put(day.toString(), arr)
        }
        return root.toString()
    }

    fun save(context: Context, weekKey: String, data: Map<Int, List<Lesson>>) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val next = serialize(data)
        val previous = prefs.getString(weekKey, null)
        val editor = prefs.edit()
        if (!previous.isNullOrBlank() && previous != next && parse(previous) != null) {
            editor.putString(weekKey + BACKUP_SUFFIX, previous)
        }
        editor.putString(weekKey, next).commit()
    }
}
