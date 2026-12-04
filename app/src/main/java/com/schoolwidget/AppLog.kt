package com.schoolwidget

import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Private, size-limited diagnostic log. It never records timetable contents,
 * photos, content URIs, account identifiers or request payloads.
 */
object AppLog {
    private const val FILE_NAME = "schoolwidget-diagnostics.log"
    private const val MAX_FILE_BYTES = 512 * 1024
    private const val KEEP_AFTER_TRIM_BYTES = 256 * 1024
    private val lock = Any()
    @Volatile private var crashHandlerInstalled = false

    fun installCrashHandler(context: Context) {
        if (crashHandlerInstalled) return
        synchronized(lock) {
            if (crashHandlerInstalled) return
            val appContext = context.applicationContext
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                writeError(appContext, "CRASH", "Uncaught exception on thread ${thread.name}", error)
                previous?.uncaughtException(thread, error)
            }
            crashHandlerInstalled = true
            write(appContext, "APP", "Diagnostic logging enabled")
        }
    }

    fun write(context: Context, tag: String, message: String) {
        val safeMessage = sanitize(message).take(1200)
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
            .format(Date())
        val line = "$timestamp [${sanitize(tag).take(40)}] $safeMessage\n"
        synchronized(lock) {
            try {
                val file = File(context.applicationContext.filesDir, FILE_NAME)
                if (file.exists() && file.length() > MAX_FILE_BYTES) {
                    val tail = file.readBytes().takeLast(KEEP_AFTER_TRIM_BYTES)
                    file.writeBytes(tail.toByteArray())
                }
                file.appendText(line, Charsets.UTF_8)
            } catch (_: Exception) {
                // Diagnostics must never crash the app.
            }
        }
    }

    fun writeError(context: Context, tag: String, message: String, error: Throwable) {
        val details = buildString {
            append(message)
            append(" | ")
            append(error.javaClass.simpleName)
            append(": ")
            append(error.message ?: "no message")
            error.stackTrace.take(14).forEach {
                append("\n at ")
                append(it.className)
                append(".")
                append(it.methodName)
                append(":")
                append(it.lineNumber)
            }
        }
        write(context, tag, details)
    }

    fun recent(context: Context, maxChars: Int = 14000): String {
        return try {
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            if (!file.exists()) "Журнал пока пуст."
            else file.readText(Charsets.UTF_8).takeLast(maxChars)
        } catch (_: Exception) {
            "Не удалось прочитать журнал."
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try {
                File(context.applicationContext.filesDir, FILE_NAME).delete()
                write(context, "APP", "Diagnostic log cleared by user")
            } catch (_: Exception) { }
        }
    }

    fun buildReport(context: Context): String {
        val packageInfo = try {
            context.packageManager.getPackageInfo(context.packageName, 0)
        } catch (_: Exception) { null }
        val versionName = packageInfo?.versionName ?: "unknown"
        @Suppress("DEPRECATION")
        val versionCode = packageInfo?.versionCode?.toString() ?: "unknown"

        return buildString {
            append("SCHOOL WIDGET — BUG REPORT\n")
            append("App: ").append(versionName).append(" (").append(versionCode).append(")\n")
            append("Android: ").append(Build.VERSION.RELEASE).append(" / API ").append(Build.VERSION.SDK_INT).append("\n")
            append("Device: ").append(Build.MANUFACTURER).append(" ").append(Build.MODEL).append("\n")
            append("Time: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())).append("\n")
            append("\n--- RECENT DIAGNOSTIC LOG ---\n")
            append(recent(context, 18000))
            append("\n--- END ---\n")
            append("Report contains technical events only. Timetable text and photo contents are not included.")
        }
    }

    private fun sanitize(value: String): String {
        return value
            .replace(Regex("(?i)(token|secret|password|authorization)\\s*[:=]\\s*[^\\s,;]+"), "[credential redacted]")
            .replace(Regex("content://[^\\s]+"), "[content-uri]")
            .replace(Regex("https?://[^\\s]+"), "[url]")
            .replace(Regex("[\\r\\n]+"), " ")
    }
}
