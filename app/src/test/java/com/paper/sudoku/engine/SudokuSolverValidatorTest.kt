package com.paper.sudoku.engine

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.engine.SudokuValidator
import com.paper.sudoku.domain.model.SudokuBoard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuSolverValidatorTest {

    @Test
    fun solvedBoardIsCompleteAndValid() {
        val board = TestPuzzles.solvedBoard
        assertTrue(board.isComplete)
        assertTrue(SudokuValidator.isCompleteAndValid(board))
        assertTrue(SudokuValidator.isStructurallyValid(board))
        assertEquals(81, board.filledCount)
    }

    @Test
    fun rowConflictIsDetected() {
        val conflicts = SudokuValidator.conflictIndices(TestPuzzles.emptyRowConflict())
        assertEquals(setOf(0, 1), conflicts)
        assertFalse(SudokuValidator.isStructurallyValid(TestPuzzles.emptyRowConflict()))
    }

    @Test
    fun columnConflictIsDetected() {
        val conflicts = SudokuValidator.conflictIndices(TestPuzzles.emptyColumnConflict())
        assertEquals(setOf(0, 9), conflicts)
    }

    @Test
    fun boxConflictIsDetected() {
        val conflicts = SudokuValidator.conflictIndices(TestPuzzles.emptyBoxConflict())
        assertEquals(setOf(0, 10), conflicts)
    }

    @Test
    fun unsolvableBoardHasNoSolution() {
        assertEquals(0, SudokuSolver.countSolutions(TestPuzzles.unsolvableBoard(), limit = 2))
        assertFalse(SudokuSolver.hasUniqueSolution(TestPuzzles.unsolvableBoard()))
    }

    @Test
    fun emptyBoardHasMultipleSolutions() {
        assertEquals(2, SudokuSolver.countSolutions(SudokuBoard.empty(), limit = 2))
        assertFalse(SudokuSolver.hasUniqueSolution(SudokuBoard.empty()))
    }

    @Test
    fun uniquePuzzleHasExactlyOneSolution() {
        assertEquals(1, SudokuSolver.countSolutions(TestPuzzles.easyInitial, limit = 2))
        assertTrue(SudokuSolver.hasUniqueSolution(TestPuzzles.easyInitial))
        assertEquals(TestPuzzles.solvedBoard, SudokuSolver.solve(TestPuzzles.easyInitial))
    }

    @Test
    fun solverReturnsNullForContradictoryBoard() {
        val board = TestPuzzles.emptyRowConflict()
        assertEquals(null, SudokuSolver.solve(board))
    }

    @Test
    fun puzzleValidatorAcceptsConsistentUniquePuzzle() {
        assertNotNull(SudokuSolver.solve(TestPuzzles.easyInitial))
        assertTrue(SudokuValidator.isPuzzleConsistent(TestPuzzles.easyPuzzle))
    }
}
