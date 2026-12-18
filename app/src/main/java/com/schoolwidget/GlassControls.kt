package com.schoolwidget

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.animation.PathInterpolator
import android.widget.CheckBox
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.Switch

/**
 * Shared liquid-glass controls. The switch uses a wide capsule thumb,
 * a translucent coloured track and animated glass reflections.
 */
object GlassControls {
    fun switch(context: Context, accent: Int): Switch =
        Switch(context).apply {
            val density = resources.displayMetrics.density
            setTrackDrawable(GlassSwitchTrackDrawable(density, accent))
            setThumbDrawable(GlassSwitchThumbDrawable(density, accent))
            thumbTintList = null
            trackTintList = null
            background = null
            foreground = null
            showText = false
            splitTrack = false
            switchMinWidth = (78f * density).toInt()
            thumbTextPadding = 0
            minimumHeight = (38f * density).toInt()
            switchPadding = (8f * density).toInt()
            stateListAnimator = null
            isHapticFeedbackEnabled = true
        }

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

private class GlassSwitchTrackDrawable(
    private val density: Float,
    accent: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = 0f
    private var pressed = 0f
    private var checked = false
    private var pressAnimator: ValueAnimator? = null
    private var stateAnimator: ValueAnimator? = null
    private var shimmerAnimator: ValueAnimator? = null
    private var shimmer = -1f
    private val accentTint = blend(0xFF76E65E.toInt(), accent, 0.12f)

    override fun onStateChange(state: IntArray): Boolean {
        val nextChecked = state.contains(android.R.attr.state_checked)
        val nextPressed = state.contains(android.R.attr.state_pressed)
        var changed = false

        if (nextChecked != checked) {
            checked = nextChecked
            stateAnimator?.cancel()
            stateAnimator = ValueAnimator.ofFloat(progress, if (checked) 1f else 0f).apply {
                duration = 270L
                interpolator = PathInterpolator(0.18f, 0.82f, 0.22f, 1f)
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
            shimmerAnimator?.cancel()
            if (checked) {
                shimmerAnimator = ValueAnimator.ofFloat(-0.3f, 1.3f).apply {
                    duration = 520L
                    addUpdateListener {
                        shimmer = it.animatedValue as Float
                        invalidateSelf()
                    }
                    start()
                }
            } else shimmer = -1f
            changed = true
        }

        val targetPress = if (nextPressed) 1f else 0f
        if (targetPress != pressed) {
            pressAnimator?.cancel()
            pressAnimator = ValueAnimator.ofFloat(pressed, targetPress).apply {
                duration = 150L
                interpolator = PathInterpolator(0.2f, 0f, 0.2f, 1f)
                addUpdateListener {
                    pressed = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
            changed = true
        }
        return changed
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val rect = RectF(b.left + density, b.top + density, b.right - density, b.bottom - density)
        val radius = rect.height() / 2f
        val inactive = 0xFFD0D8E2.toInt()
        val active = accentTint
        val base = ArgbEvaluator().evaluate(progress, inactive, active) as Int
        val top = blend(base, Color.WHITE, 0.20f + 0.08f * pressed)
        val bottom = blend(base, Color.BLACK, 0.10f)

        paint.style = Paint.Style.FILL
        paint.alpha = 255
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(top, base, bottom),
            floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        // Translucent upper reflection, matching the long glass tab capsule.
        val upper = RectF(rect.left + density, rect.top + density,
            rect.right - density, rect.centerY() + density)
        paint.color = Color.argb((78 + 24 * progress + 30 * pressed).toInt(), 255, 255, 255)
        canvas.drawRoundRect(upper, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.05f * density
        paint.color = Color.argb((145 + 65 * progress).toInt(), 246, 252, 255)
        canvas.drawRoundRect(RectF(rect).apply { inset(0.5f * density, 0.5f * density) },
            radius, radius, paint)
        paint.style = Paint.Style.FILL

        if (checked && shimmer >= -0.3f && shimmer <= 1.3f) {
            val cx = rect.left + rect.width() * shimmer
            val band = 8f * density
            paint.shader = LinearGradient(
                cx - band, 0f, cx + band, 0f,
                intArrayOf(0x00FFFFFF, 0x70FFFFFF, 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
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

    override fun getPadding(padding: Rect): Boolean {
        padding.set(0, 0, 0, 0)
        return false
    }

    override fun getIntrinsicWidth(): Int = (78f * density).toInt()
    override fun getIntrinsicHeight(): Int = (30f * density).toInt()
    override fun isStateful(): Boolean = true

    override fun jumpToCurrentState() {
        stateAnimator?.cancel()
        pressAnimator?.cancel()
        shimmerAnimator?.cancel()
        progress = if (checked) 1f else 0f
        pressed = 0f
        shimmer = -1f
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class GlassSwitchThumbDrawable(
    private val density: Float,
    accent: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = 0f
    private var pressed = 0f
    private var checked = false
    private var shine = -1f
    private var stateAnimator: ValueAnimator? = null
    private var pressAnimator: ValueAnimator? = null
    private var shineAnimator: ValueAnimator? = null
    private val accentTint = blend(Color.WHITE, accent, 0.10f)

    override fun onStateChange(state: IntArray): Boolean {
        val nextChecked = state.contains(android.R.attr.state_checked)
        val nextPressed = state.contains(android.R.attr.state_pressed)
        var changed = false

        if (nextChecked != checked) {
            checked = nextChecked
            stateAnimator?.cancel()
            stateAnimator = ValueAnimator.ofFloat(progress, if (checked) 1f else 0f).apply {
                duration = 280L
                interpolator = PathInterpolator(0.18f, 0.82f, 0.22f, 1f)
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
            shineAnimator?.cancel()
            if (checked) {
                shineAnimator = ValueAnimator.ofFloat(-0.35f, 1.35f).apply {
                    duration = 540L
                    addUpdateListener {
                        shine = it.animatedValue as Float
                        invalidateSelf()
                    }
                    start()
                }
            } else shine = -1f
            changed = true
        }

        val targetPress = if (nextPressed) 1f else 0f
        if (targetPress != pressed) {
            pressAnimator?.cancel()
            pressAnimator = ValueAnimator.ofFloat(pressed, targetPress).apply {
                duration = 130L
                interpolator = PathInterpolator(0.2f, 0f, 0.2f, 1f)
                addUpdateListener {
                    pressed = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
            changed = true
        }
        return changed
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return

        // Deliberately wide capsule thumb (not a round Android-style knob).
        val verticalInset = density * (1f + 0.35f * pressed)
        val horizontalGrowth = density * (1.2f * pressed)
        val rect = RectF(
            b.left + density - horizontalGrowth,
            b.top + verticalInset,
            b.right - density + horizontalGrowth,
            b.bottom - verticalInset
        )
        val radius = rect.height() / 2f
        val pearl = ArgbEvaluator().evaluate(progress, 0xFFF2F6FA.toInt(), accentTint) as Int

        // Soft shadow underneath the capsule.
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = 0x35000A16
        canvas.drawRoundRect(RectF(rect).apply { offset(0f, density) }, radius, radius, paint)

        // Pearl body with a slight accent refraction at the lower edge.
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.bottom,
            intArrayOf(
                blend(pearl, Color.WHITE, 0.18f),
                pearl,
                blend(pearl, accentTint, 0.18f)
            ),
            floatArrayOf(0f, 0.58f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        // Broad glossy reflection on the upper half.
        val gloss = RectF(rect.left + density, rect.top + density,
            rect.right - density, rect.centerY() + density)
        paint.color = Color.argb((130 + 35 * pressed).toInt(), 255, 255, 255)
        canvas.drawRoundRect(gloss, radius, radius, paint)

        // Bright thin rim, like the moving lens in the bottom navigation.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.15f * density
        paint.color = Color.argb(230, 255, 255, 255)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.FILL

        if (checked && shine >= -0.35f && shine <= 1.35f) {
            val cx = rect.left + rect.width() * shine
            val band = 7f * density
            paint.shader = LinearGradient(
                cx - band, 0f, cx + band, 0f,
                intArrayOf(0x00FFFFFF, 0xBFFFFFFF.toInt(), 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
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

    override fun getPadding(padding: Rect): Boolean {
        padding.set(0, 0, 0, 0)
        return false
    }

    override fun getIntrinsicWidth(): Int = (44f * density).toInt()
    override fun getIntrinsicHeight(): Int = (27f * density).toInt()
    override fun isStateful(): Boolean = true

    override fun jumpToCurrentState() {
        stateAnimator?.cancel()
        pressAnimator?.cancel()
        shineAnimator?.cancel()
        progress = if (checked) 1f else 0f
        pressed = 0f
        shine = -1f
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
