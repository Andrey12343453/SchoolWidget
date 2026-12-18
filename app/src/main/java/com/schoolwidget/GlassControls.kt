package com.schoolwidget

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.LinearGradient
import android.graphics.RadialGradient
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.animation.PathInterpolator
import android.widget.CheckBox
import android.widget.CompoundButton
import android.widget.RadioButton
import android.widget.SeekBar
import kotlin.math.PI
import kotlin.math.sin

/**
 * Shared controls. The switch is drawn directly instead of using an OEM
 * Switch drawable, so proportions and the liquid capsule remain consistent.
 */
object GlassControls {
    fun switch(context: Context, accent: Int): GlassSwitch =
        GlassSwitch(context, accent)

    fun radioButton(context: Context, accent: Int): RadioButton =
        RadioButton(context).apply {
            buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, 0xFF84909D.toInt())
            )
        }

    fun checkBox(context: Context, accent: Int): CheckBox =
        CheckBox(context).apply {
            buttonTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(accent, 0xFF84909D.toInt())
            )
        }

    fun seekBar(context: Context, accent: Int): SeekBar =
        SeekBar(context).apply {
            progressTintList = ColorStateList.valueOf(accent)
            progressBackgroundTintList = ColorStateList.valueOf(0x667D8998)
            thumbTintList = ColorStateList.valueOf(0xFFF4FAFF.toInt())
        }
}

/**
 * Toggle proportions and visual language are matched to the supplied
 * reference recording: a ~2.2:1 capsule rail, vivid green active fill,
 * pearl-white moving capsule and a single fine contour.
 */
