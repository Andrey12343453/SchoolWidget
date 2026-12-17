package com.schoolwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.view.View

/**
 * Subtle backdrop blur restricted to the rounded bottom navigation surface.
 * Blurring the View itself caused visible rectangular bands at its edges.
 */
class GlassBackdropBlurView(
    context: android.content.Context,
    private val source: View,
    private val overlapHeightPx: Float
) : View(context) {
    private val density = resources.displayMetrics.density
    private val cornerRadius = 34f * density
    private val blurPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private val clipPath = Path()
    private var snapshot: Bitmap? = null
    private var lastCaptureAt = 0L
    // Refresh at display-frame cadence. The previous 140 ms interval was
    // only ~7 FPS, so moving text appeared as a sequence of stale snapshots.
    private val refreshIntervalMs = 16L

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_HARDWARE, null)
        // The source is captured at reduced resolution and enlarged with
        // filtered sampling, producing a subtle blur without platform-only APIs.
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
        if (snapshot == null || now - lastCaptureAt >= refreshIntervalMs) captureSnapshot()

        val bitmap = snapshot
        if (bitmap != null) {
            val visibleHeight = minOf(height.toFloat(), overlapHeightPx).coerceAtLeast(0f)
            if (visibleHeight > 0f) {
                destination.set(0f, 0f, width.toFloat(), visibleHeight)
                val save = canvas.save()
                // Rounded clipping eliminates the hard top/bottom blur stripes.
                clipPath.reset()
                clipPath.addRoundRect(destination, cornerRadius, cornerRadius, Path.Direction.CW)
                canvas.clipPath(clipPath)
                canvas.drawBitmap(bitmap, null, destination, blurPaint)
                canvas.restoreToCount(save)
            }
        }
        if (isShown) postInvalidateOnAnimation()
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

        // Stronger downsampling creates a visible, soft blur of the page
        // content passing behind the glass, while retaining 60 FPS refresh.
        val scale = 0.34f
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
        // pageHost can temporarily contain a fading transition snapshot
        // above the actual page. Sample only the real page so its old snapshot
        // is not blurred a second time and duplicated in the glass.
        val page = (source as? android.view.ViewGroup)?.getChildAt(0)
        if (page != null) page.draw(captureCanvas) else source.draw(captureCanvas)
        captureCanvas.restore()
        lastCaptureAt = SystemClock.uptimeMillis()
    }

    override fun onDetachedFromWindow() {
        snapshot?.recycle()
        snapshot = null
        super.onDetachedFromWindow()
    }
}
