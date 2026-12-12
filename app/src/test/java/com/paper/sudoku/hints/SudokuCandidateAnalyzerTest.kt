package com.paper.sudoku.hints

import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintUnit
import com.paper.sudoku.domain.hints.HintUnitType
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuCandidateAnalyzerTest {

    @Test
    fun correctEntriesAreTrustedConstraints() {
        val values = MutableList(81) { 0 }
        values[1] = 3 // Matches the verified solution at row 1, column 2.
        val board = HintBoard(values = values, solution = HintTestSupport.SOLVED.map { it - '0' })
        val analyzer = SudokuCandidateAnalyzer(board)

        assertTrue(board.isTrusted(1))
        assertFalse(3 in analyzer.candidates(0))
    }

    @Test
    fun incorrectEntriesNeverConstrainCandidates() {
        val values = MutableList(81) { 0 }
        values[1] = 5 // Wrong: the verified solution has 3 here.
        val board = HintBoard(values = values, solution = HintTestSupport.SOLVED.map { it - '0' })
        val analyzer = SudokuCandidateAnalyzer(board)

        assertFalse(board.isTrusted(1))
        assertTrue(board.isIncorrect(1))
        // The wrong 5 must not remove the real candidate 5 from the target cell.
        assertTrue(5 in analyzer.candidates(0))
    }

    @Test
    fun givenAndCorrectFilledCellsAreBothTrusted() {
        val given = HintTestSupport.board(HintTestSupport.SOLVED, givens = setOf(0))
        val filledButNotGiven = HintTestSupport.board(HintTestSupport.SOLVED)

        assertTrue(given.isGiven(0))
        assertTrue(given.isTrusted(0))
        assertFalse(filledButNotGiven.isGiven(0))
        // A hinted/correct player cell is trusted by solution agreement, not by
        // the given index set.
        assertTrue(filledButNotGiven.isTrusted(0))
    }

    @Test
    fun candidatesMapContainsOnlyEmptyCellsAndIsBuiltOnce() {
        val board = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0, 1))
        val analyzer = SudokuCandidateAnalyzer(board)

        assertEquals(setOf(0, 1), analyzer.candidatesMap().keys)
        assertFalse(2 in analyzer.candidatesMap())
        assertTrue(analyzer.candidates(0).isNotEmpty())
        assertTrue(analyzer.candidates(2).isEmpty())
        assertSame(analyzer.candidatesMap(), analyzer.candidatesMap())
    }

    @Test
    fun unitEmptyCellsRespectRowColumnAndBoxOrder() {
        val board = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0, 1, 9))
        val analyzer = SudokuCandidateAnalyzer(board)

        assertEquals(
            listOf(0, 1),
            analyzer.unitEmptyCells(HintUnit(HintUnitType.ROW, 0))
        )
        assertEquals(
            listOf(0, 9),
            analyzer.unitEmptyCells(HintUnit(HintUnitType.COLUMN, 0))
        )
        assertEquals(
            listOf(0, 1, 9),
            analyzer.unitEmptyCells(HintUnit(HintUnitType.BOX, 0))
        )
    }

    @Test
    fun positionsListsOnlyEmptyCellsWhereTheDigitIsACandidate() {
        val values = MutableList(81) { 0 }
        values[7] = 1 // Correct: solution[7] == 1.
        val board = HintBoard(values = values, solution = HintTestSupport.SOLVED.map { it - '0' })
        val analyzer = SudokuCandidateAnalyzer(board)

        assertEquals(
            listOf(0, 1, 2, 3, 4, 5, 6, 8),
            analyzer.positions(HintUnit(HintUnitType.ROW, 0), 5)
        )
        assertFalse(7 in analyzer.positions(HintUnit(HintUnitType.ROW, 0), 5))
        // The digit already placed in the row is not a candidate anywhere else.
        assertTrue(analyzer.positions(HintUnit(HintUnitType.ROW, 0), 1).isEmpty())
    }

    @Test
    fun fullyFilledBoardHasNoCandidateTargets() {
        val board = HintTestSupport.board(HintTestSupport.SOLVED)
        val analyzer = SudokuCandidateAnalyzer(board)

        assertTrue(analyzer.candidatesMap().isEmpty())
        assertTrue(analyzer.candidates(0).isEmpty())
        assertFalse(0 in analyzer.unitEmptyCells(HintUnit(HintUnitType.ROW, 0)))
    }
}
