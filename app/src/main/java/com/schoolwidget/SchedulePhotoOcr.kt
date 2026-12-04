package com.schoolwidget

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.text.Html
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Offline Russian timetable OCR. The language model is downloaded once and the
 * selected photo itself is processed locally on the device.
 */
object SchedulePhotoOcr {
    private data class Word(val text: String, val x: Int, val y: Int, val height: Int)

    private val dayNames = mapOf(
        "пн" to 1, "понедельник" to 1,
        "вт" to 2, "вторник" to 2,
        "ср" to 3, "среда" to 3, "среду" to 3,
        "чт" to 4, "четверг" to 4,
        "пт" to 5, "пятница" to 5, "пятницу" to 5,
        "сб" to 6, "суббота" to 6, "субботу" to 6,
        "вс" to 7, "воскресенье" to 7
    )
    private val timeRange = Regex("(?<!\\d)([01]?\\d|2[0-3])[:.]([0-5]\\d)\\s*[-–—]\\s*([01]?\\d|2[0-3])[:.]([0-5]\\d)(?!\\d)")

    fun recognize(context: Context, uri: Uri): MutableMap<Int, MutableList<Lesson>> {
        AppLog.write(context, "PHOTO_LOCAL", "Local Russian OCR started")
        val root = File(context.filesDir, "schoolwidget_ocr")
        val tessdata = File(root, "tessdata")
        if (!tessdata.exists()) tessdata.mkdirs()
        val model = File(tessdata, "rus.traineddata")
        if (!model.exists() || model.length() < 1_000_000L) {
            AppLog.write(context, "PHOTO_LOCAL", "Russian OCR model download required")
            downloadModel(model)
        } else {
            AppLog.write(context, "PHOTO_LOCAL", "Russian OCR model already cached")
        }

        // Gallery providers may expose content URIs that need descriptor-based reading.
        val imageBytes = readPhotoBytes(context, uri)
        val bitmap = BitmapFactory.decodeByteArray(imageBytes, 0, imageBytes.size)
            ?: throw IllegalArgumentException("Не удалось декодировать фотографию для локального распознавания")
        val api = TessBaseAPI()
        try {
            if (!api.init(root.absolutePath, "rus")) {
                throw IllegalStateException("Не удалось запустить распознавание русского текста")
            }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            api.setImage(bitmap)
            val hocr = api.getHOCRText(0) ?: ""
            val plain = api.getUTF8Text() ?: ""
            val parsed = parseHocr(hocr).ifEmpty { parsePlain(plain) }
            AppLog.write(context, "PHOTO_LOCAL", "Tesseract completed; lessons=${parsed.values.sumOf { it.size }}; image=${bitmap.width}x${bitmap.height}")
            return parsed
        } finally {
            api.recycle()
            bitmap.recycle()
        }
    }

    private fun readPhotoBytes(context: Context, uri: Uri): ByteArray {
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

        throw IllegalArgumentException("Галерея не передала доступ к фотографии для локального распознавания")
    }

