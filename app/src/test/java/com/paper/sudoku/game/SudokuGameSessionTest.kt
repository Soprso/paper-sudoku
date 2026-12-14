package com.paper.sudoku.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.SudokuHintEngine

class SudokuGameSessionTest {
    @Test
    fun correctManualEntryEmitsOneCellPopupAndWrongEntryEmitsNone() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        session.selectCell(2)
        val correct = session.enterValue(TestPuzzles.solvedBoard[2])
        assertEquals(10, correct.scoreEarned)
        assertEquals(1, correct.scoreEvents.size)
        assertEquals(ScoreEventType.CORRECT_ENTRY, correct.scoreEvents.single().type)
        assertEquals(2, correct.scoreEvents.single().sourceCell)

        val other = SudokuGameSession(TestPuzzles.easyPuzzle)
        other.selectCell(2)
        val wrong = other.enterValue(1)
        assertTrue(wrong.scoreEvents.isEmpty())
        assertEquals(0, wrong.scoreEarned)
    }

    @Test
    fun notesAndHintsNeverEmitIndividualEntryPopup() {
        val notes = SudokuGameSession(TestPuzzles.easyPuzzle)
        notes.selectCell(2)
        assertTrue(notes.togglePencilNote(4).scoreEvents.isEmpty())

        val hint = SudokuGameSession(TestPuzzles.easyPuzzle)
        val board = HintBoard(hint.snapshot().grid, TestPuzzles.solvedBoard.values)
        val result = SudokuHintEngine().findHint(board) as HintResult.HintAvailable
        val hinted = hint.useHint(result.hint as SudokuHint.Placement)
        assertTrue(hinted.changed)
        assertTrue(hinted.scoreEvents.none { it.type == ScoreEventType.CORRECT_ENTRY })
    }

    @Test
    fun completingRowProducesOneFiftyPointScoreEvent() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        var rowBonusEvents = emptyList<com.paper.sudoku.domain.game.ScoreEvent>()
        for (cell in 0..8) {
            if (TestPuzzles.easyPuzzle.isGiven(cell)) continue
            session.selectCell(cell)
            val outcome = session.enterValue(TestPuzzles.solvedBoard[cell])
            rowBonusEvents = outcome.scoreEvents.filter { it.type == ScoreEventType.ROW_COMPLETION }
        }
        assertEquals(1, rowBonusEvents.size)
        assertEquals(50, rowBonusEvents.single().amount)
        assertEquals(0, rowBonusEvents.single().structureIndex)
    }

    @Test
    fun fullSolveEmitsEachStructureAndPuzzlePopupOnceWithAuthoritativeTotal() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        val events = mutableListOf<com.paper.sudoku.domain.game.ScoreEvent>()
        for (cell in 0 until 81) {
            if (TestPuzzles.easyPuzzle.isGiven(cell)) continue
            session.selectCell(cell)
            events += session.enterValue(TestPuzzles.solvedBoard[cell]).scoreEvents
        }
        assertEquals(51, events.count { it.type == ScoreEventType.CORRECT_ENTRY })
        assertEquals(9, events.count { it.type == ScoreEventType.ROW_COMPLETION })
        assertEquals(9, events.count { it.type == ScoreEventType.COLUMN_COMPLETION })
        assertEquals(9, events.count { it.type == ScoreEventType.SUBGRID_COMPLETION })
        assertEquals(1, events.count { it.type == ScoreEventType.PUZZLE_COMPLETION })
        assertEquals(51 * 10 + 9 * 50 * 3 + 200, session.currentScore)
        assertEquals(events.size, events.map { it.id }.toSet().size)
    }

    @Test
    fun restoredSessionDoesNotRetriggerCompletionEvents() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        var rowCompletionReported = false
        for (col in 0..8) {
            val index = col
            if (TestPuzzles.easyPuzzle.isGiven(index)) continue
            session.selectCell(index)
            val outcome = session.enterValue(TestPuzzles.easyPuzzle.solution[index])
            if (outcome.completedRows.contains(0)) rowCompletionReported = true
        }
        assertTrue("The final correct entry should complete row 0", rowCompletionReported)

        val restoredSession = SudokuGameSession(
            TestPuzzles.easyPuzzle,
            restoredSnapshot = session.snapshot()
        )
        for (index in 9 until 18) {
            if (TestPuzzles.easyPuzzle.isGiven(index)) continue
            restoredSession.selectCell(index)
            val outcome = restoredSession.enterValue(TestPuzzles.easyPuzzle.solution[index])
            assertTrue("Restoration must not report an old row completion", 0 !in outcome.completedRows)
            break
            }
    }
}
