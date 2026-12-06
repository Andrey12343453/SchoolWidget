package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.os.Bundle
import android.os.CountDownTimer
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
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
        var done: Boolean
    )

    private val tasks = mutableListOf<Task>()
    private var filter = 0
    private var selectedDate = Calendar.getInstance()
    private lateinit var list: LinearLayout
    private lateinit var progressLabel: TextView
    private lateinit var progressFill: View
    private lateinit var filterRow: LinearLayout
    private var focusTimer: CountDownTimer? = null
    private var focusRemaining = 25 * 60 * 1000L
    private var focusRunning = false
    private lateinit var focusTime: TextView
    private lateinit var focusButton: Button
    private var ambientGlow: AmbientGlowView? = null

    private val bg = 0xFF0A1020.toInt()
    private val white = 0xFFF4F6FF.toInt()
    private val muted = 0xFFABB5CC.toInt()
    private val accent = 0xFF9D8BFF.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadTasks()
        buildScreen()
        renderTasks()
    }

    override fun onDestroy() {
        focusTimer?.cancel()
        ambientGlow?.setActive(false)
        super.onDestroy()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun glass(radius: Int = 22, alpha: Int = 30): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.argb(alpha, 255, 255, 255), Color.argb((alpha * 0.72f).toInt(), 205, 215, 255), Color.argb((alpha * 0.42f).toInt(), 150, 180, 255))
        ).apply {
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(1), 0x88FFFFFF)
        }

    private fun text(value: String, size: Float, color: Int = white, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }

    private fun card(padding: Int = 16) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(padding), dp(padding), dp(padding), dp(padding))
        background = glass(22, 38)
        elevation = dp(9).toFloat()
        clipToPadding = false
    }

    private fun button(label: String, primary: Boolean = false) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(Color.WHITE)
        background = if (primary) GradientDrawable(
            GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF8271F2.toInt(), 0xFF4E9DD8.toInt())
        ).apply { cornerRadius = dp(16).toFloat() } else glass(16, 42)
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
            background = Color.TRANSPARENT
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
        val track = FrameLayout(this).apply { background = glass(9, 24) }
        progressFill = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF9D8BFF.toInt(), 0xFF59C7E8.toInt())
            ).apply { cornerRadius = dp(8).toFloat() }
        }
        track.addView(progressFill, FrameLayout.LayoutParams(0, dp(8), Gravity.START or Gravity.CENTER_VERTICAL))
        summary.addView(track, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(8) })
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
        focus.addView(text("25 минут концентрации · затем небольшой перерыв", 11f, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        root.addView(focus, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val filters = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        filterRow = filters
        root.addView(filters, LinearLayout.LayoutParams(-1, dp(44)).apply { bottomMargin = dp(8) })

        val scroll = ScrollView(this).apply { clipToPadding = false }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(2), 0, dp(12)) }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val add = button("＋  Добавить задание", true).apply { setOnClickListener { showTaskDialog(null) } }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(10) })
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
        val glow = AmbientGlowView(this, accent).apply {
            setActive(true)
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                renderEffect = RenderEffect.createBlurEffect(dp(22).toFloat(), dp(22).toFloat(), Shader.TileMode.CLAMP)
            }
        }
        ambientGlow = glow
        screen.addView(glow, FrameLayout.LayoutParams(-1, -1))
        screen.addView(root, FrameLayout.LayoutParams(-1, -1))
        setContentView(screen)
        renderFilters()
    }

    private fun renderFilters() {
        filterRow.removeAllViews()
        listOf("Все", "Активные", "Готово").forEachIndexed { index, name ->
            val item = TextView(this).apply {
                text = name
                gravity = Gravity.CENTER
                textSize = 12f
                setTextColor(Color.WHITE)
                background = if (filter == index) glass(14, 75) else glass(14, 22)
                setOnClickListener { filter = index; renderFilters(); renderTasks() }
            }
            filterRow.addView(item, LinearLayout.LayoutParams(0, -1, 1f).apply {
                marginStart = dp(3); marginEnd = dp(3)
            })
        }
    }

    private fun renderTasks() {
        list.removeAllViews()
        val visible = tasks.filter {
            when (filter) { 1 -> !it.done; 2 -> it.done; else -> true }
        }.sortedWith(compareBy<Task> { it.done }.thenBy { it.dueAt }.thenBy { it.priority })
        val completed = tasks.count { it.done }
        progressLabel.text = "$completed из ${tasks.size} выполнено"
        progressFill.post {
            val parent = progressFill.parent as? View ?: return@post
            val fraction = if (tasks.isEmpty()) 0f else completed.toFloat() / tasks.size
            progressFill.layoutParams = FrameLayout.LayoutParams((parent.width * fraction).toInt(), dp(8), Gravity.START or Gravity.CENTER_VERTICAL)
        }
        if (visible.isEmpty()) {
            val empty = card(24).apply { gravity = Gravity.CENTER }
            empty.addView(text(if (filter == 2) "Пока нет выполненных заданий" else "Здесь пока пусто", 16f, white, true).apply { gravity = Gravity.CENTER })
            empty.addView(text("Добавь задание — и держи учебные дела под контролем", 12f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(7), 0, 0) })
            list.addView(empty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        }
        visible.forEachIndexed { index, task ->
            val item = card(14).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val check = CheckBox(this).apply {
                isChecked = task.done
                buttonTintList = android.content.res.ColorStateList.valueOf(if (task.done) 0xFF68D7B2.toInt() else accent)
                setOnCheckedChangeListener { _, checked ->
                    task.done = checked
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
            details.addView(text("$subject  ·  $date  ·  $priority", 10f, if (!task.done && task.dueAt > 0 && task.dueAt < System.currentTimeMillis()) 0xFFFF9A9A.toInt() else muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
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
        val priority = Spinner(this).apply {
            adapter = ArrayAdapter(this@PlannerActivity, android.R.layout.simple_spinner_dropdown_item, listOf("Высокий приоритет", "Обычный приоритет", "Низкий приоритет"))
            setSelection(existing?.priority ?: 1)
        }
        panel.addView(title)
        panel.addView(subject)
        panel.addView(dateButton, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(8) })
        panel.addView(priority, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        val dialog = AlertDialog.Builder(this).setTitle(if (existing == null) "Новое задание" else "Изменить задание")
            .setView(panel).setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить", null)
            .apply { if (existing != null) setNeutralButton("Удалить", null) }.create()
        dialog.setOnShowListener {
            if (android.os.Build.VERSION.SDK_INT >= 31) dialog.window?.setBackgroundBlurRadius(dp(28))
            dialog.window?.setDimAmount(0.28f)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = title.text.toString().trim()
                if (name.isBlank()) { title.error = "Введи задание"; return@setOnClickListener }
                if (existing == null) tasks.add(Task(System.currentTimeMillis(), name, subject.text.toString().trim(), dueAt, priority.selectedItemPosition, false))
                else {
                    existing.title = name
                    existing.subject = subject.text.toString().trim()
                    existing.dueAt = dueAt
                    existing.priority = priority.selectedItemPosition
                }
                saveTasks(); renderTasks(); dialog.dismiss()
            }
            if (existing != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                tasks.removeAll { it.id == existing.id }; saveTasks(); renderTasks(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun toggleFocus() {
        if (focusRunning) {
            focusTimer?.cancel(); focusRunning = false; focusButton.text = "Продолжить"
            return
        }
        if (focusRemaining <= 0L) focusRemaining = 25 * 60 * 1000L
        focusRunning = true
        focusButton.text = "Пауза"
        focusTimer = object : CountDownTimer(focusRemaining, 1000L) {
            override fun onTick(millis: Long) {
                focusRemaining = millis
                focusTime.text = String.format(Locale.ROOT, "%02d:%02d", millis / 60000, (millis / 1000) % 60)
            }
            override fun onFinish() {
                focusRemaining = 0L; focusRunning = false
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
                tasks.add(Task(o.optLong("id"), o.optString("title"), o.optString("subject"), o.optLong("dueAt"), o.optInt("priority", 1), o.optBoolean("done")))
            }
        } catch (_: Exception) { tasks.clear() }
    }

    private fun saveTasks() {
        val array = JSONArray()
        tasks.forEach { task ->
            array.put(JSONObject().put("id", task.id).put("title", task.title).put("subject", task.subject)
                .put("dueAt", task.dueAt).put("priority", task.priority).put("done", task.done))
        }
        getSharedPreferences("school_planner_v1", MODE_PRIVATE).edit().putString("tasks", array.toString()).apply()
    }
}
