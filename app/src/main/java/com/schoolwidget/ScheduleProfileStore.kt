package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ScheduleProfile(
    val id: String,
    val name: String,
    val createdAt: Long,
    val collegeMode: Boolean
)

object ScheduleProfileStore {
    private const val PREFS = "school_schedule_profiles"
    private const val KEY = "profiles"
    private const val RELOAD_KEY = "reload_main"
    private const val LAST_ACTIVE = "last_active_snapshot"

    fun list(context: Context): List<ScheduleProfile> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val id = item.optString("id")
                val name = item.optString("name")
                if (id.isBlank() || name.isBlank()) null
                else ScheduleProfile(id, name, item.optLong("createdAt"), item.optBoolean("collegeMode"))
            }
        } catch (_: Exception) { emptyList() }
    }

    fun create(context: Context, name: String): Boolean {
        val trimmed = name.trim().take(32)
        if (trimmed.length < 2) return false
        val profiles = list(context).toMutableList()
        if (profiles.any { it.name.equals(trimmed, ignoreCase = true) }) return false
        // Enforce the free-plan limit at the storage layer as well as in the UI.
        if (profiles.size >= 2 && !PremiumManager.isActive(context)) return false

        val collegeMode = context.getSharedPreferences("school_study_mode", Context.MODE_PRIVATE)
            .getBoolean("college_mode", false)
        val snapshot = captureSnapshot(context, collegeMode)
        val id = java.util.UUID.randomUUID().toString()
        val entry = JSONObject()
            .put("id", id)
            .put("name", trimmed)
            .put("createdAt", System.currentTimeMillis())
            .put("collegeMode", collegeMode)
            .put("snapshot", snapshot)

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return try {
            val array = JSONArray(prefs.getString(KEY, "[]") ?: "[]")
            array.put(entry)
            prefs.edit().putString(KEY, array.toString()).commit()
        } catch (_: Exception) {
            false
        }
    }

    fun restore(context: Context, id: String): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val array = try { JSONArray(prefs.getString(KEY, "[]") ?: "[]") } catch (_: Exception) { return false }
        val entry = (0 until array.length()).mapNotNull { array.optJSONObject(it) }.firstOrNull { it.optString("id") == id } ?: return false
        val snapshot = entry.optJSONObject("snapshot") ?: return false
        return try {
            val currentMode = context.getSharedPreferences("school_study_mode", Context.MODE_PRIVATE)
                .getBoolean("college_mode", false)
            val backup = captureSnapshot(context, currentMode)
            prefs.edit().putString(LAST_ACTIVE, backup.toString()).apply()
            applySnapshot(context, snapshot)
        } catch (_: Exception) {
            false
        }
    }

    fun hasPreviousSchedule(context: Context): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(LAST_ACTIVE, null).isNullOrBlank()

    fun restorePreviousSchedule(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(LAST_ACTIVE, null) ?: return false
        return try {
            val previous = JSONObject(raw)
            val currentMode = context.getSharedPreferences("school_study_mode", Context.MODE_PRIVATE)
                .getBoolean("college_mode", false)
            prefs.edit().putString(LAST_ACTIVE, captureSnapshot(context, currentMode).toString()).apply()
            applySnapshot(context, previous)
        } catch (_: Exception) {
            false
        }
    }

    private fun applySnapshot(context: Context, snapshot: JSONObject): Boolean {
        val app = snapshot.optJSONObject("schoolWidget") ?: JSONObject()
        if (app.has("schedule_json")) {
            context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE).edit()
                .putString("schedule_json", app.optString("schedule_json", "{}")).apply()
        }
        restorePreferences(context, "school_college_weekly_schedules", snapshot.optJSONObject("collegeWeeks"), clearFirst = true)
        restorePreferences(context, "school_study_mode", snapshot.optJSONObject("studyMode"), clearFirst = true)
        restorePreferences(context, "school_bell_settings", snapshot.optJSONObject("schoolBells"), clearFirst = true)
        restorePreferences(context, "school_college_bells", snapshot.optJSONObject("collegeBells"), clearFirst = true)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(RELOAD_KEY, true).apply()
        ScheduleWidget.updateAll(context)
        return true
    }

    fun delete(context: Context, id: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString(KEY, "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
        val next = JSONArray()
        for (i in 0 until old.length()) {
            val item = old.optJSONObject(i) ?: continue
            if (item.optString("id") != id) next.put(item)
        }
        prefs.edit().putString(KEY, next.toString()).apply()
    }

    fun consumeReload(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val should = prefs.getBoolean(RELOAD_KEY, false)
        if (should) prefs.edit().putBoolean(RELOAD_KEY, false).apply()
        return should
    }

    private fun captureSnapshot(context: Context, collegeMode: Boolean): JSONObject {
        val schoolWidget = JSONObject()
        context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
            .getString("schedule_json", null)?.let { schoolWidget.put("schedule_json", it) }
        return JSONObject()
            .put("collegeMode", collegeMode)
            .put("schoolWidget", schoolWidget)
            .put("collegeWeeks", snapshotPreferences(context, "school_college_weekly_schedules"))
            .put("studyMode", snapshotPreferences(context, "school_study_mode"))
            .put("schoolBells", snapshotPreferences(context, "school_bell_settings"))
            .put("collegeBells", snapshotPreferences(context, "school_college_bells"))
    }

    private fun snapshotPreferences(context: Context, name: String): JSONObject {
        val result = JSONObject()
        context.getSharedPreferences(name, Context.MODE_PRIVATE).all.forEach { (key, value) ->
            when (value) {
                is Set<*> -> result.put(key, JSONArray(value.filterIsInstance<String>()))
                null -> result.put(key, JSONObject.NULL)
                else -> result.put(key, value)
            }
        }
        return result
    }

    private fun restorePreferences(context: Context, name: String, data: JSONObject?, clearFirst: Boolean) {
        val values = data ?: JSONObject()
        val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        val editor = prefs.edit()
        if (clearFirst) editor.clear()
        val keys = values.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            when (val value = values.get(key)) {
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Number -> editor.putFloat(key, value.toFloat())
                is String -> editor.putString(key, value)
                is JSONArray -> {
                    val set = linkedSetOf<String>()
                    for (i in 0 until value.length()) set.add(value.optString(i))
                    editor.putStringSet(key, set)
                }
                else -> if (value === JSONObject.NULL) editor.remove(key)
            }
        }
        editor.apply()
    }
}
