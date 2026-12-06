package com.schoolwidget

import java.util.Locale

data class BellScheduleSections(
    val weekdays: List<Pair<String, String>>,
    val saturday: List<Pair<String, String>>,
    val hasSaturdayHeader: Boolean,
    val hasWeekdayHeader: Boolean
)

data class OcrCellRegion(
    val day: Int,
    val column: Int,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

data class GradeSchedule(
    val className: String,
    val lessons: Map<Int, List<Lesson>>
)

private data class OcrTextLine(
    val words: List<OcrWord>,
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

object ScheduleTextParser {
    private val timeRange = Regex(
        """(?<!\d)([01]?\d|2[0-3])\s*[:. ]\s*([0-5]\d)\s*(?:[-–—−~]|до)\s*([01]?\d|2[0-3])\s*[:. ]\s*([0-5]\d)(?!\d)""",
        RegexOption.IGNORE_CASE
    )

    private val dayPatterns = listOf(
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:понедел\w*|пн|monday|mon)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:вторник\w*|вт|tuesday|tues|tue)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:сред\w*|ср|wednesday|wed)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:четверг\w*|чт|thursday|thurs|thur|thu)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:пятниц\w*|пт|friday|fri)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:суббот\w*|сб|saturday|sat)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:воскрес\w*|вс|sunday|sun)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE)
    )

    fun hasBellScheduleMarkers(text: String): Boolean {
        val normalized = text.lowercase(Locale.ROOT).replace('ё', 'е')
        val explicitBellMarkers = Regex(
            """звонк\w*|перемен\w*|перерыв\w*|длительност\w*""",
            RegexOption.IGNORE_CASE
        ).containsMatchIn(normalized)
        if (explicitBellMarkers) return true

        // Some printed bell tables use only "1 урок / 2 урок" as the heading.
        return Regex("""\b(?:урок|пара)\b""", RegexOption.IGNORE_CASE).containsMatchIn(normalized) &&
            parseBellTimes(text).size >= 5
    }

    fun parseBellScheduleSections(text: String): BellScheduleSections {
        // If a photo contains both a subject timetable and a bell table, begin
        // extracting bell intervals at the bell-table heading. This prevents
        // lesson times printed earlier on the page from being imported as bells.
        val bellStart = Regex(
            """(?:расписание\s+)?звонк\w*|длительност\w*|перемен\w*|перерыв\w*""",
            RegexOption.IGNORE_CASE
        ).find(text)?.range?.first ?: 0
        val source = text.substring(bellStart)
        val saturdayMatch = Regex("""суббот\w*""", RegexOption.IGNORE_CASE).find(source)
        val weekdayHeader = Regex("""будн|понедель|пон[-–— ]?пят|пн[-–— ]?пт""", RegexOption.IGNORE_CASE)

        if (saturdayMatch != null) {
            val weekdayText = source.substring(0, saturdayMatch.range.first)
            val saturdayText = source.substring(saturdayMatch.range.last + 1)
            val weekdayTimes = parseBellTimes(weekdayText)
            val saturdayTimes = parseBellTimes(saturdayText)
            return BellScheduleSections(
                weekdays = weekdayTimes,
                saturday = saturdayTimes,
                hasSaturdayHeader = true,
                hasWeekdayHeader = weekdayHeader.containsMatchIn(weekdayText) || weekdayTimes.isNotEmpty()
            )
        }

        val all = parseBellTimes(source)
        return BellScheduleSections(
            weekdays = all,
            saturday = emptyList(),
            hasSaturdayHeader = false,
            hasWeekdayHeader = weekdayHeader.containsMatchIn(source)
        )
    }

    fun parseBellTimes(text: String): List<Pair<String, String>> {
        // OCR engines sometimes return one edge of a table cell on the next line.
        // Flatten whitespace before extracting times so "09.20" and "10.05" can
        // still form one interval even if the table borders split the text.
        val normalized = normalizeTimeCharacters(text)
            .replace(Regex("""[\r\n\t]+"""), " ")
            .replace(Regex("""\s+"""), " ")

        data class ParsedInterval(val position: Int, val start: String, val end: String)
        val intervalEvents = mutableListOf<ParsedInterval>()
        val rangeMatches = timeRange.findAll(normalized).toList()

        rangeMatches.forEach { match ->
            val start = normalizeTime(match.groupValues[1], match.groupValues[2])
            val end = normalizeTime(match.groupValues[3], match.groupValues[4])
            if (start < end) intervalEvents.add(ParsedInterval(match.range.first, start, end))
        }

        // Capture standalone times outside already recognized ranges. This handles
        // sparse-text OCR output where each cell is reported on a separate line.
        val standalonePattern = Regex(
            """(?<!\d)([01]?\d|2[0-3])\s*[:.,]\s*([0-5]\d)(?!\d)"""
        )
        val standalone = standalonePattern.findAll(normalized).filter { token ->
            rangeMatches.none { range -> token.range.first <= range.range.last && token.range.last >= range.range.first }
        }.map { match ->
            match.range.first to normalizeTime(match.groupValues[1], match.groupValues[2])
        }.toList()

        standalone.chunked(2).forEach { pair ->
            if (pair.size == 2 && pair[0].second < pair[1].second) {
                intervalEvents.add(ParsedInterval(pair[0].first, pair[0].second, pair[1].second))
            }
        }

        val ordered = intervalEvents.sortedBy { it.position }
            .map { Pair(it.start, it.end) }
            .distinct()
            .toMutableList()

        // Repair the common OCR error 01:10 -> 11:10 only when the sequence
        // proves that the new lesson starts after the previous lesson.
        for (index in 1 until ordered.size) {
            val previousEnd = ordered[index - 1].second
            val current = ordered[index]
            val previousHour = previousEnd.substringBefore(":").toIntOrNull() ?: continue
            val previousMinute = previousEnd.substringAfter(":").toIntOrNull() ?: continue
            val startHour = current.first.substringBefore(":").toIntOrNull() ?: continue
            val startMinute = current.first.substringAfter(":").toIntOrNull() ?: continue
            val endHour = current.second.substringBefore(":").toIntOrNull() ?: continue
            val previousTotal = previousHour * 60 + previousMinute
            val startTotal = startHour * 60 + startMinute
            val endTotal = endHour * 60 + (current.second.substringAfter(":").toIntOrNull() ?: continue)
            if (startTotal < previousTotal && endTotal > previousTotal &&
                endHour == previousHour + 1 && startMinute > previousMinute) {
                val repairedStart = "%02d:%02d".format(previousHour, startMinute)
                ordered[index] = Pair(repairedStart, current.second)
            }
        }
        return ordered.take(16)
    }

    /**
     * Finds rectangular cells in a timetable with weekdays on the left and
     * numbered lessons across the top. The returned rectangles are used for
     * a second OCR pass on each cell separately.
     */
    fun detectDayRowGridCells(page: OcrPage): List<OcrCellRegion> {
        if (page.words.size < 18 || page.imageWidth <= 0 || page.imageHeight <= 0) return emptyList()
        val leftLimit = page.imageWidth * 0.24f
        val dayWords = page.words.filter { word ->
            word.centerX < leftLimit && word.centerY > page.imageHeight * 0.12f &&
                word.centerY < page.imageHeight * 0.97f &&
                word.text.any { it.isLetter() } &&
                word.widthForParser() >= word.height * 0.42f
        }
        val observedAnchors = collapseDayAnchors(
            dayWords.mapNotNull { word ->
                val day = findDay(word.text) ?: return@mapNotNull null
                day to word.centerY
            },
            page.imageHeight
        )
        if (observedAnchors.size < 3) return emptyList()
        // The schedule has five weekday bands even when OCR misses one or two
        // short labels in the left gutter. Infer their row centers from the
        // observed weekday positions; never infer subjects for empty cells.
        val anchors = inferOrderedDayAnchors(
            observedAnchors, expectedDays = 5, imageHeight = page.imageHeight
        ).ifEmpty { observedAnchors }
        val dayGutterRight = dayWords.filter { findDay(it.text) != null }
            .maxOfOrNull { it.right.toFloat() } ?: return emptyList()

        val topDayY = anchors.minOf { it.second }
        val headerTokens = page.words.mapNotNull { word ->
            if (word.centerY >= topDayY - page.imageHeight * 0.025f) return@mapNotNull null
            if (word.centerX <= dayGutterRight) return@mapNotNull null
            val digits = word.text.trim().trim('.', ',', ':', ';', '#').filter { it.isDigit() }
            val number = digits.toIntOrNull() ?: return@mapNotNull null
            if (number !in 1..16 || word.text.any { it.isLetter() }) return@mapNotNull null
            number to word
        }
        if (headerTokens.size < 3) return emptyList()

        val rows = mutableListOf<MutableList<Pair<Int, OcrWord>>>()
        headerTokens.sortedBy { it.second.centerY }.forEach { token ->
            val sameRow = rows.lastOrNull { row ->
                kotlin.math.abs(row.map { it.second.centerY }.average().toFloat() -
                    token.second.centerY) < page.imageHeight * 0.05f
            }
            if (sameRow == null) rows.add(mutableListOf(token)) else sameRow.add(token)
        }
        val numberRow = rows.filter { it.size >= 3 }
            .maxByOrNull { it.size * 100 + it.map { token -> token.first }.distinct().size }
            ?: return emptyList()

        val clusters = mutableListOf<MutableList<Pair<Int, OcrWord>>>()
        numberRow.sortedBy { it.second.centerX }.forEach { token ->
            val previous = clusters.lastOrNull()
            if (previous == null ||
                kotlin.math.abs(previous.map { it.second.centerX }.average().toFloat() -
                    token.second.centerX) > page.imageWidth * 0.025f) {
                clusters.add(mutableListOf(token))
            } else previous.add(token)
        }
        // Position is the reliable signal; OCR can read a printed 8 as 3 or
        // a 10 as 1. Sort headings left-to-right and derive the column pitch
        // from their physical spacing instead of sorting by the recognized digit.
        val headings = clusters.mapNotNull { it.maxByOrNull { token -> token.second.confidence } }
            .sortedBy { it.second.centerX }
        if (headings.size < 3) return emptyList()

        val xCenters = headings.map { it.second.centerX }.sorted()
        val adjacentGaps = xCenters.zipWithNext { left, right -> right - left }
            .filter { it > page.imageWidth * 0.025f && it < page.imageWidth * 0.30f }
        if (adjacentGaps.isEmpty()) return emptyList()
        val step = adjacentGaps.sorted().let { it[it.size / 2] }
        if (step < page.imageWidth * 0.025f) return emptyList()

        val firstCenter = xCenters.first()
        // Count actual header positions first. The largest OCR digit is only a
        // fallback hint, because digit recognition is not fully reliable.
        val maxPrintedNumber = headings.maxOfOrNull { it.first }?.coerceIn(1, 16) ?: 1
        val count = maxOf(headings.size, maxPrintedNumber).coerceIn(3, 16)
        val centers = (0 until count).map { firstCenter + it * step }
        val xBounds = mutableListOf<Float>()
        xBounds.add(maxOf(dayGutterRight + page.imageWidth * 0.004f, centers.first() - step * 0.52f))
        for (index in 1 until centers.size) xBounds.add((centers[index - 1] + centers[index]) / 2f)
        xBounds.add(minOf(page.imageWidth.toFloat(), centers.last() + step * 0.58f))

        val orderedDays = anchors.sortedBy { it.second }
        val regions = mutableListOf<OcrCellRegion>()
        orderedDays.forEachIndexed { dayIndex, (day, y) ->
            val previous = orderedDays.getOrNull(dayIndex - 1)?.second
            val next = orderedDays.getOrNull(dayIndex + 1)?.second
            val averageGap = when {
                previous != null && next != null -> ((y - previous) + (next - y)) / 2f
                next != null -> next - y
                previous != null -> y - previous
                else -> page.imageHeight / 5f
            }.coerceAtLeast(page.imageHeight * 0.07f)
            val top = if (previous == null) (y - averageGap * 0.52f).coerceAtLeast(0f)
                else (previous + y) / 2f
            val bottom = if (next == null) (y + averageGap * 0.52f).coerceAtMost(page.imageHeight.toFloat())
                else (y + next) / 2f

            centers.indices.forEach { column ->
                val left = xBounds[column].toInt().coerceIn(0, page.imageWidth - 1)
                val right = xBounds[column + 1].toInt().coerceIn(left + 1, page.imageWidth)
                val cellTop = top.toInt().coerceIn(0, page.imageHeight - 1)
                val cellBottom = bottom.toInt().coerceIn(cellTop + 1, page.imageHeight)
                regions.add(OcrCellRegion(day, column + 1, left, cellTop, right, cellBottom))
            }
        }
        // Some timetable cells span two lesson columns (for example a
        // double lesson printed once across periods 4-5). If a recognized word
        // physically crosses the estimated column boundary, OCR the merged
        // rectangle instead of cutting the subject in half.
        val mergedRegions = mutableListOf<OcrCellRegion>()
        regions.groupBy { it.day }.toSortedMap().forEach { (_, dayRegions) ->
            val ordered = dayRegions.sortedBy { it.column }
            var current = ordered.firstOrNull() ?: return@forEach
            for (next in ordered.drop(1)) {
                val boundary = current.right
                val crossingWord = page.words.any { word ->
                    word.centerY >= current.top && word.centerY < current.bottom &&
                        word.text.any { it.isLetter() } &&
                        word.left < boundary - page.imageWidth * 0.004f &&
                        word.right > boundary + page.imageWidth * 0.004f &&
                        word.height >= page.imageHeight * 0.018f
                }
                if (crossingWord && next.column == current.column + 1) {
                    current = current.copy(right = next.right)
                } else {
                    mergedRegions.add(current)
                    current = next
                }
            }
            mergedRegions.add(current)
        }
        return mergedRegions
    }

    /**
     * Parses tables where weekdays are horizontal row headers and lesson numbers
     * are column headers. Every subject is read from its own rectangular cell;
     * small teacher/room captions under the subject are discarded by font size.
     */
    fun hasHorizontalPeriodHeader(page: OcrPage): Boolean {
        if (page.words.size < 12 || page.imageWidth <= 0 || page.imageHeight <= 0) return false
        val numeric = page.words.mapNotNull { word ->
            if (word.centerY > page.imageHeight * 0.30f ||
                word.centerX < page.imageWidth * 0.10f ||
                word.text.any { it.isLetter() }
            ) return@mapNotNull null
            val digits = word.text.trim().trim('.', ',', ':', ';', '#', ')', '(')
                .filter { it.isDigit() }
            val value = digits.toIntOrNull() ?: return@mapNotNull null
            if (value !in 1..16) return@mapNotNull null
            value to word
        }
        if (numeric.size < 4) return false

        val rows = mutableListOf<MutableList<Pair<Int, OcrWord>>>()
        numeric.sortedBy { it.second.centerY }.forEach { token ->
            val same = rows.lastOrNull { row ->
                kotlin.math.abs(
                    row.map { it.second.centerY }.average().toFloat() - token.second.centerY
                ) < page.imageHeight * 0.045f
            }
            if (same == null) rows.add(mutableListOf(token)) else same.add(token)
        }
        return rows.any { row ->
            val centers = row.map { it.second.centerX }.distinct().sorted()
            centers.size >= 4 &&
                centers.last() - centers.first() >= page.imageWidth * 0.35f
        }
    }

    private fun deduplicateCellTokens(raw: String): String {
        val tokens = cleanSubject(raw).split(Regex("""\s+""")).filter { it.isNotBlank() }
        val result = mutableListOf<String>()
        tokens.forEach { token ->
            val key = normalizeSubjectKey(token)
            val duplicate = result.indexOfFirst { existing ->
                val existingKey = normalizeSubjectKey(existing)
                existingKey == key ||
                    (minOf(existingKey.length, key.length) >= 3 &&
                        editDistance(existingKey, key) <= 1)
            }
            if (duplicate < 0) {
                result.add(token)
            } else if (token.length > result[duplicate].length) {
                result[duplicate] = token
            }
        }
        return result.joinToString(" ")
    }

    fun parseDayRowGrid(page: OcrPage): Map<Int, List<Lesson>> {
        // Cell-level OCR is performed only after the actual table geometry has
        // been reconstructed. Prefer it when enough cells were read; otherwise
        // fall back to the full-page word boxes instead of showing an empty page.
        if (page.cellTexts.isNotEmpty()) {
            val local = (1..5).associateWith { day ->
                page.cellTexts[day].orEmpty().mapNotNull { raw ->
                    val subject = canonicalizeSchoolSubject(deduplicateCellTokens(raw))
                    if (subject.length >= 2 && !isNoise(subject) &&
                        !looksLikeHeader(subject) &&
                        !subject.matches(Regex("""[0-9.,:/ -]+"""))
                    ) Lesson(subject, "", "", "") else null
                }
            }
            val localTotal = local.values.sumOf { it.size }
            if (localTotal >= 15 && local.values.all { it.isNotEmpty() }) return local
        }
        if (page.words.size < 18 || page.imageWidth <= 0 || page.imageHeight <= 0) return emptyMap()

        val leftLimit = page.imageWidth * 0.24f
        val dayWords = page.words.filter { word ->
            word.centerX < leftLimit &&
                word.centerY > page.imageHeight * 0.10f &&
                word.centerY < page.imageHeight * 0.98f &&
                word.text.any { it.isLetter() } &&
                word.widthForParser() >= word.height * 0.42f
        }
        val directDays = dayWords.mapNotNull { word ->
            val day = findDay(word.text) ?: return@mapNotNull null
            day to word.centerY
        }
        val recoveredDays = if (directDays.map { it.first }.distinct().size < 3) {
            findVerticalDayAnchors(
                dayWords, page.imageWidth, page.imageHeight, leftLimit
            )
        } else emptyList()
        val observedAnchors = collapseDayAnchors(directDays + recoveredDays, page.imageHeight)
        if (observedAnchors.size < 3) return emptyMap()

        // This recognizer is selected only for a five-row weekly table.
        // Missing day labels may be inferred from the vertical rhythm, but no
        // missing subjects are ever invented.
        val anchors = inferOrderedDayAnchors(
            observedAnchors, expectedDays = 5, imageHeight = page.imageHeight
        ).ifEmpty { observedAnchors }
        if (anchors.map { it.first }.distinct().size < 5) return emptyMap()

        val dayGutterRight = dayWords.filter { findDay(it.text) != null }
            .maxOfOrNull { it.right.toFloat() } ?: return emptyMap()
        val topDayY = anchors.minOf { it.second }

        val headerTokens = page.words.mapNotNull { word ->
            if (word.centerY >= topDayY - page.imageHeight * 0.025f) return@mapNotNull null
            if (word.centerX <= dayGutterRight) return@mapNotNull null
            val token = word.text.trim().trim('.', ',', ':', ';', '#')
            val number = token.filter { it.isDigit() }.toIntOrNull() ?: return@mapNotNull null
            if (number !in 1..16 || token.any { it.isLetter() }) return@mapNotNull null
            number to word
        }
        if (headerTokens.size < 3) return emptyMap()

        // Keep only the densest horizontal row of period numbers.
        val headerRows = mutableListOf<MutableList<Pair<Int, OcrWord>>>()
        headerTokens.sortedBy { it.second.centerY }.forEach { token ->
            val target = headerRows.lastOrNull { row ->
                kotlin.math.abs(
                    row.map { it.second.centerY }.average().toFloat() - token.second.centerY
                ) < page.imageHeight * 0.05f
            }
            if (target == null) headerRows.add(mutableListOf(token)) else target.add(token)
        }
        val numberRow = headerRows
            .filter { it.size >= 3 }
            .maxByOrNull { row -> row.size * 100 + row.map { it.first }.distinct().size }
            ?: return emptyMap()

        val clusters = mutableListOf<MutableList<Pair<Int, OcrWord>>>()
        numberRow.sortedBy { it.second.centerX }.forEach { token ->
            val previous = clusters.lastOrNull()
            if (previous == null ||
                kotlin.math.abs(
                    previous.map { it.second.centerX }.average().toFloat() - token.second.centerX
                ) > page.imageWidth * 0.025f
            ) {
                clusters.add(mutableListOf(token))
            } else {
                previous.add(token)
            }
        }
        // OCR may misread a period number (for example 8 as 3 or 10 as 1).
        // Use the physical left-to-right header positions as the primary signal.
        val headings = clusters.mapNotNull { cluster ->
            cluster.maxByOrNull { it.second.confidence }
        }.sortedBy { it.second.centerX }
        if (headings.size < 3) return emptyMap()

        val xCenters = headings.map { it.second.centerX }.sorted()
        val adjacentGaps = xCenters.zipWithNext { left, right -> right - left }
            .filter { it > page.imageWidth * 0.025f && it < page.imageWidth * 0.30f }
        if (adjacentGaps.isEmpty()) return emptyMap()

        // A missing header creates a 2x gap. The median of adjacent gaps still
        // recovers the normal period width when most headings were detected.
        val columnWidth = adjacentGaps.sorted().let { it[it.size / 2] }
        if (columnWidth < page.imageWidth * 0.025f) return emptyMap()

        val leftmostHeaderNumber = headings.first().first.coerceIn(1, 16)
        val repeatedNumbers = headings.groupingBy { it.first }.eachCount().values.any { it > 1 }
        val missingLeadingColumns = if (!repeatedNumbers && leftmostHeaderNumber in 2..3) {
            leftmostHeaderNumber - 1
        } else 0
        val firstCenter = xCenters.first() - missingLeadingColumns * columnWidth
        val maxHeaderNumber = headings.maxOf { it.first }.coerceIn(1, 16)

        val lastDayY = anchors.maxOf { it.second }
        val bodyBottom = lastDayY + page.imageHeight * 0.09f
        val bodyRight = page.words.asSequence()
            .filter {
                it.centerY > topDayY &&
                    it.centerY < bodyBottom &&
                    it.centerX > dayGutterRight &&
                    it.height >= page.imageHeight * 0.010f &&
                    it.text.any { ch -> ch.isLetter() }
            }
            .map { it.right.toFloat() }
            .maxOrNull() ?: (firstCenter + columnWidth * (maxHeaderNumber - 0.5f))

        val estimatedCount = (
            kotlin.math.floor((bodyRight - firstCenter) / columnWidth).toInt() + 1
        ).coerceIn(1, 16)

        // Keep blank trailing columns from the printed header, but do not add
        // columns merely because a teacher caption or table border reaches right.
        val columnCount = maxOf(headings.size, maxHeaderNumber, estimatedCount).coerceIn(3, 16)
        val centers = (0 until columnCount).map { firstCenter + it * columnWidth }

        val xBounds = mutableListOf<Float>()
        xBounds.add(maxOf(dayGutterRight + 1f, centers.first() - columnWidth * 0.52f))
        for (index in 1 until centers.size) {
            xBounds.add((centers[index - 1] + centers[index]) / 2f)
        }
        xBounds.add(minOf(page.imageWidth.toFloat(), centers.last() + columnWidth * 0.52f))

        val sortedAnchors = anchors.sortedBy { it.second }
        val result = mutableMapOf<Int, MutableList<Lesson>>()
        sortedAnchors.forEachIndexed { dayIndex, (day, centerY) ->
            val previous = sortedAnchors.getOrNull(dayIndex - 1)?.second
            val next = sortedAnchors.getOrNull(dayIndex + 1)?.second
            val rowGap = when {
                previous != null && next != null ->
                    ((centerY - previous) + (next - centerY)) / 2f
                next != null -> next - centerY
                previous != null -> centerY - previous
                else -> page.imageHeight / 5f
            }.coerceAtLeast(page.imageHeight * 0.07f)

            val rowTop = if (previous == null) {
                (centerY - rowGap * 0.52f).coerceAtLeast(0f)
            } else {
                (previous + centerY) / 2f
            }
            val rowBottom = if (next == null) {
                (centerY + rowGap * 0.52f).coerceAtMost(page.imageHeight.toFloat())
            } else {
                (centerY + next) / 2f
            }

            // Teacher names, room numbers and footnotes are printed near the
            // bottom of each cell. Subject text occupies the upper part.
            val subjectBottom = rowTop + (rowBottom - rowTop) * 0.80f
            val lessons = mutableListOf<Lesson>()

            // If a printed subject box crosses a period boundary, that box
            // spans multiple columns (for example a double/group lesson).
            // Merge those neighboring columns before counting the physical cell.
            val columnGroups = mutableListOf<IntRange>()
            var groupStart = 0
            for (boundaryIndex in 1 until centers.size) {
                val boundary = xBounds[boundaryIndex]
                val tolerance = maxOf(2f, page.imageWidth * 0.003f)
                val crossingSubject = page.words.any { word ->
                    word.centerY >= rowTop + (rowBottom - rowTop) * 0.03f &&
                        word.centerY < subjectBottom &&
                        word.height >= maxOf(9f, (rowBottom - rowTop) * 0.15f) &&
                        word.text.any { it.isLetter() } &&
                        word.left < boundary - tolerance &&
                        word.right > boundary + tolerance
                }
                if (!crossingSubject) {
                    columnGroups.add(groupStart until boundaryIndex)
                    groupStart = boundaryIndex
                }
            }
            columnGroups.add(groupStart until centers.size)

            columnGroups.forEach { columns ->
                val left = xBounds[columns.first]
                val right = xBounds[columns.last + 1]
                val cellWords = page.words.filter { word ->
                    word.centerY >= rowTop + (rowBottom - rowTop) * 0.03f &&
                        word.centerY < subjectBottom &&
                        word.centerX >= left &&
                        word.centerX < right &&
                        word.text.any { it.isLetter() } &&
                        word.height >= 6f
                }
                if (cellWords.isEmpty()) return@forEach

                val cellLines = groupWordsIntoLines(cellWords)
                if (cellLines.isEmpty()) return@forEach
                val lineHeights = cellLines.map { line ->
                    line.words.map { it.height.toFloat() }.sorted()
                        .let { it[it.size / 2] }
                }.sorted()
                if (lineHeights.isEmpty()) return@forEach

                val mainLineHeight = lineHeights[
                    (lineHeights.size * 0.75f).toInt().coerceIn(0, lineHeights.lastIndex)
                ]
                val minWordHeight = maxOf(8f, mainLineHeight * 0.62f)

                val parts = cellLines.sortedBy { it.centerY }.mapNotNull { line ->
                    val mainWords = line.words.filter { word ->
                        word.height >= minWordHeight && word.text.any { it.isLetter() }
                    }
                    if (mainWords.isEmpty()) null
                    else mainWords.sortedBy { it.left }.joinToString(" ") { it.text }
                }.map { cleanSubject(it) }
                    .filter { it.length >= 2 && !isNoise(it) }

                if (parts.isEmpty()) return@forEach

                // Subgroup labels are often repeated with tiny OCR variations
                // (e.g. "Труд" / "РУД"). Collapse exact and near-identical copies.
                val uniqueParts = mutableListOf<String>()
                parts.forEach { part ->
                    val key = normalizeSubjectKey(part)
                    val duplicateIndex = uniqueParts.indexOfFirst { existing ->
                        val existingKey = normalizeSubjectKey(existing)
                        existingKey == key ||
                            (minOf(existingKey.length, key.length) >= 3 &&
                                editDistance(existingKey, key) <= 1)
                    }
                    if (duplicateIndex < 0) {
                        uniqueParts.add(part)
                    } else if (part.length > uniqueParts[duplicateIndex].length) {
                        uniqueParts[duplicateIndex] = part
                    }
                }

                val subject = canonicalizeSchoolSubject(
                    cleanSubject(uniqueParts.joinToString(" "))
                )
                if (subject.length >= 2 &&
                    !isNoise(subject) &&
                    !looksLikeHeader(subject) &&
                    !subject.matches(Regex("""[0-9.,:/ -]+"""))
                ) {
                    lessons.add(Lesson(subject, "", "", ""))
                }
            }
            result[day] = lessons
        }

        val total = result.values.sumOf { it.size }
        // Keep all five weekday bands even when an individual row has no
        // confident subject yet. The preview must not silently drop a day.
        // A minimum amount of real cell text is still required to avoid
        // treating an unrelated ruled page as a timetable.
        return if (result.size == 5 && total >= 8) {
            result.mapValues { (_, lessons) -> lessons.toList() }
        } else emptyMap()
    }

    private fun normalizeSubjectKey(value: String): String =
        value.uppercase(Locale.ROOT).replace('Ё', 'Е')
            .filter { it.isLetterOrDigit() }

    private fun canonicalizeSchoolSubject(raw: String): String {
        val cleaned = cleanSubject(raw)
        val visuallyNormalized = cleaned.uppercase(Locale.ROOT)
            .replace('Ё', 'Е')
            .map { ch ->
                when (ch) {
                    'A' -> 'А'
                    'B' -> 'В'
                    'C' -> 'С'
                    'E' -> 'Е'
                    'H' -> 'Н'
                    'K' -> 'К'
                    'M' -> 'М'
                    'O' -> 'О'
                    'P' -> 'Р'
                    'T' -> 'Т'
                    'X' -> 'Х'
                    'Y' -> 'У'
                    else -> ch
                }
            }.joinToString("")
        val key = visuallyNormalized.filter { it.isLetter() || it == '-' }
        return when (key.replace("-", "").replace(" ", "")) {
            "ВД" -> "ВД"
            "РОВ" -> "РоВ"
            "АЯ" -> "АЯ"
            "РЯ" -> "РЯ"
            "ГЕОГ", "ГЕОГР", "ГЕОГП", "ЕОГР" -> "ГЕОГР"
            "ЛИТ" -> "ЛИТ"
            "ФИЗРА", "ФИЗР" -> "ФИЗРА"
            "ИСТ" -> "ИСТ"
            "ИЗО" -> "ИЗО"
            "ИНФ" -> "ИНФ"
            "АЛГ" -> "АЛГ"
            "ТРУД" -> "ТРУД"
            "ЗАУЧМАТ" -> "ЗаУч Мат"
            "ГЕОМ" -> "ГЕОМ"
            "ВИС" -> "ВИС"
            "ОРФ" -> "ОРФ"
            "РМГ" -> "Р-МГ"
            "МУЗ" -> "МУЗ"
            "БИО", "ИО" -> "БИО"
            "ФИЗ" -> "ФИЗ"
            else -> cleaned
        }
    }

    private fun editDistance(left: String, right: String): Int {
        val previous = IntArray(right.length + 1) { it }
        val current = IntArray(right.length + 1)
        for (i in left.indices) {
            current[0] = i + 1
            for (j in right.indices) {
                val cost = if (left[i] == right[j]) 0 else 1
                current[j + 1] = minOf(
                    current[j] + 1,
                    previous[j + 1] + 1,
                    previous[j] + cost
                )
            }
            for (j in previous.indices) previous[j] = current[j]
        }
        return previous[right.length]
    }

    private fun OcrWord.widthForParser(): Int = (right - left).coerceAtLeast(1)

    /**
     * Parses the transposed timetable layout: weekdays are column headers,
     * while lesson rows run downward. Supports both numbered rows and simple
     * one-subject-per-line columns.
     */
    fun parseDayColumnGrid(page: OcrPage): Map<Int, List<Lesson>> {
        if (page.words.size < 18 || page.imageWidth <= 0 || page.imageHeight <= 0) return emptyMap()
        val headerWords = page.words.filter { word ->
            word.centerY < page.imageHeight * 0.38f &&
                word.text.any { it.isLetter() } &&
                findDay(word.text) != null &&
                word.widthForParser() >= word.height * 0.48f
        }
        val headers = headerWords.mapNotNull { word ->
            val day = findDay(word.text) ?: return@mapNotNull null
            day to word
        }.distinctBy { it.first }.sortedBy { it.second.centerX }
        if (headers.size < 3) return emptyMap()
        val headerY = headers.map { it.second.centerY }.average().toFloat()
        if (headers.maxOf { kotlin.math.abs(it.second.centerY - headerY) } > page.imageHeight * 0.10f) return emptyMap()

        val xBounds = mutableListOf(0f)
        for (index in 1 until headers.size) {
            xBounds.add((headers[index - 1].second.centerX + headers[index].second.centerX) / 2f)
        }
        xBounds.add(page.imageWidth.toFloat())
        val bodyTop = headers.maxOf { it.second.bottom } + page.imageHeight * 0.008f
        val bodyLines = groupWordsIntoLines(page.words.filter { it.centerY > bodyTop })
        if (bodyLines.isEmpty()) return emptyMap()

        // Optional numbered row labels in the narrow left gutter.
        val rowNumbers = page.words.mapNotNull { word ->
            if (word.centerX > page.imageWidth * 0.16f || word.centerY <= bodyTop) return@mapNotNull null
            val digits = word.text.trim().trim('.', ')', ':').filter { it.isDigit() }
            val number = digits.toIntOrNull() ?: return@mapNotNull null
            if (number !in 1..16 || word.text.any { it.isLetter() }) return@mapNotNull null
            number to word.centerY
        }.distinctBy { it.first }.sortedBy { it.second }
        val rowAnchors = rowNumbers.map { it.second }

        val result = mutableMapOf<Int, MutableList<Lesson>>()
        headers.forEachIndexed { dayIndex, (day, header) ->
            val left = xBounds[dayIndex]
            val right = xBounds[dayIndex + 1]
            val lessons = mutableListOf<Lesson>()

            if (rowAnchors.size >= 3) {
                rowAnchors.forEachIndexed { rowIndex, centerY ->
                    val previous = rowAnchors.getOrNull(rowIndex - 1)
                    val next = rowAnchors.getOrNull(rowIndex + 1)
                    val gap = when {
                        previous != null && next != null -> ((centerY - previous) + (next - centerY)) / 2f
                        next != null -> next - centerY
                        previous != null -> centerY - previous
                        else -> page.imageHeight / 6f
                    }.coerceAtLeast(page.imageHeight * 0.025f)
                    val top = if (previous == null) (centerY - gap * 0.55f).coerceAtLeast(bodyTop) else (previous + centerY) / 2f
                    val bottom = if (next == null) (centerY + gap * 0.55f).coerceAtMost(page.imageHeight.toFloat()) else (centerY + next) / 2f
                    val subject = extractCellSubject(page.words, left, right, top, bottom, page.imageHeight)
                    if (subject.isNotBlank()) lessons.add(Lesson(subject, "", "", ""))
                }
            } else {
                // Without explicit period numbers, use separate text rows in each
                // weekday column. This is intentionally conservative: it will not
                // merge a caption from a neighboring day into the subject.
                val columnWords = page.words.filter { word ->
                    word.centerX >= left && word.centerX < right && word.centerY > bodyTop &&
                        word.text.any { it.isLetter() }
                }
                val lines = groupWordsIntoLines(columnWords)
                val mainHeight = lines.map { line ->
                    line.words.map { it.height }.sorted().let { it[it.size / 2] }
                }.maxOrNull()?.toFloat() ?: 0f
                lines.sortedBy { it.centerY }.forEach { line ->
                    val words = line.words.filter { it.height >= mainHeight * 0.52f && it.confidence >= 8f }
                    val subject = cleanSubject(words.sortedBy { it.left }.joinToString(" ") { it.text })
                    if (subject.length >= 2 && !isNoise(subject) && !looksLikeHeader(subject)) {
                        lessons.add(Lesson(subject, "", "", ""))
                    }
                }
            }
            if (lessons.isNotEmpty()) result[day] = lessons
        }

        val parsed = result.filterValues { it.isNotEmpty() }
        return if (parsed.size >= 3 && parsed.values.sumOf { it.size } >= 5) parsed else emptyMap()
    }

    private fun extractCellSubject(
        words: List<OcrWord>, left: Float, right: Float, top: Float, bottom: Float, imageHeight: Int
    ): String {
        val selected = words.filter { word ->
            word.centerX >= left && word.centerX < right && word.centerY >= top && word.centerY < bottom &&
                word.text.any { it.isLetter() }
        }
        if (selected.isEmpty()) return ""
        val lines = groupWordsIntoLines(selected)
        val mainHeight = lines.map { line -> line.words.map { it.height }.sorted().let { it[it.size / 2] } }
            .maxOrNull()?.toFloat() ?: return ""
        val parts = lines.sortedBy { it.centerY }.mapNotNull { line ->
            val mainWords = line.words.filter { it.height >= mainHeight * 0.52f && it.confidence >= 8f }
            if (mainWords.isEmpty()) null else mainWords.sortedBy { it.left }.joinToString(" ") { it.text }
        }
        return cleanSubject(parts.joinToString(" "))
    }
    /**
     * Reads multi-class school timetables by word coordinates. The class headers
     * define the column centers; weekday labels in the left margin define row bands.
     * If the image is not this kind of grid, the caller should use parseLessons().
     */
    fun parseGradeColumns(page: OcrPage): List<GradeSchedule> {
        if (page.words.size < 20 || page.imageWidth <= 0 || page.imageHeight <= 0) return emptyList()
        val lines = groupWordsIntoLines(page.words)
        if (lines.isEmpty()) return emptyList()

        // In school tables, Tesseract often reads class headings as "5x", "6Kq",
        // or just "10", without the word "кл". The grade is therefore detected
        // from the numeric part of words in the top header band.
        val headerWords = page.words.filter { it.centerY < page.imageHeight * 0.18f }
        val classLefts = mutableMapOf<Int, MutableList<Float>>()
        headerWords.forEach { word ->
            val grade = word.text.filter { it.isDigit() }.toIntOrNull()
            if (grade != null && grade in 5..11) {
                val nearbyClassWord = headerWords.firstOrNull { other ->
                    other !== word &&
                        other.text.lowercase().contains("кл") &&
                        kotlin.math.abs(other.centerY - word.centerY) < maxOf(word.height, other.height) &&
                        kotlin.math.abs(other.left - word.right) < page.imageWidth * 0.035f
                }
                val headerLeft = if (nearbyClassWord != null) {
                    minOf(word.left, nearbyClassWord.left).toFloat()
                } else {
                    word.left.toFloat()
                }
                classLefts.getOrPut(grade) { mutableListOf() }.add(headerLeft)
            }
        }

        val detectedClasses = classLefts.mapNotNull { (grade, positions) ->
            if (positions.isEmpty()) null else grade to positions.average().toFloat()
        }.distinctBy { it.first }.sortedBy { it.first }
        if (detectedClasses.size < 2) return emptyList()

        val minClassX = detectedClasses.minOf { it.second }
        val dayAnchors = findVerticalDayAnchors(
            page.words, page.imageWidth, page.imageHeight,
            minClassX - page.imageWidth * 0.008f
        )
        val anchors = inferOrderedDayAnchors(
            collapseDayAnchors(dayAnchors, page.imageHeight),
            expectedDays = 5,
            imageHeight = page.imageHeight
        )
        if (anchors.size < 3) return emptyList()

        // Keep every detected class heading as a real anchor.
        val firstGrade = detectedClasses.first().first
        val lastGrade = detectedClasses.last().first
        val classCount = lastGrade - firstGrade + 1
        if (classCount !in 2..8) return emptyList()

        fun classX(grade: Int): Float {
            detectedClasses.firstOrNull { it.first == grade }?.let { return it.second }
            val lower = detectedClasses.lastOrNull { it.first < grade }
            val upper = detectedClasses.firstOrNull { it.first > grade }
            if (lower == null) return upper?.second ?: 0f
            if (upper == null) return lower.second
            val fraction = (grade - lower.first).toFloat() / (upper.first - lower.first)
            return lower.second + (upper.second - lower.second) * fraction
        }

        val inferredClasses = (firstGrade..lastGrade).map { grade -> grade to classX(grade) }
        val steps = inferredClasses.zipWithNext { left, right -> right.second - left.second }
            .filter { it > page.imageWidth * 0.06f && it < page.imageWidth * 0.28f }
        if (steps.isEmpty()) return emptyList()
        val typicalColumnWidth = steps.sorted().let { it[it.size / 2] }

        // Repeated numbered lesson entries (1., 2., 3., ...) reveal the actual
        // left edge of each subject column even when intermediate class headings
        // are missed by OCR. Prefer these measured positions when all columns
        // have a stable cluster; otherwise interpolate from the class headings.
        val measuredStarts = findNumberedColumnStarts(page)
        val xBoundaries = mutableListOf<Float>()
        if (measuredStarts.size == classCount) {
            xBoundaries.add((measuredStarts.first() - page.imageWidth * 0.007f).coerceAtLeast(0f))
            for (index in 1 until measuredStarts.size) {
                val boundary = measuredStarts[index] - page.imageWidth * 0.012f
                xBoundaries.add(boundary.coerceAtLeast(xBoundaries.last() + 1f))
            }
            xBoundaries.add(page.imageWidth.toFloat())
        } else {
            xBoundaries.add((inferredClasses.first().second - page.imageWidth * 0.006f).coerceAtLeast(0f))
            for (index in 1 until inferredClasses.size) {
                val boundary = inferredClasses[index].second - page.imageWidth * 0.003f
                xBoundaries.add(boundary.coerceAtLeast(xBoundaries.last() + 1f))
            }
            xBoundaries.add((inferredClasses.last().second + typicalColumnWidth).coerceAtMost(page.imageWidth.toFloat()))
        }
        val classes = inferredClasses

        return classes.mapIndexedNotNull { classIndex, (grade, _) ->
            val dayMap = (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
            anchors.forEachIndexed { dayIndex, (day, centerY) ->
                val previousCenter = anchors.getOrNull(dayIndex - 1)?.second
                val nextCenter = anchors.getOrNull(dayIndex + 1)?.second
                val averageGap = when {
                    previousCenter != null && nextCenter != null ->
                        ((centerY - previousCenter) + (nextCenter - centerY)) / 2f
                    nextCenter != null -> nextCenter - centerY
                    previousCenter != null -> centerY - previousCenter
                    else -> page.imageHeight / 5f
                }.coerceAtLeast(page.imageHeight * 0.07f)
                val top = if (previousCenter == null) {
                    (centerY - averageGap * 0.55f).coerceAtLeast(0f)
                } else {
                    (previousCenter + centerY) / 2f
                }
                val bottom = if (nextCenter == null) {
                    (centerY + averageGap * 0.55f).coerceAtMost(page.imageHeight.toFloat())
                } else {
                    (centerY + nextCenter) / 2f
                }
                val left = xBoundaries[classIndex]
                val right = xBoundaries[classIndex + 1]

                val cellText = extractCellSubject(
                    page.words, left, right, top, bottom, page.imageHeight
                )
                val subjects = splitNumberedItems(cellText)
                    .map { cleanSubject(it) }
                    .filter { it.length >= 2 && !isNoise(it) && !looksLikeHeader(it) }

                val target = dayMap[day]!!
                subjects.forEach { subject ->
                    if (target.isEmpty() || !target.last().subject.equals(subject, true)) {
                        target.add(Lesson(subject, "", "", ""))
                    }
                }
            }
            val nonEmpty = dayMap.filterValues { it.isNotEmpty() }
            if (nonEmpty.values.sumOf { it.size } < 4) null
            else GradeSchedule("$grade класс", nonEmpty)
        }
    }

    /**
     * Handles single-group college tables where weekday names are printed vertically
     * down the left edge and lesson subjects are in one wide column to the right.
     */
    fun parseSingleGroupTable(page: OcrPage): Map<Int, List<Lesson>> {
        if (page.words.size < 12 || page.imageWidth <= 0 || page.imageHeight <= 0) return emptyMap()
        if (hasHorizontalPeriodHeader(page)) return emptyMap()
        // Do not mistake the first class column of a multi-class school grid
        // for the lesson column of a single-group college timetable.
        val possibleGradeHeaders = page.words.count { word ->
            word.centerY < page.imageHeight * 0.18f &&
                word.text.filter { it.isDigit() }.toIntOrNull() in 5..11
        }
        if (possibleGradeHeaders >= 2) return emptyMap()

        val gutterLimit = page.imageWidth * 0.22f
        val dayWords = page.words.filter { word -> word.centerX < gutterLimit }
        val rawAnchors = findVerticalDayAnchors(
            dayWords, page.imageWidth, page.imageHeight, gutterLimit
        )
        val directAnchors = collapseDayAnchors(rawAnchors, page.imageHeight)
        val anchors = inferOrderedDayAnchors(directAnchors, expectedDays = 6, imageHeight = page.imageHeight)
            .ifEmpty { directAnchors }
        if (anchors.size < 3) return emptyMap()

        val lines = groupWordsIntoLines(page.words)
        val dayColumnRight = dayWords.filter { word ->
            findDay(word.text) != null
        }.maxOfOrNull { it.right } ?: return emptyMap()
        val contentStart = dayColumnRight + maxOf(3f, page.imageWidth * 0.012f)
        val result = mutableMapOf<Int, MutableList<Lesson>>()

        anchors.forEachIndexed { dayIndex, (day, centerY) ->
            val previousCenter = anchors.getOrNull(dayIndex - 1)?.second
            val nextCenter = anchors.getOrNull(dayIndex + 1)?.second
            val averageGap = when {
                previousCenter != null && nextCenter != null ->
                    ((centerY - previousCenter) + (nextCenter - centerY)) / 2f
                nextCenter != null -> nextCenter - centerY
                previousCenter != null -> centerY - previousCenter
                else -> page.imageHeight / 5f
            }.coerceAtLeast(page.imageHeight * 0.07f)
            val top = if (previousCenter == null) (centerY - averageGap * 0.55f).coerceAtLeast(0f)
                else (previousCenter + centerY) / 2f
            val bottom = if (nextCenter == null) (centerY + averageGap * 0.55f).coerceAtMost(page.imageHeight.toFloat())
                else (centerY + nextCenter) / 2f

            val lessons = mutableListOf<Lesson>()
            val cellText = extractCellSubject(
                page.words, contentStart, page.imageWidth.toFloat(), top, bottom, page.imageHeight
            )
            splitNumberedItems(cellText).forEach { raw ->
                val normalized = raw.replace(Regex("""^\\s*\\d{1,2}\\s*[.)]?\\s*"""), "").trim()
                val roomMatch = Regex("""\\s+(\\d{3,4})$""").find(normalized)
                val room = roomMatch?.groupValues?.getOrNull(1).orEmpty()
                val subject = cleanSubject(if (roomMatch != null) normalized.removeRange(roomMatch.range) else normalized)
                if (subject.length >= 2 && !isNoise(subject) && !looksLikeHeader(subject) &&
                    lessons.none { it.subject.equals(subject, true) && it.cabinet == room }) {
                    lessons.add(Lesson(subject, "", "", room))
                }
            }
            if (lessons.isNotEmpty()) result[day] = lessons
        }
        return result.filterValues { it.isNotEmpty() }
    }

    private fun findNumberedColumnStarts(page: OcrPage): List<Float> {
        val numbered = page.words.filter { word ->
            word.centerY > page.imageHeight * 0.18f &&
                word.centerY < page.imageHeight * 0.96f &&
                word.centerX > page.imageWidth * 0.12f &&
                word.centerX < page.imageWidth * 0.96f &&
                word.confidence >= 12f &&
                Regex("""^(?:[1-9]|1[0-2])[.)](?:$|\S.*)""").containsMatchIn(word.text.trim())
        }.sortedBy { it.left }

        val tolerance = maxOf(10f, page.imageWidth * 0.016f)
        val clusters = mutableListOf<MutableList<OcrWord>>()
        numbered.forEach { word ->
            val target = clusters.lastOrNull { group ->
                val center = group.map { it.left.toFloat() }.sorted()
                    .let { it[it.size / 2] }
                kotlin.math.abs(center - word.left) <= tolerance
            }
            if (target == null) clusters.add(mutableListOf(word)) else target.add(word)
        }

        return clusters.mapNotNull { group ->
            if (group.size < 3) null
            else group.map { it.left.toFloat() }.sorted()
                .let { it[it.size / 2] }
        }.sorted()
    }

    private fun findVerticalDayAnchors(
        words: List<OcrWord>,
        imageWidth: Int,
        imageHeight: Int,
        maxX: Float
    ): List<Pair<Int, Float>> {
        val candidates = words.filter { word ->
            word.centerX < maxX &&
                word.centerX > imageWidth * 0.045f &&
                word.centerY > imageHeight * 0.12f &&
                word.centerY < imageHeight * 0.98f &&
                word.text.lowercase().replace('ё', 'е').all { it in 'а'..'я' } &&
                word.text.length <= 14
        }

        val direct = candidates.mapNotNull { word ->
            val day = findDay(word.text) ?: return@mapNotNull null
            day to word.centerY
        }.toMutableList()

        // In some photographed tables a vertical weekday label is recognized as
        // separate one-letter words ("в" above "т"). Join nearby glyphs in the
        // narrow weekday gutter before trying to map the abbreviation.
        val glyphs = candidates.filter { it.text.length == 1 }
            .sortedBy { it.centerY }
        val clusters = mutableListOf<MutableList<OcrWord>>()
        glyphs.forEach { word ->
            val cluster = clusters.lastOrNull { group ->
                val center = group.map { it.centerY }.average().toFloat()
                kotlin.math.abs(center - word.centerY) <= maxOf(
                    imageHeight * 0.018f,
                    maxOf(group.maxOf { it.height }, word.height) * 1.25f
                )
            }
            if (cluster == null) clusters.add(mutableListOf(word)) else cluster.add(word)
        }

        clusters.forEach { group ->
            val text = group.sortedBy { it.centerY }.joinToString("") {
                it.text.lowercase().replace('ё', 'е')
            }
            val day = when (text) {
                "пн", "пп" -> 1
                "вт", "вг" -> 2
                "ср", "сг" -> 3
                "чт", "чг" -> 4
                "пт", "пг" -> 5
                "сб", "св" -> 6
                "вс" -> 7
                "с" -> 3
                "ч" -> 4
                else -> findDay(text)
            }
            if (day != null) {
                val center = group.map { it.centerY }.average().toFloat()
                if (direct.none { it.first == day && kotlin.math.abs(it.second - center) < imageHeight * 0.025f }) {
                    direct.add(day to center)
                }
            }
        }
        return direct.sortedBy { it.second }
    }

    /**
     * If three or more weekday labels survive OCR, use their vertical order to
     * estimate the missing rows in a Monday-Friday / Monday-Saturday grid. The
     * estimate is accepted only when the observed labels follow a near-linear
     * top-to-bottom order; otherwise the parser keeps only actual anchors.
     */
    private fun inferOrderedDayAnchors(
        anchors: List<Pair<Int, Float>>,
        expectedDays: Int,
        imageHeight: Int
    ): List<Pair<Int, Float>> {
        val valid = anchors.filter { it.first in 1..expectedDays }.distinctBy { it.first }.sortedBy { it.first }
        if (valid.size < 3) return emptyList()

        val slopes = mutableListOf<Float>()
        for (i in valid.indices) {
            for (j in i + 1 until valid.size) {
                val dayDelta = valid[j].first - valid[i].first
                val yDelta = valid[j].second - valid[i].second
                if (dayDelta > 0 && yDelta > 0) slopes.add(yDelta / dayDelta)
            }
        }
        if (slopes.isEmpty()) return emptyList()
        val step = slopes.sorted().let { it[it.size / 2] }
        if (step < imageHeight * 0.06f || step > imageHeight * 0.35f) return emptyList()

        val intercepts = valid.map { it.second - step * (it.first - 1) }.sorted()
        val intercept = intercepts[intercepts.size / 2]
        val maxResidual = valid.maxOf { anchor ->
            kotlin.math.abs(anchor.second - (intercept + step * (anchor.first - 1)))
        }
        if (maxResidual > imageHeight * 0.10f) return emptyList()

        return (1..expectedDays).map { day ->
            day to (intercept + step * (day - 1)).coerceIn(0f, imageHeight.toFloat())
        }
    }

    private fun collapseDayAnchors(
        values: List<Pair<Int, Float>>,
        imageHeight: Int
    ): List<Pair<Int, Float>> {
        val result = mutableListOf<Pair<Int, Float>>()
        values.sortedBy { it.second }.forEach { value ->
            val previous = result.lastOrNull()
            if (previous == null || previous.first != value.first ||
                kotlin.math.abs(previous.second - value.second) > imageHeight * 0.025f) {
                result.add(value)
            }
        }
        return result
    }

    fun parseLessons(text: String): Map<Int, List<Lesson>> {
        val result = (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
        var activeDay: Int? = null

        text.lines().forEach { raw ->
            val line = raw.replace('\t', ' ').replace(Regex("""[ ]{2,}"""), "  ").trim()
            if (line.isBlank()) return@forEach
            if (looksLikeHeader(line)) return@forEach

            val cells = line.split(Regex("""\s{2,}|[|¦]"""))
                .map { it.trim() }.filter { it.isNotBlank() }
            val daysInCells = cells.mapNotNull { findDay(it) }.distinct()
            val foundDays = findDays(line)

            if (daysInCells.size == 1) {
                activeDay = daysInCells.first()
            } else if (foundDays.size == 1) {
                activeDay = foundDays.first()
            } else if (foundDays.size > 1 || daysInCells.size > 1) {
                activeDay = null
            }

            val day = activeDay ?: return@forEach
            val time = timeRange.find(normalizeTimeCharacters(line))
            val noDayText = removeDayLabels(line)
            val source = if (time != null) noDayText.replace(time.value, " ") else noDayText

            // Column spacing from Tesseract is useful: split cells first, then split
            // numbered lessons inside each cell. It avoids joining a full day into
            // one long subject string.
            val sourceCells = if (cells.size > 1) cells else listOf(source)
            sourceCells.forEach { cell ->
                val withoutRoom = cell.replace(
                    Regex("""(?:каб(?:инет)?\.?|ауд(?:итория)?\.?)\s*[\w/-]+""", RegexOption.IGNORE_CASE),
                    " "
                )
                splitNumberedItems(withoutRoom).forEach { piece ->
                    val finalSubject = cleanSubject(piece)
                    if (finalSubject.length >= 2 && !isNoise(finalSubject) && !looksLikeHeader(finalSubject)) {
                        val target = result[day]!!
                        if (target.none {
                                it.subject.equals(finalSubject, true) &&
                                    it.start == (time?.let { t -> normalizeTime(t.groupValues[1], t.groupValues[2]) } ?: "") &&
                                    it.end == (time?.let { t -> normalizeTime(t.groupValues[3], t.groupValues[4]) } ?: "")
                            }) {
                            val start = time?.let { normalizeTime(it.groupValues[1], it.groupValues[2]) } ?: ""
                            val end = time?.let { normalizeTime(it.groupValues[3], it.groupValues[4]) } ?: ""
                            target.add(Lesson(finalSubject, start, end, ""))
                        }
                    }
                }
            }
        }

        return result.mapValues { (_, lessons) ->
            lessons.sortedWith(compareBy<Lesson> { it.start.isBlank() }.thenBy { it.start })
        }.filterValues { it.isNotEmpty() }
    }

    private fun groupWordsIntoLines(words: List<OcrWord>): List<OcrTextLine> {
        val lines = mutableListOf<MutableList<OcrWord>>()
        words.sortedWith(compareBy<OcrWord> { it.centerY }.thenBy { it.left }).forEach { word ->
            val target = lines.lastOrNull { line ->
                val top = line.minOf { it.top }
                val bottom = line.maxOf { it.bottom }
                val height = (bottom - top).coerceAtLeast(1)
                val overlap = minOf(bottom, word.bottom) - maxOf(top, word.top)
                overlap >= minOf(height, word.height) * 0.30f ||
                    kotlin.math.abs((top + bottom) / 2f - word.centerY) < maxOf(7f, minOf(height, word.height) * 0.45f)
            }
            if (target == null) lines.add(mutableListOf(word)) else target.add(word)
        }
        return lines.map { group ->
            val sorted = group.sortedBy { it.left }
            OcrTextLine(
                words = sorted,
                text = sorted.joinToString(" ") { it.text },
                left = sorted.minOf { it.left },
                top = sorted.minOf { it.top },
                right = sorted.maxOf { it.right },
                bottom = sorted.maxOf { it.bottom }
            )
        }.sortedBy { it.top }
    }

    private fun findDays(text: String): List<Int> {
        val normalized = normalizeDayText(text)
        val found = dayPatterns.mapIndexedNotNull { index, pattern ->
            if (pattern.containsMatchIn(normalized)) index + 1 else null
        }
        if (found.isNotEmpty()) return found.distinct()
        val compact = normalized.replace(Regex("""[^а-я]"""), "")
        val abbreviation = when (compact) {
            "пн" -> 1
            "вт" -> 2
            "ср" -> 3
            "чт" -> 4
            "пт" -> 5
            "сб" -> 6
            "вс" -> 7
            else -> null
        }
        return abbreviation?.let { listOf(it) } ?: emptyList()
    }

    private fun findDay(text: String): Int? = findDays(text).singleOrNull()

    private fun removeDayLabels(value: String): String {
        var result = normalizeDayText(value)
        dayPatterns.forEach { pattern -> result = pattern.replace(result, " ") }
        return result.replace(Regex("""\s+"""), " ").trim()
    }

    private fun normalizeDayText(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е')
            .replace('b', 'в')

    private fun normalizeTimeCharacters(value: String): String =
        value.replace(Regex("""(?i)(?<![а-яa-z0-9])[оo](?=\d)"""), "0")
            .replace(Regex("""(?i)(?<=\d)[оo](?=\d)"""), "0")
            .replace(Regex("""(?i)(?<=[:. ])[il|](?=\d)"""), "1")

    private fun normalizeTime(hour: String, minute: String): String =
        hour.padStart(2, '0') + ":" + minute.padStart(2, '0')

    private fun splitNumberedItems(value: String): List<String> {
        val marker = Regex("""(?<!\d)(?:[1-9]|1[0-2])\s*[.)]\s*""")
        val matches = marker.findAll(value).toList()
        if (matches.size < 2) return listOf(value)
        return matches.mapIndexedNotNull { index, match ->
            val end = matches.getOrNull(index + 1)?.range?.first ?: value.length
            value.substring(match.range.last + 1, end).trim().takeIf { it.isNotBlank() }
        }
    }

    private fun cleanSubject(value: String): String =
        value.replace(Regex("""^\s*[№#]?\s*\d{1,2}\s*[.)]?\s*"""), "")
            .replace(Regex("""\b(?:понедельник|вторник|среда|четверг|пятница|суббота|воскресенье|пн|вт|ср|чт|пт|сб|вс)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""[|¦]+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', '—', ':', ';', '.', ',', '•', '!', '\'', '’', '"')

    private fun looksLikeHeader(value: String): Boolean {
        val normalized = value.lowercase().replace('ё', 'е')
        return Regex("""расписан|предмет|день недели|класс|кабинет|аудитори""")
            .containsMatchIn(normalized)
    }


    private fun isNoise(value: String): Boolean {
        val normalized = value.lowercase().replace('ё', 'е').trim('.', ':', ';', ',')
        return normalized in setOf(
            "расписание", "предмет", "предметы", "день", "дни", "понедельник",
            "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье",
            "пн", "вт", "ср", "чт", "пт", "сб", "вс", "кл", "класс"
        ) || normalized.matches(Regex("""\d{1,2}"""))
    }
}
