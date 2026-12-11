package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GradebookActivity : Activity() {
    private val entries = mutableListOf<GradeEntry>()
    private val bg = 0xFF090E1B.toInt()
    private val white = 0xFFF4F6FF.toInt()
    private val muted = 0xFFAAB4CA.toInt()
    private val accent = 0xFF9B83FF.toInt()
    private lateinit var content: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        entries.addAll(GradebookStore.load(this))
        render()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun glass(radius: Int = 22, alpha: Int = 34) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.argb(alpha, 255, 255, 255), Color.argb((alpha * .68f).toInt(), 195, 205, 255), Color.argb((alpha * .38f).toInt(), 125, 155, 220))
    ).apply {
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), 0x55FFFFFF)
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
        background = glass()
        elevation = dp(5).toFloat()
    }

    private fun render() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(bg, 0xFF17162D.toInt(), 0xFF0B1C2D.toInt()))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 34f
            setTextColor(white)
            gravity = Gravity.CENTER
            setOnClickListener { finish() }
        }
        header.addView(back, LinearLayout.LayoutParams(dp(42), dp(48)))
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(text("SCHOOL WIDGET  /  JOURNAL", 9f, 0xFFC9BEFF.toInt(), true))
        titles.addView(text("Электронный журнал", 23f, white, true))
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val average = if (entries.isEmpty()) null else entries.map { it.value }.average()
        val summary = card(19)
        summary.addView(text("ТВОЯ УСПЕВАЕМОСТЬ", 10f, 0xFFC9BEFF.toInt(), true))
        summary.addView(text(average?.let { String.format(Locale("ru"), "%.2f", it) } ?: "—", 36f, white, true),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(5) })
        summary.addView(text("Средний балл по добавленным оценкам · ${entries.size} оценок", 11f, muted),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        root.addView(summary, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val add = TextView(this).apply {
            text = "＋  Добавить оценку"
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0xFF8372F0.toInt(), 0xFF4D9DD8.toInt())).apply { cornerRadius = dp(17).toFloat() }
            setOnClickListener { showAddDialog() }
        }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(12) })

        val scroll = ScrollView(this).apply { clipToPadding = false }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        renderEntries()

        val note = text("Оценки пока добавляются вручную. Подключение школьных систем появится после согласования официальных способов обмена данными.", 10f, muted)
        note.setPadding(dp(4), dp(10), dp(4), dp(2))
        root.addView(note)
        setContentView(root)
    }

    private fun renderEntries() {
        content.removeAllViews()
        if (entries.isEmpty()) {
            val empty = card(22).apply { gravity = Gravity.CENTER }
            empty.addView(text("Пока нет оценок", 17f, white, true).apply { gravity = Gravity.CENTER })
            empty.addView(text("Добавь первую оценку, чтобы начать вести журнал.", 12f, muted).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(6), 0, 0)
            })
            content.addView(empty)
            return
        }

        entries.groupBy { it.subject }.toSortedMap().forEach { (subject, grades) ->
            val average = grades.map { it.value }.average()
            val section = card(14)
            val heading = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            heading.addView(text(subject, 15f, white, true), LinearLayout.LayoutParams(0, -2, 1f))
            heading.addView(text(String.format(Locale("ru"), "%.2f", average), 16f, 0xFFBDB0FF.toInt(), true))
            section.addView(heading)
            section.addView(text("${grades.size} оценок", 10f, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
            grades.sortedByDescending { it.createdAt }.forEach { grade ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(9), 0, dp(7))
                    isLongClickable = true
                    setOnLongClickListener {
                        AlertDialog.Builder(this@GradebookActivity)
                            .setTitle("Удалить оценку?")
                            .setMessage("Оценка ${grade.value} по предмету «${grade.subject}» будет удалена.")
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Удалить") { _, _ ->
                                entries.removeAll { it.id == grade.id }
                                persist()
                                renderEntries()
                                refreshSummary()
                            }.show()
                        true
                    }
                }
                val gradeBadge = TextView(this).apply {
                    text = grade.value.toString()
                    textSize = 19f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(white)
                    background = GradientDrawable().apply {
                        setColor(0x332D8DD8)
                        cornerRadius = dp(13).toFloat()
                        setStroke(dp(1), 0xAA65B8F4.toInt())
                    }
                }
                row.addView(gradeBadge, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(11) })
                val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                details.addView(text(SimpleDateFormat("d MMMM yyyy", Locale("ru")).format(Date(grade.createdAt)), 11f, muted))
                if (grade.comment.isNotBlank()) details.addView(text(grade.comment, 12f, white), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
                row.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
                section.addView(row)
            }
            content.addView(section, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) })
        }
        content.addView(text("Зажми оценку, чтобы удалить её.", 10f, muted).apply { gravity = Gravity.CENTER })
    }

    private fun refreshSummary() {
        // Rebuilds the summary and list together so the average stays in sync.
        render()
    }

    private fun showAddDialog() {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val subject = EditText(this).apply {
            hint = "Предмет"
            setSingleLine()
            setTextColor(white)
            setHintTextColor(muted)
        }
        val grade = Spinner(this).apply {
            adapter = ArrayAdapter(this@GradebookActivity, android.R.layout.simple_spinner_dropdown_item, listOf("5", "4", "3", "2"))
        }
        val comment = EditText(this).apply {
            hint = "Комментарий (необязательно)"
            setTextColor(white)
            setHintTextColor(muted)
            minLines = 1
            maxLines = 3
        }
        panel.addView(text("ПРЕДМЕТ", 10f, accent, true))
        panel.addView(subject)
        panel.addView(text("ОЦЕНКА", 10f, accent, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        panel.addView(grade)
        panel.addView(text("КОММЕНТАРИЙ", 10f, accent, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        panel.addView(comment)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Новая оценка")
            .setView(panel)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Добавить", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = subject.text.toString().trim()
                if (name.isBlank()) {
                    subject.error = "Укажи предмет"
                    return@setOnClickListener
                }
                val value = grade.selectedItem.toString().toInt()
                entries.add(0, GradeEntry(System.currentTimeMillis(), name, value, comment.text.toString().trim()))
                persist()
                dialog.dismiss()
                render()
            }
        }
        dialog.show()
    }

    private fun persist() = GradebookStore.save(this, entries)
}
