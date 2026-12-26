package com.schoolwidget

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SchoolPetsActivity : Activity() {
    private lateinit var preview: TextView
    private lateinit var petName: TextView
    private lateinit var petMood: TextView
    private var selectedId = "cat"
    private var previewAnimator: ObjectAnimator? = null
    private var previewFrame = 0
    private var frameAnimator: ValueAnimator? = null

    private val panelColor = 0xFF202A3A.toInt()
    private val mutedColor = 0xFFB7C2D5.toInt()
    private val accentColor = 0xFFB9A7FF.toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedId = PetStore.pet(this).id
        buildScreen()
        refreshPreview()
        if (intent.getBooleanExtra("pet_widget_tap", false) && PetStore.soundEnabled(this) && PetStore.tapSound(this)) {
            playSound(false)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }

    private fun text(value: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            includeFontPadding = false
        }

    private fun section(title: String): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(panelColor, 20, 0xFF35445D.toInt())
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        card.addView(text(title, 14f, Color.WHITE, true))
        return card
    }

    private fun rowLabel(label: String, detail: String? = null): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(label, 13f, Color.WHITE, true))
            if (!detail.isNullOrBlank()) {
                addView(text(detail, 11f, mutedColor).apply { setPadding(0, dp(4), 0, 0) })
            }
        }
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF111A2B.toInt(), 0xFF243B5C.toInt(), 0xFF172033.toInt())
            )
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = Button(this).apply {
            text = "‹"
            textSize = 27f
            setTextColor(Color.WHITE)
            background = rounded(0xFF2C3B54.toInt(), 15)
            setOnClickListener { finish() }
        }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(48), dp(44)))
        toolbar.addView(text("SCHOOL PETS", 18f, Color.WHITE, true).apply {
            setPadding(dp(13), 0, 0, 0)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(toolbar)

        val scroll = ScrollView(this).apply { clipToPadding = false; setPadding(0, dp(14), 0, dp(4)) }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val previewCard = section("ТВОЙ ПИТОМЕЦ").apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(18), dp(16), dp(16))
        }
        preview = text("🐱", 84f).apply {
            gravity = Gravity.CENTER
            setOnClickListener { petAction() }
            contentDescription = "Погладить питомца"
        }
        previewCard.addView(preview, LinearLayout.LayoutParams(-1, dp(126)))
        petName = text("Мурзик", 20f, Color.WHITE, true)
        petMood = text("Любопытный и ласковый", 12f, mutedColor)
        previewCard.addView(petName)
        previewCard.addView(petMood, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(5) })
        val pat = Button(this).apply {
            text = "♡  Погладить"
            setTextColor(Color.WHITE)
            background = rounded(0xFF6554A7.toInt(), 16)
            setOnClickListener { petAction() }
        }
        previewCard.addView(pat, LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(14) })
        content.addView(previewCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val collection = section("КОЛЛЕКЦИЯ · 4 ПИТОМЦА")
        val grid = android.widget.GridLayout(this).apply {
            columnCount = 2
            rowCount = 2
            useDefaultMargins = false
        }
        PetCatalog.pets.forEach { pet ->
            val option = TextView(this).apply {
                text = "${pet.emoji}\n${pet.name}"
                gravity = Gravity.CENTER
                textSize = 14f
                setTextColor(Color.WHITE)
                setPadding(dp(8), dp(12), dp(8), dp(12))
                background = rounded(0xFF303D52.toInt(), 16, 0xFF54627A.toInt())
                setOnClickListener {
                    selectedId = pet.id
                    PetStore.update(this@SchoolPetsActivity) { putString("pet_id", selectedId) }
                    refreshPreview()
                    updateWidgets()
                    refreshCollectionSelection(grid)
                    playSound(true)
                }
                tag = pet.id
            }
            grid.addView(option, android.widget.GridLayout.LayoutParams().apply {
                width = 0
                height = dp(86)
                columnSpec = android.widget.GridLayout.spec(android.widget.GridLayout.UNDEFINED, 1, android.widget.GridLayout.CENTER, 1f)
                setMargins(dp(4), dp(6), dp(4), dp(6))
            })
        }
        collection.addView(grid, LinearLayout.LayoutParams(-1, -2))
        content.addView(collection, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        refreshCollectionSelection(grid)

        val widgetSettings = section("НА ВИДЖЕТЕ")
        val enabled = Switch(this).apply {
            text = "Показывать питомца на виджете"
            textSize = 13f
            setTextColor(Color.WHITE)
            isChecked = PetStore.enabled(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked ->
                PetStore.update(this@SchoolPetsActivity) { putBoolean("enabled", checked) }
                updateWidgets()
            }
        }
        widgetSettings.addView(enabled)
        val animationSwitch = Switch(this).apply {
            text = "Анимация питомца"
            textSize = 13f
            setTextColor(Color.WHITE)
            isChecked = PetStore.animationEnabled(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked ->
                PetStore.update(this@SchoolPetsActivity) { putBoolean("animation_enabled", checked) }
                refreshPreview()
                updateWidgets()
            }
        }
        widgetSettings.addView(animationSwitch)
        widgetSettings.addView(text("Размер питомца", 12f, mutedColor).apply { setPadding(0, dp(12), 0, dp(5)) })
        val sizeGroup = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("small" to "Маленький", "medium" to "Средний", "large" to "Большой").forEach { (key, label) ->
            val radio = RadioButton(this).apply {
                text = label
                textSize = 11f
                setTextColor(Color.WHITE)
                isChecked = PetStore.size(this@SchoolPetsActivity) == key
                setOnClickListener {
                    PetStore.update(this@SchoolPetsActivity) { putString("size", key) }
                    updateWidgets()
                }
            }
            sizeGroup.addView(radio)
        }
        widgetSettings.addView(sizeGroup)

        widgetSettings.addView(text("Расположение", 12f, mutedColor).apply { setPadding(0, dp(10), 0, dp(5)) })
        val positionGroup = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        listOf("left" to "Слева", "right" to "Справа").forEach { (key, label) ->
            val radio = RadioButton(this).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                isChecked = PetStore.position(this@SchoolPetsActivity) == key
                setOnClickListener {
                    PetStore.update(this@SchoolPetsActivity) { putString("position", key) }
                    updateWidgets()
                }
            }
            positionGroup.addView(radio)
        }
        widgetSettings.addView(positionGroup)
        val nightMode = CheckBox(this).apply {
            text = "Ночной режим · питомец спит с 22:00 до 07:00"
            textSize = 12f
            setTextColor(Color.WHITE)
            isChecked = PetStore.nightMode(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked ->
                PetStore.update(this@SchoolPetsActivity) { putBoolean("night_mode", checked) }
                refreshPreview()
                updateWidgets()
            }
        }
        widgetSettings.addView(nightMode)
        content.addView(widgetSettings, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val sounds = section("ЗВУКИ И РЕАКЦИИ")
        val soundEnabled = Switch(this).apply {
            text = "Звуки питомца"
            textSize = 13f
            setTextColor(Color.WHITE)
            isChecked = PetStore.soundEnabled(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked ->
                PetStore.update(this@SchoolPetsActivity) { putBoolean("sound_enabled", checked) }
                if (!checked) PetSoundPlayer.stop()
            }
        }
        sounds.addView(soundEnabled)
        sounds.addView(text("Громкость", 12f, mutedColor).apply { setPadding(0, dp(10), 0, dp(4)) })
        val volumeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val volume = SeekBar(this).apply {
            max = 100
            progress = PetStore.volume(this@SchoolPetsActivity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    PetStore.update(this@SchoolPetsActivity) { putInt("volume", progress) }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        volumeRow.addView(volume, LinearLayout.LayoutParams(0, dp(42), 1f))
        val volumeText = text("${PetStore.volume(this)}%", 12f, Color.WHITE, true)
        volumeRow.addView(volumeText, LinearLayout.LayoutParams(dp(46), -2))
        volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                volumeText.text = "${progress}%"
                PetStore.update(this@SchoolPetsActivity) { putInt("volume", progress) }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        sounds.addView(volumeRow)

        val tap = CheckBox(this).apply {
            text = "Звук при поглаживании"
            textSize = 12f
            setTextColor(Color.WHITE)
            isChecked = PetStore.tapSound(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked -> PetStore.update(this@SchoolPetsActivity) { putBoolean("tap_sound", checked) } }
        }
        val greeting = CheckBox(this).apply {
            text = "Звук приветствия"
            textSize = 12f
            setTextColor(Color.WHITE)
            isChecked = PetStore.greetingSound(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked -> PetStore.update(this@SchoolPetsActivity) { putBoolean("greeting_sound", checked) } }
        }
        val sleep = CheckBox(this).apply {
            text = "Звуки во время сна"
            textSize = 12f
            setTextColor(Color.WHITE)
            isChecked = PetStore.sleepSound(this@SchoolPetsActivity)
            setOnCheckedChangeListener { _, checked -> PetStore.update(this@SchoolPetsActivity) { putBoolean("sleep_sound", checked) } }
        }
        sounds.addView(tap)
        sounds.addView(greeting)
        sounds.addView(sleep)
        val soundTest = Button(this).apply {
            text = "▶  Проверить звук"
            setTextColor(Color.WHITE)
            background = rounded(0xFF35445D.toInt(), 14)
            setOnClickListener { playSound(true) }
        }
        sounds.addView(soundTest, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        content.addView(sounds, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val footer = text("Питомец хранится на телефоне. Выбор и настройки сохраняются после обновления приложения.", 11f, mutedColor)
        footer.setPadding(dp(2), dp(4), dp(2), dp(10))
        content.addView(footer)
        setContentView(root)
    }

    private fun refreshPreview() {
        val pet = PetCatalog.get(selectedId)
        preview.text = pet.emoji
        petName.text = pet.name
        petMood.text = pet.mood
        preview.contentDescription = "Погладить ${pet.name}"
        previewAnimator?.cancel()
        previewAnimator = ObjectAnimator.ofFloat(preview, View.TRANSLATION_Y, 0f, -dp(7).toFloat(), 0f).apply {
            duration = 1500L
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            start()
        }
        frameAnimator?.cancel()
        frameAnimator = null
        if (PetStore.sleepingNow(this)) {
            preview.text = "😴"
        } else if (PetStore.animationEnabled(this)) {
            frameAnimator = ValueAnimator.ofInt(0, pet.frames.lastIndex).apply {
                duration = 2100L
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener {
                    val index = it.animatedValue as Int
                    previewFrame = index
                    preview.text = pet.frames[index]
                }
                start()
            }
        } else {
            preview.text = pet.emoji
        }
    }

    private fun refreshCollectionSelection(grid: android.widget.GridLayout) {
        for (i in 0 until grid.childCount) {
            val child = grid.getChildAt(i) as? TextView ?: continue
            val selected = child.tag == selectedId
            child.background = rounded(
                if (selected) 0xFF5C4E91.toInt() else 0xFF303D52.toInt(),
                16,
                if (selected) accentColor else 0xFF54627A.toInt()
            )
        }
    }

    private fun petAction() {
        val pet = PetCatalog.get(selectedId)
        preview.text = pet.frames.getOrElse(1) { pet.emoji }
        preview.animate().cancel()
        preview.animate().scaleX(1.14f).scaleY(1.14f).setDuration(150L).withEndAction {
            preview.animate().scaleX(1f).scaleY(1f).setDuration(180L).start()
        }.start()
        playSound(false)
    }

    private fun playSound(greeting: Boolean) {
        if (!PetStore.soundEnabled(this)) {
            if (greeting) Toast.makeText(this, "Звуки питомца выключены", Toast.LENGTH_SHORT).show()
            return
        }
        if (PetStore.sleepingNow(this) && !PetStore.sleepSound(this)) return
        if (greeting && !PetStore.greetingSound(this)) return
        if (!greeting && !PetStore.tapSound(this)) return
        PetSoundPlayer.play(this, selectedId, PetStore.volume(this), greeting)
    }

    private fun updateWidgets() {
        ScheduleWidget.updateAll(this)
    }

    override fun onDestroy() {
        previewAnimator?.cancel()
        frameAnimator?.cancel()
        PetSoundPlayer.stop()
        super.onDestroy()
    }
}
