package com.schoolwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver

/**
 * Low-resolution live snapshot of the content directly behind the navigation
 * glass. The captured strip is blurred before the tinted glass material is
 * drawn above it, so text and cards refract instead of being hidden by a flat
 * opaque plate. On pre-Android 12 devices the translucent material remains.
 */
class GlassBackdropBlurView(
    context: android.content.Context,
    private val source: View,
    private val overlapHeightPx: Float
) : View(context) {
    private val density = resources.displayMetrics.density
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var snapshot: Bitmap? = null
    private var lastCaptureAt = 0L
    private var preDrawObserver: ViewTreeObserver? = null
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        val now = SystemClock.uptimeMillis()
        if (now - lastCaptureAt > 110L) invalidate()
        true
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        if (Build.VERSION.SDK_INT >= 31) {
            blurPaint.setRenderEffect(
                RenderEffect.createBlurEffect(12f * density, 12f * density, Shader.TileMode.CLAMP)
            )
        }
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        preDrawObserver = source.viewTreeObserver
        if (preDrawObserver?.isAlive == true) preDrawObserver?.addOnPreDrawListener(preDrawListener)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0 || height <= 0 || !source.isLaidOut || !source.isAttachedToWindow) return
        val now = SystemClock.uptimeMillis()
        if (snapshot == null || now - lastCaptureAt > 105L) captureSnapshot()
        val bitmap = snapshot ?: return
        val visibleHeight = minOf(height.toFloat(), overlapHeightPx).coerceAtLeast(0f)
        if (visibleHeight > 0f) {
            canvas.save()
            canvas.clipRect(0f, 0f, width.toFloat(), visibleHeight)
            canvas.drawBitmap(bitmap, null, android.graphics.RectF(0f, 0f, width.toFloat(), visibleHeight), blurPaint)
            canvas.restore()
        }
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

        val scale = 0.5f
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
        preDrawObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(preDrawListener)
        preDrawObserver = null
        snapshot?.recycle()
        snapshot = null
        super.onDetachedFromWindow()
    }
}
