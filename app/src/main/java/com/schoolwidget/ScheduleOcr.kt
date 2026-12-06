package com.schoolwidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

data class OcrWord(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val confidence: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val height: Int get() = (bottom - top).coerceAtLeast(1)
}

data class OcrPage(
    val text: String,
    val words: List<OcrWord>,
    val confidence: Int,
    val imageWidth: Int,
    val imageHeight: Int,
    val cellTexts: Map<Int, List<String>> = emptyMap()
)

object ScheduleOcr {
    private const val MODEL_URL = "https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/e12c65a915945e4c28e237a9b52bc4a8f39a0cec/rus.traineddata"
    private const val EXPECTED_GIT_BLOB_SHA1 = "702e3c43c863cf3325002c9d2cc38045e01314a9"
    private const val MAX_MODEL_BYTES = 20 * 1024 * 1024
    private const val MAX_IMAGE_BYTES = 40L * 1024L * 1024L
    private const val MAX_IMAGE_SIDE = 1800

    /**
     * Runs several local OCR passes and chooses the result that best resembles
     * the requested document. Images are never uploaded.
     */
    fun recognize(context: Context, uri: Uri): OcrPage {
        val bitmap = loadBitmap(context, uri)
        val adaptive = try {
            createAdaptiveThreshold(bitmap)
        } catch (_: Exception) {
            null
        }
        val dataRoot = File(context.filesDir, "tesseract")
        val tessdata = File(dataRoot, "tessdata")
        if (!tessdata.exists() && !tessdata.mkdirs()) {
            bitmap.recycle()
            adaptive?.recycle()
            throw IllegalStateException("Не удалось подготовить папку распознавания")
        }

        val model = File(tessdata, "rus.traineddata")
        try {
            if (!model.exists() || !hasExpectedGitHash(model.readBytes())) {
                model.delete()
                model.writeBytes(downloadModel())
            }

            val api = TessBaseAPI()
            try {
                if (!api.init(dataRoot.absolutePath, "rus")) {
                    throw IllegalStateException("Не удалось запустить русский OCR")
                }
                // Timetables are not ordinary prose: preserve the spaces separating
                // columns and use a stable DPI hint for photographed paper.
                api.setVariable("preserve_interword_spaces", "1")
                api.setVariable("user_defined_dpi", "300")

                var best: OcrPage? = null
                var bestScore = Int.MIN_VALUE

                fun attempt(
                    image: Bitmap,
                    mode: Int,
                    coordinateScale: Float = 1f,
                    rotationDegrees: Float = 0f
                ) {
                    try {
                        api.setPageSegMode(mode)
                        api.setImage(image)
                        val text = api.getUTF8Text().orEmpty().trim()
                        val confidence = try { api.meanConfidence() } catch (_: Exception) { 0 }
                        if (text.isNotBlank()) {
                            // Convert every word rectangle to the original, upright photo
                            // coordinate system before a layout parser sees it.
                            val words = readWords(api).map { word ->
                                val l = (word.left / coordinateScale).toInt()
                                val t = (word.top / coordinateScale).toInt()
                                val r = (word.right / coordinateScale).toInt()
                                val b = (word.bottom / coordinateScale).toInt()
                                when (rotationDegrees.toInt()) {
                                    90 -> word.copy(
                                        left = t.coerceIn(0, bitmap.width - 1),
                                        top = (bitmap.height - b).coerceIn(0, bitmap.height - 1),
                                        right = b.coerceIn(1, bitmap.width),
                                        bottom = (bitmap.height - l).coerceIn(1, bitmap.height)
                                    )
                                    270 -> word.copy(
                                        left = (bitmap.width - b).coerceIn(0, bitmap.width - 1),
                                        top = l.coerceIn(0, bitmap.height - 1),
                                        right = (bitmap.width - t).coerceIn(1, bitmap.width),
                                        bottom = r.coerceIn(1, bitmap.height)
                                    )
                                    else -> word.copy(
                                        left = l.coerceIn(0, bitmap.width - 1),
                                        top = t.coerceIn(0, bitmap.height - 1),
                                        right = r.coerceIn(1, bitmap.width),
                                        bottom = b.coerceIn(1, bitmap.height)
                                    )
                                }
                            }.map { word ->
                                word.copy(
                                    right = word.right.coerceAtLeast(word.left + 1).coerceAtMost(bitmap.width),
                                    bottom = word.bottom.coerceAtLeast(word.top + 1).coerceAtMost(bitmap.height)
                                )
                            }
                            val page = OcrPage(text, words, confidence, bitmap.width, bitmap.height)
                            val score = score(page)
                            if (score > bestScore) {
                                best = page
                                bestScore = score
                            }
                        }
                    } catch (_: Exception) {
                        // One segmentation mode failing must not cancel the other passes.
                    } finally {
                        try { api.clear() } catch (_: Exception) {}
                    }
                }

                val auto = TessBaseAPI.PageSegMode.PSM_AUTO
                val sparse = TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                val column = TessBaseAPI.PageSegMode.PSM_SINGLE_COLUMN
                val block = TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK

                attempt(bitmap, auto)
                attempt(bitmap, sparse)
                attempt(bitmap, column)
                attempt(bitmap, block)
                if (adaptive != null) {
                    attempt(adaptive, auto)
                    attempt(adaptive, sparse)
                    attempt(adaptive, block)
                }

                // Narrow phone crops often contain small timetable print. Upscaling
                // gives Tesseract more pixels per Cyrillic character. Keep word
                // rectangles mapped back to the original photo coordinates.
                if (maxOf(bitmap.width, bitmap.height) < 1200) {
                    val enlarged = try {
                        Bitmap.createScaledBitmap(bitmap, bitmap.width * 2, bitmap.height * 2, true)
                    } catch (_: Exception) { null }
                    if (enlarged != null) {
                        try {
                            attempt(enlarged, auto, 2f)
                            attempt(enlarged, sparse, 2f)
                            attempt(enlarged, block, 2f)
                        } finally {
                            if (enlarged !== bitmap) enlarged.recycle()
                        }
                    }
                    if (adaptive != null) {
                        val enlargedAdaptive = try {
                            Bitmap.createScaledBitmap(adaptive, adaptive.width * 2, adaptive.height * 2, true)
                        } catch (_: Exception) { null }
                        if (enlargedAdaptive != null) {
                            try {
                                attempt(enlargedAdaptive, auto, 2f)
                                attempt(enlargedAdaptive, sparse, 2f)
                            } finally {
                                if (enlargedAdaptive !== adaptive) enlargedAdaptive.recycle()
                            }
                        }
                    }
                }

                // Try rotated copies only when the straight-page passes do not
                // contain enough timetable structure. This avoids needless delay
                // on the common upright-photo case.
                val current = best
                if (current == null || !isGoodEnough(current)) {
                    for (degrees in listOf(90f, 270f)) {
                        val rotated = rotateBitmap(bitmap, degrees)
                        try {
                            attempt(rotated, auto, rotationDegrees = degrees)
                            attempt(rotated, sparse, rotationDegrees = degrees)
                        } finally {
                            if (rotated !== bitmap) rotated.recycle()
                        }
                        if (adaptive != null) {
                            val rotatedAdaptive = rotateBitmap(adaptive, degrees)
                            try {
                                attempt(rotatedAdaptive, auto, rotationDegrees = degrees)
                            } finally {
                                if (rotatedAdaptive !== adaptive) rotatedAdaptive.recycle()
                            }
                        }
                    }
                }

                var selected = best ?: throw IllegalStateException("На фото не найден читаемый текст. Попробуй сделать снимок ближе и ровнее.")
                // Some schools print weekday names vertically in the narrow left
                // column. Read that strip separately after rotating it; do not rotate
                // the entire timetable and lose the horizontal subject rows.
                if (selected.imageWidth == bitmap.width && selected.imageHeight == bitmap.height) {
                    val directDayCount = selected.words.count { word ->
                        val label = word.text.lowercase(Locale.ROOT).replace('ё', 'е')
                            .filter { it.isLetter() }
                        label in setOf(
                            "пн", "вт", "ср", "чт", "пт", "сб", "вс",
                            "понедельник", "вторник", "среда", "четверг",
                            "пятница", "суббота", "воскресенье"
                        )
                    }
                    if (directDayCount < 3) {
                        val verticalDays = extractVerticalDayWords(api, bitmap)
                        if (verticalDays.isNotEmpty()) {
                            selected = selected.copy(words = selected.words + verticalDays)
                        }
                    }

                    var cellTexts: Map<Int, List<String>> = emptyMap()
                    if (!ScheduleTextParser.hasHorizontalPeriodHeader(selected) &&
                        ScheduleTextParser.parseSingleGroupTable(selected).size >= 3
                    ) {
                        val detectedRows = detectHorizontalGridDayWords(bitmap)
                        val weekdayRows = detectedRows.first
                        val columnHeaders = detectVerticalGridHeaderWords(bitmap, detectedRows.second)
                        if (columnHeaders.size >= 6 && weekdayRows.size == 5 && detectedRows.second.size == 6) {
                            val cleanedWords = selected.words.filterNot { word ->
                                if (word.centerX >= bitmap.width * 0.24f) return@filterNot false
                                val token = word.text.lowercase(Locale.ROOT)
                                    .replace('ё', 'е').filter { it.isLetter() }
                                token in setOf(
                                    "пн", "вт", "ср", "чт", "пт", "сб", "вс",
                                    "понедельник", "вторник", "среда", "четверг",
                                    "пятница", "суббота", "воскресенье"
                                )
                            }
                            selected = selected.copy(
                                words = cleanedWords + columnHeaders + weekdayRows
                            )
                            // The full-page pass provides context; this second
                            // pass reads exact geometrical cells to recover tiny
                            // abbreviations that disappeared in the row OCR.
                            cellTexts = recognizeDayRowCells(api, bitmap, selected)
                        }
                    }
                    selected = selected.copy(cellTexts = cellTexts)
                }
                return selected
            } finally {
                api.recycle()
            }
        } finally {
            adaptive?.recycle()
            bitmap.recycle()
        }
    }

