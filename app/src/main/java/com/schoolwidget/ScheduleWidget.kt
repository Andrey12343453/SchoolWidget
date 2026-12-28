package com.schoolwidget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.content.ComponentName
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class ScheduleWidget : AppWidgetProvider() {
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetClock.schedule(context)
    }

    override fun onDisabled(context: Context) {
        WidgetClock.cancel(context)
        super.onDisabled(context)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        super.onUpdate(context, manager, ids)
        WidgetClock.schedule(context)
        if (ids.isEmpty()) return
        val schedule = ScheduleStore.load(context)
        ids.forEach { updateSafely(context, manager, it, schedule) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, manager, appWidgetId, newOptions)
        updateSafely(context, manager, appWidgetId, ScheduleStore.load(context))
    }

    companion object {
        private data class Entry(
            val lesson: Lesson,
            val dayOffset: Int,
            val dayNumber: Int
        )

        private val dayNames = arrayOf(
            "", "Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс"
        )
        private val fullDayNames = arrayOf(
            "", "Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье"
        )

        fun updateAll(context: Context, rescheduleClock: Boolean = true) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
            if (ids.isEmpty()) {
                if (rescheduleClock) WidgetClock.cancel(context)
                return
            }
            // Parse and sort the timetable once per refresh, not once per widget instance.
            val schedule = ScheduleStore.load(context)
            ids.forEach { updateSafely(context, manager, it, schedule) }
            if (rescheduleClock) WidgetClock.schedule(context)
        }

        private fun updateSafely(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            schedule: Map<Int, List<Lesson>>
        ) {
            try {
                updateOne(context, manager, id, schedule)
            } catch (e: Exception) {
                WidgetDebugLog.log(
                    context,
                    "ОШИБКА подготовки виджета #$id: ${e.javaClass.simpleName}: ${e.localizedMessage}"
                )
                showSafeFallback(context, manager, id)
            }
        }

        private fun showSafeFallback(context: Context, manager: AppWidgetManager, id: Int) {
            try {
                val views = RemoteViews(context.packageName, R.layout.widget_schedule_initial)
                views.setTextViewText(R.id.widget_title, "SCHOOL WIDGET")
                views.setTextViewText(R.id.widget_next_subject, "Не удалось обновить виджет")
                views.setTextViewText(R.id.widget_main_time, "Открой приложение")
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val pendingIntent = PendingIntent.getActivity(
                    context, id, openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
                manager.updateAppWidget(id, views)
                WidgetDebugLog.log(context, "Виджет #$id: показан безопасный резервный экран")
            } catch (fallbackError: Exception) {
                WidgetDebugLog.log(
                    context,
                    "ОШИБКА резервного виджета #$id: ${fallbackError.javaClass.simpleName}: ${fallbackError.localizedMessage}"
                )
            }
        }

        private fun updateOne(
            context: Context,
            manager: AppWidgetManager,
            id: Int,
            schedule: Map<Int, List<Lesson>>
        ) {
            val globalWidgetPrefs = context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
            val instanceWidgetPrefs = context.getSharedPreferences("school_widget_instance_$id", Context.MODE_PRIVATE)
            val hasInstanceSettings = instanceWidgetPrefs.getBoolean("instance_configured",false)
            val widgetVideoScope: Int? = if(hasInstanceSettings) id else null
            val widgetPrefs = if(hasInstanceSettings) instanceWidgetPrefs else globalWidgetPrefs
            val storedWidgetStyle = widgetPrefs.getString("widget_style", "classic") ?: "classic"
            val widgetStyle = if (storedWidgetStyle == "focus" && !PremiumManager.isActive(context)) "classic" else storedWidgetStyle
            val widgetOptions = manager.getAppWidgetOptions(id)
            val hostCategory = widgetOptions.getInt(
                AppWidgetManager.OPTION_APPWIDGET_HOST_CATEGORY,
                1 // WIDGET_CATEGORY_HOME_SCREEN
            )
            val keyguardStyle = hostCategory == 2 // WIDGET_CATEGORY_KEYGUARD
            // Respect the style explicitly selected by the user.
            // Some OEM launchers (notably TECNO/HIO S) report incorrect minimum
            // widget dimensions for large cards. Auto-switching from classic to
            // compact based on those values silently hides the classic side panel,
            // weekday indicators and upcoming-lesson blocks.
            val minWidthDp = widgetOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
            val minHeightDp = widgetOptions.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
            val compactStyle = widgetStyle == "compact"
            val focusStyle = keyguardStyle || widgetStyle == "focus" || widgetStyle == "winter" || compactStyle
            WidgetDebugLog.log(
                context,
                "Виджет #$id: стиль=$widgetStyle, макет=${if (keyguardStyle) "lock" else if (compactStyle) "compact" else if (focusStyle) "focus" else "classic"}, minSize=${minWidthDp}x${minHeightDp}dp"
            )
            val winterStyle = widgetStyle == "winter"
            val layout = when {
                keyguardStyle -> R.layout.widget_schedule_lock
                compactStyle -> R.layout.widget_schedule_compact
                focusStyle -> R.layout.widget_schedule_focus
                else -> R.layout.widget_schedule
            }
            val views = RemoteViews(context.packageName, layout)
            val temporaryVideoBitmaps = mutableListOf<Bitmap>()
            val now = Calendar.getInstance()
            val newYearPrefs = context.getSharedPreferences("school_new_year", Context.MODE_PRIVATE)
            val celebrationUntil = newYearPrefs.getLong("celebration_until", 0L)
            val showNewYearCelebration = celebrationUntil > System.currentTimeMillis()
            val newYearAnimationComplete = newYearPrefs.getBoolean("animation_complete", false)
            val actualToday = when (now.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                else -> 7
            }

            // Keep the previous day's widget view overnight; switch to the new
            // day's timetable at 06:00 local time.
            val beforeMorningSwitch = now.get(Calendar.HOUR_OF_DAY) < 6
            val scheduleDay = if (beforeMorningSwitch) {
                if (actualToday == 1) 7 else actualToday - 1
            } else actualToday
            val nowMinutes = if (beforeMorningSwitch) 24 * 60
                else now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            // The classic widget uses TextClock so the displayed time keeps ticking
            // in the launcher even while this app process is asleep.
            if (focusStyle) {
                views.setTextViewText(R.id.widget_date, fullDayNames[scheduleDay])
            }

            var current: Entry? = null
            val future = mutableListOf<Entry>()

            // Show only the selected day's lessons. Tomorrow is not shown
            // after today's timetable has finished.
            val activeWeekType = context.getSharedPreferences("school_study_mode", Context.MODE_PRIVATE)
                .getString("week_type", "numerator")?.takeIf { it in setOf("all", "numerator", "denominator") } ?: "numerator"
            val allLessons = schedule[scheduleDay].orEmpty().filter {
                activeWeekType == "all" || it.weekType == "all" || it.weekType == activeWeekType
            }
            val lessons = allLessons.filter {
                it.status != "cancelled" && it.start.isNotBlank() && it.end.isNotBlank()
            }.sortedBy { toMinutes(it.start) }
            val cancelledUpcoming = allLessons.filter {
                it.status == "cancelled" && it.start.isNotBlank() &&
                    runCatching { toMinutes(it.start) > nowMinutes }.getOrDefault(false)
            }.sortedBy { toMinutes(it.start) }
            for (lesson in lessons) {
                val start = toMinutes(lesson.start)
                val end = toMinutes(lesson.end)
                if (nowMinutes >= start && nowMinutes < end) {
                    current = Entry(lesson, 0, scheduleDay)
                } else if (nowMinutes < start) {
                    future.add(Entry(lesson, 0, scheduleDay))
                }
            }

            // Classic widget behavior: highlight the lesson happening now.
            // When no lesson is active, highlight the next upcoming lesson.
            val main = current ?: future.firstOrNull()
            val commutePrefs = context.getSharedPreferences("school_commute_prefs", Context.MODE_PRIVATE)
            val lastLessonEnd = lessons.lastOrNull()?.let { toMinutes(it.end) } ?: Int.MAX_VALUE
            val mode = commutePrefs.getString("travel_mode", "Пешком") ?: "Пешком"
            val bus = commutePrefs.getString("bus_number", "").orEmpty().trim()
            val home = commutePrefs.getString("home", "").orEmpty().trim()
            val stop = commutePrefs.getString("stop_to_home", "").orEmpty().trim()
            fun minutes(key: String, fallback: Int): Int =
                commutePrefs.getString(key, null)?.toIntOrNull()?.coerceIn(0, 300) ?: fallback
            val totalMinutes = when (mode) {
                "Автобус" -> minutes("bus_walk_minutes", 5) +
                    minutes("bus_wait_minutes", 7) + minutes("bus_ride_minutes", 18) +
                    minutes("bus_final_walk_minutes", 4)
                "Другой транспорт" -> minutes("other_minutes", 12)
                else -> minutes("walk_home_minutes", 15)
            }
            // The trip starts when the last lesson ends. Keep the commute card
            // until the estimated arrival time, then switch the widget to rest.
            val arrivalMinute = lastLessonEnd + totalMinutes
            val showCommute = commutePrefs.getBoolean("auto_after_last_lesson", true) &&
                !beforeMorningSwitch && lessons.isNotEmpty() && current == null &&
                future.isEmpty() && nowMinutes >= lastLessonEnd && nowMinutes < arrivalMinute
            val routeElapsed=(nowMinutes-lastLessonEnd).coerceIn(0,totalMinutes.coerceAtLeast(0))
            val onHoliday = HolidayStore.isHoliday(context, now)
            val holidayDaysLeft = HolidayStore.remainingDays(context, now)
            val holidayDetails = buildString {
                append(HolidayStore.rangeLabel(context))
                append("\nУроки не проводятся")
                if (holidayDaysLeft > 0) append("\nДо конца каникул: $holidayDaysLeft дн.")
            }
            val routeProgress=if(showCommute && totalMinutes>0) (routeElapsed*100/totalMinutes).coerceIn(0,100) else null
            val routeStage=when(mode) {
                "Автобус" -> {
                    val walk=minutes("bus_walk_minutes",5)
                    val wait=minutes("bus_wait_minutes",7)
                    val ride=minutes("bus_ride_minutes",18)
                    val finalWalk=minutes("bus_final_walk_minutes",4)
                    when {
                        routeElapsed<walk -> "Пешком до остановки"
                        routeElapsed<walk+wait -> "Ожидание автобуса"
                        routeElapsed<walk+wait+ride -> "Поездка на автобусе"
                        routeElapsed<walk+wait+ride+finalWalk -> "Последний участок пешком"
                        else -> "Почти дома"
                    }
                }
                "Другой транспорт" -> "В пути домой"
                else -> "Идёшь домой"
            }
            var commuteDetails = ""
            if (showCommute) {
                val arrival = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, (arrivalMinute / 60) % 24)
                    set(Calendar.MINUTE, arrivalMinute % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val arrivalText = SimpleDateFormat("HH:mm", Locale("ru", "RU")).format(arrival.time)
                val modeText = when (mode) {
                    "Автобус" -> if (bus.isBlank()) "Автобус" else "Автобус №$bus"
                    "Другой транспорт" -> "Другой транспорт"
                    else -> "Пешком домой"
                }
                val icon = when (mode) { "Автобус" -> "🚌"; "Другой транспорт" -> "🚲"; else -> "🚶" }
                commuteDetails = buildString {
                    append(modeText)
                    if (mode == "Автобус" && stop.isNotBlank()) append("\nОстановка: $stop")
                    if (home.isNotBlank()) append("\nДом: $home")
                    append("\nВремя в пути: $totalMinutes мин")
                    append("\n$routeStage")
                    routeProgress?.let { append("\nМаршрут пройден: $it%") }
                }
                views.setTextViewText(R.id.widget_title, "ДОРОГА ДОМОЙ")
                views.setTextViewText(R.id.widget_icon, icon)
                views.setTextViewText(R.id.widget_next_subject, modeText)
                views.setTextViewText(R.id.widget_next_day, if (home.isBlank()) "Маршрут домой" else home)
                views.setTextViewText(R.id.widget_main_time, formatShortDuration(totalMinutes))
                views.setTextViewText(R.id.widget_countdown, "ПРИБЫТИЕ ОКОЛО $arrivalText")
                views.setTextViewText(R.id.widget_now_subject, "Последний урок окончен")
                views.setTextViewText(R.id.widget_now_time, "Можно отправляться домой")
                views.setTextViewText(R.id.widget_later_subject, "Время в пути")
                views.setTextViewText(R.id.widget_later_time, "$totalMinutes мин · прибытие $arrivalText")
            }
            if (onHoliday) {
                views.setTextViewText(R.id.widget_title, "КАНИКУЛЫ")
                views.setTextViewText(R.id.widget_icon, "❄️")
                views.setTextViewText(R.id.widget_next_subject, "Каникулы")
                views.setTextViewText(R.id.widget_next_day, "Отдыхай и набирайся сил")
                views.setTextViewText(R.id.widget_main_time, "БЕЗ УРОКОВ")
                views.setTextViewText(
                    R.id.widget_countdown,
                    if (holidayDaysLeft == 0) "ПОСЛЕДНИЙ ДЕНЬ КАНИКУЛ" else "ЕЩЁ $holidayDaysLeft ДН."
                )
                views.setTextViewText(R.id.widget_now_subject, "Сейчас каникулы")
                views.setTextViewText(R.id.widget_now_time, "Занятий сегодня нет")
                views.setTextViewText(R.id.widget_later_subject, "Возвращение к урокам")
                views.setTextViewText(R.id.widget_later_time, "После ${HolidayStore.formatDate(HolidayStore.endDate(context))}")
            } else if (showCommute) {
                // Commute view replaces the finished-school rest state.
            } else if (main == null && allLessons.isNotEmpty() && allLessons.all { it.status == "cancelled" }) {
                views.setTextViewText(R.id.widget_title, "УРОКИ ОТМЕНЕНЫ")
                views.setTextViewText(R.id.widget_icon, "❌")
                views.setTextViewText(R.id.widget_next_subject, "Занятий по расписанию нет")
                views.setTextViewText(R.id.widget_next_day, "Проверь изменения у учителя")
                views.setTextViewText(R.id.widget_main_time, "—")
                views.setTextViewText(R.id.widget_countdown, "На этот день все уроки отменены")
                views.setTextViewText(R.id.widget_now_subject, "Уроки отменены")
                views.setTextViewText(R.id.widget_now_time, "Свободное время")
                views.setTextViewText(R.id.widget_later_subject, "Расписание")
                views.setTextViewText(R.id.widget_later_time, "Проверь приложение")
            } else if (main == null && allLessons.isNotEmpty() && lessons.isEmpty()) {
                views.setTextViewText(R.id.widget_title, "РАСПИСАНИЕ НАЙДЕНО")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, cleanName(allLessons.first().subject))
                views.setTextViewText(R.id.widget_next_day, "Укажи время уроков в приложении")
                views.setTextViewText(R.id.widget_main_time, "Время не указано")
                views.setTextViewText(R.id.widget_countdown, "Открой расписание, чтобы заполнить время")
                views.setTextViewText(R.id.widget_now_subject, "Уроки добавлены")
                views.setTextViewText(R.id.widget_now_time, "Время пока не указано")
                views.setTextViewText(R.id.widget_later_subject, allLessons.getOrNull(1)?.let { cleanName(it.subject) } ?: "Расписание")
                views.setTextViewText(R.id.widget_later_time, "Заполни время в приложении")
            } else if (main == null && lessons.isNotEmpty()) {
                // All lessons for today have finished: show a clear rest state.
                views.setTextViewText(R.id.widget_title, "ОТДЫХАЕМ")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, "Отдыхаем")
                views.setTextViewText(R.id.widget_next_day, "На сегодня занятия закончились")
                views.setTextViewText(R.id.widget_main_time, "—")
                views.setTextViewText(R.id.widget_countdown, "Можно отдыхать!")
                views.setTextViewText(R.id.widget_now_subject, "Отдыхаем")
                views.setTextViewText(R.id.widget_now_time, "Занятий больше нет")
                views.setTextViewText(R.id.widget_later_subject, "Свободное время")
                views.setTextViewText(R.id.widget_later_time, "До завтра!")
            } else if (main == null) {
                views.setTextViewText(R.id.widget_title, "РАСПИСАНИЕ ПУСТОЕ")
                views.setTextViewText(R.id.widget_icon, "✦")
                views.setTextViewText(R.id.widget_next_subject, "Добавь первое занятие")
                views.setTextViewText(R.id.widget_next_day, "Твои уроки появятся здесь")
                views.setTextViewText(R.id.widget_main_time, "—")
                views.setTextViewText(R.id.widget_countdown, "Открой приложение и добавь уроки")
                views.setTextViewText(R.id.widget_now_subject, "Пока нет занятий")
                views.setTextViewText(R.id.widget_now_time, "Расписание ещё не заполнено")
                views.setTextViewText(R.id.widget_later_subject, "Свободное время")
                views.setTextViewText(R.id.widget_later_time, "Добавь занятия на неделю")
            } else {
                val lesson = main.lesson
                views.setTextViewText(
                    R.id.widget_title,
                    if (current != null) "ТЕКУЩЕЕ ЗАНЯТИЕ" else "СЛЕДУЮЩИЙ УРОК"
                )
                views.setTextViewText(R.id.widget_icon, iconFor(lesson.subject))
                views.setTextViewText(R.id.widget_next_subject, cleanName(lesson.subject))
                views.setTextViewText(R.id.widget_next_day, if(lesson.status=="room_changed") "↗ КАБИНЕТ ИЗМЕНЁН" else schoolType(lesson.subject))
                views.setTextViewText(R.id.widget_main_time, "${lesson.start} — ${lesson.end}")

                val countdown = if (current != null) {
                    "ОСТАЛОСЬ ${formatShortDuration((toMinutes(lesson.end) - nowMinutes).coerceAtLeast(0))}"
                } else {
                    "ЧЕРЕЗ ${formatShortDuration((toMinutes(lesson.start) - nowMinutes).coerceAtLeast(0))}"
                }
                views.setTextViewText(R.id.widget_countdown, countdown)
                if (cancelledUpcoming.isNotEmpty()) {
                    val cancelled = cancelledUpcoming.first()
                    val timeText = cancelled.start.takeIf { it.isNotBlank() } ?: ""
                    views.setTextViewText(R.id.widget_next_day, "❌ Отменён: ${cleanName(cancelled.subject)}" + if(timeText.isBlank()) "" else " · $timeText")
                    views.setTextColor(R.id.widget_next_day, Color.rgb(255, 142, 155))
                }

                views.setTextViewText(
                    R.id.widget_now_subject,
                    current?.let { cleanName(it.lesson.subject) } ?: "Свободное время"
                )
                views.setTextViewText(
                    R.id.widget_now_time,
                    current?.let { "до ${it.lesson.end}" + it.lesson.cabinet.takeIf { room -> room.isNotBlank() }?.let { room -> " · каб. $room" }.orEmpty() } ?: "Занятий сейчас нет"
                )

                val later = future.getOrNull(if (current != null) 0 else 1)
                if (later != null) {
                    views.setTextViewText(R.id.widget_later_subject, cleanName(later.lesson.subject))
                    views.setTextViewText(
                        R.id.widget_later_time,
                        "${later.lesson.start} — ${later.lesson.end}" + later.lesson.cabinet.takeIf { room -> room.isNotBlank() }?.let { room -> " · каб. $room" }.orEmpty()
                    )
                } else {
                    views.setTextViewText(R.id.widget_later_subject, "На сегодня всё")
                    views.setTextViewText(R.id.widget_later_time, "Больше занятий нет")
                }
            }

            val activeProgress = if (onHoliday) null else current?.lesson?.let { lesson ->
                val start = toMinutes(lesson.start)
                val end = toMinutes(lesson.end)
                (((nowMinutes - start).toFloat() / (end - start).coerceAtLeast(1)) * 100f).toInt().coerceIn(0, 100)
            }
            val shownProgress=activeProgress ?: routeProgress
            views.setViewVisibility(R.id.widget_lesson_progress,
                if (shownProgress == null) android.view.View.GONE else android.view.View.VISIBLE)
            if (shownProgress != null) views.setProgressBar(R.id.widget_lesson_progress, 100, shownProgress, false)

            val cabinet = main?.lesson?.cabinet.orEmpty()
            val cabinetText = main?.lesson?.let { lesson ->
                when {
                    lesson.status == "room_changed" && cabinet.isNotBlank() -> "↗ НОВЫЙ КАБ. $cabinet"
                    cabinet.isNotBlank() -> "каб. $cabinet"
                    else -> ""
                }
            }.orEmpty()
            views.setTextViewText(R.id.widget_cabinet, cabinetText)
            views.setViewVisibility(R.id.widget_cabinet, if (cabinet.isBlank()) android.view.View.GONE else android.view.View.VISIBLE)

            val backgroundUri = widgetPrefs.getString("widget_background_uri", null)
            val radiusDp = widgetPrefs.getInt("widget_corner_radius",22).coerceIn(0,40)
            val dim = widgetPrefs.getInt("widget_background_dim", 42).coerceIn(0, 75)
            if (showNewYearCelebration) {
                // The celebration frames are opaque. Skip user photos and video
                // frames so the 60-frame RemoteViews payload remains below the
                // launcher Binder transaction budget.
                views.setViewVisibility(R.id.widget_surface, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_video_flipper, android.view.View.GONE)
                views.removeAllViews(R.id.widget_video_flipper)
                views.setViewVisibility(R.id.widget_background, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_background_dim, android.view.View.GONE)
            } else {
                views.setImageViewBitmap(R.id.widget_surface, WidgetSurface.create(context, widgetPrefs, id, radiusDp, winterStyle))
    
                // A ViewFlipper is one of the RemoteViews-supported widgets. It
                // animates a small set of decoded video frames locally in the
                // launcher, without one AppWidgetManager update per frame.
                views.removeAllViews(R.id.widget_video_flipper)
                val videoEnabled = widgetPrefs.getBoolean("widget_video_enabled", false) && PremiumManager.isActive(context)
                val savedFrameCount = widgetPrefs.getInt(
                    "widget_video_frame_count",
                    WidgetVideoBackground.FRAME_COUNT
                ).coerceIn(0, WidgetVideoBackground.FRAME_COUNT)
                var addedVideoFrames = 0
                if (videoEnabled && WidgetVideoBackground.hasFrames(context, widgetVideoScope, savedFrameCount)) {
                    for (frameIndex in 0 until savedFrameCount) {
                        val sourceFrame = WidgetVideoBackground.decodeFrame(context, widgetVideoScope, frameIndex) ?: continue
                        val displayFrame = try {
                            WidgetSurface.photo(context, sourceFrame, id, radiusDp, dim, outputWidth = 128, outputHeight = 72)
                        } finally {
                            sourceFrame.recycle()
                        }
                        val frameViews = RemoteViews(context.packageName, R.layout.widget_video_frame)
                        frameViews.setImageViewBitmap(R.id.widget_video_frame_image, displayFrame)
                        views.addView(R.id.widget_video_flipper, frameViews)
                        temporaryVideoBitmaps.add(displayFrame)
                        addedVideoFrames++
                    }
                }
                val videoApplied = addedVideoFrames >= 2
                views.setViewVisibility(
                    R.id.widget_video_flipper,
                    if (videoApplied) android.view.View.VISIBLE else android.view.View.GONE
                )
    
                if (videoApplied) {
                    views.setViewVisibility(R.id.widget_background, android.view.View.GONE)
                    views.setViewVisibility(R.id.widget_background_dim, android.view.View.GONE)
                    WidgetDebugLog.log(context, "Виджет #$id: подготовлено кадров видео — $addedVideoFrames")
                } else {
                    if (videoEnabled) {
                        WidgetDebugLog.log(context, "Виджет #$id: видео не удалось прочитать полностью, используется фото/обычный фон")
                    }
                    val photoBackgroundAllowed = PremiumManager.isActive(context)
                    val backgroundBitmap = if (photoBackgroundAllowed && !backgroundUri.isNullOrBlank()) {
                        WidgetDebugLog.log(context,"Виджет: найден Premium-фон, URI scheme=${android.net.Uri.parse(backgroundUri).scheme}")
                        decodeWidgetBackground(context, android.net.Uri.parse(backgroundUri))
                    } else null
                    if (backgroundBitmap != null) {
                        val roundedPhoto = WidgetSurface.photo(context, backgroundBitmap, id, radiusDp, dim)
                        backgroundBitmap.recycle()
                        views.setImageViewBitmap(R.id.widget_background, roundedPhoto)
                        views.setViewVisibility(R.id.widget_background, android.view.View.VISIBLE)
                        views.setViewVisibility(R.id.widget_background_dim, android.view.View.GONE)
                    } else {
                        views.setViewVisibility(R.id.widget_background, android.view.View.GONE)
                        views.setViewVisibility(R.id.widget_background_dim, android.view.View.GONE)
                    }
                }
    
    
            }

            // Apply the user's selected widget theme after choosing the layout.
            // Focus layout must not force emerald backgrounds or override visibility
            // preferences configured in the widget customization screen.
            WidgetTheme.apply(context, views, focusStyle, winterStyle, compactStyle, id)
            if (!compactStyle && !keyguardStyle) {
                val tasksRaw=context.getSharedPreferences("school_planner_v1",Context.MODE_PRIVATE).getString("tasks","[]") ?: "[]"
                var pendingTask:org.json.JSONObject?=null
                try {
                    val tasks=org.json.JSONArray(tasksRaw)
                    for(index in 0 until tasks.length()) {
                        val candidate=tasks.optJSONObject(index) ?: continue
                        if(!candidate.optBoolean("done",false) && candidate.optString("title").isNotBlank()) {
                            pendingTask=candidate
                            break
                        }
                    }
                } catch (_:Exception) {}
                if(pendingTask!=null) {
                    val taskId=pendingTask.optLong("id",-1L)
                    val taskTitle=pendingTask.optString("title","Домашнее задание")
                    val subject=pendingTask.optString("subject","").trim()
                    views.setViewVisibility(R.id.widget_homework_row,android.view.View.VISIBLE)
                    views.setTextViewText(R.id.widget_homework_check,"☐")
                    views.setTextViewText(R.id.widget_homework_title,if(subject.isBlank()) taskTitle else "$subject · $taskTitle")
                    val toggle=Intent(context,HomeworkWidgetReceiver::class.java).apply {
                        action="com.schoolwidget.ACTION_TOGGLE_HOMEWORK"
                        data=android.net.Uri.parse("schoolwidget://homework-widget/$id/$taskId")
                        putExtra("task_id",taskId)
                    }
                    val togglePending=PendingIntent.getBroadcast(
                        context,(taskId.hashCode() xor id),
                        toggle,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(R.id.widget_homework_check,togglePending)
                } else {
                    views.setViewVisibility(R.id.widget_homework_row,android.view.View.GONE)
                }
            }

            if (focusStyle) {
                views.setTextViewText(R.id.widget_date, when { onHoliday -> "КАНИКУЛЫ"; showCommute -> "ДОРОГА ДОМОЙ"; else -> fullDayNames[scheduleDay] })
                views.setViewVisibility(R.id.widget_next_day, android.view.View.GONE)
                val upcoming = if (current != null) future else future.drop(1)
                val cancelledEntries = cancelledUpcoming.map { Entry(it, 0, scheduleDay) }
                val upcomingText = buildUpcomingText((upcoming + cancelledEntries).sortedBy { toMinutes(it.lesson.start) }.take(5))
                views.setTextViewText(
                    R.id.widget_upcoming_list,
                    if (onHoliday) holidayDetails else if (showCommute) commuteDetails else if (upcomingText.isEmpty()) "На сегодня больше нет занятий" else upcomingText
                )
                views.setViewVisibility(R.id.widget_countdown, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_day_dots, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_now_subject, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_now_time, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_later_subject, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_later_time, android.view.View.GONE)
            }

            // Highlight the current weekday in the seven-dot progress row.
            val dots = (1..7).joinToString("  ") { day ->
                if (day == scheduleDay) "●" else "·"
            }
            views.setTextViewText(R.id.widget_day_dots, dots)
            views.removeAllViews(R.id.widget_newyear_flipper)
            if (showNewYearCelebration) {
                val animationFrames = if (newYearAnimationComplete) {
                    intArrayOf(NewYearAnimation.finalFrame())
                } else {
                    NewYearAnimation.frameResources()
                }
                animationFrames.forEach { drawableRes ->
                    val frameViews = RemoteViews(context.packageName, R.layout.widget_video_frame)
                    frameViews.setImageViewResource(R.id.widget_video_frame_image, drawableRes)
                    views.addView(R.id.widget_newyear_flipper, frameViews)
                }
                // During the final hold only one child remains, so the flipper
                // naturally displays a still "2027" scene without looping.
                views.setViewVisibility(R.id.widget_surface, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_video_flipper, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_background, android.view.View.GONE)
                views.setViewVisibility(R.id.widget_background_dim, android.view.View.GONE)
            }
            views.setViewVisibility(
                R.id.widget_newyear_flipper,
                if (showNewYearCelebration) android.view.View.VISIBLE else android.view.View.GONE
            )

            // School Pets: an optional local mascot with a lightweight launcher-side
            // ViewFlipper animation. It never covers the lesson text area.
            val petIntent = Intent(context, SchoolPetsActivity::class.java).apply {
                putExtra("pet_widget_tap", true)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            val petPendingIntent = PendingIntent.getActivity(
                context,
                8120 + id,
                petIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.removeAllViews(R.id.widget_pet_left)
            views.removeAllViews(R.id.widget_pet_right)
            val petEnabled = PetStore.enabled(context) && !showNewYearCelebration
            val pet = PetStore.pet(context)
            val sleeping = PetStore.sleepingNow(context)
            val petFrames = when {
                sleeping -> listOf(1)
                PetStore.animationEnabled(context) -> listOf(0, 1, 2)
                else -> listOf(1)
            }
            val targetPetView = if (PetStore.position(context) == "left") {
                R.id.widget_pet_left
            } else {
                R.id.widget_pet_right
            }
            views.setViewVisibility(R.id.widget_pet_left, android.view.View.GONE)
            views.setViewVisibility(R.id.widget_pet_right, android.view.View.GONE)
            if (petEnabled) {
                val frameScales = listOf(1.0f, 1.035f, 0.975f)
                petFrames.forEach { frameIndex ->
                    val petFrame = RemoteViews(context.packageName, R.layout.widget_pet_frame)
                    petFrame.setImageViewBitmap(
                        R.id.widget_pet_frame_image,
                        Pet3DRenderer.render(pet.id, frameIndex, 240)
                    )
                    petFrame.setContentDescription(
                        R.id.widget_pet_frame_image,
                        pet.animal + ": " + pet.name
                    )
                    val frameScale = if (sleeping) 0.93f else frameScales[frameIndex % frameScales.size]
                    petFrame.setFloat(R.id.widget_pet_frame_image, "setScaleX", frameScale)
                    petFrame.setFloat(R.id.widget_pet_frame_image, "setScaleY", frameScale)
                    petFrame.setOnClickPendingIntent(R.id.widget_pet_frame_image, petPendingIntent)
                    views.addView(targetPetView, petFrame)
                }
                val scale = when (PetStore.size(context)) {
                    "small" -> 0.84f
                    "large" -> 1.14f
                    else -> 1.0f
                }
                views.setFloat(targetPetView, "setScaleX", scale)
                views.setFloat(targetPetView, "setScaleY", scale)
                views.setViewVisibility(targetPetView, android.view.View.VISIBLE)
            }

            views.setOnClickPendingIntent(R.id.widget_pet_left, petPendingIntent)
            views.setOnClickPendingIntent(R.id.widget_pet_right, petPendingIntent)

            val openIntent = Intent(context, MainActivity::class.java).apply { addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP) }
            val pendingIntent = PendingIntent.getActivity(
                context, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_title, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_next_subject, pendingIntent)
            views.setOnClickPendingIntent(R.id.widget_main_time, pendingIntent)
            try {
                manager.updateAppWidget(id, views)
                WidgetDebugLog.log(context,"Виджет #$id: RemoteViews отправлен в Launcher")
            } catch (e: Exception) {
                WidgetDebugLog.log(context,"ОШИБКА обновления виджета #$id: ${e.javaClass.simpleName}: ${e.localizedMessage}")
                showSafeFallback(context, manager, id)
            } finally {
                temporaryVideoBitmaps.forEach { bitmap ->
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
        }

        private fun decodeWidgetBackground(context: Context, uri: android.net.Uri): Bitmap? {
            return try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                // inJustDecodeBounds intentionally returns null: it only fills outWidth/outHeight.
                if (uri.scheme == "file") {
                    BitmapFactory.decodeFile(uri.path, bounds)
                } else {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                }
                WidgetDebugLog.log(context,"Проверка размеров фото завершена: ${bounds.outWidth}x${bounds.outHeight}, scheme=${uri.scheme}")
                
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalStateException("Неверные размеры изображения")
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

                // Keep the bitmap small enough for the AppWidget RemoteViews binder payload.
                // Preserve enough detail for modern high-density phone launchers.
                // RGB_565 keeps the RemoteViews bitmap payload within a practical size.
                val maxSide = 240
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > maxSide * 2 ||
                    bounds.outHeight / sampleSize > maxSide * 2) {
                    sampleSize *= 2
                }
                val options = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                val decoded = if (uri.scheme == "file") {
                    BitmapFactory.decodeFile(uri.path, options)
                } else {
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, options)
                    }
                } ?: throw IllegalStateException("BitmapFactory не смог прочитать фото")

                val scale = minOf(1f, maxSide.toFloat() / maxOf(decoded.width, decoded.height))
                if (scale >= 1f) decoded else {
                    val resized = Bitmap.createScaledBitmap(
                        decoded,
                        (decoded.width * scale).toInt().coerceAtLeast(1),
                        (decoded.height * scale).toInt().coerceAtLeast(1),
                        true
                    )
                    if (resized !== decoded) decoded.recycle()
                    resized
                }
            } catch (e: Exception) {
                WidgetDebugLog.log(context,"ОШИБКА декодирования фото: ${e.javaClass.simpleName}: ${e.localizedMessage}")
                null
            }
        }

        private fun buildUpcomingText(entries: List<Entry>): CharSequence {
            val result = SpannableStringBuilder()
            entries.forEachIndexed { index, entry ->
                val lesson = entry.lesson
                if (index > 0) result.append("\n")
                if (lesson.status == "cancelled") {
                    val titleStart = result.length
                    result.append("❌ ОТМЕНЁН · ")
                    result.append(cleanName(lesson.subject))
                    result.setSpan(StyleSpan(android.graphics.Typeface.BOLD), titleStart, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    result.setSpan(ForegroundColorSpan(Color.rgb(255, 142, 155)), titleStart, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    if (lesson.statusNote.isNotBlank()) result.append(" · ${lesson.statusNote}")
                    return@forEachIndexed
                }
                result.append(iconFor(lesson.subject))
                result.append(" ")
                val titleStart = result.length
                result.append(cleanName(lesson.subject))
                result.setSpan(StyleSpan(android.graphics.Typeface.BOLD), titleStart, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                result.append("\n")
                val detailStart = result.length
                result.append(lesson.start)
                lesson.cabinet.takeIf { it.isNotBlank() }?.let {
                    result.append(if(lesson.status=="room_changed") " · новый каб. $it" else " · каб. $it")
                }
                if (lesson.status == "room_changed") result.append(" ↗")
                result.setSpan(RelativeSizeSpan(0.82f), detailStart, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                result.setSpan(ForegroundColorSpan(if(lesson.status=="room_changed") Color.rgb(255,204,120) else Color.rgb(190, 211, 194)), detailStart, result.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (lesson.statusNote.isNotBlank()) result.append("\n").append(lesson.statusNote)
            }
            return result
        }

        private fun formatDuration(totalMinutes: Int): String {
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            if (hours == 0) return "$minutes ${plural(minutes, "минута", "минуты", "минут")}"
            val hourText = "$hours ${plural(hours, "час", "часа", "часов")}"
            return if (minutes == 0) hourText
            else "$hourText $minutes ${plural(minutes, "минута", "минуты", "минут")}"
        }

        private fun formatShortDuration(totalMinutes: Int): String {
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            return when {
                hours > 0 && minutes > 0 -> "${hours} ч ${minutes} мин"
                hours > 0 -> "${hours} ч"
                else -> "${minutes} мин"
            }
        }

        private fun plural(value: Int, one: String, few: String, many: String): String {
            val n = value % 100
            return when {
                n in 11..14 -> many
                value % 10 == 1 -> one
                value % 10 in 2..4 -> few
                else -> many
            }
        }

        private fun toMinutes(time: String): Int {
            val parts = time.split(":")
            return parts[0].toInt() * 60 + parts[1].toInt()
        }

        private fun cleanName(subject: String): String =
            subject.removePrefix("♫ ").trim()

        private fun schoolType(subject: String): String =
            if (subject.startsWith("♫")) "Музыкальная школа" else "Школьные занятия"

        private fun iconFor(subject: String): String {
            val value = subject.lowercase(Locale.ROOT)
            return when {
                value.contains("разговор") || value.contains("важном") || value.startsWith("вд") -> "💬"
                value.contains("физическая культура") || value.contains("физ-ра") ||
                    value.contains("физра") || value == "фра" -> "🏃"
                value.contains("физика") -> "⚛️"
                value.contains("хими") || value.contains("фармак") -> "🧪"
                value.contains("оркестр") || value.contains("сольф") ||
                    value.contains("фортеп") || value.contains("специаль") -> "♫"
                value.contains("истор") -> "🏛️"
                value.contains("географ") -> "🌍"
                value.contains("алгеб") || value.contains("геометр") ||
                    value.contains("математ") || value.contains("вероят") -> "📐"
                value.contains("литерат") || value.contains("чтение") -> "📖"
                value.contains("англ") || value == "ая" -> "🇬🇧"
                value.contains("язык") || value.contains("русск") || value == "ря" -> "📚"
                value.contains("биолог") -> "🌿"
                value.contains("информ") -> "💻"
                value.contains("музык") -> "🎵"
                value.contains("труд") || value.contains("технолог") -> "🛠️"
                value.contains("обзр") || value.contains("безопас") -> "🛡️"
                value.contains("обществ") -> "⚖️"
                else -> "✦"
            }
        }
    }
}


/** Keeps the launcher widget synchronized with the phone's local clock. */
object WidgetClock {
    private const val ACTION_MINUTE_TICK = "com.schoolwidget.ACTION_MINUTE_TICK"
    private const val ACTION_SCHEDULE_EVENT = "com.schoolwidget.ACTION_SCHEDULE_EVENT"
    private const val MINUTE_INTERVAL = 60_000L
    private const val MINUTE_REQUEST_CODE = 7102
    private const val EVENT_REQUEST_CODE = 7103
    private const val NEW_YEAR_REQUEST_CODE = 7104
    private const val NEW_YEAR_END_REQUEST_CODE = 7105
    private const val NEW_YEAR_HOLD_REQUEST_CODE = 7106
    private const val ACTION_NEW_YEAR = "com.schoolwidget.ACTION_NEW_YEAR"
    private const val ACTION_NEW_YEAR_HOLD = "com.schoolwidget.ACTION_NEW_YEAR_HOLD"
    private const val ACTION_NEW_YEAR_END = "com.schoolwidget.ACTION_NEW_YEAR_END"

    /**
     * Keep lightweight minute refreshes while the device is active, but do not
     * wake a sleeping phone every minute. Important lesson transitions use a
     * separate exact allow-while-idle alarm.
     */
    fun schedule(context: Context) {
        if (!hasWidgets(context)) {
            cancel(context)
            return
        }
        scheduleMinuteTick(context)
        scheduleNextTransition(context)
        scheduleNextNewYear(context)
    }

    private fun hasWidgets(context: Context): Boolean =
        AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, ScheduleWidget::class.java))
            .isNotEmpty()

    private fun canUseExactAlarms(alarm: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarm.canScheduleExactAlarms()

    private fun minutePendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            MINUTE_REQUEST_CODE,
            Intent(context, ClockUpdateReceiver::class.java).setAction(ACTION_MINUTE_TICK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun eventPendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            EVENT_REQUEST_CODE,
            Intent(context, ClockUpdateReceiver::class.java).setAction(ACTION_SCHEDULE_EVENT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun newYearPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, ClockUpdateReceiver::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Schedule one precise local-time celebration per year. */
    private fun scheduleNextNewYear(context: Context) {
        if (!hasWidgets(context)) return
        val now = Calendar.getInstance()
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = newYearPendingIntent(context, ACTION_NEW_YEAR, NEW_YEAR_REQUEST_CODE)
        // This animation is specifically the 2027 welcome. Do not schedule
        // a stale "2027" screen again in later years.
        if (now.get(Calendar.YEAR) >= 2027) {
            alarm.cancel(pending)
            return
        }
        val newYear = Calendar.getInstance().apply {
            set(Calendar.YEAR, 2027)
            set(Calendar.MONTH, Calendar.JANUARY)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (newYear.timeInMillis <= now.timeInMillis) {
            alarm.cancel(pending)
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canUseExactAlarms(alarm)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, newYear.timeInMillis, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, newYear.timeInMillis, pending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, newYear.timeInMillis, pending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, newYear.timeInMillis, pending)
        }
    }

    fun startNewYearCelebration(context: Context) {
        val now = Calendar.getInstance()
        if (now.get(Calendar.MONTH) != Calendar.JANUARY || now.get(Calendar.DAY_OF_MONTH) != 1) {
            schedule(context)
            return
        }
        val newYearPrefs = context.getSharedPreferences("school_new_year", Context.MODE_PRIVATE)
        if (newYearPrefs.getInt("last_shown_year", 0) == now.get(Calendar.YEAR)) {
            schedule(context)
            return
        }
        val until = System.currentTimeMillis() + 15_000L
        newYearPrefs.edit()
            .putLong("celebration_until", until)
            .putBoolean("animation_complete", false)
            .putInt("last_shown_year", now.get(Calendar.YEAR))
            .apply()
        ScheduleWidget.updateAll(context, rescheduleClock = false)

        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val holdAt = System.currentTimeMillis() +
            NewYearAnimation.FRAME_COUNT * NewYearAnimation.FLIP_INTERVAL_MS.toLong()
        val holdPending = newYearPendingIntent(context, ACTION_NEW_YEAR_HOLD, NEW_YEAR_HOLD_REQUEST_CODE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canUseExactAlarms(alarm)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
        }

        val endPending = newYearPendingIntent(context, ACTION_NEW_YEAR_END, NEW_YEAR_END_REQUEST_CODE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canUseExactAlarms(alarm)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, endPending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, endPending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, until, endPending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, endPending)
        }
        schedule(context)
    }

    /**
     * Manual preview for Settings. Does not check the calendar date and never
     * writes last_shown_year, so it cannot consume or suppress the real Jan 1 event.
     */
    fun startNewYearTest(context: Context) {
        val until = System.currentTimeMillis() + 15_000L
        context.getSharedPreferences("school_new_year", Context.MODE_PRIVATE).edit()
            .putLong("celebration_until", until)
            .putBoolean("animation_complete", false)
            .apply()

        ScheduleWidget.updateAll(context, rescheduleClock = false)

        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val holdAt = System.currentTimeMillis() +
            NewYearAnimation.FRAME_COUNT * NewYearAnimation.FLIP_INTERVAL_MS.toLong()
        val holdPending = newYearPendingIntent(context, ACTION_NEW_YEAR_HOLD, NEW_YEAR_HOLD_REQUEST_CODE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canUseExactAlarms(alarm)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, holdAt, holdPending)
        }

        val endPending = newYearPendingIntent(context, ACTION_NEW_YEAR_END, NEW_YEAR_END_REQUEST_CODE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && canUseExactAlarms(alarm)) {
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, endPending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, endPending)
            } else {
                alarm.setExact(AlarmManager.RTC_WAKEUP, until, endPending)
            }
        } catch (_: SecurityException) {
            alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, until, endPending)
        }
    }

    fun finishNewYearAnimation(context: Context) {
        val prefs = context.getSharedPreferences("school_new_year", Context.MODE_PRIVATE)
        if (prefs.getLong("celebration_until", 0L) <= System.currentTimeMillis()) return
        prefs.edit().putBoolean("animation_complete", true).apply()
        ScheduleWidget.updateAll(context, rescheduleClock = false)
    }

    fun finishNewYearCelebration(context: Context) {
        context.getSharedPreferences("school_new_year", Context.MODE_PRIVATE).edit()
            .putLong("celebration_until", 0L)
            .putBoolean("animation_complete", false)
            .apply()
        ScheduleWidget.updateAll(context, rescheduleClock = false)
        schedule(context)
    }

    /**
     * RTC (not RTC_WAKEUP) means the minute timer does not wake the CPU.
     * Android may defer it during Doze; the event alarm below covers lesson
     * starts/ends while idle, and USER_PRESENT refreshes when the user returns.
     */
    fun scheduleMinuteTick(context: Context) {
        if (!hasWidgets(context)) return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = minutePendingIntent(context)
        val nextUpdate = ((System.currentTimeMillis() / MINUTE_INTERVAL) + 1) * MINUTE_INTERVAL
        try {
            if (canUseExactAlarms(alarm)) {
                alarm.setExact(AlarmManager.RTC, nextUpdate, pending)
            } else {
                alarm.set(AlarmManager.RTC, nextUpdate, pending)
            }
        } catch (_: SecurityException) {
            alarm.set(AlarmManager.RTC, nextUpdate, pending)
        }
    }

    /**
     * Schedule only the next meaningful timetable change. With exact-alarm
     * access use RTC (non-wakeup): it avoids the shared allow-while-idle quota
     * used by lesson notifications and never wakes the phone just for a widget.
     */
    private fun scheduleNextTransition(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pending = eventPendingIntent(context)
        val nextTransition = nextTransitionMillis(context)
        try {
            if (canUseExactAlarms(alarm)) {
                alarm.setExact(AlarmManager.RTC, nextTransition, pending)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                // Inexact fallback can still fire during idle, but Android may
                // batch it. Unlock and the 30-minute widget update are recovery paths.
                alarm.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, nextTransition, pending
                )
            } else {
                alarm.set(AlarmManager.RTC, nextTransition, pending)
            }
        } catch (_: SecurityException) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTransition, pending)
            } else {
                alarm.set(AlarmManager.RTC, nextTransition, pending)
            }
        }
    }

    private fun nextTransitionMillis(context: Context): Long {
        val now = Calendar.getInstance()
        val nowMillis = now.timeInMillis
        val candidates = mutableListOf<Long>()

        // The widget intentionally changes to the new day's schedule at 06:00.
        val morningSwitch = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 6)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) add(Calendar.DAY_OF_YEAR, 1)
        }
        candidates.add(morningSwitch.timeInMillis)

        // Before 06:00 the widget keeps yesterday's finished timetable visible.
        if (now.get(Calendar.HOUR_OF_DAY) >= 6) {
            val day = when (now.get(Calendar.DAY_OF_WEEK)) {
                Calendar.MONDAY -> 1
                Calendar.TUESDAY -> 2
                Calendar.WEDNESDAY -> 3
                Calendar.THURSDAY -> 4
                Calendar.FRIDAY -> 5
                Calendar.SATURDAY -> 6
                else -> 7
            }
            val activeWeekType = context.getSharedPreferences(
                "school_study_mode", Context.MODE_PRIVATE
            ).getString("week_type", "numerator")
                ?.takeIf { it in setOf("all", "numerator", "denominator") } ?: "numerator"
            val allLessons = ScheduleStore.load(context)[day].orEmpty().filter {
                activeWeekType == "all" || it.weekType == "all" || it.weekType == activeWeekType
            }

            fun addAtMinute(minute: Int?) {
                if (minute == null || minute !in 0 until 24 * 60) return
                val event = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, minute / 60)
                    set(Calendar.MINUTE, minute % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis
                if (event > nowMillis + 500L) candidates.add(event)
            }

            fun parseMinute(value: String): Int? {
                val parts = value.split(":")
                if (parts.size != 2) return null
                val hour = parts[0].toIntOrNull() ?: return null
                val minute = parts[1].toIntOrNull() ?: return null
                if (hour !in 0..23 || minute !in 0..59) return null
                return hour * 60 + minute
            }

            allLessons.forEach { lesson ->
                addAtMinute(parseMinute(lesson.start))
                if (lesson.status != "cancelled") addAtMinute(parseMinute(lesson.end))
            }

            // Refresh once more when the estimated trip home ends.
            val timedLessons = allLessons.filter {
                it.status != "cancelled" && it.start.isNotBlank() && it.end.isNotBlank()
            }
            val lastEnd = timedLessons.mapNotNull { parseMinute(it.end) }.maxOrNull()
            val commutePrefs = context.getSharedPreferences("school_commute_prefs", Context.MODE_PRIVATE)
            if (commutePrefs.getBoolean("auto_after_last_lesson", true) && lastEnd != null) {
                fun configuredMinutes(key: String, fallback: Int): Int =
                    commutePrefs.getString(key, null)?.toIntOrNull()?.coerceIn(0, 300) ?: fallback
                val mode = commutePrefs.getString("travel_mode", "Пешком") ?: "Пешком"
                val duration = when (mode) {
                    "Автобус" -> configuredMinutes("bus_walk_minutes", 5) +
                        configuredMinutes("bus_wait_minutes", 7) +
                        configuredMinutes("bus_ride_minutes", 18) +
                        configuredMinutes("bus_final_walk_minutes", 4)
                    "Другой транспорт" -> configuredMinutes("other_minutes", 12)
                    else -> configuredMinutes("walk_home_minutes", 15)
                }
                addAtMinute(lastEnd + duration)
            }
        }

        return candidates.filter { it > nowMillis }.minOrNull() ?: morningSwitch.timeInMillis
    }

    fun cancel(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val minute = minutePendingIntent(context)
        val event = eventPendingIntent(context)
        val newYear = newYearPendingIntent(context, ACTION_NEW_YEAR, NEW_YEAR_REQUEST_CODE)
        val newYearHold = newYearPendingIntent(context, ACTION_NEW_YEAR_HOLD, NEW_YEAR_HOLD_REQUEST_CODE)
        val newYearEnd = newYearPendingIntent(context, ACTION_NEW_YEAR_END, NEW_YEAR_END_REQUEST_CODE)
        alarm.cancel(minute)
        alarm.cancel(event)
        alarm.cancel(newYear)
        alarm.cancel(newYearHold)
        alarm.cancel(newYearEnd)
        minute.cancel()
        event.cancel()
        newYear.cancel()
        newYearHold.cancel()
        newYearEnd.cancel()
    }

    fun isMinuteAction(action: String?): Boolean = action == ACTION_MINUTE_TICK
    fun isScheduleEventAction(action: String?): Boolean = action == ACTION_SCHEDULE_EVENT
}

class ClockUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when {
            intent.action == "com.schoolwidget.ACTION_NEW_YEAR" -> {
                WidgetClock.startNewYearCelebration(context)
            }
            intent.action == "com.schoolwidget.ACTION_NEW_YEAR_HOLD" -> {
                WidgetClock.finishNewYearAnimation(context)
            }
            intent.action == "com.schoolwidget.ACTION_NEW_YEAR_END" -> {
                WidgetClock.finishNewYearCelebration(context)
            }
            WidgetClock.isMinuteAction(intent.action) -> {
                // Refresh the progress and countdown while the device is awake.
                ScheduleWidget.updateAll(context, rescheduleClock = false)
                WidgetClock.scheduleMinuteTick(context)
            }
            WidgetClock.isScheduleEventAction(intent.action) ||
                intent.action == Intent.ACTION_TIME_CHANGED ||
                intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
                intent.action == Intent.ACTION_DATE_CHANGED ||
                intent.action == Intent.ACTION_USER_PRESENT ||
                intent.action == Intent.ACTION_SCREEN_ON ||
                intent.action == Intent.ACTION_BOOT_COMPLETED ||
                intent.action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                intent.action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                // Recalculate the next lesson boundary after clock, boot,
                // installation, permission, or user-unlock events.
                ScheduleWidget.updateAll(context, rescheduleClock = false)
                WidgetClock.schedule(context)
            }
        }
    }
}
