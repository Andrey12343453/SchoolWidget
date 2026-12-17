package com.schoolwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.max

/** Small local surfaces keep RemoteViews payloads bounded while supporting per-widget glass and corners. */
object WidgetSurface {
    private const val WIDTH = 240
    private const val HEIGHT = 120

    private fun colorFor(context: Context, prefs: SharedPreferences, winterStyle: Boolean): Int {
        if(winterStyle) return Color.rgb(25, 82, 112)
        if(prefs.getBoolean("widget_material_you",false)) {
            val id=context.resources.getIdentifier("system_accent1_500","color","android")
            if(id!=0) return try { context.resources.getColor(id,context.theme) } catch(_:Exception) {
                prefs.getInt("widget_custom_color_value",Color.rgb(124,77,255))
            }
        }
        return when (prefs.getString("widget_theme", "amber") ?: "amber") {
            "amber" -> Color.rgb(143, 91, 24)
            "blue" -> Color.rgb(35, 105, 166)
            "purple" -> Color.rgb(105, 64, 170)
            "emerald" -> Color.rgb(28, 125, 91)
            "graphite" -> Color.rgb(75, 83, 101)
            "winter" -> Color.rgb(25, 82, 112)
            "custom" -> prefs.getInt("widget_custom_color_value", Color.rgb(124, 77, 255))
            else -> Color.rgb(143, 91, 24)
        }
    }

    private fun roundedPath(width: Float, height: Float, radius: Float): Path =
        Path().apply {
            val r = radius.coerceAtMost(minOf(width, height) / 2f)
            addRoundRect(RectF(0f, 0f, width, height), r, r, Path.Direction.CW)
        }

    fun create(context: Context, prefs: SharedPreferences, widgetId: Int, radiusDp: Int, winterStyle: Boolean = false): Bitmap {
        val density = context.resources.displayMetrics.density
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val requestedWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 210)
        val requestedHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 105)
        val width = max(WIDTH, (requestedWidth * density).toInt()).coerceAtMost(260)
        val height = max(HEIGHT, (requestedHeight * density).toInt()).coerceAtMost(140)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radiusPx = radiusDp.coerceIn(0, 40) * minOf(width.toFloat() / requestedWidth.coerceAtLeast(1), height.toFloat() / requestedHeight.coerceAtLeast(1))
        val path = roundedPath(width.toFloat(), height.toFloat(), radiusPx)
        canvas.save()
        canvas.clipPath(path)
        val color = colorFor(context,prefs,winterStyle)
        val opacity = prefs.getInt("widget_opacity", 85).coerceIn(0, 100)
        val glass = prefs.getBoolean("widget_glass", true)
        val alpha = ((if (glass) 186 else 246) * opacity / 100).coerceIn(0, 255)
        val top = Color.argb((alpha * 0.78f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        val middle = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        val bottom = Color.argb((alpha * 0.82f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), intArrayOf(top, middle, bottom), null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, 0f, height * 0.58f, intArrayOf(Color.argb(42,255,255,255),Color.argb(12,255,255,255),Color.TRANSPARENT), floatArrayOf(0f,0.22f,1f), Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),shine)
        canvas.restore()
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = max(1f,density); setColor(Color.argb(112,255,255,255)) }
        canvas.drawPath(path,rim)
        return bitmap
    }

    /** Stretches the selected photo as requested, then masks corners and applies photo dimming. */
    fun photo(context: Context, source: Bitmap, widgetId: Int, radiusDp: Int, dimPercent: Int, outputWidth: Int? = null, outputHeight: Int? = null): Bitmap {
        val density = context.resources.displayMetrics.density
        val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val requestedWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 210)
        val requestedHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 105)
        val width = outputWidth?.coerceIn(64, 240)
            ?: max(160, (requestedWidth * density).toInt()).coerceAtMost(240)
        val height = outputHeight?.coerceIn(36, 135)
            ?: max(90, (requestedHeight * density).toInt()).coerceAtMost(135)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val radiusPx = radiusDp.coerceIn(0, 40) * minOf(width.toFloat() / requestedWidth.coerceAtLeast(1), height.toFloat() / requestedHeight.coerceAtLeast(1))
        val path = roundedPath(width.toFloat(), height.toFloat(), radiusPx)
        canvas.save()
        canvas.clipPath(path)
        canvas.drawBitmap(source, null, RectF(0f,0f,width.toFloat(),height.toFloat()), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        val alpha = dimPercent.coerceIn(0,75) * 255 / 100
        if(alpha>0) canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),Paint(Paint.ANTI_ALIAS_FLAG).apply { color=Color.argb(alpha,0,0,0) })
        canvas.restore()
        return bitmap
    }
}
