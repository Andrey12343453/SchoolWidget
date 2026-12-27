package com.schoolwidget

import android.content.Context
import org.json.JSONObject

data class PremiumTheme(
    val id: String,
    val name: String,
    val description: String,
    val accent: Int,
    val background: Int,
    val glass: Int,
    val winter: Boolean = false
)

object PremiumThemeStore {
    private const val META = "school_premium_themes"
    private const val SELECTED = "selected_theme"
    private const val BACKUP = "base_appearance"
    private const val REFRESH = "refresh_main"

    val themes = listOf(
        PremiumTheme("aurora", "Aurora", "Северное сияние · бирюзовое стекло", 0xFF55D8C8.toInt(), 1, 58),
        PremiumTheme("midnight", "Midnight", "Полночь · глубокий фиолетовый", 0xFFAA8CFF.toInt(), 2, 52),
        PremiumTheme("blossom", "Blossom", "Сакура · мягкие розовые оттенки", 0xFFFF91B8.toInt(), 0, 48),
        PremiumTheme("frost", "Frost", "Ледяное стекло и падающий снег", 0xFF8DE8F4.toInt(), 1, 58, true)
    )

    fun selectedId(context: Context): String? =
        context.getSharedPreferences(META, Context.MODE_PRIVATE).getString(SELECTED, null)

    fun apply(context: Context, id: String): Boolean {
        if (!PremiumManager.isActive(context)) return false
        val theme = themes.firstOrNull { it.id == id } ?: return false
        val meta = context.getSharedPreferences(META, Context.MODE_PRIVATE)
        val appearance = context.getSharedPreferences("school_app_appearance", Context.MODE_PRIVATE)

        if (meta.getString(BACKUP, null).isNullOrBlank()) {
            val original = JSONObject()
            listOf(
                "accent", "background", "glass", "winter_theme", "winter_snowfall",
                "app_glass_enabled", "animations", "corners", "compact", "material_you"
            ).forEach { key ->
                val value = appearance.all[key]
                original.put(key, value ?: JSONObject.NULL)
            }
            meta.edit().putString(BACKUP, original.toString()).apply()
        }

        appearance.edit()
            .putInt("accent", theme.accent)
            .putInt("background", theme.background)
            .putInt("glass", theme.glass)
            .putBoolean("winter_theme", theme.winter)
            .putBoolean("winter_snowfall", theme.winter)
            .putBoolean("app_glass_enabled", true)
            .putBoolean("animations", true)
            .putBoolean("material_you", false)
            .apply()

        meta.edit().putString(SELECTED, id).putBoolean(REFRESH, true).apply()
        return true
    }

    fun clearIfExpired(context: Context): Boolean {
        val meta = context.getSharedPreferences(META, Context.MODE_PRIVATE)
        if (meta.getString(SELECTED, null).isNullOrBlank() || PremiumManager.isActive(context)) return false

        val backup = meta.getString(BACKUP, null)
        if (!backup.isNullOrBlank()) {
            try {
                val json = JSONObject(backup)
                val editor = context.getSharedPreferences("school_app_appearance", Context.MODE_PRIVATE).edit()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    when (val value = json.get(key)) {
                        is Boolean -> editor.putBoolean(key, value)
                        is Int -> editor.putInt(key, value)
                        is Long -> editor.putLong(key, value)
                        is Number -> editor.putInt(key, value.toInt())
                        else -> if (value === JSONObject.NULL) editor.remove(key)
                    }
                }
                editor.apply()
            } catch (_: Exception) {
                // Keep the user's app data intact if an old backup is malformed.
            }
        }

        meta.edit().remove(SELECTED).remove(BACKUP).putBoolean(REFRESH, true).apply()
        return true
    }

    fun consumeRefresh(context: Context): Boolean {
        val meta = context.getSharedPreferences(META, Context.MODE_PRIVATE)
        val refresh = meta.getBoolean(REFRESH, false)
        if (refresh) meta.edit().putBoolean(REFRESH, false).apply()
        return refresh
    }
}
