package com.schoolwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import java.util.Random
import kotlin.math.sin

/**
 * Lightweight animated snowfall drawn on a transparent overlay.
 * It owns no timers or background threads: frames are requested only while
 * the view is attached, visible and enabled.
 */
class WinterSnowfallView(context: Context) : View(context) {
    private data class Flake(
        var x: Float,
        var y: Float,
        val radius: Float,
        val fallSpeed: Float,
        val driftSpeed: Float,
        val phase: Float,
        val alpha: Int,
        val crystal: Boolean
    )

    private val density = resources.displayMetrics.density
    private val random = Random(0x5C0F2026L)
    private val flakes = mutableListOf<Flake>()
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private var snowEnabled = false
    private var lastFrameTime = 0L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        alpha = 0.88f
    }

    fun setSnowEnabled(enabled: Boolean) {
        if (snowEnabled == enabled) return
        snowEnabled = enabled
        lastFrameTime = 0L
        visibility = if (enabled) VISIBLE else INVISIBLE
        if (enabled && isAttachedToWindow && isShown) {
            postInvalidateOnAnimation()
        } else {
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (snowEnabled && isShown) postInvalidateOnAnimation()
    }

    override fun onDetachedFromWindow() {
        lastFrameTime = 0L
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE && snowEnabled && isAttachedToWindow) {
            lastFrameTime = 0L
            postInvalidateOnAnimation()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        flakes.clear()
        if (w <= 0 || h <= 0) return
        val count = ((w.toLong() * h.toLong()) / 12500L).toInt().coerceIn(34, 76)
        repeat(count) {
            flakes.add(newFlake(w.toFloat(), h.toFloat(), random.nextFloat() * h))
        }
    }

    private fun newFlake(width: Float, height: Float, startY: Float): Flake {
        val crystal = random.nextFloat() < 0.24f
        return Flake(
            x = random.nextFloat() * width,
            y = startY,
            radius = (if (crystal) 1.8f + random.nextFloat() * 1.7f else 0.8f + random.nextFloat() * 1.5f) * density,
            fallSpeed = (18f + random.nextFloat() * 35f) * density,
            driftSpeed = (5f + random.nextFloat() * 13f) * density,
            phase = random.nextFloat() * (PI.toFloat() * 2f),
            alpha = if (crystal) 145 + random.nextInt(75) else 65 + random.nextInt(105),
            crystal = crystal
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!snowEnabled || width <= 0 || height <= 0 || flakes.isEmpty()) return

        val now = SystemClock.uptimeMillis()
        val delta = if (lastFrameTime == 0L) 0.016f
            else ((now - lastFrameTime).coerceAtLeast(0L) / 1000f).coerceAtMost(0.04f)
        lastFrameTime = now
        val w = width.toFloat()
        val h = height.toFloat()
        val windTime = now / 1000f

        flakes.forEach { flake ->
            flake.y += flake.fallSpeed * delta
            flake.x += (sin((windTime * 0.65f + flake.phase).toDouble()).toFloat() * flake.driftSpeed + 2.5f * density) * delta

            if (flake.y > h + flake.radius * 2f) {
                flake.y = -flake.radius * (1f + random.nextFloat() * 4f)
                flake.x = random.nextFloat() * w
            }
            if (flake.x < -flake.radius * 3f) flake.x = w + flake.radius
            if (flake.x > w + flake.radius * 3f) flake.x = -flake.radius

            snowPaint.color = Color.argb(flake.alpha, 235, 249, 255)
            if (flake.crystal) {
                snowPaint.strokeWidth = (0.65f * density).coerceAtLeast(0.6f)
                canvas.save()
                canvas.translate(flake.x, flake.y)
                canvas.rotate((now / 35f + flake.phase * 35f) % 360f)
                val r = flake.radius
                canvas.drawLine(-r, 0f, r, 0f, snowPaint)
                canvas.drawLine(0f, -r, 0f, r, snowPaint)
                canvas.drawLine(-r * 0.72f, -r * 0.72f, r * 0.72f, r * 0.72f, snowPaint)
                canvas.drawLine(-r * 0.72f, r * 0.72f, r * 0.72f, -r * 0.72f, snowPaint)
                canvas.restore()
            } else {
                snowPaint.style = Paint.Style.FILL
                canvas.drawCircle(flake.x, flake.y, flake.radius, snowPaint)
                snowPaint.style = Paint.Style.STROKE
            }
        }

        if (snowEnabled && isShown) postInvalidateOnAnimation()
    }
}

