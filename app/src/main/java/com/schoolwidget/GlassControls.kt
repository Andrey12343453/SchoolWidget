package com.schoolwidget

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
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
 * Shared controls. The switch has a coloured rail which remains visible,
 * plus a separate raised Liquid Glass bubble which appears, travels and fades.
 */
object GlassControls {
    fun switch(context: Context, accent: Int): LiquidGlassSwitch =
        LiquidGlassSwitch(context, accent)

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
 * Reference toggle:
 *  - ON rail is muted deep green (#23443E);
 *  - OFF rail is slate blue-grey (#314455);
 *  - no permanent thumb;
 *  - a raised glass lens appears over the rail, moves to the other side,
 *    then dissolves. The glow and shadow extend beyond the rail plane.
 */
class GlassSwitch(
    context: Context,
    private val accent: Int
) : CompoundButton(context) {
    private val density = resources.displayMetrics.density
    private val railWidth = 68f * density
    private val railHeight = 24f * density
    private val bubbleWidth = 43f * density
    private val bubbleHeight = 35f * density
    private val railRect = RectF()
    private val bubbleRect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    // The track follows the app's selected accent instead of using one fixed
    // green for every theme. Keep it muted so the raised glass lens stays visible.
    private val onColor = blend(accent, 0xFF182A35.toInt(), 0.46f)
    private val offColor = blend(accent, 0xFF26313F.toInt(), 0.82f)

    // Pale, cool pearl glass matching the selected bubble in the lower tab bar.
    private val glassBubble = LiquidGlassDrawable(
        Color.argb(190, 137, 153, 180),
        bubbleHeight / 2f,
        100,
        blend(accent, 0xFFEAF2FF.toInt(), 0.48f),
        false
    )

    private var ready = false
    private var bubbleTravel = 0f
    private var bubbleAlpha = 0f
    private var bubbleScale = 1f
    private var travelAnimator: ValueAnimator? = null

    init {
        setButtonDrawable(null as Drawable?)
        buttonTintList = null
        background = null
        foreground = null
        stateListAnimator = null
        minHeight = (47f * density).toInt()
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = false
        isClickable = true
        isFocusable = true
        isHapticFeedbackEnabled = true
        setPadding(paddingLeft, (4f * density).toInt(), paddingRight, (4f * density).toInt())
        ready = true
    }

    override fun getCompoundPaddingRight(): Int =
        super.getCompoundPaddingRight() + railWidth.toInt() + (12f * density).toInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val wantedHeight = (bubbleHeight + 8f * density + paddingTop + paddingBottom).toInt()
        if (measuredHeight < wantedHeight) {
            setMeasuredDimension(measuredWidth, resolveSize(wantedHeight, heightMeasureSpec))
        }
    }

    override fun setChecked(checked: Boolean) {
        val previous = isChecked
        super.setChecked(checked)
        if (ready && previous != checked) {
            startGlassTransition(previous, checked)
        }
    }

    private fun startGlassTransition(fromChecked: Boolean, toChecked: Boolean) {
        travelAnimator?.cancel()

        val start = if (fromChecked) 1f else 0f
        val end = if (toChecked) 1f else 0f
        bubbleTravel = start
        bubbleAlpha = 0f
        bubbleScale = 0.90f

        travelAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 500L
            interpolator = PathInterpolator(0.18f, 0.72f, 0.22f, 1f)
            addUpdateListener { animation ->
                val t = animation.animatedValue as Float
                bubbleTravel = start + (end - start) * t

                // Small lens entrance, full visibility while gliding, soft fade at arrival.
                bubbleAlpha = when {
                    t < 0.13f -> (t / 0.13f).coerceIn(0f, 1f)
                    t > 0.80f -> (1f - (t - 0.80f) / 0.20f).coerceIn(0f, 1f)
                    else -> 1f
                }

                val bulge = kotlin.math.sin(t * Math.PI).toFloat().coerceAtLeast(0f)
                bubbleScale = 0.92f + 0.16f * bulge
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!cancelled) {
                        bubbleAlpha = 0f
                        bubbleScale = 1f
                        bubbleTravel = end
                        invalidate()
                    }
                }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val right = (width - paddingRight).toFloat()
        val centerY = (height + paddingTop - paddingBottom) * 0.5f
        val left = right - railWidth
        railRect.set(left, centerY - railHeight / 2f, right, centerY + railHeight / 2f)

        drawTrack(canvas, if (isChecked) onColor else offColor)
        drawRaisedGlassBubble(canvas)
    }

    private fun drawTrack(canvas: Canvas, color: Int) {
        val radius = railHeight / 2f
        val top = blend(color, Color.WHITE, 0.12f)
        val bottom = blend(color, Color.BLACK, 0.12f)

        // The rail takes its final state colour immediately; the bubble is
        // a separate moving object and never replaces or recolours the rail.
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = 0x36000A16
        canvas.drawRoundRect(
            RectF(railRect).apply { offset(0f, 1.2f * density) },
            radius, radius, paint
        )

        paint.shader = LinearGradient(
            railRect.left, railRect.top, railRect.left, railRect.bottom,
            intArrayOf(top, color, bottom),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(railRect, radius, radius, paint)
        paint.shader = null

        // One fine contour and a small upper-edge reflection.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.9f * density
        paint.color = 0x997D9BAA.toInt()
        canvas.drawRoundRect(
            RectF(railRect).apply { inset(0.45f * density, 0.45f * density) },
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL

        val sheen = RectF(
            railRect.left + 2f * density,
            railRect.top + density,
            railRect.right - 2f * density,
            railRect.centerY() + density
        )
        paint.color = 0x24FFFFFF
        canvas.drawRoundRect(sheen, radius, radius, paint)
    }

    private fun drawRaisedGlassBubble(canvas: Canvas) {
        if (bubbleAlpha <= 0.002f) return

        val inset = 2.0f * density
        val travel = (railWidth - bubbleWidth - inset * 2f).coerceAtLeast(0f)
        val left = railRect.left + inset + travel * bubbleTravel.coerceIn(0f, 1f)
        val centerX = left + bubbleWidth / 2f
        val centerY = railRect.centerY()

        // Slightly larger than the rail's inner height. The halo also extends
        // outside the pill, making the lens look raised above the coloured track.
        val w = bubbleWidth * bubbleScale
        val h = bubbleHeight * (1f + 0.05f * (bubbleScale - 1f))
        bubbleRect.set(
            centerX - w / 2f,
            centerY - h / 2f,
            centerX + w / 2f,
            centerY + h / 2f
        )

        val glowAlpha = (bubbleAlpha * 96f).toInt().coerceIn(0, 96)
        val glowRadius = maxOf(w, h) * 0.92f
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            centerX, centerY, glowRadius,
            intArrayOf(
                Color.argb(glowAlpha, Color.red(accent), Color.green(accent), Color.blue(accent)),
                0x00DCEBFF
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(centerX, centerY, glowRadius, paint)
        paint.shader = null

        // Dark floating shadow below the capsule, visibly outside the rail plane.
        paint.color = Color.argb((92f * bubbleAlpha).toInt(), 0, 7, 18)
        val shadow = RectF(bubbleRect).apply {
            inset(-3.8f * density, -3.2f * density)
            offset(0f, 3.0f * density)
        }
        canvas.drawRoundRect(shadow, shadow.height() / 2f, shadow.height() / 2f, paint)

        val alpha = (bubbleAlpha * 255f).toInt().coerceIn(0, 255)
        glassBubble.setBounds(
            bubbleRect.left.toInt(),
            bubbleRect.top.toInt(),
            bubbleRect.right.toInt(),
            bubbleRect.bottom.toInt()
        )
        glassBubble.alpha = alpha
        glassBubble.draw(canvas)

        // A clear pearl glint on top of the elevated bubble.
        val highlight = RectF(
            bubbleRect.left + 1.4f * density,
            bubbleRect.top + 1.1f * density,
            bubbleRect.right - 1.4f * density,
            bubbleRect.centerY() + density * 0.6f
        )
        paint.shader = LinearGradient(
            highlight.left, highlight.top, highlight.left, highlight.bottom,
            intArrayOf(0xAFFFFFFF.toInt(), 0x42FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(highlight, bubbleHeight / 2f, bubbleHeight / 2f, paint)
        paint.shader = null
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
        travelAnimator?.cancel()
        bubbleAlpha = 0f
        bubbleScale = 1f
        bubbleTravel = if (isChecked) 1f else 0f
        invalidate()
    }

    override fun onDetachedFromWindow() {
        travelAnimator?.cancel()
        travelAnimator = null
        super.onDetachedFromWindow()
    }
}
