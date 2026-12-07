package com.schoolwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/**
 * Slow animated light field behind the app. It keeps drawing only while the
 * screen is visible and motion effects are enabled.
 */
class LiquidBackdropView(
    context: Context,
    private val colors: IntArray,
    private val accent: Int
) : View(context) {
    private data class Orb(
        val radius: Float,
        val x: Float,
        val y: Float,
        val phase: Float,
        val speed: Float,
        val shader: RadialGradient,
        val alpha: Int
    )

    private val density = resources.displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var baseShader: LinearGradient? = null
    private val orbs = mutableListOf<Orb>()
    private var active = false
    private var startedAt = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun setActive(enabled: Boolean) {
        if (active == enabled) return
        active = enabled
        startedAt = SystemClock.uptimeMillis()
        if (enabled && isAttachedToWindow && isShown) postInvalidateOnAnimation()
        else invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        baseShader = LinearGradient(
            0f, 0f, w.toFloat(), h.toFloat(),
            colors, null, Shader.TileMode.CLAMP
        )
        val radius = maxOf(w, h) * 0.46f
        val accentSoft = Color.argb(68, Color.red(accent), Color.green(accent), Color.blue(accent))
        val violet = Color.argb(42, 142, 105, 255)
        val cyan = Color.argb(38, 63, 206, 232)
        val palette = intArrayOf(accentSoft, violet, cyan)
        val anchors = arrayOf(0.22f to 0.28f, 0.82f to 0.56f, 0.48f to 0.91f)
        val phases = floatArrayOf(0.2f, 2.3f, 4.4f)
        val speeds = floatArrayOf(0.19f, 0.16f, 0.13f)
        val alphas = intArrayOf(92, 72, 64)
        orbs.clear()
        for (i in 0..2) {
            val color = palette[i]
            val shader = RadialGradient(
                0f, 0f, radius,
                intArrayOf(color, Color.argb(0, Color.red(color), Color.green(color), Color.blue(color))),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            orbs.add(Orb(radius, anchors[i].first, anchors[i].second, phases[i], speeds[i], shader, alphas[i]))
        }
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

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && active && isAttachedToWindow) {
            startedAt = SystemClock.uptimeMillis()
            postInvalidateOnAnimation()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return
        basePaint.shader = baseShader
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), basePaint)
        basePaint.shader = null
        if (!active || !isShown || orbs.isEmpty()) return

        val elapsed = (SystemClock.uptimeMillis() - startedAt) / 1000f
        for (orb in orbs) {
            val x = width * (orb.x + 0.085f * sin(elapsed * orb.speed + orb.phase))
            val y = height * (orb.y + 0.075f * cos(elapsed * orb.speed * 0.82f + orb.phase))
            orbPaint.shader = orb.shader
            orbPaint.alpha = orb.alpha
            canvas.save()
            canvas.translate(x, y)
            canvas.drawCircle(0f, 0f, orb.radius, orbPaint)
            canvas.restore()
        }
        orbPaint.shader = null
        postInvalidateOnAnimation()
    }
}
