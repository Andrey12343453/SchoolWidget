package com.schoolwidget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

class HomeworkWidgetReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != "com.schoolwidget.ACTION_TOGGLE_HOMEWORK") return
        val taskId = intent.getLongExtra("task_id", -1L)
        if (taskId <= 0L) return
        val prefs = context.getSharedPreferences("school_planner_v1", Context.MODE_PRIVATE)
        val raw = prefs.getString("tasks", "[]") ?: "[]"
        try {
            val tasks = JSONArray(raw)
            var changed = false
            for (index in 0 until tasks.length()) {
                val task = tasks.optJSONObject(index) ?: continue
                if (task.optLong("id", -2L) == taskId) {
                    task.put("done", !task.optBoolean("done", false))
                    changed = true
                    if (task.optBoolean("done", false)) {
                        StudyReminderScheduler.cancel(context, taskId)
                    } else {
                        val reminderAt=task.optLong("reminderAt",0L)
                        if(reminderAt>System.currentTimeMillis()) {
                            StudyReminderScheduler.schedule(context,taskId,task.optString("title"),task.optString("subject"),reminderAt)
                        }
                    }
                    break
                }
            }
            if (changed) prefs.edit().putString("tasks", tasks.toString()).apply()
        } catch (_: Exception) {
            // Keep the existing task data untouched if a malformed entry is encountered.
        }
        ScheduleWidget.updateAll(context)
    }
}