    private fun hasSubjectInk(
        source: Bitmap, left: Int, top: Int, right: Int, bottom: Int
    ): Boolean {
        val l = (left + 4).coerceIn(0, source.width - 1)
        val r = (right - 4).coerceIn(l + 1, source.width)
        val t = (top + 3).coerceIn(0, source.height - 1)
        // Subjects occupy the upper portion of a school cell; the lower part
        // usually contains small teacher/room captions and grid texture.
        val b = (top + (bottom - top) * 0.72f).toInt().coerceIn(t + 1, source.height)
        val width = r - l
        val height = b - t
        val pixels = IntArray(width * height)
        source.getPixels(pixels, 0, width, l, t, width, height)
        var strongInk = 0
        var softInk = 0
        for (pixel in pixels) {
            val luminance = (Color.red(pixel) * 299 + Color.green(pixel) * 587 +
                Color.blue(pixel) * 114) / 1000
            if (luminance < 100) strongInk++
            if (luminance < 140) softInk++
        }
        val area = pixels.size.toFloat().coerceAtLeast(1f)
        // Strong dark pixels reject blank striped cells. The secondary test
        // keeps faint print supported, but still requires some genuinely dark ink.
        return strongInk >= maxOf(14, (area * 0.025f).toInt()) ||
            (strongInk >= maxOf(3, (area * 0.003f).toInt()) &&
                softInk >= (area * 0.045f).toInt())
    }

