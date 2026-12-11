package com.paper.sudoku.domain.model

/** Point totals actually awarded by the gameplay scoring engine. */
data class ScoreBreakdown(
    val manualEntryPoints: Int = 0,
    val rowBonusPoints: Int = 0,
    val columnBonusPoints: Int = 0,
    val boxBonusPoints: Int = 0,
    val puzzleCompletionBonus: Int = 0
) {
    val total: Int
        get() = manualEntryPoints + rowBonusPoints + columnBonusPoints +
            boxBonusPoints + puzzleCompletionBonus
}
