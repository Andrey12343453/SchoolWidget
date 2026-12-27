package com.schoolwidget

enum class PremiumFeature(
    val title: String,
    val description: String
) {
    PREMIUM_PETS("Premium Pets", "Эксклюзивные 3D-питомцы, реакции и особые анимации."),
    PREMIUM_WIDGETS("Premium Widgets", "Расширенные варианты виджетов и дополнительные настройки."),
    LIVE_BACKGROUNDS("Живые оформления", "Видео на фоне виджетов и динамические эффекты."),
    SCHEDULE_PROFILES("Профили расписания", "Больше двух сохранённых профилей расписания."),
    SMART_NOTIFICATIONS("Умные уведомления", "Расширенные интервалы и дополнительные сценарии напоминаний."),
    PREMIUM_THEMES("Premium Themes", "Эксклюзивные цветовые наборы и сезонные оформления.")
}
