package com.paper.sudoku.domain.model

/**
 * The four supported puzzle difficulties.
 *
 * Difficulty is a property of the *logic required* to solve a puzzle, not of the
 * number of clues. The UI copy lives here so domain consumers can present a
 * puzzle without depending on Android resources.
 */
enum class Difficulty(
    val displayName: String,
    val shortDescription: String,
    val dailyEligible: Boolean
) {
    EASY("Easy", "A gentle start.", true),
    MEDIUM("Medium", "A little more thinking.", true),
    HARD("Hard", "Put your logic to work.", true),
    DIABOLICAL("Diabolical", "Only for the determined.", false);

    companion object {
        fun fromStorage(value: String?): Difficulty =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: EASY

        /** Difficulty for a daily puzzle: stable for a given calendar date. */
        fun forDailyDate(epochDay: Long): Difficulty {
            val index = Math.floorMod(epochDay * 7919L + 104_729L, 3L).toInt()
            return listOf(EASY, MEDIUM, HARD)[index]
        }
    }
}
