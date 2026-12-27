package com.schoolwidget

import android.content.Context
import java.util.Calendar

object PetCatalog {
    data class Pet(
        val id: String,
        val animal: String,
        val name: String,
        val mood: String,
        val soundSeed: Int
    ) {
        val displayName: String get() = "$animal · $name"
    }

    val pets = listOf(
        Pet("cat", "Кот", "Мурзик", "Любопытный и ласковый", 0),
        Pet("dog", "Собака", "Бублик", "Весёлый и дружелюбный", 1),
        Pet("fox", "Лиса", "Рыжик", "Хитрый и шустрый", 2),
        Pet("penguin", "Пингвин", "Пиксель", "Спокойный и забавный", 3)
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
    fun pet(context: Context): PetCatalog.Pet {
        val storedId = prefs(context).getString(PET_ID, "cat") ?: "cat"
        return if (storedId == "cat" || PremiumManager.isActive(context)) PetCatalog.get(storedId) else PetCatalog.get("cat")
    }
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
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return hour >= 22 || hour < 7
    }

    fun update(context: Context, block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs(context).edit().apply(block).apply()
    }
}
