package com.schoolwidget

import android.content.Context

object PetCatalog {
    data class Pet(
        val id: String,
        val name: String,
        val emoji: String,
        val mood: String,
        val frames: List<String>,
        val soundSeed: Int
    )

    val pets = listOf(
        Pet("cat", "Мурзик", "🐱", "Любопытный и ласковый", listOf("🐱", "😺", "😸"), 0),
        Pet("dog", "Бублик", "🐶", "Весёлый и дружелюбный", listOf("🐶", "🐕", "🦮"), 1),
        Pet("fox", "Рыжик", "🦊", "Хитрый и шустрый", listOf("🦊", "😼", "🦊"), 2),
        Pet("penguin", "Пиксель", "🐧", "Спокойный и забавный", listOf("🐧", "🐣", "🐧"), 3)
    )

    fun get(id: String): Pet = pets.firstOrNull { it.id == id } ?: pets.first()
}

object PetStore {
    private const val PREFS = "school_pets"
    private const val ENABLED = "enabled"
    private const val PET_ID = "pet_id"
    private const val SIZE = "size"
    private const val POSITION = "position"
    private const val SOUND_ENABLED = "sound_enabled"
    private const val VOLUME = "volume"
    private const val TAP_SOUND = "tap_sound"
    private const val GREETING_SOUND = "greeting_sound"
    private const val SLEEP_SOUND = "sleep_sound"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun enabled(context: Context) = prefs(context).getBoolean(ENABLED, false)
    fun pet(context: Context) = PetCatalog.get(prefs(context).getString(PET_ID, "cat") ?: "cat")
    fun size(context: Context) = prefs(context).getString(SIZE, "medium") ?: "medium"
    fun position(context: Context) = prefs(context).getString(POSITION, "right") ?: "right"
    fun soundEnabled(context: Context) = prefs(context).getBoolean(SOUND_ENABLED, true)
    fun volume(context: Context) = prefs(context).getInt(VOLUME, 45).coerceIn(0, 100)
    fun tapSound(context: Context) = prefs(context).getBoolean(TAP_SOUND, true)
    fun greetingSound(context: Context) = prefs(context).getBoolean(GREETING_SOUND, true)
    fun sleepSound(context: Context) = prefs(context).getBoolean(SLEEP_SOUND, false)
    fun animationEnabled(context: Context) = prefs(context).getBoolean("animation_enabled", true)
    fun nightMode(context: Context) = prefs(context).getBoolean("night_mode", false)
    fun sleepingNow(context: Context): Boolean {
        if (!nightMode(context)) return false
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 7
    }

    fun update(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs(context).edit().apply(block).apply()
    }
}
