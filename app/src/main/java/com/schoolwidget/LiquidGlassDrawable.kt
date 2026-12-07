package com.schoolwidget

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Frosted translucent surface with a layered tint, soft reflected light,
 * fine rim and inner highlight. The animated backdrop beneath it supplies
 * the sense of depth without expensive per-card blur passes.
 */
class LiquidGlassDrawable(
    private val fill: Int,
    private val radius: Float,
    private val opacityScale: Int,
    private val accent: Int,
    private val coolTint: Boolean
) : Drawable() {
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var drawableAlpha = 255
    private var colorFilter: ColorFilter? = null

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        rect.set(b)
        val r = radius.coerceAtMost(minOf(rect.width(), rect.height()) * 0.5f)
        val path = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        val rawAlpha = Color.alpha(fill)
        val a = (rawAlpha * opacityScale / 42f).toInt().coerceIn(8, 188)
        val source = if (coolTint) {
            Color.rgb(
                (Color.red(fill) * 0.72f + 174f * 0.28f).toInt(),
                (Color.green(fill) * 0.72f + 220f * 0.28f).toInt(),
                (Color.blue(fill) * 0.72f + 242f * 0.28f).toInt()
            )
        } else Color.rgb(Color.red(fill), Color.green(fill), Color.blue(fill))
        val top = Color.argb((a * 0.76f).toInt(), Color.red(source), Color.green(source), Color.blue(source))
        val middle = Color.argb(a, Color.red(source), Color.green(source), Color.blue(source))
        val bottom = Color.argb((a * 0.62f).toInt(), Color.red(source), Color.green(source), Color.blue(source))

        canvas.save()
        canvas.clipPath(path)
        basePaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(top, middle, bottom), floatArrayOf(0f, 0.54f, 1f), Shader.TileMode.CLAMP
        )
        basePaint.alpha = drawableAlpha
        basePaint.colorFilter = colorFilter
        canvas.drawRect(rect, basePaint)
        basePaint.shader = null

        val accentColor = Color.argb(32, Color.red(accent), Color.green(accent), Color.blue(accent))
        glowPaint.shader = RadialGradient(
            rect.left + rect.width() * 0.16f, rect.top + rect.height() * 0.04f,
            rect.width() * 0.86f,
            intArrayOf(accentColor, Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        glowPaint.alpha = drawableAlpha
        glowPaint.colorFilter = colorFilter
        canvas.drawRect(rect, glowPaint)
        glowPaint.shader = null

        shinePaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + rect.height() * 0.58f,
            intArrayOf(
                Color.argb(42, 255, 255, 255),
                Color.argb(13, 255, 255, 255),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 0.18f, 1f), Shader.TileMode.CLAMP
        )
        shinePaint.alpha = drawableAlpha
        shinePaint.colorFilter = colorFilter
        canvas.drawRect(rect, shinePaint)
        shinePaint.shader = null
        canvas.restore()

        rimPaint.color = Color.argb(112, 255, 255, 255)
        rimPaint.strokeWidth = 1f
        rimPaint.alpha = drawableAlpha
        rimPaint.colorFilter = colorFilter
        canvas.drawRoundRect(rect.left + 0.5f, rect.top + 0.5f, rect.right - 0.5f, rect.bottom - 0.5f, r, r, rimPaint)

        innerPaint.color = Color.argb(24, 255, 255, 255)
        innerPaint.strokeWidth = 1f
        innerPaint.alpha = drawableAlpha
        innerPaint.colorFilter = colorFilter
        canvas.drawRoundRect(rect.left + 1.5f, rect.top + 1.5f, rect.right - 1.5f, rect.bottom - 1.5f, maxOf(0f, r - 1f), maxOf(0f, r - 1f), innerPaint)
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(filter: ColorFilter?) {
        colorFilter = filter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
