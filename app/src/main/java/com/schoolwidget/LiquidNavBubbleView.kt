package com.schoolwidget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * One persistent glass lens for the bottom navigation.
 *
 * The same View travels from the previously selected tab to the new one.
 * It stretches along the travel direction and carries a moving specular
 * reflection, so the lens does not appear/disappear on every tab switch.
 */
class LiquidNavBubbleView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val shinePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.15f * density
    }
    private val clipPath = Path()
    private val rect = RectF()
    private var shinePosition = 0.35f
    private var styleAccent = 0xFF9B83FF.toInt()
    private var animator: ValueAnimator? = null

    init {
        applyGlassStyle(styleAccent, 42, true)
        elevation = 2f * density
        setLayerType(LAYER_TYPE_HARDWARE, null)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyGlassStyle(accent: Int, opacity: Int, enabled: Boolean) {
        styleAccent = accent
        val a = opacity.coerceIn(15, 85)
        val light = blend(accent, android.graphics.Color.WHITE, 0.34f)
        background = if (enabled) {
            LiquidGlassDrawable(
                android.graphics.Color.argb(88, android.graphics.Color.red(light), android.graphics.Color.green(light), android.graphics.Color.blue(light)),
                32f * density,
                a,
                accent,
                false
            )
        } else {
            android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.argb(238, android.graphics.Color.red(light), android.graphics.Color.green(light), android.graphics.Color.blue(light)))
                cornerRadius = 32f * density
            }
        }
        invalidate()
    }

    private fun blend(from: Int, to: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        return android.graphics.Color.rgb(
            (android.graphics.Color.red(from) + (android.graphics.Color.red(to) - android.graphics.Color.red(from)) * t).toInt(),
            (android.graphics.Color.green(from) + (android.graphics.Color.green(to) - android.graphics.Color.green(from)) * t).toInt(),
            (android.graphics.Color.blue(from) + (android.graphics.Color.blue(to) - android.graphics.Color.blue(from)) * t).toInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0) return

        val w = width.toFloat()
        val h = height.toFloat()
        val radius = min(h * 0.5f, 32f * density)
        rect.set(0f, 0f, w, h)
        clipPath.reset()
        clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW)

        canvas.save()
        canvas.clipPath(clipPath)

        // A broad moving reflection gives the glass surface a living highlight.
        val lightX = w * (0.12f + 0.76f * shinePosition.coerceIn(0f, 1f))
        shinePaint.shader = RadialGradient(
            lightX,
            h * 0.12f,
            maxOf(w * 0.72f, h * 1.15f),
            intArrayOf(
                0xC8FFFFFF.toInt(),
                0x55FFFFFF.toInt(),
                0x00FFFFFF
            ),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(rect, shinePaint)
        shinePaint.shader = null

        // Fine upper reflection and a soft lower edge glint.
        shinePaint.shader = android.graphics.LinearGradient(
            0f, 0f, w, h * 0.48f,
            intArrayOf(
                0x98FFFFFF.toInt(),
                0x32FFFFFF,
                0x00FFFFFF
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            1f * density,
            1f * density,
            w - 1f * density,
            h * 0.42f,
            radius,
            radius,
            shinePaint
        )
        shinePaint.shader = null

        rimPaint.shader = android.graphics.LinearGradient(
            0f, 0f, w, h,
            intArrayOf(
                0xDFFFFFFF.toInt(),
                0x45E8F7FF,
                0xA0FFFFFF.toInt(),
                0x38CDEAFF
            ),
            null,
            Shader.TileMode.CLAMP
        )
        canvas.drawRoundRect(
            0.7f * density,
            0.7f * density,
            w - 0.7f * density,
            h - 0.7f * density,
            radius,
            radius,
            rimPaint
        )
        rimPaint.shader = null
        canvas.restore()
    }

    /**
     * Animate this exact view from its current translated position.
     * If another tab is tapped mid-flight, the next movement starts where
     * the previous one currently is instead of creating a second bubble.
     */
    fun moveTo(
        targetX: Float,
        animated: Boolean,
        onFinished: (() -> Unit)? = null,
        onPositionChanged: ((left: Float, scaleX: Float) -> Unit)? = null
    ) {
        // Read the current position before cancelling so rapid taps continue
        // from the bubble's visible location instead of jumping to an old tab.
        val startX = translationX
        animator?.cancel()
        animator = null

        val distance = targetX - startX
        if (!animated || abs(distance) < 1f || width == 0) {
            translationX = targetX.coerceIn(0f, maxOf(0f, parentWidth() - width))
            scaleX = 1f
            scaleY = 1f
            shinePosition = 0.62f
            invalidate()
            onPositionChanged?.invoke(translationX, scaleX)
            onFinished?.invoke()
            return
        }

        // A centered pivot lets the lens stretch symmetrically. Its translated
        // bounds are clamped on every frame, so Monday/Sunday cannot be clipped.
        pivotX = width * 0.5f
        val duration = (430L + abs(distance).toLong() * 0.34f)
            .toLong()
            .coerceIn(430L, 720L)
        val overshoot = OvershootInterpolator(0.42f)

        var cancelled = false
        val nextAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            this.duration = duration
            addUpdateListener { animation ->
                val t = animation.animatedValue as Float
                val travel = overshoot.getInterpolation(t)

                // Stretch in the direction of travel, then gently contract.
                val pulse = sin(PI * t).toFloat().coerceAtLeast(0f)
                val nextScaleX = 1f + 0.40f * pulse
                scaleX = nextScaleX
                scaleY = 1f - 0.105f * pulse

                val halfGrowth = width * (nextScaleX - 1f) * 0.5f
                val minX = halfGrowth
                val maxX = (parentWidth() - width - halfGrowth).coerceAtLeast(minX)
                val rawX = startX + distance * travel
                translationX = rawX.coerceIn(minX, maxX)

                shinePosition = if (distance >= 0f) t else 1f - t
                invalidate()
                // Let the day labels and their individual glass discs react
                // to the lens's real position instead of switching at the end.
                onPositionChanged?.invoke(translationX, scaleX)
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!cancelled) {
                        translationX = targetX.coerceIn(0f, maxOf(0f, parentWidth() - width))
                        scaleX = 1f
                        scaleY = 1f
                        shinePosition = 0.62f
                        invalidate()
                        onPositionChanged?.invoke(translationX, scaleX)
                        onFinished?.invoke()
                    }
                    if (animator === this@apply) animator = null
                }
            })
        }
        animator = nextAnimator
        nextAnimator.start()
    }

    private fun parentWidth(): Float =
        (parent as? View)?.width?.toFloat() ?: width.toFloat()

    override fun onDetachedFromWindow() {
        animator?.cancel()
        animator = null
        super.onDetachedFromWindow()
    }
}
