package com.schoolwidget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

object WidgetTheme {
    private val themes = mapOf(
        "amber" to intArrayOf(R.drawable.widget_amber_bg_glass, R.drawable.widget_amber_panel_glass, R.drawable.widget_amber_icon_glass, R.drawable.widget_amber_bg_flat, R.drawable.widget_amber_panel_flat, R.drawable.widget_amber_icon_flat),
        "blue" to intArrayOf(R.drawable.widget_blue_bg_glass, R.drawable.widget_blue_panel_glass, R.drawable.widget_blue_icon_glass, R.drawable.widget_blue_bg_flat, R.drawable.widget_blue_panel_flat, R.drawable.widget_blue_icon_flat),
        "purple" to intArrayOf(R.drawable.widget_purple_bg_glass, R.drawable.widget_purple_panel_glass, R.drawable.widget_purple_icon_glass, R.drawable.widget_purple_bg_flat, R.drawable.widget_purple_panel_flat, R.drawable.widget_purple_icon_flat),
        "emerald" to intArrayOf(R.drawable.widget_emerald_bg_glass, R.drawable.widget_emerald_panel_glass, R.drawable.widget_emerald_icon_glass, R.drawable.widget_emerald_bg_flat, R.drawable.widget_emerald_panel_flat, R.drawable.widget_emerald_icon_flat),
        "graphite" to intArrayOf(R.drawable.widget_graphite_bg_glass, R.drawable.widget_graphite_panel_glass, R.drawable.widget_graphite_icon_glass, R.drawable.widget_graphite_bg_flat, R.drawable.widget_graphite_panel_flat, R.drawable.widget_graphite_icon_flat),
        "winter" to intArrayOf(R.drawable.widget_winter_bg_glass, R.drawable.widget_winter_panel_glass, R.drawable.widget_winter_icon_glass, R.drawable.widget_winter_bg_flat, R.drawable.widget_winter_panel_flat, R.drawable.widget_winter_icon_flat)
    )

    private val focusThemes = mapOf(
        "amber" to intArrayOf(R.drawable.widget_focus_amber_bg_glass, R.drawable.widget_focus_amber_panel_glass, R.drawable.widget_focus_amber_icon_glass, R.drawable.widget_focus_amber_bg_flat, R.drawable.widget_focus_amber_panel_flat, R.drawable.widget_focus_amber_icon_flat),
        "blue" to intArrayOf(R.drawable.widget_focus_blue_bg_glass, R.drawable.widget_focus_blue_panel_glass, R.drawable.widget_focus_blue_icon_glass, R.drawable.widget_focus_blue_bg_flat, R.drawable.widget_focus_blue_panel_flat, R.drawable.widget_focus_blue_icon_flat),
        "purple" to intArrayOf(R.drawable.widget_focus_purple_bg_glass, R.drawable.widget_focus_purple_panel_glass, R.drawable.widget_focus_purple_icon_glass, R.drawable.widget_focus_purple_bg_flat, R.drawable.widget_focus_purple_panel_flat, R.drawable.widget_focus_purple_icon_flat),
        "emerald" to intArrayOf(R.drawable.widget_focus_emerald_bg_glass, R.drawable.widget_focus_emerald_panel_glass, R.drawable.widget_focus_emerald_icon_glass, R.drawable.widget_focus_emerald_bg_flat, R.drawable.widget_focus_emerald_panel_flat, R.drawable.widget_focus_emerald_icon_flat),
        "graphite" to intArrayOf(R.drawable.widget_focus_graphite_bg_glass, R.drawable.widget_focus_graphite_panel_glass, R.drawable.widget_focus_graphite_icon_glass, R.drawable.widget_focus_graphite_bg_flat, R.drawable.widget_focus_graphite_panel_flat, R.drawable.widget_focus_graphite_icon_flat),
        "winter" to intArrayOf(R.drawable.widget_winter_bg_glass, R.drawable.widget_winter_panel_glass, R.drawable.widget_winter_icon_glass, R.drawable.widget_winter_bg_flat, R.drawable.widget_winter_panel_flat, R.drawable.widget_winter_icon_flat)
    )

    private fun systemAccentColor(context: Context, prefs: android.content.SharedPreferences): Int {
        val id=context.resources.getIdentifier("system_accent1_500","color","android")
        return if(id!=0) try { context.resources.getColor(id,context.theme) }
        catch(_:Exception) { prefs.getInt("widget_custom_color_value",Color.rgb(124,77,255)) }
        else prefs.getInt("widget_custom_color_value",Color.rgb(124,77,255))
    }

