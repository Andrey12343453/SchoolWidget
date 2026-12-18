package com.schoolwidget

import android.animation.ArgbEvaluator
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

/**
 * Shared controls. GlassSwitch has a plain coloured rail and a temporary
 * Liquid Glass bubble which travels across the rail and fades away.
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
 * Reference-style toggle:
 *  - only green/grey track remains visible when idle;
 *  - a scaled Liquid Glass capsule appears on the old side;
 *  - the capsule glides to the new side and fades out on arrival.
 *
 * The control deliberately does NOT leave a permanent thumb, so the switch
 * looks clean at rest and the glass lens is the transition itself.
 */
class GlassSwitch(
    context: Context,
    private val accent: Int
) : CompoundButton(context) {
    private val density = resources.displayMetrics.density
    private val railWidth = 68f * density
    private val railHeight = 30f * density
    private val bubbleWidth = 38f * density
    private val bubbleHeight = 24f * density
    private val railInset = 1.4f * density
    private val bubbleInset = 2.4f * density

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val railRect = RectF()
    private val bubbleRect = RectF()

    private val offColor = 0xFFADB8C6.toInt()
    private val onColor = 0xFF79E64B.toInt()
    private val glassBubble = LiquidGlassDrawable(
        Color.argb(118, 236, 247, 255),
        bubbleHeight / 2f,
        100,
        accent,
        false
    )

    private var lastChecked = false
    private var ready = false
    private var railProgress = 0f
    private var bubbleTravel = 0f
    private var bubbleAlpha = 0f
    private var bubbleScale = 1f
    private var transitionAnimator: ValueAnimator? = null

    init {
        setButtonDrawable(null as Drawable?)
        buttonTintList = null
        background = null
        foreground = null
        stateListAnimator = null
        minHeight = (38f * density).toInt()
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        isClickable = true
        isFocusable = true
        isHapticFeedbackEnabled = true
        setPadding(paddingLeft, (4f * density).toInt(), paddingRight, (4f * density).toInt())
        lastChecked = isChecked
        railProgress = if (isChecked) 1f else 0f
        ready = true
    }

    override fun getCompoundPaddingRight(): Int =
        super.getCompoundPaddingRight() + railWidth.toInt() + (12f * density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val wantedHeight = (railHeight + paddingTop + paddingBottom).toInt()
        if (measuredHeight < wantedHeight) {
            setMeasuredDimension(measuredWidth, resolveSize(wantedHeight, heightMeasureSpec))
        }
    }

    override fun drawableStateChanged() {
        super.drawableStateChanged()
        if (!ready) return

        val checkedNow = isChecked
        if (checkedNow != lastChecked) {
            val wasChecked = lastChecked
            lastChecked = checkedNow
            startGlassTransition(wasChecked, checkedNow)
        }
    }

    private fun startGlassTransition(fromChecked: Boolean, toChecked: Boolean) {
        transitionAnimator?.cancel()

        val start = if (fromChecked) 1f else 0f
        val end = if (toChecked) 1f else 0f
        bubbleTravel = start
        bubbleAlpha = 0f
        bubbleScale = 0.86f

        transitionAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 470L
            interpolator = PathInterpolator(0.18f, 0.72f, 0.22f, 1f)
            addUpdateListener { animation ->
                val t = animation.animatedValue as Float
                railProgress = start + (end - start) * t
                bubbleTravel = start + (end - start) * t

                // Glass gently appears, remains visible while travelling,
                // then dissolves as it reaches the opposite edge.
                bubbleAlpha = when {
                    t < 0.16f -> (t / 0.16f).coerceIn(0f, 1f)
                    t > 0.78f -> (1f - (t - 0.78f) / 0.22f).coerceIn(0f, 1f)
                    else -> 1f
                }
                val pulse = kotlin.math.sin(t * Math.PI).toFloat().coerceAtLeast(0f)
                bubbleScale = 0.86f + 0.17f * pulse
                invalidate()
            }
            doOnEnd {
                railProgress = end
                bubbleAlpha = 0f
                bubbleScale = 1f
                invalidate()
            }
            start()
        }
    }

    private fun ValueAnimator.doOnEnd(action: () -> Unit) {
        addListener(object : android.animation.AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(animation: android.animation.Animator) {
                cancelled = true
            }
            override fun onAnimationEnd(animation: android.animation.Animator) {
                if (!cancelled) action()
            }
        })
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val right = (width - paddingRight).toFloat()
        val centerY = (height + paddingTop - paddingBottom) * 0.5f
        val left = right - railWidth
        railRect.set(left, centerY - railHeight / 2f, right, centerY + railHeight / 2f)

        drawTrack(canvas)
        drawTravelingGlassBubble(canvas)
    }

    private fun drawTrack(canvas: Canvas) {
        val p = railProgress.coerceIn(0f, 1f)
        val base = ArgbEvaluator().evaluate(p, offColor, onColor) as Int
        val top = blend(base, Color.WHITE, 0.20f)
        val bottom = blend(base, Color.BLACK, 0.10f)
        val radius = railHeight / 2f

        // Plain two-state rail: green when ON and soft grey when OFF.
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = 0x26000A16
        canvas.drawRoundRect(
            RectF(railRect).apply { offset(0f, 0.8f * density) },
            radius, radius, paint
        )
        paint.shader = LinearGradient(
            railRect.left, railRect.top, railRect.left, railRect.bottom,
            intArrayOf(top, base, bottom),
            floatArrayOf(0f, 0.50f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(railRect, radius, radius, paint)
        paint.shader = null

        // Only one discreet contour. No fixed white thumb or stacked rims.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.85f * density
        paint.color = Color.argb(112, 247, 252, 255)
        canvas.drawRoundRect(
            RectF(railRect).apply { inset(0.45f * density, 0.45f * density) },
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL
    }

    private fun drawTravelingGlassBubble(canvas: Canvas) {
        if (bubbleAlpha <= 0.002f) return

        val available = (railWidth - bubbleWidth - bubbleInset * 2f).coerceAtLeast(0f)
        val x = railRect.left + bubbleInset + available * bubbleTravel.coerceIn(0f, 1f)
        val centerX = x + bubbleWidth / 2f
        val centerY = railRect.centerY()
        val w = bubbleWidth * bubbleScale
        val h = bubbleHeight * (0.98f + 0.02f * bubbleScale)

        bubbleRect.set(
            centerX - w / 2f,
            centerY - h / 2f,
            centerX + w / 2f,
            centerY + h / 2f
        )

        val save = canvas.save()
        val alpha = (bubbleAlpha * 255f).toInt().coerceIn(0, 255)
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb((48f * bubbleAlpha).toInt(), 0, 8, 18)
        canvas.drawRoundRect(
            RectF(bubbleRect).apply { offset(0f, 0.8f * density) },
            h / 2f, h / 2f, paint
        )

        glassBubble.setBounds(
            bubbleRect.left.toInt(),
            bubbleRect.top.toInt(),
            bubbleRect.right.toInt(),
            bubbleRect.bottom.toInt()
        )
        glassBubble.alpha = alpha
        glassBubble.draw(canvas)
        canvas.restoreToCount(save)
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
        railProgress = if (isChecked) 1f else 0f
        bubbleAlpha = 0f
        bubbleScale = 1f
        lastChecked = isChecked
        invalidate()
    }

    override fun onDetachedFromWindow() {
        transitionAnimator?.cancel()
        transitionAnimator = null
        super.onDetachedFromWindow()
    }
}
