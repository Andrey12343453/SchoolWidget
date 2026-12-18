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
 * Shared liquid-glass styling for interactive controls.
 * Switch keeps Android's native accessibility and touch behaviour; custom
 * track and thumb drawables provide a consistent glass appearance.
 */
object GlassControls {
    fun switch(context: Context, accent: Int): Switch =
        Switch(context).apply {
            val density = resources.displayMetrics.density
            val glassTrack = GlassSwitchTrackDrawable(density, accent).mutate()
            val glassThumb = GlassSwitchThumbDrawable(density, accent).mutate()
            // Explicitly clear platform/theme tints: AppCompat and OEM themes
            // otherwise recolor custom drawables back into a stock grey switch.
            glassTrack.setTintList(null)
            glassTrack.setTintMode(android.graphics.PorterDuff.Mode.SRC_IN)
            glassThumb.setTintList(null)
            glassThumb.setTintMode(android.graphics.PorterDuff.Mode.SRC_IN)
            setTrackDrawable(glassTrack)
            setThumbDrawable(glassThumb)
            thumbTintList = null
            trackTintList = null
            backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
            showText = false
            splitTrack = false
            switchMinWidth = (68f * density).toInt()
            thumbTextPadding = 0
            minimumHeight = (36f * density).toInt()
            stateListAnimator = null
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
    private val accent: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = 0f
    private var checked = false
    private var shimmer = -1f
    private var animator: ValueAnimator? = null
    private var shimmerAnimator: ValueAnimator? = null
    private var drawableAlpha = 255

    override fun onStateChange(state: IntArray): Boolean {
        val next = state.contains(android.R.attr.state_checked)
        if (next == checked) return false
        checked = next
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, if (next) 1f else 0f).apply {
            duration = 300L
            interpolator = PathInterpolator(0.18f, 0.82f, 0.22f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
        shimmerAnimator?.cancel()
        if (next) {
            shimmerAnimator = ValueAnimator.ofFloat(-0.35f, 1.35f).apply {
                duration = 680L
                interpolator = PathInterpolator(0.15f, 0.7f, 0.2f, 1f)
                addUpdateListener {
                    shimmer = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
        } else {
            shimmer = -1f
        }
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val rect = RectF(b)
        val radius = rect.height() / 2f
        // The active glass takes its hue from the app's selected accent.
        // The inactive state stays softly frosted instead of flat grey.
        val off = 0x806B788A.toInt()
        val tintedAccent = blend(accent, Color.WHITE, 0.18f)
        val on = (0x99000000.toInt() and tintedAccent) or (tintedAccent and 0x00FFFFFF)
        val base = ArgbEvaluator().evaluate(progress, off, on) as Int
        val top = blend(base, Color.WHITE, 0.38f)
        val bottom = blend(base, Color.BLACK, 0.16f)

        paint.alpha = drawableAlpha
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(top, base, bottom), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        // Frosted inner reflection, visible in both states but brighter when on.
        val gloss = RectF(
            rect.left + density, rect.top + density,
            rect.right - density, rect.centerY() + density
        )
        paint.color = Color.argb((42 + 76 * progress).toInt(), 255, 255, 255)
        canvas.drawRoundRect(gloss, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Color.argb((132 + 110 * progress).toInt(), 248, 253, 255)
        canvas.drawRoundRect(
            RectF(rect.left + density / 2f, rect.top + density / 2f,
                rect.right - density / 2f, rect.bottom - density / 2f),
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL

        if (checked && shimmer in -0.35f..1.35f) {
            val center = rect.left + shimmer * rect.width()
            val band = 9f * density
            paint.shader = LinearGradient(
                center - band, 0f, center + band, 0f,
                intArrayOf(0x00FFFFFF, 0x70FFFFFF, 0x00FFFFFF),
                null, Shader.TileMode.CLAMP
            )
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
        }
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val a = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) + (Color.red(to) - Color.red(from)) * a).toInt(),
            (Color.green(from) + (Color.green(to) - Color.green(from)) * a).toInt(),
            (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * a).toInt()
        )
    }

    // No horizontal drawable padding: the native thumb can travel to both
    // actual ends of the visible track instead of stopping short.
    override fun getPadding(padding: Rect): Boolean {
        padding.set(0, 0, 0, 0)
        return false
    }

    override fun getIntrinsicWidth(): Int = (58f * density).toInt()
    override fun getIntrinsicHeight(): Int = (30f * density).toInt()
    override fun isStateful(): Boolean = true

    override fun jumpToCurrentState() {
        animator?.cancel()
        shimmerAnimator?.cancel()
        progress = if (checked) 1f else 0f
        shimmer = -1f
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

private class GlassSwitchThumbDrawable(
    private val density: Float,
    private val accent: Int
) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var progress = 0f
    private var checked = false
    private var shine = -1f
    private var animator: ValueAnimator? = null
    private var shineAnimator: ValueAnimator? = null
    private var drawableAlpha = 255

    override fun onStateChange(state: IntArray): Boolean {
        val next = state.contains(android.R.attr.state_checked)
        if (next == checked) return false
        checked = next
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, if (next) 1f else 0f).apply {
            duration = 280L
            interpolator = PathInterpolator(0.18f, 0.82f, 0.22f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
        shineAnimator?.cancel()
        if (next) {
            shineAnimator = ValueAnimator.ofFloat(-0.4f, 1.4f).apply {
                duration = 620L
                addUpdateListener {
                    shine = it.animatedValue as Float
                    invalidateSelf()
                }
                start()
            }
        } else {
            shine = -1f
        }
        return true
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val rect = RectF(b.left + density, b.top + density, b.right - density, b.bottom - density)
        val radius = rect.height() / 2f
        // A translucent pearl-glass thumb, not an opaque white system knob.
        val off = 0xD9E7EDF5.toInt()
        val on = blend(0xDDFBFEFF.toInt(), accent, 0.16f)
        val fill = ArgbEvaluator().evaluate(progress, off, on) as Int

        paint.style = Paint.Style.FILL
        paint.color = Color.argb((42 * drawableAlpha / 255f).toInt(), 0, 8, 18)
        canvas.drawRoundRect(RectF(rect.left, rect.top + density, rect.right, rect.bottom + density),
            radius, radius, paint)

        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(blend(fill, Color.WHITE, 0.34f), fill, blend(fill, accent, 0.18f + 0.24f * progress)),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
        paint.alpha = drawableAlpha
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        val highlight = RectF(rect.left + density, rect.top + density,
            rect.right - density, rect.centerY() + density)
        paint.color = Color.argb((82 + 28 * progress).toInt() * drawableAlpha / 255, 255, 255, 255)
        canvas.drawRoundRect(highlight, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Color.argb((120 + 70 * progress).toInt() * drawableAlpha / 255, 255, 255, 255)
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.style = Paint.Style.FILL

        if (checked && shine in -0.4f..1.4f) {
            val center = rect.left + shine * rect.width()
            val band = 7f * density
            paint.shader = LinearGradient(center - band, 0f, center + band, 0f,
                intArrayOf(0x00FFFFFF, 0xBFFFFFFF.toInt(), 0x00FFFFFF),
                null, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.shader = null
        }
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val a = amount.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(from) + (Color.red(to) - Color.red(from)) * a).toInt(),
            (Color.green(from) + (Color.green(to) - Color.green(from)) * a).toInt(),
            (Color.blue(from) + (Color.blue(to) - Color.blue(from)) * a).toInt()
        )
    }

    override fun getPadding(padding: Rect): Boolean {
        padding.set(0, 0, 0, 0)
        return false
    }

    override fun getIntrinsicWidth(): Int = (32f * density).toInt()
    override fun getIntrinsicHeight(): Int = (28f * density).toInt()
    override fun isStateful(): Boolean = true

    override fun jumpToCurrentState() {
        animator?.cancel()
        shineAnimator?.cancel()
        progress = if (checked) 1f else 0f
        shine = -1f
        invalidateSelf()
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
