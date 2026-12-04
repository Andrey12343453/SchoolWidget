package com.schoolwidget

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {
    private const val API = "https://api.github.com/repos/Andrey12343453/SchoolWidget"
    private const val PREFS = "school_widget_updates"
    private const val CHECK_INTERVAL = 4L * 60L * 60L * 1000L
    @Volatile private var mandatoryDialog: AlertDialog? = null
    @Volatile private var lastPromptedVersion: String = ""

    fun check(context: Context, manual: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("last_check", 0L) < CHECK_INTERVAL) return
        prefs.edit().putLong("last_check", now).apply()

        Thread {
            try {
                val release = loadLatestRelease()
                val latestVersion = release.optString("tag_name")
                    .removePrefix("schoolwidget-v")
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                val currentVersion = info.versionName ?: "0.0.0"
                val assets = release.optJSONArray("assets")
                var apkUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name").equals("app-release.apk", true)) {
                            apkUrl = asset.optString("browser_download_url")
                            break
                        }
                    }
                }

                val comparison = compareVersions(latestVersion, currentVersion)
                if (comparison > 0 && !apkUrl.isNullOrBlank()) {
                    val notes = release.optString("body").take(1000)
                    prefs.edit()
                        .putString("mandatory_version_text", latestVersion)
                        .putString("mandatory_url_text", apkUrl)
                        .putString("mandatory_tag_text", release.optString("tag_name"))
                        .putString("mandatory_notes_text", notes)
                        .apply()
                    showMandatoryUpdate(context, latestVersion, currentVersion, apkUrl, release.optString("tag_name"), notes)
                } else {
                    if (comparison <= 0) {
                        prefs.edit().remove("mandatory_version_text").remove("mandatory_url_text")
                            .remove("mandatory_tag_text").remove("mandatory_notes_text").apply()
                    }
                    if (manual) {
                        val activity = context as? android.app.Activity
                        activity?.runOnUiThread {
                            if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                            val message = when {
                                apkUrl.isNullOrBlank() -> "Релиз найден, но APK-файл пока не опубликован."
                                comparison > 0 -> "Найдена версия $latestVersion, но ссылка на APK недоступна."
                                else -> "Установлена версия $currentVersion.\nПоследняя версия: $latestVersion.\n\nУ тебя установлена последняя версия."
                            }
                            AlertDialog.Builder(activity).setTitle("Проверка обновлений").setMessage(message)
                                .setPositiveButton("ОК", null).show()
                        }
                    }
                }
            } catch (e: Exception) {
                if (manual) {
                    val activity = context as? android.app.Activity
                    activity?.runOnUiThread {
                        if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                        AlertDialog.Builder(activity)
                            .setTitle("Не удалось проверить обновления")
                            .setMessage("Ошибка связи с GitHub: " + (e.message ?: "неизвестная ошибка") + "\n\nПроверь интернет и попробуй ещё раз.")
                            .setPositiveButton("ОК", null).show()
                    }
                }
            }
        }.start()
    }

    private fun compareVersions(first: String, second: String): Int {
        val a = first.split(".").map { it.toIntOrNull() ?: 0 }
        val b = second.split(".").map { it.toIntOrNull() ?: 0 }
        if (a.size < 3 || b.size < 3) return 0
        for (i in 0..2) {
            val left = a[i]
            val right = b[i]
            if (left != right) return left.compareTo(right)
        }
        return 0
    }

    private fun showMandatoryUpdate(context: Context, latestVersion: String, currentVersion: String, apkUrl: String, tag: String, notes: String) {
        val activity = context as? android.app.Activity ?: return
        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed || mandatoryDialog?.isShowing == true || lastPromptedVersion == latestVersion) return@runOnUiThread
            lastPromptedVersion = latestVersion
            val dialog = AlertDialog.Builder(activity)
                .setTitle("🚀 Доступно обновление")
                .setMessage(
                    "Для School Widget доступна новая версия.\n\n" +
                    "Доступна версия $latestVersion (установлена $currentVersion).\n\n" +
                    notes.ifBlank { "Доступно новое обновление School Widget." } +
                    "\n\nТы можешь обновиться сейчас или продолжить пользоваться текущей версией."
                )
                .setCancelable(true)
                .setPositiveButton("Обновить", null)
                .setNegativeButton("Позже", null)
                .create()
            mandatoryDialog = dialog
            dialog.setOnDismissListener { if (mandatoryDialog === dialog) mandatoryDialog = null }
            dialog.setOnShowListener {
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    download(activity, apkUrl, tag)
                    dialog.dismiss()
                }
            }
            dialog.show()
        }
    }

    private fun loadLatestRelease(): JSONObject {
        try {
            val latest = requestJson("$API/releases/latest")
            if (isValidRelease(latest)) return latest
        } catch (_: Exception) { }

        val list = JSONArray(requestJsonText("$API/releases?per_page=50"))
        var best: JSONObject? = null
        var bestVersion = "0.0.0"
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            val version = item.optString("tag_name").removePrefix("schoolwidget-v")
            if (isValidRelease(item) && compareVersions(version, bestVersion) > 0) {
                best = item
                bestVersion = version
            }
        }
        return best ?: throw IllegalStateException("GitHub не вернул опубликованный стабильный релиз")
    }

    private fun isValidRelease(release: JSONObject): Boolean {
        val tag = release.optString("tag_name")
        val version = tag.removePrefix("schoolwidget-v")
        return tag.startsWith("schoolwidget-v") &&
            compareVersions(version, "0.0.0") >= 0 &&
            version.matches(Regex("\\d+\\.\\d+\\.\\d+")) &&
            !release.optBoolean("draft", false) &&
            !release.optBoolean("prerelease", false)
    }

    private fun requestJson(url: String): JSONObject = JSONObject(requestJsonText(url))

    private fun requestJsonText(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 15000
            connection.readTimeout = 15000
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            connection.setRequestProperty("User-Agent", "SchoolWidget-Android")
            connection.setRequestProperty("Cache-Control", "no-cache")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("GitHub HTTP " + code + ": " + body.take(180))
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun download(context: Context, url: String, version: String) {
        try {
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("School Widget " + version)
                .setDescription("Скачивание обновления")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "SchoolWidget-" + version + ".apk")
                .setAllowedOverMetered(true).setAllowedOverRoaming(false)
            val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            manager.enqueue(request)
            Toast.makeText(context, "Загрузка началась. После завершения нажми на уведомление, чтобы установить обновление.", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            Toast.makeText(context, "Не удалось начать загрузку обновления.", Toast.LENGTH_LONG).show()
        }
    }
}
