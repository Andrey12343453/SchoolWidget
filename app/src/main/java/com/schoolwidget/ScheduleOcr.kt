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
    fun recognize(context: Context, uri: Uri, forBells: Boolean = false): OcrPage {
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
                            val score = score(page, forBells)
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
                if (bitmap.width < 700 && bitmap.height < 5000) {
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
                if (current == null || !isGoodEnough(current, forBells)) {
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
                if (!forBells && selected.imageWidth == bitmap.width && selected.imageHeight == bitmap.height) {
                    val verticalDays = extractVerticalDayWords(api, bitmap)
                    if (verticalDays.isNotEmpty()) {
                        selected = selected.copy(words = selected.words + verticalDays)
                    }

                    // A dense timetable is more reliable when each rectangular
                    // subject cell is read independently. Full-page OCR often
                    // combines the subject with the small teacher/room caption
                    // underneath or misses neighboring cells altogether.
                    val cellTexts = recognizeDayRowCells(api, bitmap, selected)
                    if (cellTexts.isNotEmpty()) {
                        // Keep the cell-crop OCR as the primary source. If an
                        // entire day failed in the second pass, fall back to the
                        // first full-page layout parse for that day rather than
                        // silently dropping it from the preview.
                        val fallback = ScheduleTextParser.parseDayRowGrid(selected)
                        val combined = (cellTexts.keys + fallback.keys).distinct().associateWith { day ->
                            val precise = cellTexts[day].orEmpty()
                            val previous = fallback[day].orEmpty().map { it.subject }
                            when {
                                precise.isEmpty() -> previous
                                previous.size > precise.size + 1 -> previous
                                else -> precise
                            }
                        }.filterValues { it.isNotEmpty() }
                        selected = selected.copy(cellTexts = combined)
                    }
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

            var crop: Bitmap? = null
            var scaled: Bitmap? = null
            var threshold: Bitmap? = null
            var scaledThreshold: Bitmap? = null
            try {
                crop = Bitmap.createBitmap(source, region.left, region.top, width, height)
                val scale = when {
                    width < 50 || height < 55 -> 6
                    width < 85 || height < 95 -> 5
                    else -> 4
                }
                val outWidth = (width * scale).coerceAtMost(900)
                val outHeight = (height * scale).coerceAtMost(1200)
                scaled = Bitmap.createScaledBitmap(crop, outWidth, outHeight, true)

                // A second version removes uneven paper lighting and faint borders.
                // Keep both: thresholding sometimes helps, but can also damage
                // thin Cyrillic strokes on low-resolution phone photos.
                threshold = try { createAdaptiveThreshold(crop) } catch (_: Exception) { null }
                if (threshold != null) {
                    scaledThreshold = Bitmap.createScaledBitmap(threshold, outWidth, outHeight, true)
                }

                data class CellCandidate(val text: String, val score: Int)

                fun readCell(image: Bitmap, mode: Int): CellCandidate? {
                    api.clear()
                    api.setPageSegMode(mode)
                    api.setImage(image)
                    api.getUTF8Text()
                    val words = readWords(api)
                    if (words.isEmpty()) return null

                    val largest = words.maxOfOrNull { it.height }?.toFloat() ?: return null
                    // Subject print is usually the largest text in the cell;
                    // teacher names and room captions are smaller and lower.
                    val minHeight = maxOf(7f, largest * 0.58f)
                    val selectedWords = words.filter { word ->
                        word.height >= minHeight &&
                            word.centerY < image.height * 0.82f &&
                            word.text.any { it.isLetter() }
                    }.sortedWith(compareBy<OcrWord> { it.top }.thenBy { it.left })
                    if (selectedWords.isEmpty()) return null

                    val value = selectedWords.joinToString(" ") { it.text }
                        .replace(Regex("""\s+"""), " ")
                        .trim(' ', '|', '¦', '.', ',', ':', ';')
                    val letters = value.count { it.isLetter() }
                    if (letters < 2) return null

                    val confidence = selectedWords.map { it.confidence.coerceIn(0f, 100f) }
                        .average().toInt()
                    val compact = value.replace(Regex("""[^А-Яа-яЁёA-Za-z]"""), "")
                    val isShortAbbreviation = compact.length in 2..6 &&
                        compact.all { it.isUpperCase() }
                    // Low-confidence noise from blank neighboring cells and
                    // teacher footnotes should not become fake lessons. Keep a
                    // lower threshold for short all-caps school abbreviations.
                    if (confidence < if (isShortAbbreviation) 10 else 18) return null

                    val tokens = selectedWords.map { it.text.filter { ch -> ch.isLetter() } }
                        .filter { it.isNotEmpty() }
                    val isolatedGlyphs = tokens.count { it.length == 1 }
                    val punctuation = value.count { !it.isLetter() && !it.isWhitespace() }
                    val tooLong = (value.length - 30).coerceAtLeast(0)
                    // Confidence matters much more than returning a long string.
                    // This prevents low-confidence fragments from beating a short,
                    // correctly recognized subject abbreviation.
                    val score = confidence * 8 + letters.coerceAtMost(24) * 2 -
                        isolatedGlyphs * 18 - punctuation * 5 - tooLong * 3
                    return CellCandidate(value, score)
                }

                val candidates = mutableListOf<CellCandidate>()
                val modes = listOf(
                    TessBaseAPI.PageSegMode.PSM_SINGLE_LINE,
                    TessBaseAPI.PageSegMode.PSM_SINGLE_BLOCK,
                    TessBaseAPI.PageSegMode.PSM_SPARSE_TEXT
                )
                for (mode in modes) {
                    readCell(scaled!!, mode)?.let { candidates.add(it) }
                    if (scaledThreshold != null) {
                        readCell(scaledThreshold!!, mode)?.let { candidates.add(it) }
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
                if (scaledThreshold != null && scaledThreshold !== threshold) scaledThreshold.recycle()
                threshold?.recycle()
                scaled?.recycle()
                crop?.recycle()
            }
        }

        val parsed = results.mapValues { (_, entries) ->
            entries.sortedBy { it.first }.map { it.second }
        }.filterValues { it.isNotEmpty() }
        val subjectCount = parsed.values.sumOf { it.size }
        return if (parsed.size >= 3 && subjectCount >= 5) parsed else emptyMap()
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

    private fun score(page: OcrPage, forBells: Boolean): Int {
        val text = page.text.lowercase().replace('ё', 'е')
        val confidence = page.confidence.coerceIn(0, 100)
        val russianWords = Regex("[а-я]{3,}").findAll(text).count()
        val numberedLines = page.text.lines().count {
            Regex("""(^|\s)\d{1,2}\s*[.)]\s*""").containsMatchIn(it)
        }
        if (forBells) {
            val ranges = ScheduleTextParser.parseBellTimes(page.text).size
            val saturday = if (Regex("суббот", RegexOption.IGNORE_CASE).containsMatchIn(text)) 1 else 0
            val weekdays = if (Regex("будн|понедель|пятниц", RegexOption.IGNORE_CASE).containsMatchIn(text)) 1 else 0
            return confidence + ranges * 85 + saturday * 100 + weekdays * 35 + russianWords
        }
        val dayCount = Regex(
            """понедел|вторник|среда|среду|четверг|пятниц|суббот|воскрес|(^|\W)(пн|вт|ср|чт|пт|сб|вс)(?=\W|$)""",
            RegexOption.IGNORE_CASE
        ).findAll(text).count()
        val classCount = Regex("""\b(?:[5-9]|10|11)\s*(?:кл|класс)""", RegexOption.IGNORE_CASE)
            .findAll(text).count()
        val gradeTokens = countGradeHeaderWords(page)
        val gridDays = page.words.count { word ->
            word.centerX < page.imageWidth * 0.24f &&
                word.text.any { it.isLetter() } &&
                word.text.length <= 14 &&
                dayLabelNumber(word.text) != null
        }
        val gridLessons = page.words.count { word ->
            word.centerY < page.imageHeight * 0.58f &&
                word.centerX > page.imageWidth * 0.12f &&
                word.text.trim().trim('.', ':', ',').toIntOrNull() in 1..16
        }
        val gridBonus = if (gridDays >= 3 && gridLessons >= 3) gridDays * 55 + gridLessons * 16 else 0
        val rowGrid = ScheduleTextParser.parseDayRowGrid(page)
        val columnGrid = ScheduleTextParser.parseDayColumnGrid(page)
        val layoutBonus = maxOf(
            rowGrid.values.sumOf { it.size } * 24,
            columnGrid.values.sumOf { it.size } * 24
        )
        return confidence + dayCount * 55 + (classCount + gradeTokens) * 45 +
            russianWords * 2 + numberedLines * 5 + gridBonus + layoutBonus
    }

    private fun isGoodEnough(page: OcrPage, forBells: Boolean): Boolean {
        if (forBells) return ScheduleTextParser.parseBellTimes(page.text).size >= 4
        if (ScheduleTextParser.parseDayRowGrid(page).isNotEmpty() ||
            ScheduleTextParser.parseDayColumnGrid(page).isNotEmpty()) return true
        val text = page.text.lowercase()
        val dayCount = Regex(
            """понедел|вторник|среда|четверг|пятниц|суббот|(^|\W)(пн|вт|ср|чт|пт|сб)(?=\W|$)"""
        ).findAll(text).count()
        val classCount = Regex("""\b(?:[5-9]|10|11)\s*(?:кл|класс)""").findAll(text).count()
        val gradeTokens = countGradeHeaderWords(page)
        val russianWords = Regex("[а-яё]{3,}", RegexOption.IGNORE_CASE).findAll(text).count()
        return dayCount >= 4 || (classCount + gradeTokens >= 3 && russianWords >= 18)
    }

    private fun dayLabelNumber(raw: String): Int? {
        val value = raw.lowercase().replace('ё', 'е').filter { it.isLetter() }
        val aliases = mapOf(
            "пн" to 1, "пп" to 1, "вт" to 2, "вг" to 2, "ср" to 3,
            "сг" to 3, "чт" to 4, "чг" to 4, "пт" to 5, "пг" to 5,
            "сб" to 6, "св" to 6, "вс" to 7,
            "понедельник" to 1, "вторник" to 2, "среда" to 3,
            "среду" to 3, "четверг" to 4, "пятница" to 5,
            "суббота" to 6, "воскресенье" to 7
        )
        return aliases[value] ?: aliases.entries.firstOrNull {
            value.length >= 5 && it.key.length >= 5 &&
                (value.startsWith(it.key.take(5)) || it.key.startsWith(value.take(5)))
        }?.value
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

        val rowThreshold = maxOf(8, (width / step * 0.18f).toInt())
        var top = 0
        while (top < height && rowCounts[top] < rowThreshold) top += step
        var bottom = height - 1
        while (bottom > top && rowCounts[bottom] < rowThreshold) bottom -= step
        if (bottom - top < height * 0.18f) return source

        val colThreshold = maxOf(8, ((bottom - top) / step * 0.12f).toInt())
        var left = 0
        while (left < width && colCounts[left] < colThreshold) left += step
        var right = width - 1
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
