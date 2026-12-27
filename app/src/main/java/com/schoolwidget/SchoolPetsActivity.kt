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
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class SchoolPetsActivity : Activity() {
    private lateinit var preview: ImageView
    private lateinit var petName: TextView
    private lateinit var petMood: TextView
    private lateinit var volumeValue: TextView
    private var selectedId = "cat"
    private var previewAnimator: ObjectAnimator? = null
    private val petCards = mutableMapOf<String, LinearLayout>()

    private var accentColor = 0xFF8DE8F4.toInt()
    private var glassOpacity = 42
    private var winterTheme = true
    private var glassEnabled = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedId = PetStore.pet(this).id.let { if (it != "cat" && !PremiumManager.isActive(this)) "cat" else it }
        loadAppearance()
        buildScreen()
        refreshPreview()
        refreshCollectionSelection()
        if (intent.getBooleanExtra("pet_widget_tap", false) &&
            PetStore.soundEnabled(this) && PetStore.tapSound(this)
        ) {
            playSound(greeting = false)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    private fun loadAppearance() {
        val prefs = getSharedPreferences("school_app_appearance", MODE_PRIVATE)
        val globalGlass = prefs.getBoolean("glass_everywhere_enabled", true)
        winterTheme = prefs.getBoolean("winter_theme", true)
        glassEnabled = prefs.getBoolean("app_glass_enabled", true) && globalGlass
        glassOpacity = prefs.getInt("glass", 42).coerceIn(15, 85)
        val appAccent = prefs.getInt("accent", 0xFF9B83FF.toInt())
        accentColor = if (winterTheme) 0xFF8DE8F4.toInt() else appAccent

        val backgroundColor = if (winterTheme) 0xFF061523.toInt() else when (
            prefs.getInt("background", 0).coerceIn(0, 2)
        ) {
            1 -> 0xFF081B27.toInt()
            2 -> 0xFF1A102B.toInt()
            else -> 0xFF101525.toInt()
        }
        window.statusBarColor = backgroundColor
        window.navigationBarColor = backgroundColor
        window.decorView.systemUiVisibility = 0
    }

    private fun surface(radius: Float = 22f, fill: Int = 0x35FFFFFF): android.graphics.drawable.Drawable {
        val radiusPx = dp(radius)
        return if (glassEnabled) {
            LiquidGlassDrawable(fill, radiusPx, glassOpacity, accentColor, winterTheme)
        } else {
            GradientDrawable().apply {
                setColor(if (winterTheme) 0xFF173448.toInt() else 0xFF202638.toInt())
                cornerRadius = radiusPx
                setStroke(dp(1), 0x334FFFFF)
            }
        }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int = Color.WHITE,
        bold: Boolean = false
    ) = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        includeFontPadding = false
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    private fun section(title: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = surface(22f, 0x36FFFFFF)
            elevation = dp(5).toFloat()
            clipChildren = false
            clipToPadding = false
            setPadding(dp(15), dp(14), dp(15), dp(14))
            addView(
                label(title.uppercase(), 10f, if (winterTheme) 0xFFBDEFFF.toInt() else 0xFFD4C8FF.toInt(), true),
                LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) }
            )
        }
    }

    private fun addSection(parent: LinearLayout, card: View) {
        parent.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })
    }

    private fun addGlassSwitch(
        parent: LinearLayout,
        title: String,
        checked: Boolean,
        onChanged: (Boolean) -> Unit
    ): View {
        val control: View = if (glassEnabled) {
            GlassControls.switch(this, accentColor).apply {
                text = title
                textSize = 13f
                setTextColor(Color.WHITE)
                isChecked = checked
                setOnCheckedChangeListener { _, value -> onChanged(value) }
            }
        } else {
            Switch(this).apply {
                text = title
                textSize = 13f
                setTextColor(Color.WHITE)
                isChecked = checked
                setOnCheckedChangeListener { _, value -> onChanged(value) }
            }
        }
        parent.addView(control, LinearLayout.LayoutParams(-1, -2))
        return control
    }

    private fun addChoiceRow(
        parent: LinearLayout,
        title: String,
        options: List<Pair<String, String>>,
        selected: String,
        onSelected: (String) -> Unit
    ) {
        parent.addView(
            label(title, 12f, 0xFFE0EAF5.toInt(), true),
            LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = dp(8)
                bottomMargin = dp(7)
            }
        )
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val chipViews = mutableMapOf<String, TextView>()

        fun updateChips(active: String) {
            chipViews.forEach { (key, chip) ->
                val isSelected = key == active
                val fill = if (isSelected) {
                    Color.argb(112, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
                } else {
                    0x22FFFFFF
                }
                chip.background = surface(16f, fill)
                chip.setTextColor(if (isSelected) Color.WHITE else 0xFFD1DCEB.toInt())
                chip.alpha = if (isSelected) 1f else 0.86f
            }
        }

        options.forEach { (key, titleText) ->
            val chip = TextView(this).apply {
                text = titleText
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(5), dp(11), dp(5), dp(11))
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    onSelected(key)
                    updateChips(key)
                }
            }
            chipViews[key] = chip
            chips.addView(chip, LinearLayout.LayoutParams(0, -2, 1f).apply {
                marginEnd = dp(5)
            })
        }
        updateChips(selected)
        parent.addView(chips, LinearLayout.LayoutParams(-1, -2))
    }

    private fun buildScreen() {
        val backgroundColors = if (winterTheme) {
            intArrayOf(0xFF061523.toInt(), 0xFF0B263B.toInt(), 0xFF12364B.toInt())
        } else {
            intArrayOf(0xFF101525.toInt(), 0xFF17172A.toInt(), 0xFF111827.toInt())
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, backgroundColors)
            clipChildren = false
            clipToPadding = false
        }

        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val back = TextView(this).apply {
            text = "‹"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = surface(16f, 0x40FFFFFF)
            isClickable = true
            isFocusable = true
            setOnClickListener { finish() }
        }
        toolbar.addView(back, LinearLayout.LayoutParams(dp(46), dp(44)))
        val titleBlock = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(label("SCHOOL PETS", 17f, Color.WHITE, true))
            addView(label("Твой 3D-компаньон", 11f, 0xFFB8C9DC.toInt()).apply {
                setPadding(0, dp(4), 0, 0)
            })
        }
        toolbar.addView(titleBlock, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(toolbar)

        val scroll = ScrollView(this).apply {
            clipToPadding = false
            isFillViewport = false
            setPadding(0, dp(14), 0, dp(6))
        }
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val previewCard = section("ТВОЙ ПИТОМЕЦ").apply {
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(14), dp(15), dp(14), dp(14))
        }
        preview = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            isClickable = true
            contentDescription = "Погладить питомца"
            setOnClickListener { petAction() }
        }
        previewCard.addView(preview, LinearLayout.LayoutParams(-1, dp(176)))
        petName = label("Мурзик · Кот", 19f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        }
        petMood = label("Любопытный и ласковый", 12f, 0xFFC5D4E5.toInt()).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(5), 0, dp(10))
        }
        previewCard.addView(petName)
        previewCard.addView(petMood)
        previewCard.addView(actionButton("Погладить питомца") { petAction() },
            LinearLayout.LayoutParams(-1, dp(43)).apply { topMargin = dp(3) })
        addSection(content, previewCard)

        // Fixed two-column rows avoid GridLayout's zero-width/weight measurement
        // edge cases inside the scrolling settings page. All four pets stay visible.
        val collection = section("КОЛЛЕКЦИЯ · 4 ЖИВОТНЫХ")
        val collectionRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = false
            clipToPadding = false
        }
        PetCatalog.pets.chunked(2).forEachIndexed { rowIndex, rowPets ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                clipChildren = false
                clipToPadding = false
            }
            rowPets.forEachIndexed { cardIndex, pet ->
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    minimumHeight = dp(154)
                    background = surface(18f, 0x28FFFFFF)
                    setPadding(dp(7), dp(8), dp(7), dp(9))
                    isClickable = true
                    isFocusable = true
                    tag = pet.id
                    setOnClickListener {
                        val choosePet = {
                            selectedId = pet.id
                            PetStore.update(this@SchoolPetsActivity) { putString("pet_id", selectedId) }
                            refreshPreview()
                            refreshCollectionSelection()
                            updateWidgets()
                            playSound(greeting = true)
                        }
                        if (pet.id == "cat") choosePet()
                        else PremiumGate.requirePremium(
                            this@SchoolPetsActivity,
                            PremiumFeature.PREMIUM_PETS,
                            choosePet
                        )
                    }
                }
                val image = ImageView(this).apply {
                    setImageBitmap(Pet3DRenderer.render(pet.id, 1, 256))
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    adjustViewBounds = true
                    contentDescription = pet.animal
                }
                card.addView(image, LinearLayout.LayoutParams(-1, dp(108)))
                card.addView(label(pet.name, 13f, Color.WHITE, true).apply {
                    gravity = Gravity.CENTER
                    setPadding(0, dp(3), 0, dp(3))
                })
                card.addView(label(pet.animal, 10f, 0xFFBFD0E2.toInt()).apply {
                    gravity = Gravity.CENTER
                })
                if (pet.id != "cat") {
                    card.addView(label("✦ PREMIUM", 9f, 0xFFFFD978.toInt(), true).apply {
                        gravity = Gravity.CENTER
                        setPadding(0, dp(4), 0, 0)
                    })
                }
                petCards[pet.id] = card
                row.addView(card, LinearLayout.LayoutParams(0, -2, 1f).apply {
                    if (cardIndex == 0) marginEnd = dp(5) else marginStart = dp(5)
                })
            }
            if (rowPets.size == 1) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f))
            }
            collectionRows.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                if (rowIndex > 0) topMargin = dp(8)
            })
        }
        collection.addView(collectionRows, LinearLayout.LayoutParams(-1, -2))
        addSection(content, collection)

        val widgetSettings = section("НА ВИДЖЕТЕ")
        addGlassSwitch(widgetSettings, "Показывать питомца на виджете", PetStore.enabled(this)) { checked ->
            PetStore.update(this) { putBoolean("enabled", checked) }
            updateWidgets()
        }
        addGlassSwitch(widgetSettings, "Плавная анимация питомца", PetStore.animationEnabled(this)) { checked ->
            PetStore.update(this) { putBoolean("animation_enabled", checked) }
            refreshPreview()
            updateWidgets()
        }
        addChoiceRow(
            widgetSettings,
            "Размер питомца",
            listOf("small" to "Маленький", "medium" to "Средний", "large" to "Большой"),
            PetStore.size(this)
        ) { key ->
            PetStore.update(this) { putString("size", key) }
            updateWidgets()
        }
        addChoiceRow(
            widgetSettings,
            "Расположение",
            listOf("left" to "Слева", "right" to "Справа"),
            PetStore.position(this)
        ) { key ->
            PetStore.update(this) { putString("position", key) }
            updateWidgets()
        }
        addGlassSwitch(widgetSettings, "Ночной режим · сон с 22:00 до 07:00", PetStore.nightMode(this)) { checked ->
            PetStore.update(this) { putBoolean("night_mode", checked) }
            refreshPreview()
            updateWidgets()
        }
        addSection(content, widgetSettings)

        val sounds = section("ЗВУКИ И РЕАКЦИИ")
        val dependentControls = mutableListOf<View>()
        val soundMaster = addGlassSwitch(sounds, "Звуки питомца", PetStore.soundEnabled(this)) { checked ->
            PetStore.update(this) { putBoolean("sound_enabled", checked) }
            dependentControls.forEach { it.isEnabled = checked }
            if (!checked) PetSoundPlayer.stop()
        }
        val volumeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(3))
        }
        volumeValue = label(PetStore.volume(this).toString() + "%", 12f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER
        }
        val volumeSlider = GlassControls.seekBar(this, accentColor).apply {
            max = 100
            progress = PetStore.volume(this@SchoolPetsActivity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    volumeValue.text = "$progress%"
                    PetStore.update(this@SchoolPetsActivity) { putInt("volume", progress) }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        volumeSlider.isEnabled = PetStore.soundEnabled(this)
        volumeRow.addView(volumeSlider, LinearLayout.LayoutParams(0, dp(52), 1f))
        volumeRow.addView(volumeValue, LinearLayout.LayoutParams(dp(46), -2))
        sounds.addView(label("Громкость", 12f, 0xFFD2DFEC.toInt(), true).apply {
            setPadding(0, dp(5), 0, 0)
        })
        sounds.addView(volumeRow, LinearLayout.LayoutParams(-1, -2))
        addGlassSwitch(sounds, "Звук при поглаживании", PetStore.tapSound(this)) { checked ->
            PetStore.update(this) { putBoolean("tap_sound", checked) }
        }.also { dependentControls.add(it) }
        addGlassSwitch(sounds, "Звук приветствия", PetStore.greetingSound(this)) { checked ->
            PetStore.update(this) { putBoolean("greeting_sound", checked) }
        }.also { dependentControls.add(it) }
        addGlassSwitch(sounds, "Звуки во время сна", PetStore.sleepSound(this)) { checked ->
            PetStore.update(this) { putBoolean("sleep_sound", checked) }
        }.also { dependentControls.add(it) }
        dependentControls.forEach { it.isEnabled = PetStore.soundEnabled(this) }
        sounds.addView(actionButton("Проверить звук") { playSound(greeting = true) },
            LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(8) })
        addSection(content, sounds)

        content.addView(label(
            "Питомец и его настройки хранятся на устройстве и сохраняются после обновления School Widget.",
            10f,
            0xFF91A6BC.toInt()
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(3), dp(3), dp(3), dp(12))
        })

        setContentView(root)
    }

    private fun actionButton(title: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = title
            textSize = 13f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = surface(16f, 0x48FFFFFF)
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
    }

    private fun refreshPreview() {
        val pet = PetCatalog.get(selectedId)
        preview.setImageBitmap(Pet3DRenderer.render(pet.id, 1, 420))
        preview.contentDescription = "Питомец: " + pet.animal + ". Погладить " + pet.name
        petName.text = pet.name + " · " + pet.animal.lowercase()
        petMood.text = if (PetStore.sleepingNow(this)) pet.mood + " · отдыхает" else pet.mood

        previewAnimator?.cancel()
        preview.animate().cancel()
        preview.translationY = 0f
        preview.rotation = 0f
        preview.scaleX = 1f
        preview.scaleY = 1f
        if (PetStore.animationEnabled(this) && !PetStore.sleepingNow(this)) {
            previewAnimator = ObjectAnimator.ofFloat(
                preview,
                View.TRANSLATION_Y,
                0f,
                -dp(6).toFloat(),
                0f
            ).apply {
                duration = 1800L
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                start()
            }
        } else {
            previewAnimator = null
        }
    }

    private fun refreshCollectionSelection() {
        petCards.forEach { (id, card) ->
            val selected = id == selectedId
            val fill = if (selected) {
                Color.argb(88, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor))
            } else {
                0x28FFFFFF
            }
            card.background = surface(18f, fill)
            card.foreground = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(if (selected) 1.6f else 0.8f).toInt(), if (selected) accentColor else 0x558DA5BC)
                cornerRadius = dp(18f)
            }
        }
    }

    private fun petAction() {
        preview.animate().cancel()
        preview.animate()
            .scaleX(1.075f)
            .scaleY(1.075f)
            .rotation(2.2f)
            .setDuration(150L)
            .withEndAction {
                preview.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .rotation(0f)
                    .setDuration(230L)
                    .start()
            }
            .start()
        playSound(greeting = false)
    }

    private fun playSound(greeting: Boolean) {
        if (!PetStore.soundEnabled(this)) {
            Toast.makeText(this, "Звуки питомца выключены", Toast.LENGTH_SHORT).show()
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
        PetSoundPlayer.stop()
        super.onDestroy()
    }
}
