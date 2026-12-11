package com.paper.sudoku.domain.model

enum class ThemeMode {
    LIGHT;

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LIGHT
    }
}

data class AppSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val highlightMatchingNumbers: Boolean = true,
    val highlightMistakes: Boolean = true,
    val immediateConflictWarnings: Boolean = true,
    val autoRemoveConflictingNotes: Boolean = true,
    val mistakeLimit: Int = 3,
    val themeMode: ThemeMode = ThemeMode.LIGHT
) {
    val mistakeLimitIsUnlimited: Boolean get() = mistakeLimit == 0
}
