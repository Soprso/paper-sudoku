package com.paper.sudoku.hints

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.hints.EliminationHintApplier
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.HintUnitType
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.SudokuHintEngine
import com.paper.sudoku.domain.hints.TemporaryHintState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Sequential behaviour of the intermediate pair techniques: a verified
 * elimination, once explicitly applied, must feed the next hint, must never
 * repeat, and must never touch the real board, notes, score, or persistence.
 */
class SequentialPairHintTest {

    private val engine = SudokuHintEngine()
    private val identity = HintTestSupport.identity()

    @Test
    fun applyingTheFirstPairEliminationFeedsTheNextHintWithoutRepeatingIt() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val state = TemporaryHintState.start(identity, board.values)

        val first = HintTestSupport.elimination(engine.findHint(board))
        assertEquals(HintTechnique.NAKED_PAIR, first.technique)
        assertEquals(0, first.focusUnits.single().index)
        assertEquals(setOf(0, 2), first.patternIndices)
        assertTrue(state.eliminatedCandidates.isEmpty())

        val applied = EliminationHintApplier.apply(board, state, first)
        assertNotNull(applied)
        requireNotNull(applied)
        assertEquals(
            mapOf(
                3 to setOf(5),
                5 to setOf(5),
                6 to setOf(4, 5),
                7 to setOf(4)
            ),
            applied.eliminatedCandidates
        )

        // The next hint sees the updated candidate set...
        val analyzer = SudokuCandidateAnalyzer(board, applied.eliminatedCandidates)
        assertFalse(4 in analyzer.candidates(6))
        assertFalse(5 in analyzer.candidates(6))

        // ...and moves on instead of suggesting the same pair again.
        val second = HintTestSupport.elimination(
            engine.findHint(board, applied.eliminatedCandidates)
        )
        assertEquals(HintTechnique.NAKED_PAIR, second.technique)
        assertEquals(3, second.focusUnits.single().index)
        assertEquals(setOf(28, 31), second.patternIndices)
        assertFalse(second.patternIndices == first.patternIndices)
        assertFalse(second.focusUnits == first.focusUnits)

        // The deduction never writes to the board the player is solving.
        assertEquals(HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW).values, board.values)
    }

    @Test
    fun reApplyingAnAlreadyAppliedEliminationIsRejected() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val state = TemporaryHintState.start(identity, board.values)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        val once = EliminationHintApplier.apply(board, state, hint)
        assertNotNull(once)
        val twice = EliminationHintApplier.apply(board, requireNotNull(once), hint)

        assertNull(twice)
        assertEquals(once.eliminatedCandidates, requireNotNull(once).eliminatedCandidates)
    }

    @Test
    fun appliedEliminationsCanEventuallyExposeANakedSingle() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        // Cell 25 has candidates {3, 6, 7} and its solution digit is 6.
        // Removing the other two candidates must expose a verified Naked Single.
        val state = TemporaryHintState.start(identity, board.values)
            .withElimination(25, setOf(3, 7))

        val result = engine.findHint(board, state.eliminatedCandidates, preferredCell = 25)
        val hint = HintTestSupport.placement(result)

        assertEquals(HintTechnique.NAKED_SINGLE, hint.technique)
        assertEquals(25, hint.targetIndex)
        assertEquals(6, hint.answer)
        assertTrue(6 in SudokuCandidateAnalyzer(board, state.eliminatedCandidates).candidates(25))
    }

    @Test
    fun temporaryEliminationsNeverRemoveTheVerifiedSolutionDigit() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        // A malformed state tries to eliminate the true answer at cell 25.
        val state = TemporaryHintState.start(identity, board.values)
            .withElimination(25, setOf(6))

        val analyzer = SudokuCandidateAnalyzer(board, state.eliminatedCandidates)
        assertTrue(6 in analyzer.candidates(25))
    }

    @Test
    fun hiddenPairEliminationIsHonouredAndNotRepeated() {
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_COLUMN)
        val state = TemporaryHintState.start(identity, board.values)

        val first = HintTestSupport.elimination(engine.findHint(board))
        assertEquals(HintTechnique.HIDDEN_PAIR, first.technique)
        assertEquals(setOf(31, 49), first.patternIndices)

        val applied = EliminationHintApplier.apply(board, state, first)
        assertNotNull(applied)
        requireNotNull(applied)

        val analyzer = SudokuCandidateAnalyzer(board, applied.eliminatedCandidates)
        assertEquals(setOf(2, 6), analyzer.candidates(31))
        assertEquals(setOf(2, 6), analyzer.candidates(49))

        val next = engine.findHint(board, applied.eliminatedCandidates)
        val nextHint = HintTestSupport.available(next)
        assertEquals(HintTechnique.HIDDEN_SINGLE, nextHint.technique)
        assertEquals(HintUnitType.ROW, nextHint.focusUnits.single().type)
        assertEquals(30, (nextHint as SudokuHint.Placement).targetIndex)
        assertEquals(7, nextHint.answer)

        assertNull(EliminationHintApplier.apply(board, applied, first))
    }

    @Test
    fun stateIsRejectedAfterAnUnexpectedBoardChange() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val state = TemporaryHintState.start(identity, board.values)
        val hint = HintTestSupport.elimination(engine.findHint(board))
        val applied = requireNotNull(EliminationHintApplier.apply(board, state, hint))

        val changedValues = board.values.toMutableList().also { it[0] = if (it[0] == 0) 1 else 0 }
        val changedBoard = HintTestSupport.board(changedValues.joinToString("") { it.toString() })

        assertFalse(applied.matches(identity, changedBoard.values))
        assertNull(EliminationHintApplier.apply(changedBoard, applied, hint))
    }

    @Test
    fun stateIsRejectedAfterAPuzzleOrDifficultyChange() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val state = TemporaryHintState.start(identity, board.values)

        assertFalse(state.matches(identity.copy(puzzleKey = "another-puzzle"), board.values))
        assertFalse(state.matches(identity.copy(difficulty = "HARD"), board.values))
        assertTrue(state.cleared().matches(identity, board.values))
        assertTrue(state.cleared().eliminatedCandidates.isEmpty())
    }

    @Test
    fun openingOrReadingAHintNeverAppliesIt() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val state = TemporaryHintState.start(identity, board.values)

        val first = engine.findHint(board)
        val second = engine.findHint(board, state.eliminatedCandidates)

        assertTrue(first is HintResult.HintAvailable)
        assertTrue(second is HintResult.HintAvailable)
        assertTrue(state.eliminatedCandidates.isEmpty())
        assertTrue(state.boardValues == board.values)
    }

    @Test
    fun duplicateApplicationDoesNotDoubleCountHintsOrChangeGameplayState() {
        val session = SudokuGameSession(TestPuzzles.easyPuzzle)
        val before = session.snapshot()
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val state = TemporaryHintState.start(identity, board.values)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        val once = EliminationHintApplier.apply(board, state, hint)
        assertNotNull(once)
        session.recordEliminationHint()

        val twice = EliminationHintApplier.apply(board, requireNotNull(once), hint)
        assertNull(twice)
        // The UI only records a hint when the applier returns a fresh state.
        if (twice != null) session.recordEliminationHint()

        val after = session.snapshot()
        assertEquals(1, after.hintsUsed)
        assertEquals(before.grid, after.grid)
        assertEquals(before.notes, after.notes)
        assertEquals(before.score, after.score)
    }
}