/**
 * A small frozen snow shelf for the upper edge of cards and buttons.
 * It is a foreground drawable, so it never replaces the view's click/ripple
 * behaviour or its normal background.
 */
class WinterSnowCapDrawable(
    private val density: Float,
    private val cornerRadiusDp: Float = 18f
) : Drawable() {
    private val snowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    private val dirtyRect = Rect()

    override fun draw(canvas: Canvas) {
        val b = bounds
        val width = b.width().toFloat()
        val height = b.height().toFloat()
        if (width <= 0f || height <= 0f) return

        val radius = (cornerRadiusDp * density).coerceAtMost(width / 2f)
        val capHeight = (6.2f * density).coerceAtMost(height * 0.24f)
        val capCorner = radius.coerceAtMost(capHeight * 0.78f)
        val left = b.left.toFloat()
        val right = b.right.toFloat()
        val top = b.top.toFloat()

        path.reset()
        path.moveTo(left + capCorner, top)
        path.lineTo(right - capCorner, top)
        path.quadTo(right, top, right, top + capCorner)
        path.lineTo(right, top + capHeight * 0.58f)

        var x = right
        val step = (5f * density).coerceAtLeast(2f)
        while (x >= left) {
            val wave = sin(((x - left) / (17f * density).coerceAtLeast(1f)).toDouble()).toFloat() * 0.12f
            val smallWave = sin(((x - left) / (5.5f * density).coerceAtLeast(1f)).toDouble()).toFloat() * 0.035f
            val y = top + capHeight * (0.67f + wave + smallWave)
            path.lineTo(x, y)
            x -= step
        }
        path.lineTo(left, top + capCorner)
        path.quadTo(left, top, left + capCorner, top)
        path.close()

        snowPaint.shader = android.graphics.LinearGradient(
            0f, top, 0f, top + capHeight,
            intArrayOf(0xFFF9FEFF.toInt(), 0xFFE2F6FC.toInt(), 0xBBD8F2FA.toInt()),
            null,
            android.graphics.Shader.TileMode.CLAMP
        )
        canvas.drawPath(path, snowPaint)
        snowPaint.shader = null

        shadePaint.color = 0x8878C9E4.toInt()
        shadePaint.strokeWidth = (0.8f * density).coerceAtLeast(0.7f)
        val shadePath = Path()
        shadePath.moveTo(left + radius * 0.9f, top + capHeight * 0.87f)
        var sx = left + radius
        while (sx <= right - radius) {
            val wave = sin(((sx - left) / (17f * density).coerceAtLeast(1f)).toDouble()).toFloat() * 0.12f
            val smallWave = sin(((sx - left) / (5.5f * density).coerceAtLeast(1f)).toDouble()).toFloat() * 0.035f
            shadePath.lineTo(sx, top + capHeight * (0.67f + wave + smallWave))
            sx += step
        }
        canvas.drawPath(shadePath, shadePaint)

        sparklePaint.color = 0xBFFFFFFF.toInt()
        sparklePaint.strokeWidth = (0.75f * density).coerceAtLeast(0.65f)
        drawSnowCrystal(canvas, left + width * 0.22f, top + capHeight * 0.39f, 1.45f * density)
        drawSnowCrystal(canvas, left + width * 0.78f, top + capHeight * 0.34f, 1.15f * density)
    }

    private fun drawSnowCrystal(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        canvas.drawLine(cx - radius, cy, cx + radius, cy, sparklePaint)
        canvas.drawLine(cx, cy - radius, cx, cy + radius, sparklePaint)
        canvas.drawLine(cx - radius * 0.72f, cy - radius * 0.72f, cx + radius * 0.72f, cy + radius * 0.72f, sparklePaint)
        canvas.drawLine(cx - radius * 0.72f, cy + radius * 0.72f, cx + radius * 0.72f, cy - radius * 0.72f, sparklePaint)
    }

    override fun setAlpha(alpha: Int) {
        snowPaint.alpha = alpha
        shadePaint.alpha = alpha
        sparklePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        snowPaint.colorFilter = colorFilter
        shadePaint.colorFilter = colorFilter
        sparklePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    override fun onBoundsChange(bounds: Rect) {
        dirtyRect.set(bounds)
    }
}
