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
 * Shared controls. The switch is drawn by GlassSwitch itself instead of
 * Android's OEM Switch widget, so its capsule proportions stay identical
 * on Samsung, Pixel and other Android skins.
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
 * Reference-style liquid glass toggle:
 *  - fixed rounded rail;
 *  - wide pearl capsule thumb (~60% of rail width);
 *  - bright green ON / frosted grey OFF;
 *  - subtle upper reflection and a bright glass rim;
 *  - short fluid thumb travel with a small stretch while moving/pressed.
 */
class GlassSwitch(
    context: Context,
    private val accent: Int
) : CompoundButton(context) {
    private val density = resources.displayMetrics.density
    private val railWidth = 68f * density
    private val railHeight = 20f * density
    private val thumbWidth = railWidth * 0.60f
    private val thumbHeight = railHeight * 0.84f
    private val insetX = 2f * density
    private val insetY = (railHeight - thumbHeight) / 2f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val railRect = RectF()
    private val thumbRect = RectF()
    private var position = 0f
    private var pressAmount = 0f
    private var travelPulse = 0f
    private var transitionAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null

    private val lime = 0xFF91EA70.toInt()
    private val activeRail = blend(lime, accent, 0.08f)
    private val inactiveRail = 0xFFB8C2CE.toInt()
    // Reuse the same native Liquid Glass material as the bottom navigation.
    private val inactiveGlass = LiquidGlassDrawable(
        Color.argb(88, 174, 190, 207), railHeight / 2f, 92, accent, false
    )
    private val activeGlass = LiquidGlassDrawable(
        Color.argb(96, 145, 234, 112), railHeight / 2f, 96, activeRail, false
    )
    private val thumbGlass = LiquidGlassDrawable(
        Color.argb(112, 239, 248, 255), thumbHeight / 2f, 100, accent, false
    )

    init {
        setButtonDrawable(null as Drawable?)
        buttonTintList = null
        background = null
        foreground = null
        minHeight = (34f * density).toInt()
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        isClickable = true
        isFocusable = true
        isHapticFeedbackEnabled = true
        setPadding(paddingLeft, (4f * density).toInt(), paddingRight, (4f * density).toInt())
        position = if (isChecked) 1f else 0f
    }

    override fun getCompoundPaddingRight(): Int {
        return super.getCompoundPaddingRight() + railWidth.toInt() + (12f * density).toInt()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val minControlHeight = (railHeight + paddingTop + paddingBottom).toInt()
        val wantedHeight = measuredHeight.coerceAtLeast(minControlHeight)
        if (wantedHeight != measuredHeight) {
            setMeasuredDimension(measuredWidth, resolveSize(wantedHeight, heightMeasureSpec))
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
            duration = 260L
            interpolator = PathInterpolator(0.18f, 0.78f, 0.22f, 1f)
            addUpdateListener {
                position = it.animatedValue as Float
                val t = (it.animatedFraction * PI).toFloat()
                travelPulse = sin(t).coerceAtLeast(0f)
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
                duration = if (target > 0f) 95L else 155L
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
        // Draw text/focus state with CompoundButton, but no platform switch
        // graphic: the glass control below owns the entire toggle rendering.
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
        val railColor = blend(inactiveRail, activeRail, p)
        val topColor = blend(railColor, Color.WHITE, 0.23f)
        val bottomColor = blend(railColor, Color.BLACK, 0.09f)

        // Thin outer shadow separates the glass rail from the card surface.
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = 0x33000A16
        canvas.drawRoundRect(
            RectF(railRect).apply { offset(0f, 1.1f * density) },
            railHeight / 2f, railHeight / 2f, paint
        )

        paint.shader = LinearGradient(
            railRect.left, railRect.top, railRect.left, railRect.bottom,
            intArrayOf(topColor, railColor, bottomColor),
            floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(railRect, railHeight / 2f, railHeight / 2f, paint)
        paint.shader = null

        // Layer the same refractive material used by the app's glass tab bar.
        inactiveGlass.setBounds(
            railRect.left.toInt(), railRect.top.toInt(),
            railRect.right.toInt(), railRect.bottom.toInt()
        )
        inactiveGlass.alpha = ((1f - p) * 255f).toInt()
        inactiveGlass.draw(canvas)
        activeGlass.setBounds(
            railRect.left.toInt(), railRect.top.toInt(),
            railRect.right.toInt(), railRect.bottom.toInt()
        )
        activeGlass.alpha = (p * 255f).toInt()
        activeGlass.draw(canvas)

        // Soft highlight across the upper glass edge.
        val upper = RectF(
            railRect.left + density,
            railRect.top + density,
            railRect.right - density,
            railRect.centerY() + density * 0.5f
        )
        paint.color = Color.argb((58 + 28 * p + 18 * pressAmount).toInt(), 255, 255, 255)
        canvas.drawRoundRect(upper, railHeight / 2f, railHeight / 2f, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f * density
        paint.color = Color.argb((150 + 45 * p).toInt(), 247, 252, 255)
        canvas.drawRoundRect(
            RectF(railRect).apply { inset(0.45f * density, 0.45f * density) },
            railHeight / 2f, railHeight / 2f, paint
        )
        paint.style = Paint.Style.FILL
    }

    private fun drawThumb(canvas: Canvas) {
        val travel = (railWidth - thumbWidth - insetX * 2f).coerceAtLeast(0f)
        val movingStretch = 1f + 0.045f * travelPulse + 0.035f * pressAmount
        val w = thumbWidth * movingStretch
        val h = thumbHeight * (1f - 0.025f * pressAmount)
        val baseLeft = railRect.left + insetX + travel * position
        val left = (baseLeft - (w - thumbWidth) * 0.5f)
            .coerceIn(railRect.left + insetX, railRect.right - insetX - w)
        val top = railRect.centerY() - h / 2f
        thumbRect.set(left, top, left + w, top + h)
        val radius = h / 2f

        // A single broad pearl capsule glides inside the rail; never a round knob.
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = 0x42000A16
        canvas.drawRoundRect(
            RectF(thumbRect).apply { offset(0f, 1.15f * density) },
            radius, radius, paint
        )

        val pearlTop = 0xFFFFFFFF.toInt()
        val pearlMiddle = blend(0xFFF6FAFF.toInt(), activeRail, 0.055f)
        val pearlBottom = blend(0xFFEAF1F8.toInt(), activeRail, 0.11f)
        paint.shader = LinearGradient(
            thumbRect.left, thumbRect.top, thumbRect.left, thumbRect.bottom,
            intArrayOf(pearlTop, pearlMiddle, pearlBottom),
            floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(thumbRect, radius, radius, paint)
        paint.shader = null

        // Apply the shared Liquid Glass optics over the pearl capsule.
        // This adds the bevel, Fresnel edge and specular reflections used
        // by the lower navigation lens instead of a flat white slider.
        thumbGlass.setBounds(
            thumbRect.left.toInt(), thumbRect.top.toInt(),
            thumbRect.right.toInt(), thumbRect.bottom.toInt()
        )
        thumbGlass.alpha = 245
        thumbGlass.draw(canvas)

        // Glass reflection on top half and the bright refractive rim.
        val gloss = RectF(
            thumbRect.left + density,
            thumbRect.top + density,
            thumbRect.right - density,
            thumbRect.centerY() + density * 0.45f
        )
        paint.color = Color.argb((102 + 25 * pressAmount).toInt(), 255, 255, 255)
        canvas.drawRoundRect(gloss, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f * density
        paint.color = 0xEFFFFFFF.toInt()
        canvas.drawRoundRect(
            RectF(thumbRect).apply { inset(0.45f * density, 0.45f * density) },
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL

        // Narrow travelling highlight, only during the state change.
        if (travelPulse > 0.02f) {
            val x = thumbRect.left + thumbRect.width() * (0.18f + 0.64f * position)
            val band = 4.5f * density
            paint.shader = LinearGradient(
                x - band, 0f, x + band, 0f,
                intArrayOf(0x00FFFFFF, 0x99FFFFFF.toInt(), 0x00FFFFFF),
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
