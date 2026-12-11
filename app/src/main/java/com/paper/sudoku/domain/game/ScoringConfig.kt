package com.paper.sudoku.domain.game

import com.paper.sudoku.domain.model.Difficulty
import kotlin.math.roundToInt

/**
 * Centralized scoring configuration for the game.
 * All point values are defined here for easy tuning.
 */
object ScoringConfig {
    // Base points for a correct value entry
    const val CORRECT_ENTRY = 10

    // Bonus points for completing a row/column/subgrid (awarded once per unit)
    const val ROW_COMPLETION = 50
    const val COLUMN_COMPLETION = 50
    const val SUBGRID_COMPLETION = 50

    // Bonus for completing the entire puzzle
    const val PUZZLE_COMPLETION = 200

    // A completed board has every row, column, and subgrid finished exactly once.
    private const val UNITS_PER_KIND = 9

    // No points for incorrect entries, notes, hints, or erasing

    // ── Difficulty multipliers ───────────────────────────────────────────────
    // Applied to the total eligible base points at board completion.
    const val EASY_MULTIPLIER = 1.0
    const val MEDIUM_MULTIPLIER = 1.25
    const val HARD_MULTIPLIER = 1.5
    const val DIABOLICAL_MULTIPLIER = 2.0

    /**
     * Returns the difficulty multiplier for a given [difficulty].
     * Easy ×1.0, Medium ×1.25, Hard ×1.5, Diabolical ×2.0.
     */
    fun multiplierFor(difficulty: Difficulty): Double = when (difficulty) {
        Difficulty.EASY -> EASY_MULTIPLIER
        Difficulty.MEDIUM -> MEDIUM_MULTIPLIER
        Difficulty.HARD -> HARD_MULTIPLIER
        Difficulty.DIABOLICAL -> DIABOLICAL_MULTIPLIER
    }

    /**
     * Computes the final board score from a base (eligible) score and the
     * puzzle difficulty. Uses standard rounding (half-up) to produce an
     * integer result.
     */
    fun finalBoardScore(baseScore: Int, difficulty: Difficulty): Int =
        (baseScore * multiplierFor(difficulty)).roundToInt()

    /**
     * Deterministic score for a fully solved board. Used to repair completions
     * written by builds that shipped before scoring was wired up. Entry points
     * are derived from the clue count minus hints, because hints never award
     * entry points; every completed board still earns all unit and puzzle
     * bonuses once.
     */
    fun scoreFullyCompletedGame(initialGrid: String, hintsUsed: Int): Int {
        val nonGiven = initialGrid.count { it == '0' }
        val playerEntries = (nonGiven - hintsUsed.coerceAtLeast(0)).coerceAtLeast(0)
        return playerEntries * CORRECT_ENTRY +
            UNITS_PER_KIND * (ROW_COMPLETION + COLUMN_COMPLETION + SUBGRID_COMPLETION) +
            PUZZLE_COMPLETION
    }
}