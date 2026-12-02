package com.schoolwidget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews

object WidgetTheme {
    private val themes = mapOf(
        "amber" to intArrayOf(R.drawable.widget_amber_bg_glass, R.drawable.widget_amber_panel_glass, R.drawable.widget_amber_icon_glass, R.drawable.widget_amber_bg_flat, R.drawable.widget_amber_panel_flat, R.drawable.widget_amber_icon_flat),
        "blue" to intArrayOf(R.drawable.widget_blue_bg_glass, R.drawable.widget_blue_panel_glass, R.drawable.widget_blue_icon_glass, R.drawable.widget_blue_bg_flat, R.drawable.widget_blue_panel_flat, R.drawable.widget_blue_icon_flat),
        "purple" to intArrayOf(R.drawable.widget_purple_bg_glass, R.drawable.widget_purple_panel_glass, R.drawable.widget_purple_icon_glass, R.drawable.widget_purple_bg_flat, R.drawable.widget_purple_panel_flat, R.drawable.widget_purple_icon_flat),
        "emerald" to intArrayOf(R.drawable.widget_emerald_bg_glass, R.drawable.widget_emerald_panel_glass, R.drawable.widget_emerald_icon_glass, R.drawable.widget_emerald_bg_flat, R.drawable.widget_emerald_panel_flat, R.drawable.widget_emerald_icon_flat),
        "graphite" to intArrayOf(R.drawable.widget_graphite_bg_glass, R.drawable.widget_graphite_panel_glass, R.drawable.widget_graphite_icon_glass, R.drawable.widget_graphite_bg_flat, R.drawable.widget_graphite_panel_flat, R.drawable.widget_graphite_icon_flat)
    )

    private val palette = mapOf(
        "amber" to Color.rgb(190, 112, 42),
        "blue" to Color.rgb(30, 125, 225),
        "purple" to Color.rgb(112, 75, 190),
        "emerald" to Color.rgb(28, 145, 112),
        "graphite" to Color.rgb(76, 83, 105)
    )

    fun apply(context: Context, views: RemoteViews) {
        val prefs = context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
        val key = prefs.getString("widget_theme", "amber") ?: "amber"
        val glass = prefs.getBoolean("widget_glass", true)
        val resources = themes[key] ?: themes.getValue("amber")

        if (glass && Build.VERSION.SDK_INT >= 31) {
            val color = if (key == "custom") {
                prefs.getInt("widget_custom_color_value", Color.rgb(124, 77, 255))
            } else palette[key] ?: palette.getValue("amber")

            views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_liquid_root)
            views.setInt(R.id.widget_side_panel, "setBackgroundResource", R.drawable.widget_liquid_panel)
            views.setInt(R.id.widget_icon, "setBackgroundResource", R.drawable.widget_liquid_icon)

            views.setColorStateList(R.id.widget_root, "setBackgroundTintList",
                ColorStateList.valueOf(Color.argb(174, Color.red(color), Color.green(color), Color.blue(color))))
            views.setColorStateList(R.id.widget_side_panel, "setBackgroundTintList",
                ColorStateList.valueOf(Color.argb(104, Color.red(color), Color.green(color), Color.blue(color))))
            views.setColorStateList(R.id.widget_icon, "setBackgroundTintList",
                ColorStateList.valueOf(Color.argb(142, Color.red(color), Color.green(color), Color.blue(color))))
        } else {
            val offset = if (glass) 0 else 3
            views.setInt(R.id.widget_root, "setBackgroundResource", resources[offset])
            views.setInt(R.id.widget_side_panel, "setBackgroundResource", resources[offset + 1])
            views.setInt(R.id.widget_icon, "setBackgroundResource", resources[offset + 2])

            if (key == "custom") {
                val color = prefs.getInt("widget_custom_color_value", Color.rgb(124, 77, 255))
                val panelAlpha = if (glass) 105 else 220
                val iconAlpha = if (glass) 125 else 235
                if (Build.VERSION.SDK_INT >= 31) {
                    views.setColorStateList(R.id.widget_root, "setBackgroundTintList", ColorStateList.valueOf(Color.argb(if (glass) 150 else 255, Color.red(color), Color.green(color), Color.blue(color))))
                    views.setColorStateList(R.id.widget_side_panel, "setBackgroundTintList", ColorStateList.valueOf(Color.argb(panelAlpha, Color.red(color), Color.green(color), Color.blue(color))))
                    views.setColorStateList(R.id.widget_icon, "setBackgroundTintList", ColorStateList.valueOf(Color.argb(iconAlpha, Color.red(color), Color.green(color), Color.blue(color))))
                } else {
                    views.setInt(R.id.widget_root, "setBackgroundColor", color)
                    views.setInt(R.id.widget_side_panel, "setBackgroundColor", Color.argb(230, Color.red(color), Color.green(color), Color.blue(color)))
                    views.setInt(R.id.widget_icon, "setBackgroundColor", Color.argb(240, Color.red(color), Color.green(color), Color.blue(color)))
                }
            }
        }

        val textScale = when (prefs.getInt("widget_text_size", 1).coerceIn(0, 2)) {
            0 -> 0.88f
            2 -> 1.14f
            else -> 1.0f
        }
        val textViews = listOf(
            R.id.widget_next_subject to 16f,
            R.id.widget_main_time to 27f,
            R.id.widget_countdown to 14f,
            R.id.widget_now_subject to 13f,
            R.id.widget_now_time to 10f,
            R.id.widget_later_subject to 13f,
            R.id.widget_later_time to 10f
        )
        textViews.forEach { (id, baseSize) ->
            views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, baseSize * textScale)
        }
    }
}
