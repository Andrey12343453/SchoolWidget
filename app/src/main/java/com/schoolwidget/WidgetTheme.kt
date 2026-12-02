package com.schoolwidget

import android.content.Context
import android.widget.RemoteViews

object WidgetTheme {
    private val themes = mapOf(
        "amber" to intArrayOf(R.drawable.widget_amber_bg_glass, R.drawable.widget_amber_panel_glass, R.drawable.widget_amber_icon_glass, R.drawable.widget_amber_bg_flat, R.drawable.widget_amber_panel_flat, R.drawable.widget_amber_icon_flat),
        "blue" to intArrayOf(R.drawable.widget_blue_bg_glass, R.drawable.widget_blue_panel_glass, R.drawable.widget_blue_icon_glass, R.drawable.widget_blue_bg_flat, R.drawable.widget_blue_panel_flat, R.drawable.widget_blue_icon_flat),
        "purple" to intArrayOf(R.drawable.widget_purple_bg_glass, R.drawable.widget_purple_panel_glass, R.drawable.widget_purple_icon_glass, R.drawable.widget_purple_bg_flat, R.drawable.widget_purple_panel_flat, R.drawable.widget_purple_icon_flat),
        "emerald" to intArrayOf(R.drawable.widget_emerald_bg_glass, R.drawable.widget_emerald_panel_glass, R.drawable.widget_emerald_icon_glass, R.drawable.widget_emerald_bg_flat, R.drawable.widget_emerald_panel_flat, R.drawable.widget_emerald_icon_flat),
        "graphite" to intArrayOf(R.drawable.widget_graphite_bg_glass, R.drawable.widget_graphite_panel_glass, R.drawable.widget_graphite_icon_glass, R.drawable.widget_graphite_bg_flat, R.drawable.widget_graphite_panel_flat, R.drawable.widget_graphite_icon_flat)
    )

    fun apply(context: Context, views: RemoteViews) {
        val prefs = context.getSharedPreferences("school_widget_prefs", Context.MODE_PRIVATE)
        val key = prefs.getString("widget_theme", "amber") ?: "amber"
        val glass = prefs.getBoolean("widget_glass", true)
        val resources = themes[key] ?: themes.getValue("amber")
        val offset = if (glass) 0 else 3
        views.setInt(R.id.widget_root, "setBackgroundResource", resources[offset])
        views.setInt(R.id.widget_side_panel, "setBackgroundResource", resources[offset + 1])
        views.setInt(R.id.widget_icon, "setBackgroundResource", resources[offset + 2])
    }
}
