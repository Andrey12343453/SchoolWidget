package com.schoolwidget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SweepGradient
import android.view.MotionEvent
import android.view.View
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

class ColorWheelView(context: Context, initialColor: Int) : View(context) {
    var selectedColor: Int = initialColor
        private set
    var hasUserSelection: Boolean = false
        private set
    var onColorChanged: ((Int) -> Unit)? = null

    private val wheelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 5f * resources.displayMetrics.density
        color = Color.WHITE
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 9f * resources.displayMetrics.density
        color = 0x66000000
    }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = initialColor }

    private var cx = 0f
    private var cy = 0f
    private var radius = 0f
    private var hue = run {
        val hsv = FloatArray(3)
        Color.colorToHSV(initialColor, hsv)
        hsv[0]
    }
    private var draggingSelector = false

    init {
        isClickable = true
        isFocusable = true
        contentDescription = "Круговой выбор цвета"
    }

    fun setSelectedColorFromOutside(color: Int) {
        selectedColor = color
        val hsv = FloatArray(3)
        Color.colorToHSV(color, hsv)
        hue = hsv[0]
        hasUserSelection = true
        centerPaint.color = color
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        cx = width / 2f
        cy = height / 2f
        radius = min(width, height) * 0.39f
        if (radius <= 0f) return

        val colors = intArrayOf(
            Color.RED, Color.MAGENTA, Color.BLUE,
            Color.CYAN, Color.GREEN, Color.YELLOW, Color.RED
        )
        wheelPaint.shader = SweepGradient(cx, cy, colors, null)
        canvas.drawCircle(cx, cy, radius, wheelPaint)
        wheelPaint.shader = null

        wheelPaint.color = 0xFF171720.toInt()
        canvas.drawCircle(cx, cy, radius * 0.57f, wheelPaint)

        centerPaint.color = selectedColor
        canvas.drawCircle(cx, cy, radius * 0.43f, centerPaint)

        // SweepGradient runs clockwise from red; HSV hue runs in the opposite direction.
        val angle = Math.toRadians(-hue.toDouble())
        val sx = cx + cos(angle).toFloat() * radius * 0.82f
        val sy = cy + sin(angle).toFloat() * radius * 0.82f
        val marker = 14f * resources.displayMetrics.density
        canvas.drawCircle(sx, sy, marker, shadowPaint)
        canvas.drawCircle(sx, sy, marker, selectorPaint)
    }

    private fun updateHueFromTouch(x: Float, y: Float) {
        val dx = x - cx
        val dy = y - cy
        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
        hue = ((360.0 - angle) % 360.0).toFloat()
        selectedColor = Color.HSVToColor(floatArrayOf(hue, 0.82f, 0.95f))
        hasUserSelection = true
        centerPaint.color = selectedColor
        onColorChanged?.invoke(selectedColor)
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val dx = event.x - cx
        val dy = event.y - cy
        val distance = sqrt(dx * dx + dy * dy)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Start only on the visible color ring, not on the surrounding settings area.
                if (distance < radius * 0.55f || distance > radius * 1.12f) {
                    draggingSelector = false
                    return false
                }
                draggingSelector = true
                parent?.requestDisallowInterceptTouchEvent(true)
                updateHueFromTouch(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (!draggingSelector) return false
                updateHueFromTouch(event.x, event.y)
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!draggingSelector) return false
                draggingSelector = false
                parent?.requestDisallowInterceptTouchEvent(false)
                performClick()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                draggingSelector = false
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return draggingSelector
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
