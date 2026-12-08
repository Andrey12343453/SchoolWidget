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
 * The platform Switch still owns its thumb movement and accessibility semantics;
 * only its track/colours are customized.
 */
object GlassControls {
    fun switch(context: Context, accent: Int): Switch =
        Switch(context).apply {
            val density = resources.displayMetrics.density
            setTrackDrawable(GlassSwitchTrackDrawable(density, accent))
            thumbTintList = ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                intArrayOf(Color.WHITE, 0xFFE0E7EE.toInt())
            )
            showText = false
            splitTrack = false
            switchMinWidth = (50f * density).toInt()
            minimumHeight = (34f * density).toInt()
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
            duration = 260L
            interpolator = PathInterpolator(0.2f, 0.8f, 0.2f, 1f)
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidateSelf()
            }
            start()
        }
        shimmerAnimator?.cancel()
        if (next) {
            shimmerAnimator = ValueAnimator.ofFloat(-1f, 1f).apply {
                duration = 540L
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
        val off = 0xFF737E89.toInt()
        val base = ArgbEvaluator().evaluate(progress, off, accent) as Int
        val top = blend(base, Color.WHITE, 0.18f)
        val bottom = blend(base, Color.BLACK, 0.12f)

        paint.alpha = drawableAlpha
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            top, bottom, Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null

        val gloss = RectF(rect.left + density, rect.top + density, rect.right - density, rect.centerY())
        paint.color = Color.argb((30 + 42 * progress).toInt(), 255, 255, 255)
        canvas.drawRoundRect(gloss, radius, radius, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = density
        paint.color = Color.argb((75 + 100 * progress).toInt(), 235, 249, 255)
        canvas.drawRoundRect(
            RectF(rect.left + density / 2, rect.top + density / 2, rect.right - density / 2, rect.bottom - density / 2),
            radius, radius, paint
        )
        paint.style = Paint.Style.FILL

        if (checked && shimmer in -1f..1f) {
            val center = rect.left + (shimmer + 1f) * 0.5f * rect.width()
            val band = 8f * density
            paint.shader = LinearGradient(
                center - band, 0f, center + band, 0f,
                intArrayOf(0x00FFFFFF, 0x66FFFFFF, 0x00FFFFFF),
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

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
    }

    override fun onLevelChange(level: Int): Boolean = false
    override fun isStateful(): Boolean = true
    override fun getIntrinsicWidth(): Int = (46f * density).toInt()
    override fun getIntrinsicHeight(): Int = (24f * density).toInt()

    override fun getPadding(padding: Rect): Boolean {
        val horizontal = (4f * density).toInt()
        padding.set(horizontal, 0, horizontal, 0)
        return true
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        // The drawable uses its own animated glass palette.
    }

    @Deprecated("Deprecated in Android")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
