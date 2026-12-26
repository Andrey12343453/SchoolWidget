package com.schoolwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache

/**
 * Native high-resolution renderer for the School Pets characters.
 * Each animal is built from shaded 3D-style forms, soft shadows and specular highlights.
 * This keeps the same character artwork on the settings screen and on RemoteViews widgets.
 */
object Pet3DRenderer {
    private const val DESIGN_SIZE = 400f

    private val cache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    fun render(petId: String, frame: Int = 1, sizePx: Int = 360): Bitmap {
        val safeSize = sizePx.coerceIn(96, 720)
        val frameIndex = ((frame % 3) + 3) % 3
        val key = "$petId-$frameIndex-$safeSize"
        synchronized(cache) {
            cache.get(key)?.let { return it }
            val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(safeSize / DESIGN_SIZE, safeSize / DESIGN_SIZE)
            val bob = when (frameIndex) {
                0 -> -2.5f
                2 -> 2.5f
                else -> 0f
            }
            canvas.translate(0f, bob)
            canvas.drawOval(RectF(88f, 355f, 312f, 391f), Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0x30000000
                setShadowLayer(16f, 0f, 3f, 0x33000000)
            })

            when (petId) {
                "dog" -> drawDog(canvas, frameIndex)
                "fox" -> drawFox(canvas, frameIndex)
                "penguin" -> drawPenguin(canvas, frameIndex)
                else -> drawCat(canvas, frameIndex)
            }
            cache.put(key, bitmap)
            return bitmap
        }
    }

    private fun radial(
        cx: Float,
        cy: Float,
        radius: Float,
        light: Int,
        middle: Int,
        dark: Int,
        shadow: Boolean = true
    ): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(light, middle, dark),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP
        )
        if (shadow) setShadowLayer(7f, 0f, 5f, 0x44000000)
    }

    private fun oval(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        light: Int,
        middle: Int,
        dark: Int,
        shadow: Boolean = true
    ) {
        canvas.drawOval(
            RectF(left, top, right, bottom),
            radial((left + right) / 2f - (right - left) * 0.18f,
                (top + bottom) / 2f - (bottom - top) * 0.22f,
                (right - left) * 0.76f, light, middle, dark, shadow)
        )
    }

    private fun path(
        canvas: Canvas,
        shape: Path,
        cx: Float,
        cy: Float,
        radius: Float,
        light: Int,
        middle: Int,
        dark: Int
    ) {
        canvas.drawPath(shape, radial(cx, cy, radius, light, middle, dark))
    }

    private fun stroke(
        canvas: Canvas,
        shape: Path,
        start: Int,
        end: Int,
        width: Float,
        gloss: Boolean = false
    ) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = width
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            shader = LinearGradient(120f, 190f, 340f, 340f, start, end, Shader.TileMode.CLAMP)
            setShadowLayer(5f, 0f, 4f, 0x55000000)
        }
        canvas.drawPath(shape, paint)
        if (gloss) {
            val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width * 0.2f
                strokeCap = Paint.Cap.ROUND
                color = 0x66FFFFFF
            }
            canvas.drawPath(shape, highlight)
        }
    }

    private fun triangle(aX: Float, aY: Float, bX: Float, bY: Float, cX: Float, cY: Float): Path =
        Path().apply {
            moveTo(aX, aY)
            lineTo(bX, bY)
            lineTo(cX, cY)
            close()
        }

    private fun eye(canvas: Canvas, cx: Float, cy: Float, radius: Float, iris: Int = 0xFF34231D.toInt()) {
        oval(canvas, cx - radius, cy - radius * 1.25f, cx + radius, cy + radius * 1.25f,
            0xFF37251F.toInt(), iris, 0xFF100D0C.toInt(), false)
        oval(canvas, cx - radius * 0.54f, cy - radius * 0.62f, cx + radius * 0.54f, cy + radius * 0.8f,
            0xFF221915.toInt(), 0xFF090909.toInt(), 0xFF020202.toInt(), false)
        oval(canvas, cx - radius * 0.48f, cy - radius * 0.86f,
            cx - radius * 0.08f, cy - radius * 0.42f, Color.WHITE, 0xFFF6F9FF.toInt(), 0xFFBBC7D6.toInt(), false)
        oval(canvas, cx + radius * 0.27f, cy + radius * 0.25f,
            cx + radius * 0.44f, cy + radius * 0.48f, 0xFFEAF7FF.toInt(), 0xFFB7C7D8.toInt(),
            0xFF75869A.toInt(), false)
    }

    private fun mouth(canvas: Canvas, cx: Float, cy: Float, scale: Float = 1f) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF53302B.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 3.2f * scale
            strokeCap = Paint.Cap.ROUND
        }
        val smile = Path().apply {
            moveTo(cx, cy)
            cubicTo(cx - 10f * scale, cy + 10f * scale, cx - 18f * scale, cy + 7f * scale, cx - 22f * scale, cy + 2f * scale)
            moveTo(cx, cy)
            cubicTo(cx + 10f * scale, cy + 10f * scale, cx + 18f * scale, cy + 7f * scale, cx + 22f * scale, cy + 2f * scale)
        }
        canvas.drawPath(smile, paint)
    }

    private fun gloss(canvas: Canvas, rect: RectF, alpha: Int = 75) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right * 0.8f, rect.bottom,
                intArrayOf(Color.argb(alpha, 255, 255, 255), 0x00FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawOval(rect, paint)
    }

    private fun drawCat(canvas: Canvas, frame: Int) {
        val tail = Path().apply {
            moveTo(257f, 292f)
            cubicTo(334f, 318f, 360f, 256f, 324f, 220f)
            cubicTo(305f, 201f, 285f, 215f, 298f, 235f)
        }
        stroke(canvas, tail, 0xFFFFC77A.toInt(), 0xFFB95B27.toInt(), 27f, true)
        val body = if (frame == 0) 0f else if (frame == 2) 1.5f else 0f
        oval(canvas, 126f, 221f + body, 274f, 367f + body,
            0xFFFFD18B.toInt(), 0xFFF39A43.toInt(), 0xFFB95A23.toInt())
        oval(canvas, 162f, 257f + body, 238f, 351f + body,
            0xFFFFF3DB.toInt(), 0xFFEAD5B5.toInt(), 0xFFB58B68.toInt())
        oval(canvas, 123f, 324f, 190f, 375f, 0xFFFFDDAA.toInt(), 0xFFF4AE61.toInt(), 0xFFC36C32.toInt())
        oval(canvas, 210f, 324f, 277f, 375f, 0xFFFFDDAA.toInt(), 0xFFF4AE61.toInt(), 0xFFC36C32.toInt())

        path(canvas, triangle(117f, 135f, 124f, 38f, 190f, 103f),
            145f, 85f, 75f, 0xFFFFD38C.toInt(), 0xFFE98B37.toInt(), 0xFFAD4C21.toInt())
        path(canvas, triangle(210f, 103f, 277f, 38f, 284f, 135f),
            256f, 85f, 75f, 0xFFFFD38C.toInt(), 0xFFE98B37.toInt(), 0xFFAD4C21.toInt())
        path(canvas, triangle(137f, 116f, 140f, 61f, 177f, 107f),
            151f, 91f, 48f, 0xFFFFB8A8.toInt(), 0xFFE87975.toInt(), 0xFFB84248.toInt())
        path(canvas, triangle(224f, 107f, 261f, 61f, 264f, 116f),
            249f, 91f, 48f, 0xFFFFB8A8.toInt(), 0xFFE87975.toInt(), 0xFFB84248.toInt())
        oval(canvas, 101f, 83f, 299f, 270f,
            0xFFFFD898.toInt(), 0xFFF5A24D.toInt(), 0xFFB85A27.toInt())
        oval(canvas, 116f, 102f, 190f, 174f, 0xFFFFE6B7.toInt(), 0xFFFFC778.toInt(), 0xFFE18C42.toInt(), false)
        oval(canvas, 216f, 102f, 284f, 175f, 0xFFFFE6B7.toInt(), 0xFFFFC778.toInt(), 0xFFE18C42.toInt(), false)
        oval(canvas, 125f, 176f, 200f, 260f,
            0xFFFFF8E9.toInt(), 0xFFF4E7D7.toInt(), 0xFFC4A78C.toInt())
        oval(canvas, 200f, 176f, 275f, 260f,
            0xFFFFF8E9.toInt(), 0xFFF4E7D7.toInt(), 0xFFC4A78C.toInt())
        oval(canvas, 143f, 142f, 180f, 190f, 0xFF9A5A34.toInt(), 0xFF65321F.toInt(), 0xFF371C17.toInt(), false)
        oval(canvas, 220f, 142f, 257f, 190f, 0xFF9A5A34.toInt(), 0xFF65321F.toInt(), 0xFF371C17.toInt(), false)
        eye(canvas, 162f, 165f, 14f, 0xFF76502A.toInt())
        eye(canvas, 238f, 165f, 14f, 0xFF76502A.toInt())
        path(canvas, triangle(190f, 210f, 210f, 210f, 200f, 224f),
            200f, 213f, 16f, 0xFFFFB8B8.toInt(), 0xFFE87983.toInt(), 0xFF9C3F53.toInt())
        mouth(canvas, 200f, 225f, 0.82f)
        val whisker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB68C70.toInt()
            strokeWidth = 2.2f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawLine(150f, 218f, 104f, 207f, whisker)
        canvas.drawLine(149f, 229f, 101f, 232f, whisker)
        canvas.drawLine(250f, 218f, 296f, 207f, whisker)
        canvas.drawLine(251f, 229f, 299f, 232f, whisker)
        gloss(canvas, RectF(130f, 94f, 203f, 147f), 68)
    }

    private fun drawDog(canvas: Canvas, frame: Int) {
        val tail = Path().apply {
            moveTo(270f, 276f)
            cubicTo(326f, 290f, 339f, 240f, 317f, 218f)
        }
        stroke(canvas, tail, 0xFFFFD99A.toInt(), 0xFFC77B3C.toInt(), 25f, true)
        oval(canvas, 116f, 220f, 285f, 368f,
            0xFFFFDAA2.toInt(), 0xFFEBA45A.toInt(), 0xFFAA5D32.toInt())
        oval(canvas, 161f, 257f, 241f, 355f,
            0xFFFFF5E5.toInt(), 0xFFF0E1CE.toInt(), 0xFFB99A7C.toInt())
        oval(canvas, 116f, 323f, 191f, 378f, 0xFFFFE6BD.toInt(), 0xFFEFB86E.toInt(), 0xFFAD6839.toInt())
        oval(canvas, 210f, 323f, 285f, 378f, 0xFFFFE6BD.toInt(), 0xFFEFB86E.toInt(), 0xFFAD6839.toInt())
        val wag = if (frame == 0) -7f else if (frame == 2) 7f else 0f
        canvas.save()
        canvas.rotate(wag, 200f, 190f)
        path(canvas, triangle(112f, 126f, 86f, 42f, 166f, 91f),
            116f, 82f, 70f, 0xFFFFD9A0.toInt(), 0xFFCD8045.toInt(), 0xFF874426.toInt())
        path(canvas, triangle(234f, 91f, 314f, 42f, 288f, 126f),
            284f, 82f, 70f, 0xFFFFD9A0.toInt(), 0xFFCD8045.toInt(), 0xFF874426.toInt())
        path(canvas, triangle(115f, 103f, 102f, 60f, 145f, 92f),
            119f, 86f, 38f, 0xFFFFB9AA.toInt(), 0xFFD66C65.toInt(), 0xFF9D4140.toInt())
        path(canvas, triangle(255f, 92f, 298f, 60f, 285f, 103f),
            279f, 86f, 38f, 0xFFFFB9AA.toInt(), 0xFFD66C65.toInt(), 0xFF9D4140.toInt())
        canvas.restore()
        oval(canvas, 101f, 76f, 299f, 272f,
            0xFFFFE0AB.toInt(), 0xFFE9A35D.toInt(), 0xFFA85F34.toInt())
        oval(canvas, 117f, 104f, 173f, 167f, 0xFFFFF0D8.toInt(), 0xFFE3B983.toInt(), 0xFFAD704A.toInt(), false)
        oval(canvas, 228f, 104f, 283f, 167f, 0xFFFFF0D8.toInt(), 0xFFE3B983.toInt(), 0xFFAD704A.toInt(), false)
        eye(canvas, 160f, 158f, 14f)
        eye(canvas, 240f, 158f, 14f)
        oval(canvas, 143f, 190f, 257f, 267f,
            0xFFFFF7E7.toInt(), 0xFFF1E4D0.toInt(), 0xFFBDA085.toInt())
        oval(canvas, 177f, 197f, 223f, 228f,
            0xFF56504D.toInt(), 0xFF272321.toInt(), 0xFF090909.toInt(), false)
        oval(canvas, 184f, 202f, 196f, 209f, 0xFFFFFFFF.toInt(), 0xFFDDE7F0.toInt(), 0xFF9AA9B8.toInt(), false)
        mouth(canvas, 200f, 230f, 0.9f)
        oval(canvas, 187f, 246f, 214f, 273f,
            0xFFFFA0A9.toInt(), 0xFFE66B79.toInt(), 0xFF9D334C.toInt(), false)
        gloss(canvas, RectF(126f, 92f, 199f, 140f), 75)
    }

    private fun drawFox(canvas: Canvas, frame: Int) {
        val tail = Path().apply {
            moveTo(250f, 293f)
            cubicTo(314f, 329f, 372f, 287f, 346f, 227f)
            cubicTo(336f, 204f, 311f, 199f, 298f, 214f)
            cubicTo(322f, 254f, 298f, 282f, 250f, 273f)
            close()
        }
        path(canvas, tail, 319f, 256f, 118f,
            0xFFFFC16C.toInt(), 0xFFE87529.toInt(), 0xFF9D3D20.toInt())
        path(canvas, Path().apply {
            moveTo(324f, 224f)
            cubicTo(355f, 247f, 351f, 274f, 330f, 287f)
            cubicTo(331f, 260f, 315f, 243f, 299f, 231f)
            close()
        }, 334f, 248f, 45f, 0xFFFFF9EC.toInt(), 0xFFE5D9C8.toInt(), 0xFFA69A8E.toInt())
        oval(canvas, 121f, 224f, 276f, 368f,
            0xFFFFC17C.toInt(), 0xFFE9782E.toInt(), 0xFF963A1D.toInt())
        oval(canvas, 157f, 264f, 243f, 356f,
            0xFFFFF8E9.toInt(), 0xFFF2E5D2.toInt(), 0xFFB8A08C.toInt())
        oval(canvas, 125f, 326f, 190f, 377f, 0xFFFFD18B.toInt(), 0xFFE9853A.toInt(), 0xFF9A421F.toInt())
        oval(canvas, 210f, 326f, 275f, 377f, 0xFFFFD18B.toInt(), 0xFFE9853A.toInt(), 0xFF9A421F.toInt())

        path(canvas, triangle(112f, 145f, 122f, 25f, 196f, 111f),
            149f, 83f, 85f, 0xFFFFCB79.toInt(), 0xFFE77A2B.toInt(), 0xFF963C1D.toInt())
        path(canvas, triangle(204f, 111f, 278f, 25f, 288f, 145f),
            251f, 83f, 85f, 0xFFFFCB79.toInt(), 0xFFE77A2B.toInt(), 0xFF963C1D.toInt())
        path(canvas, triangle(137f, 113f, 141f, 53f, 177f, 108f),
            153f, 90f, 50f, 0xFFB85C43.toInt(), 0xFF813B32.toInt(), 0xFF4A2523.toInt())
        path(canvas, triangle(223f, 108f, 259f, 53f, 263f, 113f),
            247f, 90f, 50f, 0xFFB85C43.toInt(), 0xFF813B32.toInt(), 0xFF4A2523.toInt())
        oval(canvas, 102f, 79f, 298f, 271f,
            0xFFFFCF84.toInt(), 0xFFEB8435.toInt(), 0xFF993E1F.toInt())
        path(canvas, triangle(123f, 198f, 200f, 173f, 200f, 251f),
            166f, 208f, 70f, 0xFFFFF9EA.toInt(), 0xFFF4E8D8.toInt(), 0xFFB9A18C.toInt())
        path(canvas, triangle(200f, 173f, 277f, 198f, 200f, 251f),
            234f, 208f, 70f, 0xFFFFF9EA.toInt(), 0xFFF4E8D8.toInt(), 0xFFB9A18C.toInt())
        eye(canvas, 160f, 162f, 13f, 0xFF9C6A22.toInt())
        eye(canvas, 240f, 162f, 13f, 0xFF9C6A22.toInt())
        path(canvas, triangle(181f, 207f, 219f, 207f, 200f, 232f),
            200f, 215f, 22f, 0xFF55403A.toInt(), 0xFF251A19.toInt(), 0xFF090707.toInt())
        mouth(canvas, 200f, 232f, 0.8f)
        gloss(canvas, RectF(127f, 91f, 199f, 143f), 76)
    }

    private fun drawPenguin(canvas: Canvas, frame: Int) {
        val wingTilt = if (frame == 0) -4f else if (frame == 2) 4f else 0f
        canvas.save()
        canvas.rotate(-wingTilt, 105f, 258f)
        oval(canvas, 61f, 196f, 158f, 331f,
            0xFF536F91.toInt(), 0xFF243E5D.toInt(), 0xFF0B1A2F.toInt())
        canvas.restore()
        canvas.save()
        canvas.rotate(wingTilt, 295f, 258f)
        oval(canvas, 242f, 196f, 339f, 331f,
            0xFF536F91.toInt(), 0xFF243E5D.toInt(), 0xFF0B1A2F.toInt())
        canvas.restore()
        oval(canvas, 108f, 96f, 292f, 372f,
            0xFF6886A9.toInt(), 0xFF263F5F.toInt(), 0xFF091629.toInt())
        oval(canvas, 137f, 191f, 263f, 350f,
            0xFFFFFFFF.toInt(), 0xFFEAF1F5.toInt(), 0xFF9EADBA.toInt())
        oval(canvas, 122f, 331f, 190f, 377f,
            0xFFFFC86B.toInt(), 0xFFE99432.toInt(), 0xFF9B4A1A.toInt())
        oval(canvas, 210f, 331f, 278f, 377f,
            0xFFFFC86B.toInt(), 0xFFE99432.toInt(), 0xFF9B4A1A.toInt())
        oval(canvas, 111f, 58f, 289f, 249f,
            0xFF617FA3.toInt(), 0xFF263E5C.toInt(), 0xFF09172B.toInt())
        eye(canvas, 165f, 158f, 13f, 0xFF27313A.toInt())
        eye(canvas, 235f, 158f, 13f, 0xFF27313A.toInt())
        path(canvas, triangle(173f, 184f, 227f, 184f, 200f, 223f),
            200f, 193f, 34f, 0xFFFFD77A.toInt(), 0xFFF39A32.toInt(), 0xFFB85B1D.toInt())
        gloss(canvas, RectF(132f, 77f, 205f, 126f), 60)
    }
}
