package com.paper.sudoku.hints

import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.HintUnit
import com.paper.sudoku.domain.hints.HintUnitType
import com.paper.sudoku.domain.hints.PointingPairDetector
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import com.paper.sudoku.domain.hints.SudokuHintEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Tests for the Pointing Pair technique detector.
 * These tests verify the detector in isolation and through the engine.
 */
class SudokuPointingPairTest {

    private val engine = SudokuHintEngine()
    private val detector = PointingPairDetector()

    @Test
    fun pointingPairRowIsDetectedWithItsEliminations() {
        // Box 0 (top-left): digit 9 has exactly two positions, both in row 2
        // (cells 18 and 19). This should eliminate 9 from row 2 outside box 0.
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = detector.findInBox(board, analyzer, HintUnit(HintUnitType.BOX, 0))

        assertNotNull("Pointing Pair should be found in box 0", deduction)
        val d = deduction!!
        assertEquals(HintTechnique.POINTING_PAIR, d.technique)
        assertEquals(HintUnitType.ROW, d.unit.type)
        assertEquals(2, d.unit.index) // Row 2
        assertEquals(2, d.patternIndices.size)
        assertEquals(setOf(9), d.pairDigits)
        assertTrue("Should have eliminations in row 2 outside box 0", d.eliminations.isNotEmpty())
        // Eliminations should be in row 2, columns 3-8 (outside box 0)
        val eliminationIndices = d.eliminations.map { it.index }.toSet()
        assertTrue("All eliminations should be in row 2", eliminationIndices.all { it / 9 == 2 })
        assertTrue("No eliminations should be in box 0 (cols 0-2)", eliminationIndices.all { it % 9 >= 3 })
    }

    @Test
    fun pointingPairColumnIsDetectedWithItsEliminations() {
        // In box 0, digit 3 appears only in cells 1 and 10 (column 1).
        // This should eliminate 3 from column 1 outside box 0.
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_COLUMN)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = detector.findInBox(board, analyzer, HintUnit(HintUnitType.BOX, 0))

