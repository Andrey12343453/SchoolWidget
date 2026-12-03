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
    private const val PREFIX = "schoolwidget-v1.0."
    private const val PREFS = "school_widget_updates"
    private const val CHECK_INTERVAL = 4L * 60L * 60L * 1000L
    @Volatile private var mandatoryDialog: AlertDialog? = null
    @Volatile private var lastPromptedVersion: Int = 0

    fun check(context: Context, manual: Boolean) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val infoNow = try { context.packageManager.getPackageInfo(context.packageName, 0) } catch (_: Exception) { null }
        @Suppress("DEPRECATION")
        val installedNow = infoNow?.let { if (android.os.Build.VERSION.SDK_INT >= 28) it.longVersionCode.toInt() else it.versionCode } ?: 0
        if (showPendingMandatoryUpdate(context, installedNow)) return
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("last_check", 0L) < CHECK_INTERVAL) return
        prefs.edit().putLong("last_check", now).apply()

        Thread {
            try {
                val release = loadLatestRelease()
                val tag = release.optString("tag_name")
                val latestCode = tag.removePrefix(PREFIX).toIntOrNull() ?: 0
                val info = context.packageManager.getPackageInfo(context.packageName, 0)
                @Suppress("DEPRECATION")
                val currentCode = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else info.versionCode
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

                if (latestCode > currentCode && !apkUrl.isNullOrBlank()) {
                    val notes = release.optString("body").take(1000)
                    prefs.edit()
                        .putInt("mandatory_version", latestCode)
                        .putString("mandatory_url", apkUrl)
                        .putString("mandatory_tag", tag)
                        .putString("mandatory_notes", notes)
                        .apply()
                    showMandatoryUpdate(context, latestCode, currentCode, apkUrl, tag, notes)
                } else {
                    if (latestCode <= currentCode) {
                        prefs.edit().remove("mandatory_version").remove("mandatory_url")
                            .remove("mandatory_tag").remove("mandatory_notes").apply()
                    }
                    if (manual) {
                        val activity = context as? android.app.Activity
                        activity?.runOnUiThread {
                            val host = activity ?: return@runOnUiThread
                            if (host.isFinishing || host.isDestroyed) return@runOnUiThread
                            val message = when {
                                latestCode == 0 -> "Не удалось определить номер последней версии. Попробуй позже."
                                apkUrl.isNullOrBlank() -> "Релиз найден, но APK-файл пока не опубликован."
                                latestCode > currentCode -> "Обновление найдено, но ссылка на APK недоступна."
                                else -> "Установлена версия 1.0." + currentCode + ".\\nПоследняя версия: 1.0." + latestCode + ".\\n\\nУ тебя установлена последняя версия."
                            }
                            AlertDialog.Builder(host).setTitle("Проверка обновлений").setMessage(message)
                                .setPositiveButton("ОК", null).show()
                        }
                    }
                }
            } catch (e: Exception) {
                if (manual) {
                    val activity = context as? android.app.Activity
                    activity?.runOnUiThread {
                        val host = activity ?: return@runOnUiThread
                        if (host.isFinishing || host.isDestroyed) return@runOnUiThread
                        AlertDialog.Builder(host)
                            .setTitle("Не удалось проверить обновления")
                            .setMessage("Ошибка связи с GitHub: " + (e.message ?: "неизвестная ошибка") + "\n\nПроверь интернет и попробуй ещё раз.")
                            .setPositiveButton("ОК", null).show()
                    }
                }
            }
        }.start()
    }

    private fun showMandatoryUpdate(context: Context, latestCode: Int, currentCode: Int, apkUrl: String, tag: String, notes: String) {
        val activity = context as? android.app.Activity ?: return
        activity.runOnUiThread {
            if (activity.isFinishing || activity.isDestroyed || mandatoryDialog?.isShowing == true || lastPromptedVersion == latestCode) return@runOnUiThread
            lastPromptedVersion = latestCode
            val dialog = AlertDialog.Builder(activity)
                .setTitle("🚨 Критическое обновление")
                .setMessage(
                    "Для School Widget доступно важное обновление.\\n\\n" +
                    "Доступна версия 1.0.$latestCode (установлена 1.0.$currentCode).\\n\\n" +
                    notes.ifBlank { "Обновление содержит важные исправления." } +
                    "\\n\\nТы можешь обновиться сейчас или продолжить пользоваться текущей версией."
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

    private fun showPendingMandatoryUpdate(context: Context, currentCode: Int): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val required = prefs.getInt("mandatory_version", 0)
        if (required <= currentCode) {
            if (required != 0) prefs.edit().remove("mandatory_version").remove("mandatory_url")
                .remove("mandatory_tag").remove("mandatory_notes").apply()
            return false
        }
        val url = prefs.getString("mandatory_url", null) ?: return false
        val tag = prefs.getString("mandatory_tag", "schoolwidget-v1.0.$required") ?: "schoolwidget-v1.0.$required"
        val notes = prefs.getString("mandatory_notes", "") ?: ""
        showMandatoryUpdate(context, required, currentCode, url, tag, notes)
        return false
    }

    private fun loadLatestRelease(): JSONObject {
        try {
            val latest = requestJson("$API/releases/latest")
            if (isValidRelease(latest)) return latest
        } catch (_: Exception) { }

        val list = JSONArray(requestJsonText("$API/releases?per_page=30"))
        var best: JSONObject? = null
        var bestCode = -1
        for (i in 0 until list.length()) {
            val item = list.getJSONObject(i)
            val code = item.optString("tag_name").removePrefix(PREFIX).toIntOrNull() ?: continue
            if (isValidRelease(item) && code > bestCode) {
                best = item
                bestCode = code
            }
        }
        return best ?: throw IllegalStateException("GitHub не вернул опубликованный стабильный релиз")
    }

    private fun isValidRelease(release: JSONObject): Boolean {
        return release.optString("tag_name").startsWith(PREFIX) &&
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
                .setDescription("Скачивание стабильного обновления")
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
