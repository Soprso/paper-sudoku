package com.paper.sudoku.domain.engine

import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.domain.model.SudokuPuzzle

/** Structural Sudoku validation, independent from solution checking. */
object SudokuValidator {

    /** True when the grid contains only 0..9 and no duplicate in any unit. */
    fun isStructurallyValid(board: SudokuBoard): Boolean =
        board.duplicateIndices().isEmpty()

    /** A solved board: full and free from rule conflicts. */
    fun isCompleteAndValid(board: SudokuBoard): Boolean =
        board.isComplete && isStructurallyValid(board)

    /** Cells participating in a row/column/box duplicate. Empty cells never conflict. */
    fun conflictIndices(board: SudokuBoard): Set<Int> = board.duplicateIndices()

    /** Player cells that differ from the stored solution. Givens are excluded by caller. */
    fun incorrectIndices(
        board: SudokuBoard,
        puzzle: SudokuPuzzle
    ): Set<Int> {
        val result = mutableSetOf<Int>()
        for (index in 0 until SudokuBoard.CELL_COUNT) {
            if (puzzle.isGiven(index)) continue
            val value = board[index]
            if (value != 0 && value != puzzle.solution[index]) result.add(index)
        }
        return result
    }

    fun isSolved(board: SudokuBoard, puzzle: SudokuPuzzle): Boolean =
        board.isSolvedAs(puzzle.solution)

    fun isPuzzleConsistent(puzzle: SudokuPuzzle): Boolean {
        if (!puzzle.initial.cluesMatch(puzzle.solution)) return false
        if (!isStructurallyValid(puzzle.initial)) return false
        if (!isCompleteAndValid(puzzle.solution)) return false
        return SudokuSolver.hasUniqueSolution(puzzle.initial)
    }
}
