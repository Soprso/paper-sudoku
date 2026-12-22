package com.paper.sudoku.domain.retention

private const val HOUR = 60L * 60L * 1000L
private const val DAY = 24L * HOUR

enum class ReminderFrequency(val label: String, val delaysMillis: List<Long>) {
    GENTLE("Gentle", listOf(24L * HOUR, 72L * HOUR)),
    BALANCED("Balanced", listOf(12L * HOUR, 48L * HOUR, 7L * DAY)),
    OCCASIONAL("Occasional", listOf(72L * HOUR, 7L * DAY));

    companion object {
        fun fromStorage(value: String?) = entries.firstOrNull { it.name == value } ?: BALANCED
    }
}