class GlassSwitch(
    context: Context,
    private val accent: Int
) : CompoundButton(context) {
    private val density = resources.displayMetrics.density

    // Reference proportions: rail ~68x30dp, thumb ~42x25dp.
    private val railWidth = 68f * density
    private val railHeight = 30f * density
    private val thumbWidth = 42f * density
    private val thumbHeight = 25f * density
    private val insetX = 2.2f * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val railRect = RectF()
    private val thumbRect = RectF()

    private var position = 0f
    private var pressAmount = 0f
    private var travelPulse = 0f
    private var glossPosition = 0.25f
    private var transitionAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null

    private val green = blend(0xFF63F13C.toInt(), accent, 0.045f)
    private val offRail = 0xFF9AA8B8.toInt()

    init {
        setButtonDrawable(null as Drawable?)
        buttonTintList = null
        background = null
        foreground = null
        minHeight = (38f * density).toInt()
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        isClickable = true
        isFocusable = true
        isHapticFeedbackEnabled = true
        setPadding(paddingLeft, (4f * density).toInt(), paddingRight, (4f * density).toInt())
        position = if (isChecked) 1f else 0f
    }

    override fun getCompoundPaddingRight(): Int =
        super.getCompoundPaddingRight() + railWidth.toInt() + (12f * density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val wanted = (railHeight + paddingTop + paddingBottom).toInt()
        if (measuredHeight < wanted) {
            setMeasuredDimension(measuredWidth, resolveSize(wanted, heightMeasureSpec))
        }
    }

    override fun setChecked(checked: Boolean) {
        val old = isChecked
        super.setChecked(checked)
        if (old != checked) animatePosition(if (checked) 1f else 0f)
    }

    private fun animatePosition(target: Float) {
        transitionAnimator?.cancel()
        transitionAnimator = ValueAnimator.ofFloat(position, target).apply {
            duration = 270L
            interpolator = PathInterpolator(0.18f, 0.78f, 0.22f, 1f)
            addUpdateListener {
                position = it.animatedValue as Float
                val phase = (it.animatedFraction * PI).toFloat()
                travelPulse = sin(phase).coerceAtLeast(0f)
                glossPosition = if (target > 0.5f) it.animatedFraction else 1f - it.animatedFraction
                invalidate()
            }
            start()
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        val target = if (isPressed) 1f else 0f
        if (target != pressAmount) {
            pressAnimator?.cancel()
            pressAnimator = ValueAnimator.ofFloat(pressAmount, target).apply {
                duration = if (target > 0f) 90L else 180L
                interpolator = PathInterpolator(0.2f, 0f, 0.2f, 1f)
                addUpdateListener {
                    pressAmount = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val right = (width - paddingRight).toFloat()
        val centerY = (height + paddingTop - paddingBottom) * 0.5f
        val left = right - railWidth
        railRect.set(left, centerY - railHeight / 2f, right, centerY + railHeight / 2f)

        drawRail(canvas)
        drawThumb(canvas)
    }

    private fun drawRail(canvas: Canvas) {
        val p = position.coerceIn(0f, 1f)
        val base = blend(offRail, green, p)
        val radius = railHeight / 2f

        // Soft shadow only; no stacked glass drawables or multiple borders.
        paint.shader = null
        paint.style = Paint.Style.FILL
        paint.color = 0x28000A16
        canvas.drawRoundRect(
            RectF(railRect).apply { offset(0f, 0.8f * density) },
            radius, radius, paint
        )

        val top = blend(base, Color.WHITE, 0.17f)
        val bottom = blend(base, Color.BLACK, 0.12f)
        paint.shader = LinearGradient(
            railRect.left, railRect.top, railRect.left, railRect.bottom,
            intArrayOf(top, base, bottom),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(railRect, radius, radius, paint)
        paint.shader = null

        // A restrained glass reflection along the top of the rail.
        val upper = RectF(
            railRect.left + 1.5f * density,
            railRect.top + density,
            railRect.right - 1.5f * density,
            railRect.centerY() + 1.4f * density
        )
        paint.color = Color.argb((48 + 24 * p + 30 * pressAmount).toInt(), 255, 255, 255)
        canvas.drawRoundRect(upper, radius, radius, paint)

        // One thin outer line, not the double/triple silver rims from before.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.85f * density
        paint.color = Color.argb(188, 240, 249, 255)
        canvas.drawRoundRect(
            RectF(railRect).apply { inset(0.4f * density, 0.4f * density) },
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL

        // Moving highlight remains subtle and travels with the switch change.
        if (travelPulse > 0.02f) {
            val x = railRect.left + railRect.width() * glossPosition
            val band = 10f * density
            paint.shader = LinearGradient(
                x - band, 0f, x + band, 0f,
                intArrayOf(0x00FFFFFF, 0x48FFFFFF, 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(railRect, radius, radius, paint)
            paint.shader = null
        }
    }

    private fun drawThumb(canvas: Canvas) {
        val p = position.coerceIn(0f, 1f)
        val travel = (railWidth - thumbWidth - insetX * 2f).coerceAtLeast(0f)
        val stretch = 1f + 0.055f * travelPulse + 0.025f * pressAmount
        val w = thumbWidth * stretch
        val h = thumbHeight * (1f - 0.025f * pressAmount)
        val leftAtRest = railRect.left + insetX + travel * p
        val left = (leftAtRest - (w - thumbWidth) / 2f)
            .coerceIn(railRect.left + insetX, railRect.right - insetX - w)
        val top = railRect.centerY() - h / 2f
        thumbRect.set(left, top, left + w, top + h)
        val radius = h / 2f

        // During touch, a single coloured glass halo briefly outlines the pill.
        if (pressAmount > 0.01f || travelPulse > 0.03f) {
            val halo = RectF(thumbRect).apply { inset(-1.6f * density, -1.2f * density) }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (1.1f + 0.5f * pressAmount) * density
            paint.color = Color.argb(
                (82 + 112 * maxOf(pressAmount, travelPulse)).toInt(),
                Color.red(green), Color.green(green), Color.blue(green)
            )
            canvas.drawRoundRect(halo, halo.height() / 2f, halo.height() / 2f, paint)
            paint.style = Paint.Style.FILL
        }

        // Very soft drop shadow under the moving pearl capsule.
        paint.shader = null
        paint.color = 0x30000A16
        canvas.drawRoundRect(
            RectF(thumbRect).apply { offset(0f, 0.75f * density) },
            radius, radius, paint
        )

        // Smooth pearl surface with a faint cool tint at its lower edge.
        val pearlTop = 0xFFFFFEFF.toInt()
        val pearlMiddle = 0xFFF8F6FB.toInt()
        val pearlBottom = 0xFFE7EAF2.toInt()
        paint.shader = LinearGradient(
            thumbRect.left, thumbRect.top, thumbRect.left, thumbRect.bottom,
            intArrayOf(pearlTop, pearlMiddle, pearlBottom),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(thumbRect, radius, radius, paint)
        paint.shader = null

        // Broad soft reflection: one luminous upper sheen, no extra glass overlay.
        val gloss = RectF(
            thumbRect.left + 1.2f * density,
            thumbRect.top + 1f * density,
            thumbRect.right - 1.2f * density,
            thumbRect.centerY() + 0.7f * density
        )
        paint.shader = LinearGradient(
            gloss.left, gloss.top, gloss.left, gloss.bottom,
            intArrayOf(0xA8FFFFFF.toInt(), 0x48FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.66f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(gloss, radius, radius, paint)
        paint.shader = null

        // Single crisp pearl rim like the white capsule in the reference clip.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.85f * density
        paint.color = 0xEFFFFFFF.toInt()
        canvas.drawRoundRect(
            RectF(thumbRect).apply { inset(0.45f * density, 0.45f * density) },
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL

        // Tiny specular glint which sweeps across the capsule during travel.
        if (travelPulse > 0.02f) {
            val x = thumbRect.left + thumbRect.width() * (0.18f + 0.64f * glossPosition)
            val band = 5f * density
            paint.shader = LinearGradient(
                x - band, 0f, x + band, 0f,
                intArrayOf(0x00FFFFFF, 0x72FFFFFF, 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(thumbRect, radius, radius, paint)
            paint.shader = null
        }
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) + (Color.red(to) - Color.red(from)) * t).toInt(),
            (Color.green(from) + (Color.green(to) - Color.green(from)) * t).toInt(),
            (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t).toInt()
        )
    }

    override fun jumpDrawablesToCurrentState() {
        super.jumpDrawablesToCurrentState()
        transitionAnimator?.cancel()
        pressAnimator?.cancel()
        position = if (isChecked) 1f else 0f
        pressAmount = 0f
        travelPulse = 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        transitionAnimator?.cancel()
        pressAnimator?.cancel()
        super.onDetachedFromWindow()
    }
}
