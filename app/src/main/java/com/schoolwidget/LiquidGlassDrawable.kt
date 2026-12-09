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
 * Shared native Liquid Glass material inspired by Glisse.
 *
 * Uses layered translucent tint, frosted light fields, a luminous rim,
 * inner refraction bands and specular highlights. Android does not expose a
 * general backdrop-filter API for arbitrary Views, so this renderer avoids
 * pretending that a flat alpha fill is true background blur.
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
    private val refractionPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rect = RectF()
    private var drawableAlpha = 255
    private var colorFilter: ColorFilter? = null

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        rect.set(b)
        val r = radius.coerceAtMost(minOf(rect.width(), rect.height()) * .5f)
        val path = Path().apply { addRoundRect(rect, r, r, Path.Direction.CW) }
        val rawAlpha = Color.alpha(fill)
        val materialStrength = (opacityScale.coerceIn(0, 100) / 100f)
        val a = (rawAlpha * (.72f + materialStrength * .48f)).toInt().coerceIn(18, 116)
        val source = if (coolTint) {
            Color.rgb(
                (Color.red(fill) * .66f + 188f * .34f).toInt(),
                (Color.green(fill) * .66f + 226f * .34f).toInt(),
                (Color.blue(fill) * .66f + 246f * .34f).toInt()
            )
        } else Color.rgb(Color.red(fill), Color.green(fill), Color.blue(fill))

        val top = Color.argb((a * .82f).toInt(), Color.red(source), Color.green(source), Color.blue(source))
        val middle = Color.argb(a, Color.red(source), Color.green(source), Color.blue(source))
        val bottom = Color.argb((a * .70f).toInt(), Color.red(source), Color.green(source), Color.blue(source))

        canvas.save()
        canvas.clipPath(path)

        // Main frosted material with a gentle vertical color shift.
        basePaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(top, middle, bottom), floatArrayOf(0f, .52f, 1f), Shader.TileMode.CLAMP
        )
        applyPaint(basePaint)
        canvas.drawRect(rect, basePaint)
        basePaint.shader = null

        // Soft colored light that makes the glass respond to the app theme.
        val accentGlow = Color.argb(42, Color.red(accent), Color.green(accent), Color.blue(accent))
        glowPaint.shader = RadialGradient(
            rect.left + rect.width() * .18f, rect.top + rect.height() * .04f,
            rect.width() * .92f,
            intArrayOf(accentGlow, Color.TRANSPARENT),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP
        )
        applyPaint(glowPaint)
        canvas.drawRect(rect, glowPaint)
        glowPaint.shader = null

        // Broad specular reflection across the upper glass plane.
        shinePaint.shader = LinearGradient(
            rect.left, rect.top, rect.left, rect.top + rect.height() * .72f,
            intArrayOf(
                Color.argb(76, 255, 255, 255),
                Color.argb(22, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ),
            floatArrayOf(0f, .16f, 1f), Shader.TileMode.CLAMP
        )
        applyPaint(shinePaint)
        canvas.drawRect(rect, shinePaint)
        shinePaint.shader = null

        // Fine refractive light bands near the curved upper edge.
        val bandHeight = (rect.height() * .12f).coerceAtLeast(2f)
        refractionPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.top + bandHeight,
            intArrayOf(
                Color.argb(54, 255, 255, 255),
                Color.argb(12, 255, 255, 255),
                Color.argb(0, 255, 255, 255)
            ), null, Shader.TileMode.CLAMP
        )
        applyPaint(refractionPaint)
        canvas.drawRoundRect(rect.left + 1f, rect.top + 1f, rect.right - 1f,
            rect.top + bandHeight, r, r, refractionPaint)
        refractionPaint.shader = null

        // A faint cool reflection along the lower edge adds material depth.
        refractionPaint.shader = LinearGradient(
            rect.left, rect.bottom - bandHeight * 1.8f, rect.right, rect.bottom,
            intArrayOf(Color.TRANSPARENT, Color.argb(24, 210, 242, 255)),
            null, Shader.TileMode.CLAMP
        )
        applyPaint(refractionPaint)
        canvas.drawRect(rect.left, rect.bottom - bandHeight * 1.8f, rect.right, rect.bottom, refractionPaint)
        refractionPaint.shader = null
        canvas.restore()

        // Bright outer rim and a restrained inner edge highlight.
        rimPaint.shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(
                Color.argb(220, 255, 255, 255),
                Color.argb(82, 226, 244, 255),
                Color.argb(132, 255, 255, 255),
                Color.argb(64, 190, 218, 255)
            ), null, Shader.TileMode.CLAMP
        )
        rimPaint.strokeWidth = 1.15f
        rimPaint.alpha = drawableAlpha
        rimPaint.colorFilter = colorFilter
        canvas.drawRoundRect(rect.left + .6f, rect.top + .6f, rect.right - .6f,
            rect.bottom - .6f, r, r, rimPaint)
        rimPaint.shader = null

        innerPaint.color = Color.argb(32, 255, 255, 255)
        innerPaint.strokeWidth = 1f
        innerPaint.alpha = drawableAlpha
        innerPaint.colorFilter = colorFilter
        canvas.drawRoundRect(rect.left + 1.8f, rect.top + 1.8f, rect.right - 1.8f,
            rect.bottom - 1.8f, maxOf(0f, r - 1.2f), maxOf(0f, r - 1.2f), innerPaint)
    }

    private fun applyPaint(paint: Paint) {
        paint.alpha = drawableAlpha
        paint.colorFilter = colorFilter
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
