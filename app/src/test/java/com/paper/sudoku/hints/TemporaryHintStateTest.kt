package com.paper.sudoku.hints

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.hints.HintSessionIdentity
import com.paper.sudoku.domain.hints.TemporaryHintState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryHintStateTest {

    private val identity = HintSessionIdentity(
        puzzleKey = "session-1",
        difficulty = "EASY",
        level = 1
    )

    @Test
    fun stateIsBoundToItsPuzzleAndBoard() {
        val board = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0)).values
        val state = TemporaryHintState.start(identity, board)

        assertTrue(state.matches(identity, board))
        assertFalse(state.matches(identity.copy(difficulty = "HARD"), board))
        assertFalse(state.matches(identity, board.mapIndexed { index, value ->
            if (index == 1) 9 else value
        }))
    }

    @Test
    fun eliminationsAreImmutableAndDoNotMutateTheSourceBoardOrNotes() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        session.selectCell(40)
        session.togglePencilNote(1)
        val snapshot = session.snapshot()
        val state = TemporaryHintState.start(identity, snapshot.grid)

        val updated = state.withElimination(40, setOf(2, 8))

        assertTrue(state.eliminatedCandidates.isEmpty())
        assertEquals(setOf(2, 8), updated.eliminatedCandidates[40])
        assertTrue(updated.matches(identity, snapshot.grid))

        // The temporary model is not connected to gameplay state.
        val after = session.snapshot()
        assertEquals(snapshot.grid, after.grid)
        assertEquals(snapshot.notes, after.notes)
        assertEquals(setOf(1), after.notes[40])
    }

    @Test
    fun boardValuesAreCopiedAtCreation() {
        val mutable = HintTestSupport.board(
            HintTestSupport.solvedWithEmpty(0)
        ).values.toMutableList()
        val state = TemporaryHintState.start(identity, mutable)

        mutable[0] = 9

        assertEquals(0, state.boardValues[0])
    }

    @Test
    fun clearedKeepsIdentityButDropsEliminations() {
        val board = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0)).values
        val state = TemporaryHintState.start(identity, board)
            .withElimination(0, setOf(2, 8))
            .cleared()

        assertTrue(state.eliminatedCandidates.isEmpty())
        assertTrue(state.matches(identity, board))
    }

    @Test
    fun eliminationsCannotTargetFilledCellsOrUseInvalidDigits() {
        val board = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0)).values
        val state = TemporaryHintState.start(identity, board)

        assertThrows(IllegalArgumentException::class.java) {
            state.withElimination(1, setOf(2))
        }
        assertThrows(IllegalArgumentException::class.java) {
            state.withElimination(0, emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            state.withElimination(0, setOf(0))
        }
        assertThrows(IllegalArgumentException::class.java) {
            state.withElimination(81, setOf(1))
        }
    }
}