    private fun recognizeDayRowCells(
        api: TessBaseAPI,
        source: Bitmap,
        page: OcrPage
    ): Map<Int, List<String>> {
        val regions = ScheduleTextParser.detectDayRowGridCells(page)
        if (regions.isEmpty()) return emptyMap()

        val results = mutableMapOf<Int, MutableList<Pair<Int, String>>>()
        for (region in regions) {
            val width = (region.right - region.left).coerceAtLeast(1)
            val height = (region.bottom - region.top).coerceAtLeast(1)
            if (width < 10 || height < 12) continue
            if (!hasSubjectInk(source, region.left, region.top, region.right, region.bottom)) continue

            val insetX = 4.coerceAtMost((width - 1) / 2)
            val cellLeft = (region.left + insetX).coerceIn(0, source.width - 1)
            val cropWidth = (width - insetX * 2).coerceAtLeast(1)
            val cropTop = (region.top + 3).coerceIn(0, source.height - 1)

            var crop: Bitmap? = null
            var scaled: Bitmap? = null
            var scaledShort: Bitmap? = null
            var threshold: Bitmap? = null
            var scaledThreshold: Bitmap? = null
            var scaledThresholdShort: Bitmap? = null
            try {
                val subjectHeight = ((height * 0.80f).toInt() - 3)
                    .coerceIn(12, (source.height - cropTop).coerceAtLeast(12))
                crop = Bitmap.createBitmap(source, cellLeft, cropTop, cropWidth, subjectHeight)
                val scale = when {
                    cropWidth < 50 || subjectHeight < 55 -> 6
                    cropWidth < 85 || subjectHeight < 95 -> 5
                    else -> 4
                }
                val outWidth = (cropWidth * scale).coerceAtMost(900)
                val outHeight = (subjectHeight * scale).coerceAtMost(1200)
                scaled = Bitmap.createScaledBitmap(crop, outWidth, outHeight, true)
                val shortHeight = (outHeight * 0.82f).toInt().coerceIn(12, outHeight)
                scaledShort = Bitmap.createBitmap(scaled, 0, 0, outWidth, shortHeight)

                // A second version removes uneven paper lighting and faint borders.
                // Keep both: thresholding sometimes helps, but can also damage
                // thin Cyrillic strokes on low-resolution phone photos.
                threshold = try { createAdaptiveThreshold(crop) } catch (_: Exception) { null }
                if (threshold != null) {
                    scaledThreshold = Bitmap.createScaledBitmap(threshold, outWidth, outHeight, true)
                    val thresholdShortHeight = (outHeight * 0.82f).toInt().coerceIn(12, outHeight)
                    scaledThresholdShort = Bitmap.createBitmap(
                        scaledThreshold, 0, 0, outWidth, thresholdShortHeight
                    )
                }

                data class CellCandidate(val text: String, val score: Int)

                fun readCell(image: Bitmap, mode: Int): CellCandidate? {
                    api.clear()
                    api.setPageSegMode(mode)
                    api.setImage(image)
                    val raw = api.getUTF8Text().orEmpty().trim()
                    if (raw.isBlank()) return null

                    val lines = raw.lines()
                        .map { it.replace(Regex("""\s+"""), " ").trim() }
                        .filter { line ->
                            line.count { it.isLetter() } >= 2 &&
                                !line.matches(Regex("""[0-9.,:/ -]+"""))
                        }
                        .take(2)
                    if (lines.isEmpty()) return null

                    val value = lines.joinToString(" ")
                        .replace(Regex("""(?i)^(?:[1-9]|1[0-6])\s*[.)]\s*"""), "")
                        .trim(' ', '|', '¦', '.', ',', ':', ';')
                    val letters = value.count { it.isLetter() }
                    if (letters < 2 || value.length > 48) return null

                    val tokens = value.split(Regex("""\s+"""))
                        .map { token -> token.filter { it.isLetter() } }
                        .filter { it.isNotEmpty() }
                    val isolatedGlyphs = tokens.count { it.length == 1 }
                    if (isolatedGlyphs >= 2) return null

                    val confidence = try { api.meanConfidence().coerceIn(0, 100) } catch (_: Exception) { 0 }
                    val compact = value.filter { it.isLetter() }
                    val isShortAbbreviation = compact.length in 2..6 && compact.all { it.isUpperCase() }
                    if (confidence < if (isShortAbbreviation) 5 else 18) return null

                    val punctuation = value.count { !it.isLetter() && !it.isWhitespace() }
                    val tooLong = (value.length - 30).coerceAtLeast(0)
                    val score = confidence * 12 + letters.coerceAtMost(20) -
                        isolatedGlyphs * 22 - punctuation * 8 - tooLong * 5
                    return CellCandidate(value, score)
                }

                val candidates = mutableListOf<CellCandidate>()
                val modes = listOf(
                    TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK,
                    TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                )
                for (mode in modes) {
                    readCell(scaledShort!!, mode)?.let { candidates.add(it) }
                    readCell(scaled!!, mode)?.let { candidates.add(it) }
                    if (scaledThresholdShort != null) {
                        readCell(scaledThresholdShort!!, mode)?.let { candidates.add(it) }
                    }
                }
                val best = candidates.maxByOrNull { it.score }
                val cleaned = best?.text
                    ?.replace(Regex("""(?i)^(?:[1-9]|1[0-6])\s*[.)]\s*"""), "")
                    ?.replace(Regex("""\s+"""), " ")
                    ?.trim()
                    .orEmpty()
                if (cleaned.count { it.isLetter() } >= 2 && cleaned.length <= 48) {
                    results.getOrPut(region.day) { mutableListOf() }
                        .add(region.column to cleaned)
                }
            } catch (_: Exception) {
                // A failed crop must not cancel the rest of the timetable.
            } finally {
                try { api.clear() } catch (_: Exception) {}
                scaledThresholdShort?.recycle()
                scaledShort?.recycle()
                if (scaledThreshold != null && scaledThreshold !== threshold) scaledThreshold.recycle()
                threshold?.recycle()
                scaled?.recycle()
                crop?.recycle()
            }
        }

        val parsed = (1..5).associateWith { day ->
            results[day].orEmpty().sortedBy { it.first }.map { it.second }
        }
        val subjectCount = parsed.values.sumOf { it.size }
        return if (subjectCount >= 8) parsed else emptyMap()
    }

