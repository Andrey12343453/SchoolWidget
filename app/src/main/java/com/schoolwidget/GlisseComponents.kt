package com.schoolwidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.view.Window
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.app.Dialog
import kotlin.math.min

/** Native Android adaptations of Glisse interaction patterns. */
class GlassProgressView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bounds = RectF()
    private var fraction = 0f
    private var indeterminate = false
    private var startedAt = 0L
    private var animator: ValueAnimator? = null
    var accentColor: Int = 0xFF9D8BFF.toInt()
        set(value) { field = value; invalidate() }

    fun setProgress(value: Float, max: Float = 1f, animate: Boolean = true) {
        indeterminate = false
        val next = if (max <= 0f) 0f else (value / max).coerceIn(0f, 1f)
        animator?.cancel()
        if (animate && isAttachedToWindow) {
            animator = ValueAnimator.ofFloat(fraction, next).apply {
                duration = 420L
                interpolator = PathInterpolator(0.18f, 0.82f, 0.22f, 1f)
                addUpdateListener { fraction = it.animatedValue as Float; invalidate() }
                start()
            }
        } else { fraction = next; invalidate() }
    }

    fun setIndeterminate(enabled: Boolean) {
        indeterminate = enabled
        if (enabled) startedAt = SystemClock.uptimeMillis()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        val h = height.toFloat()
        val r = h / 2f
        bounds.set(0f, 0f, width.toFloat(), h)
        paint.shader = LinearGradient(0f, 0f, width.toFloat(), h,
            intArrayOf(0x443D4960, 0x665D6680, 0x333D4960), null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(bounds, r, r, paint)
        paint.shader = null

        val fillWidth = if (indeterminate) width * .34f else width * fraction
        if (fillWidth > 0f) {
            val left = if (indeterminate) {
                val phase = ((SystemClock.uptimeMillis() - startedAt) % 1450L) / 1450f
                (width + fillWidth) * phase - fillWidth
            } else 0f
            bounds.set(left.coerceAtLeast(0f), 0f, (left + fillWidth).coerceAtMost(width.toFloat()), h)
            if (bounds.right > bounds.left) {
                paint.shader = LinearGradient(bounds.left, 0f, bounds.right, h,
                    intArrayOf(blend(accentColor, Color.WHITE, .20f), accentColor, blend(accentColor, 0xFF55C9E8.toInt(), .25f)),
                    null, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(bounds, r, r, paint)
                paint.shader = null
                bounds.bottom = h * .48f
                paint.color = 0x44FFFFFF
                canvas.drawRoundRect(bounds, r, r, paint)
                paint.color = Color.WHITE
            }
        }
        bounds.set(.5f * density, .5f * density, width - .5f * density, height - .5f * density)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = 0x66FFFFFF
        canvas.drawRoundRect(bounds, r, r, paint)
        paint.style = Paint.Style.FILL
        if (indeterminate && isShown) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() { animator?.cancel(); super.onDetachedFromWindow() }

    private fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
        )
    }
}

class GlassSpinnerView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var active = true
    var tint: Int = 0xFFE9E6FF.toInt()
        set(value) { field = value; invalidate() }
    init { contentDescription = "Загрузка"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }
    fun setSpinning(enabled: Boolean) { active = enabled; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = min(width, height) * .34f
        if (radius <= 0f) return
        val phase = (SystemClock.uptimeMillis() % 900L) / 900f
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30.0) - 90.0)
            val inner = radius * .62f
            val outer = radius
            val x1 = cx + kotlin.math.cos(angle).toFloat() * inner
            val y1 = cy + kotlin.math.sin(angle).toFloat() * inner
            val x2 = cx + kotlin.math.cos(angle).toFloat() * outer
            val y2 = cy + kotlin.math.sin(angle).toFloat() * outer
            val distance = (i / 12f - phase + 1f) % 1f
            paint.color = tint
            paint.alpha = (48 + 207 * (1f - distance)).toInt().coerceIn(32, 255)
            paint.strokeWidth = (min(width, height) * .075f).coerceAtLeast(2f)
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(x1, y1, x2, y2, paint)
        }
        if (active && isShown) postInvalidateOnAnimation()
    }
}

