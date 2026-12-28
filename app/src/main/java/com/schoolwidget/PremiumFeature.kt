package com.schoolwidget

enum class PremiumFeature(
    val title: String,
    val description: String
) {
    PREMIUM_PETS("Premium Pets", "Коллекция 3D-питомцев, дополнительные животные, реакции, анимации и звуки."),
    PREMIUM_WIDGETS("Premium Widgets", "Расширенные стили виджетов, собственные цвета и интеграция Material You."),
    LIVE_BACKGROUNDS("Живые оформления и видеообои", "Короткие бесшумные видеофоны виджетов с плавным циклом и динамические оформления."),
    SCHEDULE_PROFILES("Расширенное расписание", "Больше двух сохранённых профилей: отдельные расписания, режимы обучения и звонки."),
    SMART_NOTIFICATIONS("Умные уведомления", "Напоминания за 5 или 10 минут до урока и уведомления перед окончанием занятия."),
    PREMIUM_THEMES("Premium Themes", "Эксклюзивные темы Aurora, Midnight, Blossom и Frost для оформления приложения.")
}
