package com.schoolwidget

data class BellScheduleSections(
    val weekdays: List<Pair<String, String>>,
    val saturday: List<Pair<String, String>>,
    val hasSaturdayHeader: Boolean,
    val hasWeekdayHeader: Boolean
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
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:понедел\w*|пн)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:вторник\w*|вт)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:сред\w*|ср)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:четверг\w*|чт)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:пятниц\w*|пт)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:суббот\w*|сб)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE),
        Regex("""(?<![А-Яа-яЁёA-Za-z])(?:воскрес\w*|вс)(?![А-Яа-яЁёA-Za-z])""", RegexOption.IGNORE_CASE)
    )

    fun parseBellScheduleSections(text: String): BellScheduleSections {
        val lines = text.lines()
        val saturdayHeader = Regex("""суббот""", RegexOption.IGNORE_CASE)
        val weekdayHeader = Regex("""будн|понедель|пон[-–— ]?пят|пн[-–— ]?пт""", RegexOption.IGNORE_CASE)
        val saturdayIndex = lines.indexOfFirst { saturdayHeader.containsMatchIn(it) }
        val weekdayIndex = lines.indexOfFirst { weekdayHeader.containsMatchIn(it) }

        if (saturdayIndex >= 0) {
            val nextWeekdayAfterSaturday = lines.indices.firstOrNull {
                it > saturdayIndex && weekdayHeader.containsMatchIn(lines[it])
            }
            val weekdayParts = mutableListOf<String>()
            weekdayParts += lines.take(saturdayIndex)
            if (nextWeekdayAfterSaturday != null) {
                weekdayParts += lines.drop(nextWeekdayAfterSaturday + 1)
            }
            val saturdayEnd = nextWeekdayAfterSaturday ?: lines.size
            val weekdayText = weekdayParts.joinToString("\n")
            val saturdayText = lines.subList(saturdayIndex + 1, saturdayEnd).joinToString("\n")
            val weekdayTimes = parseBellTimes(weekdayText)
            val saturdayTimes = parseBellTimes(saturdayText)
            return BellScheduleSections(
                weekdays = weekdayTimes,
                saturday = saturdayTimes,
                hasSaturdayHeader = true,
                hasWeekdayHeader = weekdayIndex >= 0 || weekdayTimes.isNotEmpty()
            )
        }

        val all = parseBellTimes(text)
        return BellScheduleSections(
            weekdays = all,
            saturday = emptyList(),
            hasSaturdayHeader = false,
            hasWeekdayHeader = weekdayIndex >= 0
        )
    }

    fun parseBellTimes(text: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        text.lines().forEach { rawLine ->
            // OCR commonly confuses O/О with zero and I/l with one inside times.
            val line = normalizeTimeCharacters(rawLine)
            timeRange.findAll(line).forEach { match ->
                val start = normalizeTime(match.groupValues[1], match.groupValues[2])
                val end = normalizeTime(match.groupValues[3], match.groupValues[4])
                if (start < end && (result.isEmpty() || result.last() != Pair(start, end))) {
                    result.add(Pair(start, end))
                }
            }
        }

        val ordered = result.distinct().toMutableList()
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
            val endMinute = current.second.substringAfter(":").toIntOrNull() ?: continue
            val previousTotal = previousHour * 60 + previousMinute
            val startTotal = startHour * 60 + startMinute
            val endTotal = endHour * 60 + endMinute
            if (startTotal < previousTotal && endTotal > previousTotal &&
                endHour == previousHour + 1 && startMinute > previousMinute) {
                val repairedStart = "%02d:%02d".format(previousHour, startMinute)
                ordered[index] = Pair(repairedStart, current.second)
            }
        }
        return ordered.take(16)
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

        val headerLines = lines.filter {
            it.centerY < page.imageHeight * 0.34f &&
                Regex("""кл|класс""", RegexOption.IGNORE_CASE).containsMatchIn(it.text)
        }
        val classCenters = mutableMapOf<Int, MutableList<Float>>()
        headerLines.forEach { line ->
            val tokens = line.words.sortedBy { it.left }
            tokens.forEachIndexed { index, word ->
                val compact = word.text.lowercase().replace("ё", "е").replace(Regex("[^0-9а-я]"), "")
                val compactMatch = Regex("""^(5|6|7|8|9|10|11)(?:кл|класс)$""").matchEntire(compact)
                if (compactMatch != null) {
                    val grade = compactMatch.groupValues[1].toInt()
                    classCenters.getOrPut(grade) { mutableListOf() }.add(word.centerX)
                }

                val number = compact.toIntOrNull()
                if (number in 5..11) {
                    val next = tokens.getOrNull(index + 1)?.text?.lowercase()
                        ?.replace("ё", "е")?.trim('.', ',', ':')
                    if (next == "кл" || next == "класс" || next == "кп") {
                        val nextWord = tokens[index + 1]
                        if (kotlin.math.abs(word.centerY - nextWord.centerY) < maxOf(word.height, nextWord.height)) {
                            classCenters.getOrPut(number!!) { mutableListOf() }
                                .add((word.centerX + nextWord.centerX) / 2f)
                        }
                    }
                }
            }

            // Also support a single Tesseract word such as "5кл.".
            Regex("""(?<!\d)(5|6|7|8|9|10|11)\s*(?:кл|класс)\.?""", RegexOption.IGNORE_CASE)
                .findAll(line.text).forEach { match ->
                    val grade = match.groupValues[1].toInt()
                    val matchedWords = line.words.filter { word ->
                        word.text.contains(match.groupValues[1]) || word.text.contains("кл", true)
                    }
                    if (matchedWords.isNotEmpty()) {
                        classCenters.getOrPut(grade) { mutableListOf() }
                            .add(matchedWords.map { it.centerX }.average().toFloat())
                    }
                }
        }

        val classes = classCenters.mapNotNull { (grade, centers) ->
            if (centers.isEmpty()) null else grade to centers.average().toFloat()
        }.distinctBy { it.first }.sortedBy { it.second }
        if (classes.size < 2) return emptyList()

        val minClassX = classes.first().second
        val dayAnchors = lines.mapNotNull { line ->
            val day = findDay(line.text) ?: return@mapNotNull null
            if (line.centerX >= minClassX - page.imageWidth * 0.015f) return@mapNotNull null
            day to line.centerY
        }.sortedBy { it.second }

        // A printed table should have several distinct day anchors. The coordinate
        // parser deliberately refuses to guess when the day column was not read.
        val anchors = mutableListOf<Pair<Int, Float>>()
        dayAnchors.forEach { anchor ->
            val previous = anchors.lastOrNull()
            if (previous == null || previous.first != anchor.first ||
                kotlin.math.abs(previous.second - anchor.second) > page.imageHeight * 0.025f) {
                anchors.add(anchor)
            }
        }
        if (anchors.size < 3) return emptyList()

        val headerBottom = headerLines.maxOfOrNull { it.bottom } ?: 0
        val xBoundaries = mutableListOf(0f)
        for (index in 0 until classes.lastIndex) {
            xBoundaries.add((classes[index].second + classes[index + 1].second) / 2f)
        }
        xBoundaries.add(page.imageWidth.toFloat())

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
                    maxOf(headerBottom.toFloat(), centerY - averageGap * 0.55f)
                } else {
                    (previousCenter + centerY) / 2f
                }
                val bottom = if (nextCenter == null) {
                    minOf(page.imageHeight.toFloat(), centerY + averageGap * 0.55f)
                } else {
                    (centerY + nextCenter) / 2f
                }
                val left = xBoundaries[classIndex]
                val right = xBoundaries[classIndex + 1]

                val subjects = lines.asSequence()
                    .filter { it.centerY >= top && it.centerY < bottom && it.centerY > headerBottom }
                    .mapNotNull { line ->
                        val cellWords = line.words.filter { it.centerX >= left && it.centerX < right }
                        if (cellWords.isEmpty()) null
                        else cellWords.sortedBy { it.left }.joinToString(" ") { it.text }
                    }
                    .flatMap { splitNumberedItems(it).asSequence() }
                    .map { cleanSubject(it) }
                    .filter { it.length >= 2 && !isNoise(it) && !looksLikeHeader(it) }
                    .toList()

                val target = dayMap[day] ?: mutableListOf()
                subjects.forEach { subject ->
                    if (target.isEmpty() || !target.last().subject.equals(subject, true)) {
                        target.add(Lesson(subject, "", "", ""))
                    }
                }
                dayMap[day] = target
            }
            val nonEmpty = dayMap.filterValues { it.isNotEmpty() }
            if (nonEmpty.values.sumOf { it.size } < 4) null
            else GradeSchedule("$grade класс", nonEmpty)
        }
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

    private fun findDays(text: String): List<Int> =
        dayPatterns.mapIndexedNotNull { index, pattern ->
            if (pattern.containsMatchIn(normalizeDayText(text))) index + 1 else null
        }

    private fun findDay(text: String): Int? = findDays(text).singleOrNull()

    private fun normalizeDayText(value: String): String =
        value.lowercase(Locale.ROOT).replace('ё', 'е')
            .replace('В', 'в').replace('B', 'в')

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
            .trim(' ', '-', '–', '—', ':', ';', '.', ',', '•')

    private fun looksLikeHeader(value: String): Boolean {
        val normalized = value.lowercase().replace('ё', 'е')
        return Regex("""расписан|предмет|день недели|класс|кабинет|аудитори|понедельник|вторник|среда|четверг|пятниц|суббот|воскресенье""")
            .containsMatchIn(normalized)
    }

    private fun looksLikeHeader(value: String, ignored: Unit = Unit): Boolean = looksLikeHeader(value)

    private fun isNoise(value: String): Boolean {
        val normalized = value.lowercase().replace('ё', 'е').trim('.', ':', ';', ',')
        return normalized in setOf(
            "расписание", "предмет", "предметы", "день", "дни", "понедельник",
            "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье",
            "пн", "вт", "ср", "чт", "пт", "сб", "вс", "кл", "класс"
        ) || normalized.matches(Regex("""\d{1,2}"""))
    }
}
