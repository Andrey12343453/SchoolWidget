package com.schoolwidget

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class GradeEntry(
    val id: Long,
    val subject: String,
    val value: Int,
    val comment: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

object GradebookStore {
    private const val PREFS = "school_widget_prefs"
    private const val KEY = "gradebook_entries_json"

    fun load(context: Context): MutableList<GradeEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?: return mutableListOf()
        return try {
            val array = JSONArray(raw)
            MutableList(array.length()) { index ->
                val item = array.getJSONObject(index)
                GradeEntry(
                    id = item.optLong("id", index.toLong()),
                    subject = item.optString("subject", "").trim(),
                    value = item.optInt("value", 0),
                    comment = item.optString("comment", ""),
                    createdAt = item.optLong("createdAt", System.currentTimeMillis())
                )
            }.filter { it.subject.isNotBlank() && it.value in 2..5 }
                .sortedByDescending { it.createdAt }.toMutableList()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun save(context: Context, entries: List<GradeEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(JSONObject()
                .put("id", entry.id)
                .put("subject", entry.subject)
                .put("value", entry.value)
                .put("comment", entry.comment)
                .put("createdAt", entry.createdAt))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, array.toString()).apply()
    }
}
