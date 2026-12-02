package com.schoolwidget

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val API = "https://api.github.com/repos/Andrey12343453/SchoolWidget/releases?per_page=100"

    fun check(context: Context, manual: Boolean) {
        Thread {
            try {
                val channel = context.getSharedPreferences("school_update_settings", Context.MODE_PRIVATE)
                    .getString("channel", "shared") ?: "shared"
                val prefix = "schoolwidget-" + channel + "-v1.0."
                val connection = URL(API).openConnection() as HttpURLConnection
                connection.requestMethod = "GET"
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.setRequestProperty("Accept", "application/vnd.github+json")
                connection.setRequestProperty("User-Agent", "SchoolWidget-Android")
                val response = connection.inputStream.bufferedReader().use { it.readText() }
                connection.disconnect()

                val releases = JSONArray(response)
                var release: org.json.JSONObject? = null
                for (i in 0 until releases.length()) {
                    val candidate = releases.getJSONObject(i)
                    if (candidate.optString("tag_name").startsWith(prefix) && !candidate.optBoolean("draft", false) && !candidate.optBoolean("prerelease", false)) {
                        release = candidate
                        break
                    }
                }

                val selectedRelease = release
                val tag = selectedRelease?.optString("tag_name").orEmpty()
                val latestCode = tag.substringAfterLast(".").toIntOrNull() ?: 0
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                val currentCode = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else @Suppress("DEPRECATION") info.versionCode
                val assets = selectedRelease?.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    if (asset.optString("name").endsWith(".apk", true)) {
                        apkUrl = asset.optString("browser_download_url")
                        break
                    }
                }

                if (latestCode > currentCode && !apkUrl.isNullOrBlank()) {
                    val notes = selectedRelease?.optString("body").orEmpty().take(1200)
                    (context as? android.app.Activity)?.runOnUiThread {
                        AlertDialog.Builder(context)
                            .setTitle("Доступно обновление")
                            .setMessage("Новая версия " + tag.substringAfter("-v") + " (" + channelLabel(channel) + ").\n\n" +
                                (notes.ifBlank { "Исправления и улучшения приложения." }))
                            .setNegativeButton("Позже", null)
                            .setPositiveButton("Скачать и установить") { _, _ -> download(context, apkUrl!!, tag) }
                            .show()
                    }
                } else if (manual) {
                    (context as? android.app.Activity)?.runOnUiThread {
                        val message = if (selectedRelease == null) {
                            "В канале «" + channelLabel(channel) + "» пока нет опубликованных обновлений."
                        } else {
                            "У тебя установлена последняя версия канала «" + channelLabel(channel) + "»."
                        }
                        AlertDialog.Builder(context).setTitle("Обновления").setMessage(message)
                            .setPositiveButton("ОК", null).show()
                    }
                }
            } catch (e: Exception) {
                if (manual) (context as? android.app.Activity)?.runOnUiThread {
                    Toast.makeText(context, "Не удалось проверить обновления. Проверь интернет.", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun channelLabel(channel: String) = if (channel == "personal") "Личный" else "Общий"

    private fun download(context: Context, url: String, version: String) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("School Widget " + version)
                .setDescription("Скачивание стабильного обновления")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "SchoolWidget-" + version + ".apk")
                .setAllowedOverMetered(true).setAllowedOverRoaming(false)
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            Toast.makeText(context, "Загрузка началась. Нажми на уведомление после её завершения, чтобы установить обновление.", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(context, "Не удалось начать загрузку обновления.", Toast.LENGTH_LONG).show()
        }
    }
}
