package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ScheduleStore {
    private const val PREFS = "school_widget_prefs"
    private const val KEY = "schedule_json"
    private const val MUSIC_MIGRATION_KEY = "music_school_lessons_added_v1"

    private val bellTimes = listOf(
        "09:00" to "09:45", "09:55" to "10:40", "11:00" to "11:45",
        "12:05" to "12:50", "13:10" to "13:55", "14:05" to "14:50",
        "15:00" to "15:45"
    )

    // School timetable transcribed from the user's photo.
    private val schoolSubjects = mapOf(
        1 to listOf("ВД / РоВ", "АЯ", "РЯ", "География", "Литература", "Физ-ра", "История"),
        2 to listOf("ИЗО", "Информатика", "Алгебра", "Труд", "Труд", "РЯ", "ЗаУчМат"),
        3 to listOf("История", "Алгебра", "Геометрия", "ВИС", "АЯ", "РЯ", "Физика"),
        4 to listOf("Биология", "География", "Физ-ра", "История", "АЯ", "ОРФ", "Р-МГ"),
        5 to listOf("Литература", "Геометрия", "РЯ", "Музыка", "Физика", "Алгебра")
    )

    // Music school lessons supplied by the user.
    private val musicLessons = mapOf(
        1 to listOf(Lesson("♫ Оркестр", "18:00", "20:00")),
        2 to listOf(Lesson("♫ Сольфеджио", "17:50", "20:00")),
        3 to listOf(Lesson("♫ Специальность", "17:10", "18:10")),
        4 to listOf(
            Lesson("♫ Фортепиано", "17:40", "18:00"),
            Lesson("♫ Оркестр", "18:00", "20:00")
        ),
        6 to listOf(Lesson("♫ Специальность", "10:20", "11:20"))
    )

    private fun defaultSchedule(): MutableMap<Int, MutableList<Lesson>> {
        val result = mutableMapOf<Int, MutableList<Lesson>>()
        for (day in 1..7) {
            val school = schoolSubjects[day].orEmpty().mapIndexed { index, subject ->
                Lesson(subject, bellTimes[index].first, bellTimes[index].second)
            }
            result[day] = (school + musicLessons[day].orEmpty())
                .sortedBy { it.start }.toMutableList()
        }
        return result
    }

    fun load(context: Context): MutableMap<Int, MutableList<Lesson>> {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY, null) ?: run {
            prefs.edit().putBoolean(MUSIC_MIGRATION_KEY, true).apply()
            return defaultSchedule()
        }
        val result = mutableMapOf<Int, MutableList<Lesson>>()
        for (day in 1..7) result[day] = mutableListOf()
        try {
            val root = JSONObject(raw)
            for (day in 1..7) {
                val arr = root.optJSONArray(day.toString()) ?: JSONArray()
                val lessons = mutableListOf<Lesson>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    lessons.add(
                        Lesson(
                            item.optString("subject"),
                            item.optString("start"),
                            item.optString("end")
                        )
                    )
                }
                result[day] = lessons
            }
        } catch (_: Exception) {
            return defaultSchedule()
        }

        // Add the new music-school entries to an already-saved timetable only once.
        if (!prefs.getBoolean(MUSIC_MIGRATION_KEY, false)) {
            for ((day, additions) in musicLessons) {
                val dayLessons = result.getOrPut(day) { mutableListOf() }
                additions.forEach { music ->
                    if (dayLessons.none {
                        it.subject == music.subject && it.start == music.start && it.end == music.end
                    }) dayLessons.add(music)
                }
                result[day] = dayLessons.sortedBy { it.start }.toMutableList()
            }
            save(context, result.mapValues { it.value.toList() })
        }

        for (day in 1..7) {
            result[day] = result[day].orEmpty().sortedBy { it.start }.toMutableList()
        }
        return result
    }

    fun save(context: Context, data: Map<Int, List<Lesson>>) {
        val root = JSONObject()
        for (day in 1..7) {
            val arr = JSONArray()
            (data[day] ?: emptyList()).sortedBy { it.start }.forEach { lesson ->
                arr.put(
                    JSONObject()
                        .put("subject", lesson.subject)
                        .put("start", lesson.start)
                        .put("end", lesson.end)
                )
            }
            root.put(day.toString(), arr)
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, root.toString())
            .putBoolean(MUSIC_MIGRATION_KEY, true)
            .apply()
        ScheduleWidget.updateAll(context)
    }
}
