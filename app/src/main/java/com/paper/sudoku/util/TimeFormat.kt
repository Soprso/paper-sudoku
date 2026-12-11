package com.paper.sudoku.util

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

fun formatDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%02d:%02d".format(minutes, seconds)
    }
}

fun formatDurationLong(millis: Long): String {
    val totalMinutes = (millis / 60_000).coerceAtLeast(0)
    return when {
        totalMinutes >= 60 -> {
            val hours = totalMinutes / 60
            val minutes = totalMinutes % 60
            if (minutes == 0L) "${hours}h" else "${hours}h ${minutes}m"
        }
        totalMinutes >= 1 -> "${totalMinutes}m"
        millis <= 0 -> "—"
        else -> "<1m"
    }
}

fun formatDate(date: LocalDate): String {
    val formatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())
    val text = date.format(formatter)
    return text.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
}

fun formatDayLetter(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault()))

fun formatDifficultyTime(millis: Long?): String =
    if (millis == null) "—" else formatDuration(millis)