    private fun readWords(api: TessBaseAPI): List<OcrWord> {
        val result = mutableListOf<OcrWord>()
        val iterator = try { api.resultIterator } catch (_: Exception) { null } ?: return result
        try {
            iterator.begin()
            do {
                val text = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    ?.trim().orEmpty()
                if (text.isNotEmpty()) {
                    val rect: Rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    if (rect.width() > 0 && rect.height() > 0) {
                        result.add(
                            OcrWord(
                                text = text,
                                left = rect.left,
                                top = rect.top,
                                right = rect.right,
                                bottom = rect.bottom,
                                confidence = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                            )
                        )
                    }
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } catch (_: Exception) {
            // Keep any words read before an iterator/provider problem.
        } finally {
            try { iterator.delete() } catch (_: Exception) {}
        }
        return result
    }

    private fun score(page: OcrPage): Int {
        val text = page.text.lowercase(Locale.ROOT).replace('ё', 'е')
        val confidence = page.confidence.coerceIn(0, 100)
        val russianWords = Regex("[а-я]{2,}").findAll(text).count()
        val dayMentions = Regex(
            """понедел|вторник|среда|среду|четверг|пятниц|суббот|воскрес|(^|\W)(пн|вт|ср|чт|пт|сб|вс)(?=\W|$)""",
            RegexOption.IGNORE_CASE
        ).findAll(text).count()

        // Evaluate both document types on every OCR pass. The button used to
        // select a one-purpose score, which could discard the other content
        // when a photo contains subjects and bell times together.
        val bells = ScheduleTextParser.parseBellScheduleSections(page.text)
        val bellCount = bells.weekdays.size + bells.saturday.size
        val bellMarkerBonus = if (ScheduleTextParser.hasBellScheduleMarkers(page.text)) 260 else 0

        val rowGrid = ScheduleTextParser.parseDayRowGrid(page)
        val columnGrid = ScheduleTextParser.parseDayColumnGrid(page)
        val gradeSchedules = ScheduleTextParser.parseGradeColumns(page)
        val college = ScheduleTextParser.parseSingleGroupTable(page)
        val generic = ScheduleTextParser.parseLessons(page.text)
        val lessonCount = maxOf(
            rowGrid.values.sumOf { it.size },
            columnGrid.values.sumOf { it.size },
            gradeSchedules.maxOfOrNull { it.lessons.values.sumOf { day -> day.size } } ?: 0,
            college.values.sumOf { it.size },
            generic.values.sumOf { it.size }
        )
        val recognizedDays = maxOf(
            rowGrid.size,
            columnGrid.size,
            gradeSchedules.maxOfOrNull { it.lessons.size } ?: 0,
            college.size,
            generic.size
        )

        val gradeTokens = countGradeHeaderWords(page)
        val gridTokens = page.words.count { word ->
            word.centerY < page.imageHeight * 0.60f &&
                word.centerX > page.imageWidth * 0.10f &&
                word.text.trim().trim('.', ':', ',').toIntOrNull() in 1..16
        }

        return confidence * 2 +
            russianWords * 2 +
            dayMentions * 35 +
            recognizedDays * 130 +
            lessonCount * 32 +
            bellMarkerBonus +
            bellCount * 95 +
            gradeTokens * 35 +
            gridTokens * 12
    }

    private fun isGoodEnough(page: OcrPage): Boolean {
        val bellSections = ScheduleTextParser.parseBellScheduleSections(page.text)
        val bellCount = bellSections.weekdays.size + bellSections.saturday.size
        val hasBells = ScheduleTextParser.hasBellScheduleMarkers(page.text) && bellCount >= 3

        val rowGrid = ScheduleTextParser.parseDayRowGrid(page)
        if (rowGrid.size >= 5 && rowGrid.values.sumOf { it.size } >= 12) return true
        val columnGrid = ScheduleTextParser.parseDayColumnGrid(page)
        if (columnGrid.size >= 4) return true
        val grades = ScheduleTextParser.parseGradeColumns(page)
        if (grades.any { it.lessons.size >= 4 }) return true
        val college = ScheduleTextParser.parseSingleGroupTable(page)
        if (college.size >= 4) return true
        val generic = ScheduleTextParser.parseLessons(page.text)
        return hasBells || generic.size >= 4
    }

    private fun countGradeHeaderWords(page: OcrPage): Int {
        return page.words.count { word ->
            word.centerY < page.imageHeight * 0.24f &&
                word.text.filter { it.isDigit() }.toIntOrNull() in 5..11
        }
    }

    private fun extractVerticalDayWords(api: TessBaseAPI, source: Bitmap): List<OcrWord> {
        val aspect = source.width.toFloat() / source.height.coerceAtLeast(1)
        val cropLeft = (source.width * if (aspect < 0.4f) 0.07f else 0.08f).toInt().coerceAtLeast(0)
        // Wide school grids have a very narrow weekday gutter immediately before
        // class 5; narrow college photos need a wider proportional crop.
        val cropRight = (source.width * if (aspect < 0.4f) 0.25f else 0.16f)
            .toInt().coerceAtMost(source.width)
        val cropTop = (source.height * 0.13f).toInt().coerceAtLeast(0)
        val cropBottom = (source.height * 0.96f).toInt().coerceAtMost(source.height)
        val cropWidth = cropRight - cropLeft
        val cropHeight = cropBottom - cropTop
        if (cropWidth < 16 || cropHeight < 120) return emptyList()

        val crop = try {
            Bitmap.createBitmap(source, cropLeft, cropTop, cropWidth, cropHeight)
        } catch (_: Exception) {
            return emptyList()
        }

        val found = mutableListOf<OcrWord>()
        try {
            for (degrees in listOf(90f, 270f)) {
                val rotated = rotateBitmap(crop, degrees)
                val scaled = try {
                    Bitmap.createScaledBitmap(rotated, rotated.width * 2, rotated.height * 2, true)
                } catch (_: Exception) {
                    rotated
                }
                val scaleFactor = if (scaled === rotated) 1f else 2f
                try {
                    for (mode in listOf(
                        TessBaseAPI.PageSegMode.PSM_AUTO,
                        TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                    )) {
                        try {
                            api.setPageSegMode(mode)
                            api.setImage(scaled)
                            api.getUTF8Text()
                            val words = readWords(api)
                            val rows = mutableListOf<MutableList<OcrWord>>()
                            words.sortedBy { it.centerY }.forEach { word ->
                                val target = rows.lastOrNull { row ->
                                    val rowTop = row.minOf { it.top }
                                    val rowBottom = row.maxOf { it.bottom }
                                    val rowHeight = (rowBottom - rowTop).coerceAtLeast(1)
                                    val overlap = minOf(rowBottom, word.bottom) - maxOf(rowTop, word.top)
                                    overlap > minOf(rowHeight, word.height) * 0.25f ||
                                        kotlin.math.abs((rowTop + rowBottom) / 2f - word.centerY) <
                                        maxOf(5f, minOf(rowHeight, word.height) * 0.45f)
                                }
                                if (target == null) rows.add(mutableListOf(word)) else target.add(word)
                            }

                            rows.forEach { row ->
                                val rowWords = row.sortedBy { it.left }
                                val raw = rowWords.joinToString("") { it.text }
                                val canonical = canonicalWeekday(raw) ?: return@forEach
                                val minX = rowWords.minOf { it.left }
                                val maxX = rowWords.maxOf { it.right }
                                val minY = rowWords.minOf { it.top }
                                val maxY = rowWords.maxOf { it.bottom }
                                val scale = scaleFactor
                                val original = if (degrees == 90f) {
                                    val x = cropLeft + ((minY + maxY) / 2f) / scale
                                    val top = cropTop + cropHeight - maxX / scale
                                    val bottom = cropTop + cropHeight - minX / scale
                                    OcrWord(canonical, (x - 3).toInt(), top.toInt(), (x + 3).toInt(), bottom.toInt(),
                                        rowWords.map { it.confidence }.average().toFloat())
                                } else {
                                    val x = cropLeft + cropWidth - ((minY + maxY) / 2f) / scale
                                    val top = cropTop + minX / scale
                                    val bottom = cropTop + maxX / scale
                                    OcrWord(canonical, (x - 3).toInt(), top.toInt(), (x + 3).toInt(), bottom.toInt(),
                                        rowWords.map { it.confidence }.average().toFloat())
                                }
                                if (found.none { it.text == canonical && kotlin.math.abs(it.centerY - original.centerY) < source.height * 0.025f }) {
                                    found.add(original)
                                }
                            }
                        } catch (_: Exception) {
                            // Try the next segmentation mode/orientation.
                        } finally {
                            try { api.clear() } catch (_: Exception) {}
                        }
                        if (found.map { it.text }.distinct().size >= 4) break
                    }
                } finally {
                    if (scaled !== rotated) scaled.recycle()
                    if (rotated !== crop) rotated.recycle()
                }
                if (found.map { it.text }.distinct().size >= 4) break
            }
        } finally {
            crop.recycle()
        }
        return found.sortedBy { it.centerY }
    }

    private fun canonicalWeekday(raw: String): String? {
        val value = raw.lowercase().replace('ё', 'е').filter { it in 'а'..'я' }
        if (value.isBlank()) return null
        val exact = mapOf(
            "пн" to "пн", "вт" to "вт", "ср" to "ср", "чт" to "чт",
            "пт" to "пт", "сб" to "сб", "вс" to "вс"
        )
        exact[value]?.let { return it }
        val prefixes = listOf(
            "понед" to "пн", "позел" to "пн", "поне" to "пн",
            "втор" to "вт", "сред" to "ср", "четвер" to "чт",
            "чеевер" to "чт", "пятниц" to "пт", "суббот" to "сб",
            "воскрес" to "вс"
        )
        prefixes.firstOrNull { value.startsWith(it.first) }?.let { return it.second }
        val full = listOf(
            "понедельник" to "пн", "вторник" to "вт", "среда" to "ср",
            "четверг" to "чт", "пятница" to "пт", "суббота" to "сб",
            "воскресенье" to "вс"
        )
        val closest = full.map { it.first to editDistance(value, it.first) }.minByOrNull { it.second }
            ?: return null
        val maxDistance = if (value.length >= 9) 4 else if (value.length >= 6) 2 else 0
        return if (closest.second <= maxDistance) full.first { it.first == closest.first }.second else null
    }

    private fun editDistance(a: String, b: String): Int {
        val previous = IntArray(b.length + 1) { it }
        val current = IntArray(b.length + 1)
        for (i in a.indices) {
            current[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }
            for (j in previous.indices) previous[j] = current[j]
        }
        return previous[b.length]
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

    /**
     * Finds regularly spaced vertical ruling lines in a timetable photo.
     * Tesseract may skip tiny period numbers although the grid lines remain.
     * The generated word boxes are geometry anchors only, not subject text.
     */
    private fun detectVerticalGridHeaderWords(
        source: Bitmap,
        horizontalBoundaries: List<Int>
    ): List<OcrWord> {
        val width = source.width
        val height = source.height
        if (width < 240 || height < 180 || horizontalBoundaries.size != 6) return emptyList()
        if (horizontalBoundaries.any { it !in 3 until height - 3 }) return emptyList()

        fun luminance(pixel: Int): Float =
            (Color.red(pixel) * 299f + Color.green(pixel) * 587f + Color.blue(pixel) * 114f) / 1000f

        val score = FloatArray(width)
        val xStart = (width * 0.08f).toInt().coerceAtLeast(8)
        val xEnd = (width * 0.995f).toInt().coerceAtMost(width - 8)
        for (x in xStart until xEnd) {
            var total = 0f
            horizontalBoundaries.forEach { y ->
                val local = (
                    luminance(source.getPixel(x, y)) +
                    luminance(source.getPixel(x - 1, y)) +
                    luminance(source.getPixel(x + 1, y)) +
                    luminance(source.getPixel(x, y - 1)) +
                    luminance(source.getPixel(x, y + 1)) +
                    luminance(source.getPixel(x - 1, y - 1)) +
                    luminance(source.getPixel(x + 1, y - 1)) +
                    luminance(source.getPixel(x - 1, y + 1)) +
                    luminance(source.getPixel(x + 1, y + 1))
                ) / 9f
                val sideLeft = (
                    luminance(source.getPixel(x - 7, y)) +
                    luminance(source.getPixel(x - 6, y)) +
                    luminance(source.getPixel(x - 5, y)) +
                    luminance(source.getPixel(x - 7, y - 1)) +
                    luminance(source.getPixel(x - 6, y - 1)) +
                    luminance(source.getPixel(x - 5, y - 1)) +
                    luminance(source.getPixel(x - 7, y + 1)) +
                    luminance(source.getPixel(x - 6, y + 1)) +
                    luminance(source.getPixel(x - 5, y + 1))
                ) / 9f
                val sideRight = (
                    luminance(source.getPixel(x + 5, y)) +
                    luminance(source.getPixel(x + 6, y)) +
                    luminance(source.getPixel(x + 7, y)) +
                    luminance(source.getPixel(x + 5, y - 1)) +
                    luminance(source.getPixel(x + 6, y - 1)) +
                    luminance(source.getPixel(x + 7, y - 1)) +
                    luminance(source.getPixel(x + 5, y + 1)) +
                    luminance(source.getPixel(x + 6, y + 1)) +
                    luminance(source.getPixel(x + 7, y + 1))
                ) / 9f
                total += ((sideLeft + sideRight) / 2f - local).coerceAtLeast(0f)
            }
            score[x] = total / horizontalBoundaries.size
        }

        val smooth = FloatArray(width)
        for (x in 1 until width - 1) {
            smooth[x] = (score[x - 1] + score[x] + score[x + 1]) / 3f
        }
        val maximum = smooth.maxOrNull() ?: return emptyList()
        val threshold = maxOf(1.5f, maximum * 0.10f)

        val candidates = mutableListOf<Int>()
        var x = xStart
        while (x < xEnd) {
            if (smooth[x] >= threshold &&
                smooth[x] >= smooth[x - 1] &&
                smooth[x] >= smooth[x + 1]
            ) {
                var best = x
                for (near in (x - 2).coerceAtLeast(xStart)..(x + 2).coerceAtMost(xEnd - 1)) {
                    if (smooth[near] > smooth[best]) best = near
                }
                if (candidates.isEmpty() || best - candidates.last() > 4) {
                    candidates.add(best)
                } else if (smooth[best] > smooth[candidates.last()]) {
                    candidates[candidates.lastIndex] = best
                }
            }
            x++
        }
        if (candidates.size < 7) return emptyList()

        var bestChain = emptyList<Int>()
        var bestMerit = Float.NEGATIVE_INFINITY
        for (start in candidates) {
            for (end in candidates) {
                if (end <= start) continue
                val span = end - start
                for (intervals in 5..12) {
                    val step = span.toFloat() / intervals
                    if (step < width * 0.065f || step > width * 0.13f) continue

                    val chain = mutableListOf<Int>()
                    var error = 0f
                    for (index in 0..intervals) {
                        val expected = start + index * step
                        val tolerance = maxOf(4f, step * 0.22f)
                        val nearby = candidates.filter {
                            kotlin.math.abs(it - expected) <= tolerance
                        }
                        val chosen = nearby.maxByOrNull { smooth[it] } ?: continue
                        val distance = kotlin.math.abs(chosen - expected)
                        if (chain.isEmpty() || chain.last() != chosen) {
                            chain.add(chosen)
                            error += distance
                        }
                    }
                    if (chain.size < 7) continue
                    val lineStrength = chain.sumOf { smooth[it].toDouble() }.toFloat()
                    val merit = chain.size * 100000f + lineStrength * 100f - error * 500f
                    if (merit > bestMerit) {
                        bestMerit = merit
                        bestChain = chain
                    }
                }
            }
        }
        if (bestChain.size < 7) return emptyList()

        val headerY = (height * 0.14f).toInt().coerceIn(5, height - 12)
        return bestChain.zipWithNext().mapIndexed { index, pair ->
            val center = (pair.first + pair.second) / 2
            OcrWord(
                text = (index + 1).toString(),
                left = (center - 4).coerceAtLeast(0),
                top = headerY,
                right = (center + 4).coerceAtMost(width),
                bottom = (headerY + 10).coerceAtMost(height),
                confidence = 100f
            )
        }
    }

    private fun detectHorizontalGridDayWords(source: Bitmap): Pair<List<OcrWord>, List<Int>> {
        val width = source.width
        val height = source.height
        if (width < 240 || height < 180) return emptyList<OcrWord>() to emptyList()

        val xStart = (width * 0.02f).toInt().coerceIn(0, width - 1)
        val xEnd = (width * 0.99f).toInt().coerceIn(xStart + 1, width)
        val scores = FloatArray(height)
        var row0 = IntArray(width)
        var row1 = IntArray(width)
        var row2 = IntArray(width)
        var row3 = IntArray(width)
        var row4 = IntArray(width)

        fun luminance(pixel: Int): Float =
            (Color.red(pixel) * 299f + Color.green(pixel) * 587f + Color.blue(pixel) * 114f) / 1000f

        val yStart = (height * 0.10f).toInt().coerceIn(2, height - 5)
        val yEnd = (height * 0.98f).toInt().coerceIn(yStart + 1, height - 3)
        source.getPixels(row0, 0, width, 0, yStart - 2, width, 1)
        source.getPixels(row1, 0, width, 0, yStart - 1, width, 1)
        source.getPixels(row2, 0, width, 0, yStart, width, 1)
        source.getPixels(row3, 0, width, 0, yStart + 1, width, 1)
        source.getPixels(row4, 0, width, 0, yStart + 2, width, 1)

        for (y in yStart until yEnd) {
            var sum = 0f
            for (x in xStart until xEnd) {
                val center = luminance(row2[x])
                val neighbours = (
                    luminance(row0[x]) +
                    luminance(row1[x]) +
                    luminance(row3[x]) +
                    luminance(row4[x])
                ) / 4f
                sum += (neighbours - center - 5f).coerceAtLeast(0f)
            }
            scores[y] = sum

            if (y + 3 < height) {
                // Rotate references; do not copy pixels across the row buffers.
                val recycled = row0
                row0 = row1
                row1 = row2
                row2 = row3
                row3 = row4
                row4 = recycled
                source.getPixels(row4, 0, width, 0, y + 3, width, 1)
            }
        }

        val smooth = FloatArray(height)
        for (y in 1 until height - 1) {
            smooth[y] = (scores[y - 1] + scores[y] + scores[y + 1]) / 3f
        }
        val maximum = smooth.maxOrNull() ?: return emptyList<OcrWord>() to emptyList()
        val threshold = maxOf(width * 7.5f, maximum * 0.25f)

        val candidates = mutableListOf<Int>()
        var y = maxOf(3, (height * 0.10f).toInt())
        val yLimit = (height * 0.98f).toInt().coerceAtMost(height - 3)
        while (y <= yLimit) {
            if (smooth[y] >= threshold &&
                smooth[y] >= smooth[y - 1] &&
                smooth[y] >= smooth[y + 1]
            ) {
                var best = y
                for (near in (y - 2).coerceAtLeast(3)..(y + 2).coerceAtMost(height - 4)) {
                    if (smooth[near] > smooth[best]) best = near
                }
                if (candidates.isEmpty() || best - candidates.last() > 4) {
                    candidates.add(best)
                } else if (smooth[best] > smooth[candidates.last()]) {
                    candidates[candidates.lastIndex] = best
                }
            }
            y++
        }
        if (candidates.size < 6) return emptyList<OcrWord>() to emptyList()

        var bestChain = emptyList<Int>()
        var bestMerit = Float.NEGATIVE_INFINITY
        for (start in candidates) {
            for (end in candidates) {
                if (end <= start) continue
                val step = (end - start).toFloat() / 5f
                if (step < height * 0.08f || step > height * 0.22f) continue

                val chain = mutableListOf<Int>()
                var error = 0f
                for (index in 0..5) {
                    val expected = start + index * step
                    val nearest = candidates.minByOrNull { kotlin.math.abs(it - expected) } ?: continue
                    val distance = kotlin.math.abs(nearest - expected)
                    if (distance <= maxOf(4f, step * 0.18f) &&
                        (chain.isEmpty() || chain.last() != nearest)
                    ) {
                        chain.add(nearest)
                        error += distance
                    }
                }
                if (chain.size != 6) continue
                val lineStrength = chain.sumOf { smooth[it].toDouble() }.toFloat()
                val merit = lineStrength - error * 100f
                if (merit > bestMerit) {
                    bestMerit = merit
                    bestChain = chain
                }
            }
        }
        if (bestChain.size != 6) return emptyList<OcrWord>() to emptyList()

        val names = listOf("пн", "вт", "ср", "чт", "пт")
        val labelLeft = (width * 0.035f).toInt().coerceAtLeast(2)
        val labelWidth = (width * 0.03f).toInt().coerceAtLeast(16)
        val weekdayWords = (0 until 5).map { index ->
            val centerY = (bestChain[index] + bestChain[index + 1]) / 2
            OcrWord(
                text = names[index],
                left = labelLeft,
                top = (centerY - 8).coerceAtLeast(0),
                right = (labelLeft + labelWidth).coerceAtMost(width),
                bottom = (centerY + 8).coerceAtMost(height),
                confidence = 100f
            )
        }
        return weekdayWords to bestChain
    }

    private fun createAdaptiveThreshold(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        val area = width * height
        val sourcePixels = IntArray(area)
        source.getPixels(sourcePixels, 0, width, 0, 0, width, height)

        val gray = ByteArray(area)
        val stride = width + 1
        val integral = IntArray((width + 1) * (height + 1))
        for (y in 0 until height) {
            var rowSum = 0
            val sourceOffset = y * width
            val integralOffset = (y + 1) * stride
            val previousOffset = y * stride
            for (x in 0 until width) {
                val pixel = sourcePixels[sourceOffset + x]
                val value = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
                gray[sourceOffset + x] = value.toByte()
                rowSum += value
                integral[integralOffset + x + 1] = integral[previousOffset + x + 1] + rowSum
            }
        }

        val radius = (minOf(width, height) / 70).coerceIn(12, 28)
        val output = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val row = IntArray(width)
        for (y in 0 until height) {
            val y1 = (y - radius).coerceAtLeast(0)
            val y2 = (y + radius + 1).coerceAtMost(height)
            val topOffset = y1 * stride
            val bottomOffset = y2 * stride
            for (x in 0 until width) {
                val x1 = (x - radius).coerceAtLeast(0)
                val x2 = (x + radius + 1).coerceAtMost(width)
                val sum = integral[bottomOffset + x2] - integral[topOffset + x2] -
                    integral[bottomOffset + x1] + integral[topOffset + x1]
                val count = (x2 - x1) * (y2 - y1)
                val localMean = if (count > 0) sum / count else 180
                val value = gray[y * width + x].toInt() and 0xFF
                val threshold = (localMean - 9).coerceIn(70, 235)
                row[x] = if (value < threshold) Color.BLACK else Color.WHITE
            }
            output.setPixels(row, 0, width, 0, y, width, 1)
        }
        return output
    }

    private fun rotateBitmap(source: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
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
                        if (total > MAX_IMAGE_BYTES) {
                            throw IllegalArgumentException("Фото слишком большое. Выбери изображение размером до 40 МБ.")
                        }
                        output.write(buffer, 0, count)
                    }
                }
            }

            if (sourceFile.length() == 0L) {
                throw IllegalArgumentException("Выбранный файл пустой")
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IllegalArgumentException("Выбранный файл не является поддерживаемым изображением")
            }

            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / sample > MAX_IMAGE_SIDE) sample *= 2

