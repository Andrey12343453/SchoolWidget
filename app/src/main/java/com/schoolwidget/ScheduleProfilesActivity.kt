package com.schoolwidget

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class ScheduleProfilesActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var limitLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
        render()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun text(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

    private fun surface(): GradientDrawable = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(0x55475F91, 0x333A7890, 0x223C4A70)
    ).apply {
        cornerRadius = dp(20).toFloat()
        setStroke(dp(1), 0x44FFFFFF)
    }

    private fun buildScreen() {
        window.statusBarColor = 0xFF101827.toInt()
        window.navigationBarColor = 0xFF101827.toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF101827.toInt(), 0xFF192943.toInt(), 0xFF211B3C.toInt())
            )
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(text("‹", 32f, Color.WHITE, true).apply {
            setPadding(dp(8), 0, dp(18), 0)
            setOnClickListener { finish() }
        })
        header.addView(text("Расширенное расписание", 21f, Color.WHITE, true))
        root.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        root.addView(text(
            "Сохраняй отдельные расписания для разных периодов, школ и колледжа. Каждый профиль хранит уроки, режим обучения и звонки.",
            12f, 0xFFC5D0E2.toInt()
        ).apply { setPadding(dp(4), 0, dp(4), dp(12)) })

        limitLabel = text("", 11f, 0xFFB8C6DA.toInt()).apply {
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        root.addView(limitLabel, LinearLayout.LayoutParams(-1, -2))

        val add = action("＋  Сохранить текущее расписание") { requestCreate() }
        root.addView(add, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) })
        if (ScheduleProfileStore.hasPreviousSchedule(this)) {
            root.addView(action("↶  Вернуться к расписанию до переключения") {
                AlertDialog.Builder(this)
                    .setTitle("Вернуть предыдущее расписание?")
                    .setMessage("Текущее расписание будет сохранено в резерве переключения, поэтому можно будет переключаться обратно.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Вернуть") { _, _ ->
                        if (ScheduleProfileStore.restorePreviousSchedule(this)) finish()
                        else Toast.makeText(this, "Не удалось восстановить расписание", Toast.LENGTH_LONG).show()
                    }.show()
            }, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(12) })
        }

        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
    }

    private fun action(title: String, callback: () -> Unit) = text(
        title, 13f, Color.WHITE, true
    ).apply {
        gravity = Gravity.CENTER
        background = surface()
        isClickable = true
        isFocusable = true
        setOnClickListener { callback() }
    }

    private fun requestCreate() {
        val current = ScheduleProfileStore.list(this)
        val create = { showCreateDialog() }
        if (current.size >= 2 && !PremiumManager.isActive(this)) {
            PremiumGate.requirePremium(this, PremiumFeature.SCHEDULE_PROFILES, create)
        } else {
            create()
        }
    }

    private fun showCreateDialog() {
        val input = EditText(this).apply {
            hint = "Например, Основное расписание"
            setSingleLine()
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF9BAAC3.toInt())
        }
        AlertDialog.Builder(this)
            .setTitle("Новый профиль")
            .setMessage("Сохраним текущее расписание, звонки и режим обучения.")
            .setView(input)
            .setNegativeButton("Отмена", null)
            .setPositiveButton("Сохранить") { _, _ ->
                val name = input.text.toString().trim()
                when {
                    name.length < 2 -> Toast.makeText(this, "Название должно содержать хотя бы 2 символа", Toast.LENGTH_SHORT).show()
                    ScheduleProfileStore.create(this, name) -> {
                        Toast.makeText(this, "Профиль сохранён", Toast.LENGTH_SHORT).show()
                        render()
                    }
                    else -> Toast.makeText(this, "Такое название уже есть или не удалось сохранить профиль", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun render() {
        list.removeAllViews()
        val profiles = ScheduleProfileStore.list(this)
        limitLabel.text = if (PremiumManager.isActive(this)) {
            "Сохранено профилей: ${profiles.size} · можно создавать без ограничений"
        } else {
            "Сохранено профилей: ${profiles.size} · бесплатно можно создать до 2; сохранённые профили остаются доступны"
        }
        if (profiles.isEmpty()) {
            list.addView(text(
                "Пока нет сохранённых профилей. Сохрани текущее расписание, чтобы быстро вернуться к нему позже.",
                13f, 0xFFB8C6DA.toInt()
            ).apply {
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(28), dp(20), dp(28))
                background = surface()
            })
            return
        }
        profiles.forEach { profile ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                background = surface()
            }
            card.addView(text(profile.name, 16f, Color.WHITE, true))
            card.addView(text(
                (if (profile.collegeMode) "Колледж" else "Школа") + " · сохранён " +
                    java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale("ru"))
                        .format(java.util.Date(profile.createdAt)),
                11f, 0xFFB8C6DA.toInt()
            ).apply { setPadding(0, dp(4), 0, dp(10)) })
            val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            actions.addView(action("Открыть") {
                AlertDialog.Builder(this@ScheduleProfilesActivity)
                    .setTitle("Переключить расписание?")
                    .setMessage("Текущая конфигурация автоматически сохранится для быстрого возврата, а выбранный профиль станет активным.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Открыть") { _, _ ->
                        if (ScheduleProfileStore.restore(this@ScheduleProfilesActivity, profile.id)) {
                            Toast.makeText(this@ScheduleProfilesActivity, "Расписание переключено", Toast.LENGTH_SHORT).show()
                            finish()
                        } else {
                            Toast.makeText(this@ScheduleProfilesActivity, "Не удалось открыть профиль", Toast.LENGTH_LONG).show()
                        }
                    }.show()
            }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { marginEnd = dp(6) })
            actions.addView(action("Удалить") {
                AlertDialog.Builder(this@ScheduleProfilesActivity)
                    .setTitle("Удалить профиль?")
                    .setMessage("Само текущее расписание не изменится.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Удалить") { _, _ ->
                        ScheduleProfileStore.delete(this@ScheduleProfilesActivity, profile.id)
                        render()
                    }.show()
            }, LinearLayout.LayoutParams(0, dp(42), 1f))
            card.addView(actions)
            list.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }
}
