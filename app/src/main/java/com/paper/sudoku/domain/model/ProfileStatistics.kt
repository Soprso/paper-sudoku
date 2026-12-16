package com.paper.sudoku.domain.model

import com.paper.sudoku.domain.board.BoardStatistics

/**
 * Per-mode statistics for the Profile page.
 *
 * Classic, Daily and curated Shop records are separated using the existing
 * [com.paper.sudoku.data.entity.CompletedGameEntity.isDaily] flag and the
 * `shop:` session-key prefix, so no schema change or new source of truth is
 * introduced. All values are derived from the same completion rows the
 * Statistics screen already used.
 */
data class ModeStatistics(
    val totalPuzzles: Int = 0,
    val lifetimeScore: Int = 0,
    val highestScore: Int = 0,
    val averageScore: Int = 0,
    val perfectWins: Int = 0,
    val bestTimeMillis: Long? = null,
    val scoreByDifficulty: Map<Difficulty, ScoreAggregate> = emptyMap(),
    val difficultyStats: Map<Difficulty, DifficultyStatistics> = emptyMap()
)

/**
 * Detailed per-difficulty figures derived from the same stored completion rows
 * as the overall mode summary. Scores are summed, never recalculated.
 */
data class DifficultyStatistics(
    val puzzles: Int = 0,
    val totalScore: Int = 0,
    val averageScore: Int = 0,
    val highestScore: Int = 0,
    val bestTimeMillis: Long? = null,
    val perfectWins: Int = 0
)

data class ProfileStatistics(
    val classic: ModeStatistics = ModeStatistics(),
    val daily: ModeStatistics = ModeStatistics(),
    val shop: ModeStatistics = ModeStatistics(),
    val mini: BoardStatistics = BoardStatistics(),
    val hex: BoardStatistics = BoardStatistics()
) {
    /** Includes each mode exactly once. */
    val combinedLifetimeScore: Int
        get() = classic.lifetimeScore + daily.lifetimeScore + shop.lifetimeScore + mini.points + hex.points
}
