package com.schoolwidget

data class BellScheduleSections(
    val weekdays: List<Pair<String, String>>,
    val saturday: List<Pair<String, String>>,
    val hasSaturdayHeader: Boolean,
    val hasWeekdayHeader: Boolean
)

object ScheduleTextParser {
    private val timeRange = Regex("(?<!\\d)([01]?\\d|2[0-3])[:.]([0-5]\\d)\\s*[-–—]\\s*([01]?\\d|2[0-3])[:.]([0-5]\\d)(?!\\d)")
    private val dayPatterns = listOf(
        Regex("(^|[^А-Яа-яЁё])(?:понедельник|пн)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE),
        Regex("(^|[^А-Яа-яЁё])(?:вторник|вт)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE),
        Regex("(^|[^А-Яа-яЁё])(?:среда|ср)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE),
        Regex("(^|[^А-Яа-яЁё])(?:четверг|чт)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE),
        Regex("(^|[^А-Яа-яЁё])(?:пятница|пт)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE),
        Regex("(^|[^А-Яа-яЁё])(?:суббота|сб)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE),
        Regex("(^|[^А-Яа-яЁё])(?:воскресенье|вс)(?=$|[^А-Яа-яЁё])", RegexOption.IGNORE_CASE)
    )

    fun parseBellScheduleSections(text: String): BellScheduleSections {
        val lines = text.lines()
        val saturdayHeader = Regex("суббот", RegexOption.IGNORE_CASE)
        val weekdayHeader = Regex("будн|понедельник|пятниц", RegexOption.IGNORE_CASE)
        val saturdayIndex = lines.indexOfFirst { saturdayHeader.containsMatchIn(it) }
        val weekdayIndex = lines.indexOfFirst { weekdayHeader.containsMatchIn(it) }

        if (saturdayIndex >= 0) {
            val weekdayText = lines.take(saturdayIndex).joinToString("\n")
            val saturdayText = lines.drop(saturdayIndex + 1).joinToString("\n")
            return BellScheduleSections(
                weekdays = parseBellTimes(weekdayText),
                saturday = parseBellTimes(saturdayText),
                hasSaturdayHeader = true,
                hasWeekdayHeader = weekdayIndex >= 0 || parseBellTimes(weekdayText).isNotEmpty()
            )
        }

        val all = parseBellTimes(text)
        return BellScheduleSections(
            weekdays = if (saturdayHeader.containsMatchIn(text)) emptyList() else all,
            saturday = if (saturdayHeader.containsMatchIn(text)) all else emptyList(),
            hasSaturdayHeader = saturdayHeader.containsMatchIn(text),
            hasWeekdayHeader = weekdayIndex >= 0
        )
    }

    fun parseBellTimes(text: String): List<Pair<String, String>> {
        val result = mutableListOf<Pair<String, String>>()
        text.lines().forEach { line ->
            timeRange.findAll(line).forEach { match ->
                val start = normalizeTime(match.groupValues[1], match.groupValues[2])
                val end = normalizeTime(match.groupValues[3], match.groupValues[4])
                if (start < end && (result.isEmpty() || result.last() != Pair(start, end))) {
                    result.add(Pair(start, end))
                }
            }
        }
        val ordered = result.distinct().toMutableList()
        // OCR occasionally reads the first digit of 11:10 as 01:10.
        // If a row starts before the previous lesson ends but ends after it,
        // restore the missing leading hour digit when the sequence is clear.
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

    fun parseLessons(text: String): Map<Int, List<Lesson>> {
        val result = (1..7).associateWith { mutableListOf<Lesson>() }.toMutableMap()
        var activeDay: Int? = null

        text.lines().forEach { raw ->
            val line = raw.replace('\t', ' ').replace(Regex("\\s+"), " ").trim()
            if (line.isBlank()) return@forEach

            val foundDays = dayPatterns.mapIndexedNotNull { index, pattern ->
                if (pattern.containsMatchIn(line)) index + 1 else null
            }
            if (foundDays.size == 1) activeDay = foundDays.first()
            if (foundDays.size > 1) activeDay = null

            val day = activeDay ?: return@forEach
            val time = timeRange.find(line)
            val subjectSource = if (time != null) line.removeRange(time.range) else line
            val start = time?.let { normalizeTime(it.groupValues[1], it.groupValues[2]) } ?: ""
            val end = time?.let { normalizeTime(it.groupValues[3], it.groupValues[4]) } ?: ""
            val roomMatch = Regex("(?:каб(?:инет)?\\.?|ауд(?:итория)?\\.?)\\s*([\\w/-]+)", RegexOption.IGNORE_CASE).find(line)
            val cabinet = roomMatch?.groupValues?.getOrNull(1).orEmpty()

            // OCR often reads a timetable as one line per weekday. Preserve wide
            // column gaps and vertical separators so individual subjects do not
            // get merged into one long "subject".
            val rawCells = raw.trim().split(Regex("\\s{2,}|[|¦]"))
            val cells = if (rawCells.size > 1) rawCells else listOf(subjectSource)
            cells.forEach { cell ->
                val finalSubject = cleanSubject(
                    cell.replace(Regex("(?:каб(?:инет)?\\.?|ауд(?:итория)?\\.?)\\s*[\\w/-]+", RegexOption.IGNORE_CASE), "")
                )
                if (finalSubject.length >= 2 && !isNoise(finalSubject) &&
                    result[day].orEmpty().none {
                        it.subject.equals(finalSubject, true) && it.start == start && it.end == end
                    }) {
                    result[day]?.add(Lesson(finalSubject, start, end, cabinet))
                }
            }
        }
        return result.mapValues { (_, lessons) ->
            lessons.sortedWith(compareBy<Lesson> { it.start.isBlank() }.thenBy { it.start })
        }.filterValues { it.isNotEmpty() }
    }

    private fun normalizeTime(hour: String, minute: String): String =
        hour.padStart(2, '0') + ":" + minute

    private fun cleanSubject(value: String): String =
        value.replace(Regex("^\\s*[№#]?\\s*\\d{1,2}[.)]?\\s*"), "")
            .replace(Regex("\\b(?:понедельник|вторник|среда|четверг|пятница|суббота|воскресенье|пн|вт|ср|чт|пт|сб|вс)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[|¦]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '-', '–', '—', ':', ';', '.', ',')

    private fun isNoise(value: String): Boolean {
        val normalized = value.lowercase()
        return normalized in setOf("расписание", "предмет", "день", "понедельник", "вторник", "среда",
            "четверг", "пятница", "суббота", "воскресенье", "пн", "вт", "ср", "чт", "пт", "сб", "вс")
    }
}
