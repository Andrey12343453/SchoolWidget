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
class ColorWheelView(context: Context, initialColor: Int) : View(context) {
    var selectedColor: Int = initialColor
        private set
    var hasUserSelection: Boolean = false
        private set
    var onColorChanged: ((Int) -> Unit)? = null
    private val wheelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val selectorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f * resources.displayMetrics.density; color = Color.WHITE }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f * resources.displayMetrics.density; color = 0x66000000 }
    private val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = initialColor }
    private var cx = 0f
    private var cy = 0f
    private var radius = 0f
    private var hue = run { val hsv = FloatArray(3); Color.colorToHSV(initialColor, hsv); hsv[0] }
    init { isClickable = true; contentDescription = "Круговой выбор цвета" }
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
        super.onDraw(canvas); cx = width / 2f; cy = height / 2f; radius = min(width, height) * 0.39f
        if (radius <= 0f) return
        val colors = intArrayOf(Color.RED, Color.MAGENTA, Color.BLUE, Color.CYAN, Color.GREEN, Color.YELLOW, Color.RED)
        wheelPaint.shader = SweepGradient(cx, cy, colors, null); canvas.drawCircle(cx, cy, radius, wheelPaint); wheelPaint.shader = null
        wheelPaint.color = 0xFF171720.toInt(); canvas.drawCircle(cx, cy, radius * 0.57f, wheelPaint)
        centerPaint.color = selectedColor; canvas.drawCircle(cx, cy, radius * 0.43f, centerPaint)
        val angle = Math.toRadians((hue - 90f).toDouble()); val sx = cx + cos(angle).toFloat() * radius * 0.82f; val sy = cy + sin(angle).toFloat() * radius * 0.82f
        val marker = 14f * resources.displayMetrics.density; canvas.drawCircle(sx, sy, marker, shadowPaint); canvas.drawCircle(sx, sy, marker, selectorPaint)
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                val dx = event.x - cx; val dy = event.y - cy
                if (kotlin.math.sqrt(dx * dx + dy * dy) < radius * 0.58f) return true
                hue = ((Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) + 90.0 + 360.0) % 360.0).toFloat()
                selectedColor = Color.HSVToColor(floatArrayOf(hue, 0.82f, 0.95f)); hasUserSelection = true; centerPaint.color = selectedColor
                onColorChanged?.invoke(selectedColor); invalidate(); return true
            }
            MotionEvent.ACTION_UP -> { performClick(); return true }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}