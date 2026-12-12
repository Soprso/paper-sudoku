package com.paper.sudoku.hints

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.SudokuHintEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuHintEngineTest {

    private val engine = SudokuHintEngine()

    @Test
    fun lastRemainingCellIsStillFoundFirst() {
        val hint = HintTestSupport.placement(
            engine.findHint(HintTestSupport.board(HintTestSupport.solvedWithEmpty(0)))
        )

        assertEquals(HintTechnique.LAST_REMAINING_CELL, hint.technique)
        assertEquals(0, hint.targetIndex)
        assertEquals(5, hint.answer)
        assertEquals("Row 1, Column 1", hint.targetLabel)
    }

    @Test
    fun nakedSingleIsStillFoundAndVerified() {
        // Six empties keep every unit at two or more empties, so Last Remaining
        // Cell cannot fire. Cell 0 is down to the single candidate 5.
        val hint = HintTestSupport.placement(
            engine.findHint(
                HintTestSupport.board(
                    HintTestSupport.solvedWithEmpty(0, 2, 9, 10, 19, 20)
                )
            )
        )

        assertEquals(HintTechnique.NAKED_SINGLE, hint.technique)
        assertEquals(0, hint.targetIndex)
        assertEquals(5, hint.answer)
        assertEquals(setOf(5), hint.candidates)
    }

    @Test
    fun hiddenSingleIsStillFoundAndVerified() {
        // Fixed partial board from the verified solution: no unit has exactly one
        // empty cell, no cell is a naked single, and 8 has only one home in row 1.
        val values =
            "504070912070195008090000500800701023020800700703020850900507204287419005000280109"

        val hint = HintTestSupport.placement(
            engine.findHint(HintTestSupport.board(values))
        )

        assertEquals(HintTechnique.HIDDEN_SINGLE, hint.technique)
        assertEquals(5, hint.targetIndex)
        assertEquals(8, hint.answer)
        assertTrue(hint.candidates.size > 1)
    }

    @Test
    fun pencilNotesNeverChangeTheHintAnalysis() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        session.selectCell(40)
        session.togglePencilNote(1)
        val withNotes = session.snapshot()
        assertEquals(setOf(1), withNotes.notes[40])

        session.selectCell(40)
        session.togglePencilNote(1)
        val withoutNotes = session.snapshot()
        assertNotEquals(withNotes.notes, withoutNotes.notes)

        val withNotesResult = engine.findHint(
            HintBoard(
                values = withNotes.grid,
                solution = withNotes.puzzle.solution.values
            )
        )
        val withoutNotesResult = engine.findHint(
            HintBoard(
                values = withoutNotes.grid,
                solution = withoutNotes.puzzle.solution.values
            )
        )

        // HintBoard deliberately has no notes channel: only values, the verified
        // solution and given indices can influence a deduction.
        assertEquals(withNotesResult, withoutNotesResult)
        assertTrue(withNotesResult is com.paper.sudoku.domain.hints.HintResult.HintAvailable)
    }

    @Test
    fun placementVariantsStillCarryTheSharedPresentationAndFocus() {
        val hint = HintTestSupport.placement(
            engine.findHint(HintTestSupport.board(HintTestSupport.solvedWithEmpty(0)))
        ) as SudokuHint.Placement

        assertTrue(hint.focusUnits.isNotEmpty())
        assertEquals(hint.focusUnits.first().cells.toSet(), hint.focusIndices)
        assertTrue(hint.presentation.gentle.isNotBlank())
        assertTrue(hint.presentation.technique.isNotBlank())
        assertTrue(hint.presentation.reasoning.isNotBlank())
        assertTrue(hint.presentation.answer.isNotBlank())
    }
}
