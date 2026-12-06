package com.schoolwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.sin

/**
 * Soft accent-colored ambient orbs behind the bottom navigation.
 * Animation is frame-driven and stops whenever the view is inactive.
 */
class AmbientGlowView(context: Context, private val glowColor: Int) : View(context) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var active = false
    private var startedAt = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setActive(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        startedAt = SystemClock.uptimeMillis()
        visibility = if (enabled) VISIBLE else INVISIBLE
        if (enabled && isAttachedToWindow && isShown) postInvalidateOnAnimation() else invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (active && isShown) {
            startedAt = SystemClock.uptimeMillis()
            postInvalidateOnAnimation()
        }
    }

    override fun onDetachedFromWindow() {
        active = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!active || width == 0 || height == 0) return
        val elapsed = (SystemClock.uptimeMillis() - startedAt) / 1000f
        drawOrb(canvas, width * 0.18f, height * 0.58f, elapsed, 0f)
        drawOrb(canvas, width * 0.82f, height * 0.58f, elapsed, 1.7f)
        postInvalidateOnAnimation()
    }

    private fun drawOrb(canvas: Canvas, centerX: Float, centerY: Float, time: Float, phase: Float) {
        val wave = (sin(time * 1.15f + phase) + 1f) * 0.5f
        val radius = density * (24f + wave * 10f)
        val alpha = (22 + wave * 22).toInt()
        val center = Color.argb(alpha, Color.red(glowColor), Color.green(glowColor), Color.blue(glowColor))
        paint.shader = RadialGradient(
            centerX, centerY, radius,
            intArrayOf(center, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(centerX, centerY, radius, paint)
        paint.shader = null
    }
}