    private fun downloadModel(destination: File) {
        val url = URL("https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/rus.traineddata")
        val connection = (url.openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 45000
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("Не удалось загрузить языковую модель распознавания")
            }
            val temporary = File(destination.parentFile, "rus.traineddata.tmp")
            connection.inputStream.use { input -> temporary.outputStream().use { output -> input.copyTo(output) } }
            if (temporary.length() < 1_000_000L) {
                temporary.delete()
                throw IllegalStateException("Языковая модель загрузилась не полностью")
            }
            if (!temporary.renameTo(destination)) {
                destination.writeBytes(temporary.readBytes())
                temporary.delete()
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun parseHocr(hocr: String): MutableMap<Int, MutableList<Lesson>> {
        val words = mutableListOf<Word>()
        val spanRegex = Regex("<span\\b([^>]*)>(.*?)</span>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        val bboxRegex = Regex("bbox\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)\\s+(\\d+)")
        for (match in spanRegex.findAll(hocr)) {
            val attrs = match.groupValues[1]
            if (!attrs.contains("ocrx_word")) continue
            val box = bboxRegex.find(attrs)?.groupValues ?: continue
            val x1 = box[1].toInt()
            val y1 = box[2].toInt()
            val x2 = box[3].toInt()
            val y2 = box[4].toInt()
            val raw = Html.fromHtml(match.groupValues[2]).toString()
                .trim().replace(Regex("\\s+"), " ")
            if (raw.isNotBlank()) words.add(Word(raw, (x1 + x2) / 2, (y1 + y2) / 2, (y2 - y1).coerceAtLeast(1)))
        }
        if (words.isEmpty()) return mutableMapOf()

        val medianHeight = words.map { it.height }.sorted()[words.size / 2].coerceAtLeast(8)
        val rows = mutableListOf<MutableList<Word>>()
        for (word in words.sortedBy { it.y }) {
            val row = rows.lastOrNull()
            if (row == null || kotlin.math.abs(row.map { it.y }.average().toInt() - word.y) > medianHeight * 0.75) {
                rows.add(mutableListOf(word))
            } else row.add(word)
        }

        val headerWords = rows.flatten().mapNotNull { word ->
            dayNumber(word.text)?.let { it to word }
        }
        val columns = headerWords.groupBy({ it.first }, { it.second })
            .mapValues { (_, found) -> found.map { it.x }.average().toInt() }
        if (columns.size >= 2 && (columns.values.maxOrNull()!! - columns.values.minOrNull()!!) > medianHeight * 3) {
            val headerY = headerWords.map { it.second.y }.average().toInt()
            val result = (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
            for (row in rows) {
                if (row.map { it.y }.average().toInt() <= headerY + medianHeight) continue
                val firstDayColumn = columns.values.minOrNull() ?: 0
                val timeInLeftColumn = timeRange.find(
                    row.filter { it.x < firstDayColumn - medianHeight }.joinToString(" ") { it.text }
                )
                for ((day, x) in columns) {
                    val cell = row.filter { word ->
                        val nearest = columns.minByOrNull { kotlin.math.abs(it.value - word.x) }?.key
                        nearest == day && dayNumber(word.text) == null
                    }.sortedBy { it.x }
                    var lesson = lessonFromCell(cell.joinToString(" ") { it.text })
                    if (lesson != null && lesson.start.isBlank() && timeInLeftColumn != null) {
                        lesson = lesson.copy(
                            start = normalizeTime(timeInLeftColumn.groupValues[1], timeInLeftColumn.groupValues[2]),
                            end = normalizeTime(timeInLeftColumn.groupValues[3], timeInLeftColumn.groupValues[4])
                        )
                    }
                    if (lesson != null) result[day]?.add(lesson)
                }
            }
            return result.filterValues { it.isNotEmpty() }.mapValues { it.value.distinctBy { lesson -> lesson.subject.lowercase(Locale.ROOT) + lesson.start }.toMutableList() }.toMutableMap()
        }

        // Alternative layout: weekdays are labels down the left side,
        // while lesson cells run horizontally across each weekday row.
        val horizontalDays = rows.flatten().mapNotNull { word ->
            dayNumber(word.text)?.let { it to word }
        }
        val distinctHorizontalDays = horizontalDays
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, found) -> found.minByOrNull { it.x }!! }
        val dayLabelsAreVertical = distinctHorizontalDays.size >= 3 &&
            (distinctHorizontalDays.values.maxOf { it.y } - distinctHorizontalDays.values.minOf { it.y }) > medianHeight * 5 &&
            distinctHorizontalDays.values.maxOf { it.x } - distinctHorizontalDays.values.minOf { it.x } < medianHeight * 4

        if (dayLabelsAreVertical) {
            val orderedDays = distinctHorizontalDays.entries.sortedBy { it.value.y }
            val leftDayX = orderedDays.map { it.value.x }.average().toInt()
            val result = mutableMapOf<Int, MutableList<Lesson>>()
            for ((index, entry) in orderedDays.withIndex()) {
                val day = entry.key
                val centerY = entry.value.y
                val top = if (index == 0) Int.MIN_VALUE else
                    (orderedDays[index - 1].value.y + centerY) / 2
                val bottom = if (index == orderedDays.lastIndex) Int.MAX_VALUE else
                    (centerY + orderedDays[index + 1].value.y) / 2

                val rowWords = words.filter { it.y in top..bottom && it.x > leftDayX + medianHeight * 2 }
                val sorted = rowWords.sortedBy { it.x }
                val clusters = mutableListOf<MutableList<Word>>()
                for (word in sorted) {
                    val current = clusters.lastOrNull()
                    val currentCenter = current?.map { it.x }?.average()?.toInt()
                    if (current == null || currentCenter == null ||
                        word.x - currentCenter > medianHeight * 3.5) {
                        clusters.add(mutableListOf(word))
                    } else {
                        current.add(word)
                    }
                }

                val lessons = clusters.mapNotNull { cluster ->
                    val text = cluster.sortedWith(compareBy<Word> { it.y }.thenBy { it.x })
                        .joinToString(" ") { it.text }
                    lessonFromCell(text)
                }.distinctBy { it.subject.lowercase(Locale.ROOT) }
                if (lessons.isNotEmpty()) result[day] = lessons.toMutableList()
            }
            if (result.isNotEmpty()) return result
        }

        return parsePlain(wordsToLines(rows))
    }

    private fun wordsToLines(rows: List<List<Word>>): String =
        rows.joinToString("\n") { row -> row.sortedBy { it.x }.joinToString(" ") { it.text } }

    private fun parsePlain(text: String): MutableMap<Int, MutableList<Lesson>> {
        val result = (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
        var activeDay: Int? = null
        for (line in text.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val tokens = trimmed.split(Regex("\\s+"))
            val dayTokenIndex = tokens.indexOfFirst { dayNumber(it) != null }
            if (dayTokenIndex >= 0) {
                val foundDay = dayNumber(tokens[dayTokenIndex])
                activeDay = foundDay
                val rest = tokens.filterIndexed { index, _ -> index != dayTokenIndex }.joinToString(" ")
                if (foundDay != null) lessonFromCell(rest)?.let { result[foundDay]?.add(it) }
            } else if (activeDay != null) {
                val currentDay = activeDay
                lessonFromCell(trimmed)?.let { result[currentDay]?.add(it) }
            }
        }
        return result.filterValues { it.isNotEmpty() }.toMutableMap()
    }

    private fun lessonFromCell(raw: String): Lesson? {
        var value = raw.replace(Regex("[|¦]"), " ").replace(Regex("\\s+"), " ").trim()
        if (value.isBlank()) return null
        val time = timeRange.find(value)
        val start = time?.let { normalizeTime(it.groupValues[1], it.groupValues[2]) } ?: ""
        val end = time?.let { normalizeTime(it.groupValues[3], it.groupValues[4]) } ?: ""
        if (time != null) value = value.removeRange(time.range)
        value = value.replace(Regex("^\\d{1,2}[.)]?\\s*"), "")
            .replace(Regex("\\b(каб\\.?|ауд\\.?|кабинет)\\s*\\d+\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+"), " ").trim(' ', '-', '–', '—', ':', '.')
        if (value.length < 2 || value.all { it.isDigit() }) return null
        return Lesson(value, start, end)
    }

    private fun normalizeTime(hour: String, minute: String) =
        hour.padStart(2, '0') + ":" + minute

    private fun dayNumber(raw: String): Int? {
        val normalized = raw.lowercase(Locale.ROOT).replace(Regex("[^а-яё]"), "")
        return dayNames[normalized]
    }
}