    fun apply(context: Context, views: RemoteViews, focusStyle: Boolean = false, winterStyle: Boolean = false, compactStyle: Boolean = false, widgetId: Int = -1) {
        val globalPrefs = context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
        val instancePrefs = if(widgetId>=0) context.getSharedPreferences("school_widget_instance_$widgetId", Context.MODE_PRIVATE) else globalPrefs
        val prefs = if(instancePrefs.getBoolean("instance_configured",false)) instancePrefs else globalPrefs
        val useMaterialYou = prefs.getBoolean("widget_material_you",false)
        val key = if (winterStyle) "winter" else if(useMaterialYou) "custom" else (prefs.getString("widget_theme", "amber") ?: "amber")
        val customColor = if(useMaterialYou) systemAccentColor(context,prefs) else prefs.getInt("widget_custom_color_value", Color.rgb(124,77,255))
        val glass = prefs.getBoolean("widget_glass", true)
        val resources = if (focusStyle) {
            focusThemes[key] ?: focusThemes.getValue("amber")
        } else {
            themes[key] ?: themes.getValue("amber")
        }
        val offset = if (glass) 0 else 3

        views.setInt(R.id.widget_root, "setBackgroundColor", Color.TRANSPARENT)
        views.setInt(R.id.widget_side_panel, "setBackgroundResource", resources[offset + 1])
        views.setInt(R.id.widget_icon, "setBackgroundResource", resources[offset + 2])

        views.setViewVisibility(
            R.id.widget_side_panel,
            if (!compactStyle && prefs.getBoolean("widget_show_side_panel", true)) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(
            R.id.widget_date,
            if (prefs.getBoolean("widget_show_date", true)) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(
            R.id.widget_day_dots,
            if (prefs.getBoolean("widget_show_dots", true)) View.VISIBLE else View.GONE
        )

        if (winterStyle) {
            views.setTextColor(R.id.widget_title, Color.rgb(190, 231, 255))
            views.setTextColor(R.id.widget_next_subject, Color.WHITE)
            views.setTextColor(R.id.widget_main_time, Color.rgb(145, 220, 255))
            views.setTextColor(R.id.widget_date, Color.rgb(190, 222, 245))
            views.setTextColor(R.id.widget_cabinet, Color.rgb(224, 243, 255))
            views.setTextColor(R.id.widget_upcoming_list, Color.rgb(235, 246, 255))
        }

        // Clear any tint left by the custom-color mode before applying a preset.
        // Otherwise Android keeps tinting the preset drawable with the previously chosen custom color.
        if (key != "custom" && Build.VERSION.SDK_INT >= 31) {
            views.setColorStateList(R.id.widget_side_panel, "setBackgroundTintList", null)
            views.setColorStateList(R.id.widget_icon, "setBackgroundTintList", null)
        }

        if (key == "custom") {
            val color = customColor
            val opacity = prefs.getInt("widget_opacity",85).coerceIn(0,100) / 100f
            val alpha = ((if (focusStyle) { if (glass) 226 else 255 } else { if (glass) 150 else 255 }) * opacity).toInt()
            val panelAlpha = ((if (focusStyle) { if (glass) 166 else 226 } else { if (glass) 105 else 220 }) * opacity).toInt()
            val iconAlpha = ((if (focusStyle) { if (glass) 164 else 235 } else { if (glass) 125 else 235 }) * opacity).toInt()
            val rootTint = ColorStateList.valueOf(Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color)))
            val panelTint = ColorStateList.valueOf(Color.argb(panelAlpha, Color.red(color), Color.green(color), Color.blue(color)))
            val iconTint = ColorStateList.valueOf(Color.argb(iconAlpha, Color.red(color), Color.green(color), Color.blue(color)))
            if (Build.VERSION.SDK_INT >= 31) {
                views.setColorStateList(R.id.widget_side_panel, "setBackgroundTintList", panelTint)
                views.setColorStateList(R.id.widget_icon, "setBackgroundTintList", iconTint)
            } else {
                views.setInt(R.id.widget_side_panel, "setBackgroundColor", Color.argb(230, Color.red(color), Color.green(color), Color.blue(color)))
                views.setInt(R.id.widget_icon, "setBackgroundColor", Color.argb(240, Color.red(color), Color.green(color), Color.blue(color)))
            }
        }

        val textScale = when (prefs.getInt("widget_text_size", 1).coerceIn(0, 2)) {
            0 -> 0.88f
            2 -> 1.14f
            else -> 1.0f
        }
        val textViews = if (compactStyle) {
            listOf(R.id.widget_title to 8f, R.id.widget_next_subject to 13f, R.id.widget_main_time to 17f, R.id.widget_countdown to 9f, R.id.widget_date to 8f, R.id.widget_cabinet to 8f)
        } else if (focusStyle) {
            listOf(
                R.id.widget_next_subject to 19f,
                R.id.widget_main_time to 27f,
                R.id.widget_date to 10f,
                R.id.widget_cabinet to 10f,
                R.id.widget_upcoming_list to 11f
            )
        } else {
            listOf(
                R.id.widget_next_subject to 17f,
                R.id.widget_next_day to 12f,
                R.id.widget_main_time to 31f,
                R.id.widget_countdown to 16f,
                R.id.widget_now_subject to 13f,
                R.id.widget_now_time to 10f,
                R.id.widget_later_subject to 15f,
                R.id.widget_later_time to 12f
            )
        }
        textViews.forEach { (id, baseSize) ->
            views.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, baseSize * textScale)
        }

        if (focusStyle) {
            val accent = when (key) {
                "amber" -> Color.rgb(244, 190, 91)
                "blue" -> Color.rgb(112, 190, 247)
                "purple" -> Color.rgb(193, 159, 255)
                "emerald" -> Color.rgb(126, 216, 139)
                "graphite" -> Color.rgb(211, 220, 232)
                "custom" -> {
                    val chosen = customColor
                    Color.rgb(
                        (Color.red(chosen) * 0.55f + 255 * 0.45f).toInt(),
                        (Color.green(chosen) * 0.55f + 255 * 0.45f).toInt(),
                        (Color.blue(chosen) * 0.55f + 255 * 0.45f).toInt()
                    )
                }
                else -> Color.WHITE
            }
            views.setTextColor(R.id.widget_main_time, accent)
            views.setTextColor(R.id.widget_title, Color.rgb(199, 215, 202))
            views.setTextColor(R.id.widget_date, Color.rgb(185, 203, 188))
            views.setTextColor(R.id.widget_next_subject, Color.WHITE)
            views.setTextColor(R.id.widget_cabinet, Color.rgb(216, 227, 216))
            views.setTextColor(R.id.widget_upcoming_list, Color.rgb(239, 244, 239))
        }
    }
}
