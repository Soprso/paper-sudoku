package com.paper.sudoku.domain.model

import java.time.LocalDate
import com.paper.sudoku.domain.game.PlaySnapshot

/**
 * A generated puzzle and its verified solution.
 *
 * [sourceId] is the persistent puzzle row when the puzzle came from storage. A
 * freshly generated but not-yet-saved puzzle can use 0.
 */
data class SudokuPuzzle(
    val sourceId: Long,
    val initial: SudokuBoard,
    val solution: SudokuBoard,
    val difficulty: Difficulty,
    val level: Int? = null,
    val dailyDate: LocalDate? = null
) {
    init {
        require(initial.filledCount > 0) { "A puzzle needs at least one clue." }
        require(initial.cluesMatch(solution)) { "Puzzle clues must agree with the solution." }
    }

    val clues: Int get() = initial.filledCount

    fun isGiven(index: Int): Boolean = initial[index] != 0

    fun solutionAt(index: Int): Int = solution[index]
}

data class GeneratedPuzzle(
    val initial: SudokuBoard,
    val solution: SudokuBoard,
    val difficulty: Difficulty,
    val classifiedDifficulty: Difficulty?
)

data class SudokuCell(
    val row: Int,
    val col: Int,
    val value: Int = 0,
    val given: Boolean = false,
    val hinted: Boolean = false,
    /** True when the player's accepted, correct value is locked in place. */
    val locked: Boolean = false,
    val notes: Set<Int> = emptySet(),
    val isError: Boolean = false,
    val isConflict: Boolean = false,
    val boardSize: Int = 9
) {
    val index: Int get() = row * boardSize + col
    val isEditable: Boolean get() = !given && !hinted && !locked
}

enum class GameStatus {
    IN_PROGRESS,
    COMPLETED,
    FAILED
}

data class GameSnapshot(
    val puzzle: SudokuPuzzle,
    override val grid: List<Int>,
    val notes: Map<Int, Set<Int>>,
    val hintedIndices: Set<Int>,
    /** Cells whose accepted correct values are locked and can never be edited. */
    val lockedIndices: Set<Int> = emptySet(),
    override val mistakes: Int,
    override val hintsUsed: Int,
    override val status: GameStatus,
    val moveCount: Int,
    val score: Int = 0,
    val scoreBreakdown: ScoreBreakdown = ScoreBreakdown()
) : PlaySnapshot {
    init {
        require(grid.size == 81)
        require(grid.indices.all { grid[it] == 0 || grid[it] in 1..9 })
    }

    override fun cell(index: Int): SudokuCell = SudokuCell(
        row = index / 9,
        col = index % 9,
        value = grid[index],
        given = puzzle.isGiven(index),
        hinted = index in hintedIndices,
        locked = index in lockedIndices,
        notes = notes[index].orEmpty()
    )

    val filledCount: Int get() = grid.count { it != 0 }
    val isComplete: Boolean get() = grid.none { it == 0 }
}
