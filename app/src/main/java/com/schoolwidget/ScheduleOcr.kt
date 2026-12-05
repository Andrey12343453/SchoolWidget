package com.schoolwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

object ScheduleOcr {
    private const val MODEL_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/87416418657359cb625c412a48b6e1d6d41c29bd/rus.traineddata"
    private const val EXPECTED_GIT_BLOB_SHA1 = "b146cb2263acbc6383f8e92ea0ce759537687bb8"
    private const val MAX_MODEL_BYTES = 8 * 1024 * 1024

    fun recognize(context: Context, uri: Uri): String {
        val bitmap = loadBitmap(context, uri)
        val dataRoot = File(context.filesDir, "tesseract")
        val tessdata = File(dataRoot, "tessdata")
        if (!tessdata.exists() && !tessdata.mkdirs()) {
            bitmap.recycle()
            throw IllegalStateException("Не удалось подготовить папку распознавания")
        }

        val model = File(tessdata, "rus.traineddata")
        try {
            if (!model.exists() || !hasExpectedGitHash(model.readBytes())) {
                model.delete()
                val bytes = downloadModel()
                model.writeBytes(bytes)
            }

            val api = TessBaseAPI()
            try {
                if (!api.init(dataRoot.absolutePath, "rus")) {
                    throw IllegalStateException("Не удалось запустить русский OCR")
                }
                api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                api.setImage(bitmap)
                val text = api.getUTF8Text().orEmpty().trim()
                api.clear()
                if (text.isBlank()) throw IllegalStateException("На фото не найден читаемый текст")
                return text
            } finally {
                api.recycle()
            }
        } finally {
            bitmap.recycle()
        }
    }

    private fun downloadModel(): ByteArray {
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            requestMethod = "GET"
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("Не удалось загрузить русский языковой модуль")
            }
            val output = ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(16 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_MODEL_BYTES) throw IllegalStateException("Размер языкового модуля превышает допустимый")
                    output.write(buffer, 0, count)
                }
            }
            val bytes = output.toByteArray()
            if (bytes.size < 1024 * 1024 || !hasExpectedGitHash(bytes)) {
                throw IllegalStateException("Проверка целостности языкового модуля не пройдена")
            }
            return bytes
        } finally {
            connection.disconnect()
        }
    }

    private fun hasExpectedGitHash(bytes: ByteArray): Boolean {
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(("blob " + bytes.size + "\u0000").toByteArray(Charsets.UTF_8))
        val hash = digest.digest(bytes).joinToString("") { "%02x".format(it) }
        return hash == EXPECTED_GIT_BLOB_SHA1
    }

    private fun loadBitmap(context: Context, uri: Uri): Bitmap {
        // Providers such as Google Photos, Samsung Gallery and Telegram may expose
        // different content:// streams. Copy the selected image once into our cache
        // and decode that local file instead of reopening the provider URI several times.
        val sourceFile = File.createTempFile("schedule-ocr-", ".image", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IllegalArgumentException("Android не предоставил доступ к выбранному фото")

            input.use { source ->
                FileOutputStream(sourceFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var total = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > 40L * 1024L * 1024L) {
                            throw IllegalArgumentException("Фото слишком большое. Выбери изображение размером до 40 МБ.")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }

            if (sourceFile.length() == 0L) {
                throw IllegalArgumentException("Выбранный файл пустой")
            }

            // decodeFile returns null in bounds-only mode by design. We intentionally
            // ignore that return value and validate the dimensions populated in Options.
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Выбранный файл не является поддерживаемым изображением")
            }

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sample > 2600) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            val bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, options)
                ?: throw IllegalArgumentException("Не удалось декодировать фото. Попробуй JPG или PNG.")

            val orientation = try {
                ExifInterface(sourceFile.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            }
            if (matrix.isIdentity) return bitmap

            return try {
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                    if (it !== bitmap) bitmap.recycle()
                }
            } catch (e: Exception) {
                bitmap.recycle()
                throw e
            }
        } finally {
            sourceFile.delete()
        }
    }
}
