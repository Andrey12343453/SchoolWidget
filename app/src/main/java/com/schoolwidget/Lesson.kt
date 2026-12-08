package com.schoolwidget

data class Lesson(
    val subject: String,
    val start: String = "",
    val end: String = "",
    val cabinet: String = "",
    val weekType: String = "all",
    val status: String = "normal",
    val statusNote: String = ""
)
