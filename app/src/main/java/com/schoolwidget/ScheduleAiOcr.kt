package com.schoolwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * Sends a resized timetable image to the project's Cloudflare Workers AI endpoint.
 * The Worker does not persist uploaded images.
 */
object ScheduleAiOcr {
    private const val ENDPOINT = "https://schoolwidget-ai-recognizer.barysnikov4321.workers.dev/recognize"
    private const val MAX_IMAGE_SIDE = 1800
    private const val JPEG_QUALITY = 82

    fun recognize(context: Context, uri: Uri): MutableMap<Int, MutableList<Lesson>> {
        AppLog.write(context, "PHOTO_AI", "Preparing selected image")
        val imageBytes = readAndResize(context, uri)
        AppLog.write(context, "PHOTO_AI", "Image prepared: ${imageBytes.size} bytes")
        val encoded = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
        val payload = JSONObject()
            .put("image", "data:image/jpeg;base64,$encoded")
            .put("mimeType", "image/jpeg")
        val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 70000
            doOutput = true
            useCaches = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            AppLog.write(context, "PHOTO_AI", "Sending image to recognition service; request size=${payload.toString().toByteArray(Charsets.UTF_8).size} bytes")
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            AppLog.write(context, "PHOTO_AI", "Recognition service responded with HTTP $status")
            val body = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (status !in 200..299) {
                val message = try { JSONObject(body).optString("error") } catch (_: Exception) { "" }
                val error = IllegalStateException(message.ifBlank { "Сервис ИИ временно недоступен (HTTP $status)." })
                AppLog.writeError(context, "PHOTO_AI", "Recognition service returned an error", error)
                throw error
            }
            val parsed = parseResponse(JSONObject(body))
            AppLog.write(context, "PHOTO_AI", "Parsed ${parsed.values.sumOf { it.size }} lessons from AI response")
            return parsed
        } catch (error: Exception) {
            AppLog.writeError(context, "PHOTO_AI", "AI request failed", error)
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun readAndResize(context: Context, uri: Uri): ByteArray {
        // Gallery apps may return provider URIs that do not work with openInputStream().
        // Read through the available Android descriptor APIs as fallbacks.
        val imageData = readImageBytes(context, uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(imageData, 0, imageData.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Не удалось прочитать изображение. Выбери обычное фото JPG или PNG.")
        }
        var sample = 1
        while (bounds.outWidth / sample > MAX_IMAGE_SIDE * 2 ||
            bounds.outHeight / sample > MAX_IMAGE_SIDE * 2) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(
            imageData, 0, imageData.size,
            BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: throw IllegalArgumentException("Не удалось декодировать фотографию. Попробуй выбрать другое фото.")
        val scale = minOf(1f, MAX_IMAGE_SIDE.toFloat() / maxOf(bitmap.width, bitmap.height))
        val resized = if (scale < 1f) Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1),
            (bitmap.height * scale).toInt().coerceAtLeast(1),
            true
        ) else bitmap
        try {
            val output = ByteArrayOutputStream()
            if (!resized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)) {
                throw IllegalStateException("Не удалось подготовить фотографию")
            }
            return output.toByteArray()
        } finally {
            if (resized !== bitmap) resized.recycle()
            bitmap.recycle()
        }
    }

    private fun readImageBytes(context: Context, uri: Uri): ByteArray {
        val resolver = context.contentResolver
        try {
            resolver.openInputStream(uri)?.use { return it.readBytes() }
        } catch (_: Exception) { }

        try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                descriptor.createInputStream().use { return it.readBytes() }
            }
        } catch (_: Exception) { }

        try {
            resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                java.io.FileInputStream(descriptor.fileDescriptor).use { return it.readBytes() }
            }
        } catch (_: Exception) { }

        throw IllegalArgumentException("Галерея не передала доступ к фотографии. Попробуй выбрать её ещё раз.")
    }

    private fun parseResponse(root: JSONObject): MutableMap<Int, MutableList<Lesson>> {
        if (!root.optBoolean("ok", false)) {
            throw IllegalStateException(root.optString("error").ifBlank { "ИИ не смог распознать расписание." })
        }
        val result = mutableMapOf<Int, MutableList<Lesson>>()
        val days = root.optJSONArray("days") ?: return result
        for (i in 0 until days.length()) {
            val dayObject = days.optJSONObject(i) ?: continue
            val day = dayObject.optInt("day", 0)
            if (day !in 1..7) continue
            val lessons = dayObject.optJSONArray("lessons") ?: continue
            val dayLessons = result.getOrPut(day) { mutableListOf() }
            for (j in 0 until lessons.length()) {
                val item = lessons.optJSONObject(j) ?: continue
                val subject = item.optString("subject").trim()
                if (subject.length < 2) continue
                var start = item.optString("start").trim()
                var end = item.optString("end").trim()
                val validTime = Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")
                if (!validTime.matches(start) || !validTime.matches(end) || start >= end) {
                    start = ""
                    end = ""
                }
                if (dayLessons.none { it.subject.equals(subject, true) && it.start == start && it.end == end }) {
                    dayLessons.add(Lesson(subject, start, end))
                }
            }
        }
        return result.filterValues { it.isNotEmpty() }.mapValues { it.value }.toMutableMap()
    }
}