        assertNotNull("Pointing Pair should be found in box 0", deduction)
        val d = deduction!!
        assertEquals(HintTechnique.POINTING_PAIR, d.technique)
        assertEquals(HintUnitType.COLUMN, d.unit.type)
        assertEquals(1, d.unit.index) // Column 1
        assertEquals(setOf(3), d.pairDigits)
        assertTrue("Should have eliminations in column 1 outside box 0", d.eliminations.isNotEmpty())
        val eliminationIndices = d.eliminations.map { it.index }.toSet()
        assertTrue("All eliminations should be in column 1", eliminationIndices.all { it % 9 == 1 })
        assertTrue("No eliminations should be in box 0 (rows 0-2)", eliminationIndices.all { it / 9 >= 3 })
    }

    @Test
    fun pointingPairIsFoundThroughEngine() {
        // Remove the 2 in row seven so the earlier Naked Pair no longer applies.
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW.replaceRange(60, 61, "0"))
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.POINTING_PAIR, hint.technique)
        assertTrue(hint.eliminations.isNotEmpty())
        // Pattern should be the two cells in the box
        assertEquals(2, hint.patternIndices.size)
        // Focus should be the row where eliminations happen
        assertEquals(1, hint.focusUnits.size)
        assertEquals(HintUnitType.ROW, hint.focusUnits.first().type)
    }

    @Test
    fun pointingPairRequiresExactlyTwoPositions() {
        // If a digit has 3 positions in a box (all in same row), it's a Pointing Triple,
        // not a Pointing Pair. Our detector only handles exactly 2.
        val board = createTripleCandidateBoard()
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = detector.findInBox(board, analyzer, HintUnit(HintUnitType.BOX, 0))

        assertNull("Pointing Pair requires exactly 2 positions, not 3", deduction)
    }

    @Test
    fun pointingPairRequiresSameRowOrColumn() {
        // If two positions are in different rows AND different columns, not a pointing pair
        val board = createDiagonalCandidatesBoard()
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = detector.findInBox(board, analyzer, HintUnit(HintUnitType.BOX, 0))

        assertNull("Two positions must share row or column", deduction)
    }

    @Test
    fun pointingPairEliminationsOnlyOutsideBox() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = detector.findInBox(board, analyzer, HintUnit(HintUnitType.BOX, 0))

        assertNotNull(deduction)
        val d = deduction!!
        // All eliminations must be outside the source box
        val box0Cells = HintUnit(HintUnitType.BOX, 0).cells.toSet()
        for (elim in d.eliminations) {
            assertFalse("Elimination at ${elim.index} should be outside box 0", elim.index in box0Cells)
        }
    }

    @Test
    fun pointingPairNoEffectWhenNoCandidatesOutsideBox() {
        // If the row/column outside the box has no candidates for the digit, no hint
        val board = createNoExternalCandidatesBoard()
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = detector.findInBox(board, analyzer, HintUnit(HintUnitType.BOX, 0))

        assertNull("No eliminations possible = no hint", deduction)
    }

    @Test
    fun pointingPairExplanationDescribesTheBoxAndLine() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW.replaceRange(60, 61, "0"))
        val hint = HintTestSupport.elimination(engine.findHint(board))
        val presentation = hint.presentation

        assertEquals(HintTechnique.POINTING_PAIR, hint.technique)
        // The technique-specific explanation names the box that contains the pair
        // and the line the digit points along.
        assertTrue(presentation.technique.contains("Pointing Pair"))
        assertTrue(presentation.technique.contains("Box 1"))
        assertTrue(presentation.technique.contains("9"))
        assertTrue(presentation.technique.contains("row"))
        assertTrue(presentation.reasoning.contains("Box 1"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 1"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 2"))
        assertTrue(presentation.answer, presentation.answer.contains("Rule out candidate 9"))
        assertTrue(
            presentation.answer,
            presentation.answer.contains("must be in one of those two cells")
        )
        assertFalse(presentation.answer.contains("only possibility"))
        assertEquals("Rule out candidate 9 elsewhere in Row 3", hint.targetLabel)
    }

    // ────────────────────────────────────────────────────────────────────────
    // Test board builders
    // ────────────────────────────────────────────────────────────────────────

    /**
     * Creates a board where in box 0, digit 2 has candidates only at cells 10 and 11 (row 1).
     * This is a Pointing Triple (3 positions in same row) - NOT a Pointing Pair.
     * The test expects null because PP requires exactly 2 positions.
     */
    private fun createTripleCandidateBoard(): HintBoard {
        // Found by search: box 0 has digit 6 at cells 9, 10, 11 (row 1) - 3 positions
        val values =
            "500670910" +
            "000100000" +
            "198040007" +
            "859761000" +
            "020800791" +
            "000020856" +
            "900007084" +
            "000000030" +
            "300000070"
        return HintTestSupport.board(values)
    }

    /**
     * Creates a board where in box 0, a digit has 2 candidates in different rows and columns.
     * This is NOT a pointing pair (must share row OR column).
     */
    private fun createDiagonalCandidatesBoard(): HintBoard {
        // Found by search: box 0 has digit 7 at cells 10 (1,1) and 18 (2,0) - diagonal
        val values =
            "000670000" +
            "600005308" +
            "090002000" +
            "050700423" +
            "400000091" +
            "010024006" +
            "060000084" +
            "087409030" +
            "340080100"
        return HintTestSupport.board(values)
    }

    /**
     * Creates a board where pointing pair exists but no eliminations outside box.
     * In box 0, digit 2 at cells 10, 11 (row 1) but no 2 candidates in row 1 outside box 0.
     */
    private fun createNoExternalCandidatesBoard(): HintBoard {
        // Found by search: box 0 has digit 2 at cells 10, 11 with no external eliminations
        val values =
            "000000902" +
            "000000348" +
            "000042560" +
            "850060003" +
            "006000000" +
            "000020856" +
            "901037280" +
            "287000630" +
            "305280009"
        return HintTestSupport.board(values)
    }
}
