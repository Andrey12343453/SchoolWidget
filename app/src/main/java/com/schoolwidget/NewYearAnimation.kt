package com.schoolwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Creates a lightweight 60-frame New Year animation for RemoteViews.
 *
 * Frames are deliberately small RGB_565 bitmaps: all 60 frames fit into a
 * bounded AppWidget RemoteViews payload. The launcher flips them locally
 * at 16 ms intervals, without sending 60 updates through AppWidgetManager.
 */
object NewYearAnimation {
    const val FRAME_COUNT = 60
    const val FLIP_INTERVAL_MS = 16

    private const val WIDTH = 112
    private const val HEIGHT = 63

    @Volatile
    private var cachedFrames: List<Bitmap>? = null

    @Synchronized
    fun frames(): List<Bitmap> {
        cachedFrames?.let { return it }
        return List(FRAME_COUNT) { index -> renderFrame(index) }.also {
            cachedFrames = it
        }
    }

    fun finalFrame(): Bitmap = frames().last()

    private fun renderFrame(index: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.RGB_565)
        val canvas = Canvas(bitmap)
        val progress = index.toFloat() / (FRAME_COUNT - 1).coerceAtLeast(1)

        drawSky(canvas, progress)
        drawStars(canvas, index)
        drawMountains(canvas)
        drawSnow(canvas, index)
        drawLettering(canvas, progress)
        drawAirplane(canvas, progress)
        drawBottomCaption(canvas)
        return bitmap
    }

    private fun drawSky(canvas: Canvas, progress: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(),
                intArrayOf(
                    Color.rgb(9, 20, 65),
                    Color.rgb(29, 39, 111),
                    Color.rgb(65, 42, 133)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), paint)

        val glowAlpha = (24 + progress * 18).toInt().coerceIn(0, 48)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(glowAlpha, 116, 190, 255)
            setShadowLayer(18f, 0f, 0f, Color.rgb(87, 152, 255))
        }
        canvas.drawCircle(56f, 28f, 24f, glow)
    }

    private fun drawStars(canvas: Canvas, frame: Int) {
        val points = arrayOf(
            7f to 9f, 18f to 17f, 31f to 6f, 46f to 12f,
            64f to 7f, 80f to 15f, 101f to 7f, 94f to 28f,
            12f to 31f, 27f to 25f, 75f to 31f, 105f to 43f
        )
        points.forEachIndexed { index, point ->
            val shimmer = (0.45f + 0.45f * sin((frame * 0.17f) + index)).coerceIn(0.12f, 1f)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb((shimmer * 230).toInt(), 232, 247, 255)
                setShadowLayer(3f, 0f, 0f, Color.WHITE)
            }
            val radius = if (index % 3 == 0) 1.15f else 0.65f
            canvas.drawCircle(point.first, point.second, radius, paint)
        }
    }

    private fun drawMountains(canvas: Canvas) {
        val back = Path().apply {
            moveTo(0f, 48f)
            lineTo(16f, 37f)
            lineTo(27f, 44f)
            lineTo(43f, 32f)
            lineTo(58f, 45f)
            lineTo(75f, 35f)
            lineTo(91f, 45f)
            lineTo(104f, 37f)
            lineTo(112f, 43f)
            lineTo(112f, 63f)
            lineTo(0f, 63f)
            close()
        }
        canvas.drawPath(back, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(27, 45, 99) })

        val front = Path().apply {
            moveTo(0f, 56f)
            lineTo(22f, 46f)
            lineTo(35f, 53f)
            lineTo(55f, 43f)
            lineTo(75f, 55f)
            lineTo(93f, 46f)
            lineTo(112f, 54f)
            lineTo(112f, 63f)
            lineTo(0f, 63f)
            close()
        }
        canvas.drawPath(front, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(14, 29, 76) })

        val snowLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, 205, 235, 255)
            style = Paint.Style.STROKE
            strokeWidth = 0.7f
        }
        canvas.drawLine(18f, 47f, 22f, 46f, snowLine)
        canvas.drawLine(43f, 33f, 48f, 37f, snowLine)
        canvas.drawLine(75f, 36f, 80f, 39f, snowLine)
    }

    private fun drawSnow(canvas: Canvas, frame: Int) {
        for (i in 0 until 22) {
            val x = ((i * 29f + frame * (0.85f + (i % 3) * 0.23f)) % (WIDTH + 8f)) - 4f
            val y = ((i * 17f + frame * (0.55f + (i % 4) * 0.12f)) % (HEIGHT + 8f)) - 4f
            val radius = if (i % 5 == 0) 1.1f else 0.55f
            val alpha = if (i % 4 == 0) 225 else 145
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(alpha, 220, 244, 255)
                setShadowLayer(2f, 0f, 0f, Color.rgb(176, 224, 255))
            }
            canvas.drawCircle(x, y, radius, paint)
        }
    }

    private fun drawLettering(canvas: Canvas, progress: Float) {
        val typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        val metricsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = 31f
        }
        val year = "2027"
        val totalWidth = metricsPaint.measureText(year)
        var x = (WIDTH - totalWidth) / 2f
        val baseline = 38.5f

        for (digitIndex in year.indices) {
            val digit = year[digitIndex].toString()
            val digitWidth = metricsPaint.measureText(digit)
            val localProgress = (progress * year.length - digitIndex).coerceIn(0f, 1f)
            val path = Path()
            metricsPaint.getTextPath(digit, 0, digit.length, x, baseline, path)

            if (localProgress > 0f) {
                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.rgb(106, 207, 255)
                    style = Paint.Style.STROKE
                    strokeWidth = 2.3f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    setShadowLayer(5f, 0f, 0f, Color.rgb(94, 186, 255))
                }
                val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.WHITE
                    style = Paint.Style.STROKE
                    strokeWidth = 0.9f
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                drawPartialPath(canvas, path, localProgress, glowPaint)
                drawPartialPath(canvas, path, localProgress, corePaint)
            }

            if (localProgress >= 0.995f) {
                val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(235, 247, 252, 255)
                    this.typeface = typeface
                    textSize = 31f
                    setShadowLayer(4f, 0f, 0f, Color.rgb(122, 200, 255))
                }
                canvas.drawText(digit, x, baseline, fill)
            }
            x += digitWidth
        }
    }

    private fun drawPartialPath(
        canvas: Canvas,
        path: Path,
        progress: Float,
        paint: Paint
    ) {
        val measure = PathMeasure(path, false)
        var totalLength = 0f
        do {
            totalLength += measure.length
        } while (measure.nextContour())
        if (totalLength <= 0f) return

        var remaining = totalLength * progress.coerceIn(0f, 1f)
        val contour = PathMeasure(path, false)
        do {
            val length = contour.length
            if (remaining > 0f && length > 0f) {
                val segment = Path()
                contour.getSegment(0f, min(remaining, length), segment, true)
                canvas.drawPath(segment, paint)
                remaining -= length
            }
        } while (remaining > 0f && contour.nextContour())
    }

    private data class Position(val x: Float, val y: Float, val angle: Float)

    private fun positionOnPath(path: Path, progress: Float): Position? {
        val measure = PathMeasure(path, false)
        val length = measure.length
        if (length <= 0f) return null
        val distance = (length * progress.coerceIn(0f, 1f)).coerceIn(0f, length)
        val position = FloatArray(2)
        val tangent = FloatArray(2)
        if (!measure.getPosTan(distance, position, tangent)) return null
        val angle = Math.toDegrees(kotlin.math.atan2(tangent[1], tangent[0]).toDouble()).toFloat()
        return Position(position[0], position[1], angle)
    }

    private fun drawAirplane(canvas: Canvas, progress: Float) {
        val year = "2027"
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            textSize = 31f
        }
        val totalWidth = paint.measureText(year)
        var x = (WIDTH - totalWidth) / 2f
        val baseline = 38.5f
        var position: Position? = null

        for (digitIndex in year.indices) {
            val digit = year[digitIndex].toString()
            val path = Path()
            paint.getTextPath(digit, 0, digit.length, x, baseline, path)
            val localProgress = (progress * year.length - digitIndex).coerceIn(0f, 1f)
            if (localProgress > 0f && localProgress < 1f) {
                position = positionOnPath(path, localProgress)
                break
            }
            if (localProgress >= 1f) position = positionOnPath(path, 1f)
            x += paint.measureText(digit)
        }

        if (progress >= 0.94f) {
            val exit = Path().apply {
                moveTo(91f, 28f)
                cubicTo(98f, 23f, 105f, 18f, 110f, 8f)
            }
            position = positionOnPath(exit, ((progress - 0.94f) / 0.06f).coerceIn(0f, 1f))
        }

        val p = position ?: return
        val plane = Path().apply {
            moveTo(0f, -5.8f)
            lineTo(-1.25f, -0.5f)
            lineTo(-5.4f, 3.8f)
            lineTo(-5.1f, 5f)
            lineTo(-0.9f, 3.3f)
            lineTo(0f, 6.2f)
            lineTo(0.9f, 3.3f)
            lineTo(5.1f, 5f)
            lineTo(5.4f, 3.8f)
            lineTo(1.25f, -0.5f)
            close()
        }

        canvas.save()
        canvas.translate(p.x, p.y)
        canvas.rotate(p.angle + 90f)
        canvas.drawPath(plane, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(5f, 0f, 0f, Color.rgb(126, 212, 255))
        })
        canvas.restore()

        val sparkle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(4f, 0f, 0f, Color.WHITE)
        }
        canvas.drawCircle(p.x, p.y, 1.25f, sparkle)
    }

    private fun drawBottomCaption(canvas: Canvas) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(236, 248, 255)
            textSize = 5.2f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            letterSpacing = 0.16f
        }
        val text = "С НОВЫМ ГОДОМ!"
        canvas.drawText(text, (WIDTH - paint.measureText(text)) / 2f, 59f, paint)
    }
}
