package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class PlannerActivity : Activity() {
    private data class Task(
        val id: Long,
        var title: String,
        var subject: String,
        var dueAt: Long,
        var priority: Int,
        var done: Boolean,
        var reminderMinutes: Int = 0,
        var reminderAt: Long = 0L
    )

    private data class Note(val id: Long, var body: String, val createdAt: Long)

    private val tasks = mutableListOf<Task>()
    private val notes = mutableListOf<Note>()
    private var filter = 0
    private var selectedDate = Calendar.getInstance()
    private lateinit var list: LinearLayout
    private lateinit var progressLabel: TextView
    private lateinit var progressFill: GlassProgressView
    private lateinit var filterRow: GlassSegmentedControl
    private var focusTimer: CountDownTimer? = null
    private var focusRemaining = 25 * 60 * 1000L
    private var focusDurationMinutes = 25
    private var focusRunning = false
    private lateinit var focusTime: TextView
    private lateinit var focusButton: Button
    private lateinit var focusStepper: GlassStepper
    private var ambientGlow: AmbientGlowView? = null

    private val bg = 0xFF0A1020.toInt()
    private val white = 0xFFF4F6FF.toInt()
    private val muted = 0xFFABB5CC.toInt()
    private val accent = 0xFF9D8BFF.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadTasks()
        loadNotes()
        ensureNotificationPermission()
        buildScreen()
        renderTasks()
        if (intent.getBooleanExtra("quick_add_task", false)) {
            window.decorView.post {
                if (!isFinishing) showTaskDialog(null)
            }
        }
    }

    override fun onDestroy() {
        focusTimer?.cancel()
        ambientGlow?.setActive(false)
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun glass(radius: Int = 22, alpha: Int = 30): android.graphics.drawable.Drawable =
        LiquidGlassDrawable(
            fill = Color.argb(alpha, 255, 255, 255),
            radius = dp(radius).toFloat(),
            opacityScale = 76,
            accent = accent,
            coolTint = true
        )

    private fun text(value: String, size: Float, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun card(padding: Int = 16) = LiquidGlassCardLayout(this, 22f, accent, false).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        background = glass(22, 38)
        elevation = dp(9).toFloat()
        clipToPadding = false
        clipChildren = false
    }

    private fun button(label: String, primary: Boolean = false) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(Color.WHITE)
        background = if (primary) android.graphics.drawable.LayerDrawable(
            arrayOf(
                GradientDrawable(
                    GradientDrawable.Orientation.LEFT_RIGHT,
                    intArrayOf(0xFF8271F2.toInt(), 0xFF4E9DD8.toInt())
                ).apply { cornerRadius = dp(16).toFloat() },
                LiquidGlassDrawable(
                    fill = Color.argb(76, 255, 255, 255),
                    radius = dp(16).toFloat(),
                    opacityScale = 82,
                    accent = 0xFFBFCBFF.toInt(),
                    coolTint = true
                )
            )
        ) else glass(16, 42)
        stateListAnimator = null
        setOnTouchListener { v, e ->
            when (e.action) {
                android.view.MotionEvent.ACTION_DOWN -> v.animate().scaleX(.97f).scaleY(.97f).setDuration(80).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
            }
            false
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { setColor(Color.TRANSPARENT) }
        }

        val header = card(19)
        header.addView(text("SCHOOL WIDGET  /  STUDY SPACE", 10f, 0xFFC9C0FF.toInt(), true))
        header.addView(text("Учебный планер", 27f, white, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        header.addView(text("Задания, сроки и время для себя — в одном месте", 12f, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val summary = card(15)
        summary.addView(text("ПРОГРЕСС ЗАДАНИЙ", 10f, 0xFFC9C0FF.toInt(), true))
        progressLabel = text("", 13f, white, true)
        summary.addView(progressLabel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
        progressFill = GlassProgressView(this).apply {
            accentColor = accent
            setProgress(0f, animate = false)
            contentDescription = "Прогресс выполнения домашних заданий"
        }
        summary.addView(progressFill, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(8) })
        root.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val focus = card(15)
        focus.addView(text("◷  ФОКУС-СЕССИЯ", 10f, 0xFFC9C0FF.toInt(), true))
        val focusRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; orientation = LinearLayout.HORIZONTAL }
        focusTime = text("25:00", 29f, white, true)
        focusRow.addView(focusTime, LinearLayout.LayoutParams(0, -2, 1f))
        focusButton = button("Начать", true)
        focusButton.setOnClickListener { toggleFocus() }
        focusRow.addView(focusButton, LinearLayout.LayoutParams(dp(112), dp(44)))
        focus.addView(focusRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        val durationRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        durationRow.addView(text("Длительность", 11f, muted), LinearLayout.LayoutParams(0, -2, 1f))
        focusStepper = GlassStepper(this).apply {
            minValue = 5; maxValue = 60; step = 5; setValue(focusDurationMinutes)
            onValueChanged = { minutes ->
                if (!focusRunning) {
                    focusDurationMinutes = minutes
                    focusRemaining = minutes * 60_000L
                    focusTime.text = String.format(Locale.ROOT, "%02d:00", minutes)
                    focusButton.text = "Начать"
                }
            }
        }
        durationRow.addView(focusStepper, LinearLayout.LayoutParams(dp(132), dp(40)))
        focus.addView(durationRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        focus.addView(text("Выбери время концентрации · затем небольшой перерыв", 11f, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        root.addView(focus, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        filterRow = GlassSegmentedControl(this).apply {
            setItems(listOf("Все", "Активные", "Готово"), filter)
            onSelectionChanged = { selected -> filter = selected; renderTasks() }
        }
        root.addView(filterRow, LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(8) })

        val scroll = ScrollView(this).apply { clipToPadding = false }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(2), 0, dp(12)) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val quickActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val add = button("＋  Домашка", true).apply { setOnClickListener { showTaskDialog(null) } }
        val note = button("✎  Заметка").apply { setOnClickListener { showNoteDialog(null) } }
        quickActions.addView(add, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(6) })
        quickActions.addView(note, LinearLayout.LayoutParams(0, dp(52), 1f))
        root.addView(quickActions, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        val back = text("‹  Вернуться в расписание", 12f, muted).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(2))
            setOnClickListener { finish() }
        }
        root.addView(back, LinearLayout.LayoutParams(-1, -2))
        val screen = FrameLayout(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF080D19.toInt(), 0xFF17162D.toInt(), 0xFF0B1C2D.toInt())
            )
        }
        val glow = AmbientGlowView(this, accent).apply { setActive(true) }
        ambientGlow = glow
        screen.addView(glow, FrameLayout.LayoutParams(-1, -1))
        screen.addView(root, FrameLayout.LayoutParams(-1, -1))
        setContentView(screen)
        renderFilters()
    }

    private fun renderFilters() {
        filterRow.select(filter, notify = false)
    }

    private fun renderTasks() {
        list.removeAllViews()
        renderNotesSection()
        val visible = tasks.filter {
            when (filter) { 1 -> !it.done; 2 -> it.done; else -> true }
        }.sortedWith(compareBy<Task> { it.done }.thenBy { it.dueAt }.thenBy { it.priority })
        val completed = tasks.count { it.done }
        progressLabel.text = "$completed из ${tasks.size} выполнено"
        val fraction = if (tasks.isEmpty()) 0f else completed.toFloat() / tasks.size
        progressFill.setProgress(fraction)
        if (visible.isEmpty()) {
            val empty = card(24).apply { gravity = Gravity.CENTER }
            empty.addView(text(if (filter == 2) "Пока нет выполненных заданий" else "Здесь пока пусто", 16f, white, true).apply { gravity = Gravity.CENTER })
            empty.addView(text("Добавь задание — и держи учебные дела под контролем", 12f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(7), 0, 0) })
            list.addView(empty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        visible.forEachIndexed { index, task ->
            val item = card(14).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val check = GlassControls.checkBox(this, accent).apply {
                isChecked = task.done
                buttonTintList = android.content.res.ColorStateList.valueOf(if (task.done) 0xFF68D7B2.toInt() else accent)
                setOnCheckedChangeListener { _, checked ->
                    task.done = checked
                    if (checked) StudyReminderScheduler.cancel(this@PlannerActivity, task.id)
                    else if (task.reminderAt > System.currentTimeMillis()) StudyReminderScheduler.schedule(this@PlannerActivity, task.id, task.title, task.subject, task.reminderAt)
                    saveTasks()
                    renderTasks()
                }
            }
            item.addView(check)
            val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            details.addView(text(task.title, 14f, if (task.done) muted else white, true))
            val date = if (task.dueAt == 0L) "Без срока" else SimpleDateFormat("d MMM · HH:mm", Locale("ru")).format(Date(task.dueAt))
            val subject = task.subject.ifBlank { "Без предмета" }
            val priority = listOf("Высокий", "Обычный", "Низкий")[task.priority.coerceIn(0, 2)]
            val reminderLabel = if (!task.done && task.reminderAt > System.currentTimeMillis()) "  ·  🔔 через ${((task.reminderAt - System.currentTimeMillis()) / 60000L).coerceAtLeast(1)} мин" else ""
            details.addView(text("$subject  ·  $date  ·  $priority$reminderLabel", 10f, if (!task.done && task.dueAt > 0 && task.dueAt < System.currentTimeMillis()) 0xFFFF9A9A.toInt() else muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
            item.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            val more = text("•••", 17f, muted, true).apply {
                setPadding(dp(10), dp(10), dp(4), dp(10))
                setOnClickListener { showTaskDialog(task) }
            }
            item.addView(more)
            list.addView(item, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
            if (index < 12) {
                item.alpha = 0f
                item.translationY = dp(8).toFloat()
                item.animate().alpha(1f).translationY(0f).setStartDelay(index * 24L).setDuration(240).start()
            }
        }
    }

    private fun showTaskDialog(existing: Task?) {
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val title = EditText(this).apply { hint = "Что нужно сделать?"; setSingleLine(); setText(existing?.title.orEmpty()) }
        val subject = EditText(this).apply { hint = "Предмет (необязательно)"; setSingleLine(); setText(existing?.subject.orEmpty()) }
        val dateButton = button(if ((existing?.dueAt ?: 0L) > 0L) "Изменить срок" else "＋  Установить срок")
        var dueAt = existing?.dueAt ?: 0L
        dateButton.setOnClickListener {
            val cal = Calendar.getInstance()
            if (dueAt > 0L) cal.timeInMillis = dueAt
            DatePickerDialog(this, { _, year, month, day ->
                cal.set(year, month, day, 18, 0, 0)
                dueAt = cal.timeInMillis
                dateButton.text = SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(cal.time)
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
        }
        val priority = GlassComboBox(this).apply {
            setChoices(listOf("Высокий приоритет", "Обычный приоритет", "Низкий приоритет"), existing?.priority ?: 1)
            contentDescription = "Приоритет задания"
        }
        val reminderOptions = listOf("Без напоминания", "Через 1 минуту", "Через 3 минуты", "Через 5 минут", "Через 10 минут")
        val reminder = GlassComboBox(this).apply {
            setChoices(reminderOptions, when (existing?.reminderMinutes) { 1 -> 1; 3 -> 2; 5 -> 3; 10 -> 4; else -> 0 })
            contentDescription = "Время напоминания"
        }
        panel.addView(title)
        panel.addView(subject)
        panel.addView(dateButton, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        panel.addView(priority, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        panel.addView(text("УВЕДОМИТЬ", 10f, muted, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        panel.addView(reminder, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(4) })
        val dialog = AlertDialog.Builder(this).setTitle(if (existing == null) "Новое задание" else "Изменить задание")
            .setView(panel).setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .apply { if (existing != null) setNeutralButton("Удалить", null) }.create()
        dialog.setOnShowListener {
            GlisseDialogStyle.apply(dialog, blurDp = 28)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = title.text.toString().trim()
                if (name.isBlank()) { title.error = "Введи задание"; return@setOnClickListener }
                val minutes = listOf(0, 1, 3, 5, 10)[reminder.selectedIndex]
                val reminderAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
                val task = if (existing == null) {
                    Task(System.currentTimeMillis(), name, subject.text.toString().trim(), dueAt, priority.selectedIndex, false, minutes, reminderAt).also { tasks.add(it) }
                } else {
                    existing.title = name
                    existing.subject = subject.text.toString().trim()
                    existing.dueAt = dueAt
                    existing.priority = priority.selectedIndex
                    existing.reminderMinutes = minutes
                    existing.reminderAt = reminderAt
                    existing
                }
                StudyReminderScheduler.cancel(this@PlannerActivity, task.id)
                if (!task.done && reminderAt > 0L) StudyReminderScheduler.schedule(this@PlannerActivity, task.id, task.title, task.subject, reminderAt)
                saveTasks(); renderTasks(); dialog.dismiss()
            }
            if (existing != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                StudyReminderScheduler.cancel(this@PlannerActivity, existing.id)
                tasks.removeAll { it.id == existing.id }; saveTasks(); renderTasks(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun ensureNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val prefs = getSharedPreferences("school_planner_v1", MODE_PRIVATE)
            if (!prefs.getBoolean("notification_permission_asked", false)) {
                prefs.edit().putBoolean("notification_permission_asked", true).apply()
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 441)
            }
        }
    }

    private fun renderNotesSection() {
        val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        heading.addView(text("БЫСТРЫЕ ЗАМЕТКИ", 10f, 0xFFC9C0FF.toInt(), true), LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(text("＋ Добавить", 11f, 0xFFD5CBFF.toInt(), true).apply {
            setPadding(dp(8), dp(6), dp(4), dp(6))
            setOnClickListener { showNoteDialog(null) }
        })
        list.addView(heading, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3); bottomMargin = dp(5) })
        if (notes.isEmpty()) {
            list.addView(text("Короткие мысли, напоминания и важные записи — здесь.", 11f, muted).apply {
                setPadding(dp(3), dp(3), dp(3), dp(10))
            })
        } else {
            notes.take(3).forEach { note ->
                val row = LiquidGlassCardLayout(this, 16f, accent, false).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = glass(16, 24)
                    setPadding(dp(12), dp(9), dp(10), dp(9))
                    isClickable = true
                    setOnClickListener { showNoteDialog(note) }
                }
                row.addView(text(note.body, 12f, white), LinearLayout.LayoutParams(0, -2, 1f))
                row.addView(text("✎", 16f, 0xFFC9C0FF.toInt(), true))
                list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(5) })
            }
        }
        list.addView(text("ДОМАШНИЕ ЗАДАНИЯ", 10f, 0xFFC9C0FF.toInt(), true).apply {
            setPadding(0, dp(12), 0, dp(3))
        })
    }

    private fun showNoteDialog(existing: Note?) {
        val input = EditText(this).apply {
            hint = "Запиши мысль или важную информацию…"
            minLines = 3
            maxLines = 7
            gravity = Gravity.TOP
            setText(existing?.body.orEmpty())
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = glass(16, 24)
            setTextColor(white)
            setHintTextColor(muted)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Быстрая заметка" else "Изменить заметку")
            .setView(input)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .apply { if (existing != null) setNeutralButton("Удалить", null) }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val body = input.text.toString().trim()
                if (body.isBlank()) { input.error = "Напиши заметку"; return@setOnClickListener }
                if (existing == null) notes.add(0, Note(System.currentTimeMillis(), body, System.currentTimeMillis()))
                else existing.body = body
                saveNotes()
                renderTasks()
                dialog.dismiss()
            }
            if (existing != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                notes.removeAll { it.id == existing.id }
                saveNotes()
                renderTasks()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun loadNotes() {
        val raw = getSharedPreferences("school_planner_v1", MODE_PRIVATE).getString("notes", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                notes.add(Note(o.optLong("id"), o.optString("body"), o.optLong("createdAt")))
            }
            notes.sortByDescending { it.createdAt }
        } catch (_: Exception) { notes.clear() }
    }

    private fun saveNotes() {
        val array = JSONArray()
        notes.forEach { note ->
            array.put(JSONObject().put("id", note.id).put("body", note.body).put("createdAt", note.createdAt))
        }
        getSharedPreferences("school_planner_v1", MODE_PRIVATE).edit().putString("notes", array.toString()).apply()
    }

    private fun toggleFocus() {
        if (focusRunning) {
            focusTimer?.cancel(); focusRunning = false; focusButton.text = "Продолжить"
            focusStepper.isEnabled = true
            return
        }
        if (focusRemaining <= 0L) focusRemaining = focusDurationMinutes * 60 * 1000L
        focusRunning = true
        focusStepper.isEnabled = false
        focusButton.text = "Пауза"
        focusTimer = object : CountDownTimer(focusRemaining, 1000L) {
            override fun onTick(millis: Long) {
                focusRemaining = millis
                focusTime.text = String.format(Locale.ROOT, "%02d:%02d", millis / 60000, (millis / 1000) % 60)
            }
            override fun onFinish() {
                focusRemaining = 0L; focusRunning = false
                focusStepper.isEnabled = true
                focusTime.text = "00:00"; focusButton.text = "Начать заново"
                Toast.makeText(this@PlannerActivity, "Фокус-сессия завершена. Время на перерыв!", Toast.LENGTH_LONG).show()
            }
        }.start()
    }

    private fun loadTasks() {
        val raw = getSharedPreferences("school_planner_v1", MODE_PRIVATE).getString("tasks", "[]") ?: "[]"
        try {
            val array = JSONArray(raw)
            for (i in 0 until array.length()) {
                val o = array.getJSONObject(i)
                tasks.add(Task(o.optLong("id"), o.optString("title"), o.optString("subject"), o.optLong("dueAt"), o.optInt("priority", 1), o.optBoolean("done"), o.optInt("reminderMinutes", 0), o.optLong("reminderAt", 0L)))
            }
        } catch (_: Exception) { tasks.clear() }
    }

    private fun saveTasks() {
        val array = JSONArray()
        tasks.forEach { task ->
            array.put(JSONObject().put("id", task.id).put("title", task.title).put("subject", task.subject)
                .put("dueAt", task.dueAt).put("priority", task.priority).put("done", task.done)
                .put("reminderMinutes", task.reminderMinutes).put("reminderAt", task.reminderAt))
        }
        getSharedPreferences("school_planner_v1", MODE_PRIVATE).edit().putString("tasks", array.toString()).apply()
        ScheduleWidget.updateAll(this)
    }
}
