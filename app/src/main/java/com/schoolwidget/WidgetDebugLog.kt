package com.schoolwidget

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object WidgetDebugLog {
    private const val PREFS = "school_widget_debug"
    private const val KEY = "entries"
    private const val MAX_CHARS = 12000

    @Synchronized
    fun log(context: Context, message: String) {
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val old = prefs.getString(KEY, "").orEmpty()
            val next = (old + "\n[" + stamp + "] " + message).takeLast(MAX_CHARS)
            prefs.edit().putString(KEY, next).apply()
        } catch (_: Exception) {
        }
    }

    fun export(context: Context): String {
        val widgetPrefs = context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
        val rawUri = widgetPrefs.getString("widget_background_uri", null)
        val uri = try { android.net.Uri.parse(rawUri ?: "") } catch (_: Exception) { null }
        val fileInfo = if (uri?.scheme == "file") {
            val file = java.io.File(uri.path.orEmpty())
            "exists=${file.exists()}, bytes=${if (file.exists()) file.length() else 0}"
        } else "not-file-uri"
        val log = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty()
        return buildString {
            appendLine("SCHOOL WIDGET DIAGNOSTICS")
            appendLine("Android: ${android.os.Build.VERSION.RELEASE} (SDK ${android.os.Build.VERSION.SDK_INT})")
            appendLine("Device: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            appendLine("Widget style: ${widgetPrefs.getString("widget_style", "classic")}")
            appendLine("Photo selected: ${!rawUri.isNullOrBlank()}")
            appendLine("Photo URI scheme: ${uri?.scheme ?: "none"}")
            appendLine("Photo file: $fileInfo")
            appendLine("Photo dim: ${widgetPrefs.getInt("widget_background_dim", 42)}")
            appendLine("--- EVENTS ---")
            appendLine(if (log.isBlank()) "No events recorded yet." else log)
        }
    }
}
