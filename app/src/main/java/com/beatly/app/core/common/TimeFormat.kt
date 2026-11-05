package com.beatly.app.core.common

fun formatDuration(seconds: Int?): String {
    if (seconds == null || seconds <= 0) return ""
    val minutes = seconds / 60
    val remaining = seconds % 60
    return "%d:%02d".format(minutes, remaining)
}

fun formatDurationMs(millis: Long): String {
    if (millis <= 0L) return "0:00"
    return formatDuration((millis / 1000L).toInt())
}
