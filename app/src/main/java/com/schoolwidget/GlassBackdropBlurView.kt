package com.schoolwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View

/**
 * Throttled low-resolution snapshot of the content under the floating glass.
 * The capture runs at a low rate so it does not compete with ScrollView
 * gestures or force a full content redraw on every frame.
 */
class GlassBackdropBlurView(
    context: android.content.Context,
    private val source: View,
    private val overlapHeightPx: Float
) : View(context) {
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var snapshot: Bitmap? = null
    private var lastCaptureAt = 0L
    private val refreshIntervalMs = 260L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_HARDWARE, null)
        if (Build.VERSION.SDK_INT >= 31) {
            setRenderEffect(
                RenderEffect.createBlurEffect(
                    10f * resources.displayMetrics.density,
                    10f * resources.displayMetrics.density,
                    Shader.TileMode.CLAMP
                )
            )
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastCaptureAt = 0L
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw || h != oldh) {
            snapshot?.recycle()
            snapshot = null
            lastCaptureAt = 0L
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || !source.isLaidOut || !source.isAttachedToWindow) return

        val now = SystemClock.uptimeMillis()
        if (snapshot == null || now - lastCaptureAt >= refreshIntervalMs) {
            captureSnapshot()
        }
        val bitmap = snapshot
        if (bitmap != null) {
            val visibleHeight = minOf(height.toFloat(), overlapHeightPx).coerceAtLeast(0f)
            if (visibleHeight > 0f) {
                canvas.save()
                canvas.clipRect(0f, 0f, width.toFloat(), visibleHeight)
                canvas.drawBitmap(
                    bitmap,
                    null,
                    android.graphics.RectF(0f, 0f, width.toFloat(), visibleHeight),
                    blurPaint
                )
                canvas.restore()
            }
        }

        // Refresh at ~4 fps, not every frame. ScrollView remains free to draw
        // and respond to touch at the display's normal refresh rate.
        if (isShown) postInvalidateDelayed(refreshIntervalMs)
    }

    private fun captureSnapshot() {
        val overlayLocation = IntArray(2)
        val sourceLocation = IntArray(2)
        getLocationOnScreen(overlayLocation)
        source.getLocationOnScreen(sourceLocation)
        val sourceTop = overlayLocation[1] - sourceLocation[1]
        val sourceLeft = overlayLocation[0] - sourceLocation[0]
        val overlap = minOf(overlapHeightPx.toInt(), source.height - sourceTop, height).coerceAtLeast(0)
        if (overlap <= 0 || source.width <= 0) return

        val scale = 0.42f
        val targetWidth = (width * scale).toInt().coerceAtLeast(1)
        val targetHeight = (overlap * scale).toInt().coerceAtLeast(1)
        val old = snapshot
        if (old == null || old.width != targetWidth || old.height != targetHeight || old.isRecycled) {
            snapshot = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
            old?.recycle()
        }
        val bitmap = snapshot ?: return
        val captureCanvas = Canvas(bitmap)
        captureCanvas.drawColor(android.graphics.Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
        captureCanvas.save()
        captureCanvas.scale(scale, scale)
        captureCanvas.translate(-sourceLeft.toFloat(), -sourceTop.toFloat())
        source.draw(captureCanvas)
        captureCanvas.restore()
        lastCaptureAt = SystemClock.uptimeMillis()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(null)
        snapshot?.recycle()
        snapshot = null
        super.onDetachedFromWindow()
    }
}