            val options = BitmapFactory.Options().apply { inSampleSize = sample }
            var bitmap = BitmapFactory.decodeFile(sourceFile.absolutePath, options)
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
                ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postScale(-1f, 1f); matrix.postRotate(90f) }
                ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postScale(-1f, 1f); matrix.postRotate(270f) }
            }
            if (!matrix.isIdentity) {
                val oriented = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                if (oriented !== bitmap) bitmap.recycle()
                bitmap = oriented
            }

            val documentCrop = cropToDocument(bitmap)
            if (documentCrop !== bitmap) {
                bitmap.recycle()
                bitmap = documentCrop
            }
            return bitmap
        } finally {
            sourceFile.delete()
        }
    }

    private fun cropToDocument(source: Bitmap): Bitmap {
        val width = source.width
        val height = source.height
        if (width < 100 || height < 100) return source

        val step = maxOf(1, minOf(width, height) / 500)
        val rowCounts = IntArray(height)
        val colCounts = IntArray(width)
        for (y in 0 until height step step) {
            for (x in 0 until width step step) {
                val pixel = source.getPixel(x, y)
                val luminance = (Color.red(pixel) * 299 + Color.green(pixel) * 587 +
                    Color.blue(pixel) * 114) / 1000
                if (luminance > 105) {
                    rowCounts[y]++
                    colCounts[x]++
                }
            }
        }

        var rowThreshold = maxOf(8, (width / step * 0.35f).toInt())
        var top = 0
        while (top < height && rowCounts[top] < rowThreshold) top += step
        var bottom = ((height - 1) / step) * step
        while (bottom > top && rowCounts[bottom] < rowThreshold) bottom -= step
        // A sparse phone status bar can look like a bright document edge.
        // Fall back to the wider threshold only when the stronger document
        // region was not found; this keeps narrow or dim photos supported.
        if (bottom - top < height * 0.18f) {
            rowThreshold = maxOf(8, (width / step * 0.18f).toInt())
            top = 0
            while (top < height && rowCounts[top] < rowThreshold) top += step
            bottom = ((height - 1) / step) * step
            while (bottom > top && rowCounts[bottom] < rowThreshold) bottom -= step
        }
        if (bottom - top < height * 0.18f || top >= height) return source

        val colThreshold = maxOf(8, ((bottom - top) / step * 0.12f).toInt())
        var left = 0
        while (left < width && colCounts[left] < colThreshold) left += step
        var right = ((width - 1) / step) * step
        while (right > left && colCounts[right] < colThreshold) right -= step
        if (right - left < width * 0.35f) return source

        val marginX = ((right - left) * 0.025f).toInt()
        val marginY = ((bottom - top) * 0.025f).toInt()
        left = (left - marginX).coerceAtLeast(0)
        right = (right + marginX).coerceAtMost(width - 1)
        top = (top - marginY).coerceAtLeast(0)
        bottom = (bottom + marginY).coerceAtMost(height - 1)

        return Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
    }
}
