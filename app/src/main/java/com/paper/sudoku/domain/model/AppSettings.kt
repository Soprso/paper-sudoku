package com.paper.sudoku.domain.model

import com.paper.sudoku.domain.retention.ReminderFrequency

enum class ThemeMode {
    LIGHT, DARK, SYSTEM;

    fun usesDarkColors(systemDark: Boolean): Boolean =
        this == DARK || (this == SYSTEM && systemDark)

    companion object {
        fun fromStorage(value: String?): ThemeMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: SYSTEM
    }
}

/** Device-local appearance preference; deliberately excluded from cloud settings. */
enum class AppFont(val displayName: String, val description: String) {
    PATRICK_HAND("Patrick Hand", "Handwritten & playful"),
    MANROPE("Manrope", "Clean & modern"),
    NUNITO("Nunito", "Friendly & rounded"),
    LORA("Lora", "Elegant & literary");

    companion object {
        fun fromStorage(value: String?): AppFont =
            entries.firstOrNull { it.name == value } ?: MANROPE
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
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val fontStyle: AppFont = AppFont.MANROPE,
    val remindersEnabled: Boolean = true,
    val reminderFrequency: ReminderFrequency = ReminderFrequency.BALANCED,
    val dailyChallengeRemindersEnabled: Boolean = false,
    val streakProtectionEnabled: Boolean = false,
    val comebackRemindersEnabled: Boolean = true,
    val unfinishedPuzzleRemindersEnabled: Boolean = false,
    val championshipNotificationsEnabled: Boolean = true,
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartMinutes: Int = 22 * 60,
    val quietHoursEndMinutes: Int = 8 * 60,
    val dailyReminderMinutes: Int = 19 * 60,
    val notificationPermissionAsked: Boolean = false,
    val notificationOnboardingCompleted: Boolean = false,
    val remindersPreferenceSet: Boolean = false
) {
    val mistakeLimitIsUnlimited: Boolean get() = mistakeLimit == 0
}