class GlassStepper @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    var minValue: Int = 0
    var maxValue: Int = 99
    var step: Int = 1
    var value: Int = 0
        private set
    var onValueChanged: ((Int) -> Unit)? = null
    private val valueLabel = TextView(context)
    private val density = resources.displayMetrics.density

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        val minus = stepButton("−")
        val plus = stepButton("+")
        valueLabel.apply {
            text = "0"; gravity = Gravity.CENTER; setTextColor(Color.WHITE); textSize = 16f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }
        addView(minus, LayoutParams((42 * density).toInt(), (40 * density).toInt()))
        addView(valueLabel, LayoutParams(0, (40 * density).toInt(), 1f))
        addView(plus, LayoutParams((42 * density).toInt(), (40 * density).toInt()))
        minus.setOnClickListener { update(value - step) }
        plus.setOnClickListener { update(value + step) }
        background = LiquidGlassDrawable(0x332D3854, 18f * density, 42, 0xFF9D8BFF.toInt(), false)
    }
    fun setValue(next: Int, notify: Boolean = false) { update(next, notify) }
    private fun update(next: Int, notify: Boolean = true) {
        val bounded = next.coerceIn(minValue, maxValue)
        if (bounded == value && valueLabel.text.isNotEmpty()) return
        value = bounded
        valueLabel.text = value.toString()
        if (notify) onValueChanged?.invoke(value)
    }
    private fun stepButton(label: String) = Button(context).apply {
        text = label; textSize = 20f; isAllCaps = false; setTextColor(Color.WHITE)
        background = LiquidGlassDrawable(0x443F4A68, 13f * density, 42, 0xFF9D8BFF.toInt(), false)
        stateListAnimator = null
    }
}

class GlassSegmentedControl @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {
    private val density = resources.displayMetrics.density
    private val labels = mutableListOf<String>()
    var selectedIndex: Int = 0
        private set
    var onSelectionChanged: ((Int) -> Unit)? = null
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER
        setPadding((4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt(), (4 * density).toInt())
        background = LiquidGlassDrawable(0x332D3854, 18f * density, 42, 0xFF9D8BFF.toInt(), false)
    }
    fun setItems(items: List<String>, selected: Int = selectedIndex) {
        labels.clear(); labels.addAll(items)
        selectedIndex = selected.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        render()
    }
    fun select(index: Int, notify: Boolean = true) {
        if (labels.isEmpty()) return
        val next = index.coerceIn(0, labels.lastIndex)
        if (next == selectedIndex) return
        selectedIndex = next; render()
        if (notify) onSelectionChanged?.invoke(next)
    }
    private fun render() {
        removeAllViews()
        labels.forEachIndexed { index, label ->
            val item = TextView(context).apply {
                text = label; gravity = Gravity.CENTER; textSize = 12f; setTextColor(Color.WHITE)
                setPadding((7 * density).toInt(), 0, (7 * density).toInt(), 0)
                background = if (index == selectedIndex)
                    LiquidGlassDrawable(0x665F6D91, 14f * density, 48, 0xFF9D8BFF.toInt(), false) else null
                isClickable = true; isFocusable = true
                setOnClickListener { select(index) }
                contentDescription = if (index == selectedIndex) "$label, выбрано" else label
            }
            addView(item, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                marginStart = (2 * density).toInt(); marginEnd = (2 * density).toInt()
            })
        }
    }
}

class GlassComboBox @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : AutoCompleteTextView(context, attrs) {
    private var choices: List<String> = emptyList()
    var selectedIndex: Int = 0
        private set
    private val density = resources.displayMetrics.density
    init {
        threshold = 0; setSingleLine(true); textSize = 14f; setTextColor(Color.WHITE)
        setHintTextColor(0xFF9DA8BD.toInt())
        setPadding((14 * density).toInt(), (11 * density).toInt(), (14 * density).toInt(), (11 * density).toInt())
        background = LiquidGlassDrawable(0x332D3854, 14f * density, 42, 0xFF9D8BFF.toInt(), false)
        setDropDownBackgroundDrawable(LiquidGlassDrawable(0xF21A2031.toInt(), 14f * density, 55, 0xFF9D8BFF.toInt(), false))
    }
    fun setChoices(items: List<String>, selected: Int = 0) {
        choices = items
        setAdapter(ArrayAdapter(context, android.R.layout.simple_dropdown_item_1line, items))
        selectedIndex = selected.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        setText(items.getOrNull(selectedIndex).orEmpty(), false)
        setOnItemClickListener { _, _, position, _ -> selectedIndex = position }
    }
}

object GlisseDialogStyle {
    fun apply(dialog: Dialog, window: Window? = dialog.window, blurDp: Int = 26) {
        window ?: return
        window.setDimAmount(.28f)
        if (android.os.Build.VERSION.SDK_INT >= 31) {
            val density = window.context.resources.displayMetrics.density
            window.setBackgroundBlurRadius((blurDp * density).toInt())
        }
        window.setWindowAnimations(android.R.style.Animation_Dialog)
    }
}
