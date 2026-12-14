package com.paper.sudoku.hints

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.hints.*
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.presentation.game.HintDialogState
import org.junit.Assert.*
import org.junit.Test

class HintConversationTest {
    private val engine = SudokuHintEngine()

    @Test
    fun repeatedRequestsAdvanceWithoutAutoFillingOrReusingStaleHints() {
        val board = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0, 80))
        val result = engine.findHint(board)
        val hint = HintTestSupport.placement(result)
        val first = HintDialogState(1, result, board)
        val second = requireNotNull(first.reopen(board))
        val third = requireNotNull(second.reopen(board))
        assertEquals(2, second.level)
        assertEquals(3, third.level)
        assertEquals(third, third.reopen(board))
        assertFalse(hint.presentation.textAt(1).contains(hint.cellName))
        assertTrue(hint.presentation.textAt(2).contains(hint.technique.displayName))
        assertTrue(hint.presentation.textAt(3).contains(hint.cellName))
        assertTrue(hint.presentation.textAt(4).contains("${hint.answer} in ${hint.cellName}"))
        assertNull(third.reopen(HintTestSupport.board(HintTestSupport.solvedWithEmpty(80))))
        assertNull(third.copy(eliminationApplied = true).reopen(board))
    }

    @Test
    fun neverGuessOrTreatMistakesAsConstraints() {
        fun check(grid: String, reason: HintUnavailableReason) {
            val result = engine.findHint(HintTestSupport.board(grid)) as HintResult.Unavailable
            assertEquals(reason, result.reason)
            assertTrue(result.message.isNotBlank())
        }
        check(TestPuzzles.SOLVED, HintUnavailableReason.BOARD_COMPLETED)
        check("3" + TestPuzzles.SOLVED.drop(1), HintUnavailableReason.BOARD_FULL_WITH_ERRORS)
        check("33" + "0".repeat(79), HintUnavailableReason.CONFLICTING_ENTRIES)
        check("3" + "0".repeat(80), HintUnavailableReason.INCORRECT_ENTRY)
        check("0".repeat(81), HintUnavailableReason.NO_DEDUCTION)
        val empty = HintTestSupport.board("0".repeat(81))
        for (detector in HintTechniqueRegistry.standard().orderedDetectors) {
            assertNull(detector.id, detector.findHint(empty, SudokuCandidateAnalyzer(empty), null))
        }
        assertTrue(engine.findHint(empty, mapOf(0 to setOf(5))) is HintResult.Unavailable)
    }

    @Test
    fun pairsPrecedePointingAndSelectionDoesNotChangeTheDifficultyOrder() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        assertNotNull(PointingPairDetector().findHint(board, analyzer, null))
        val result = engine.findHint(board, preferredCell = 18)
        assertEquals(HintTechnique.NAKED_PAIR, HintTestSupport.available(result).technique)
        assertEquals(result, engine.findHint(board, preferredCell = 18))
    }

    @Test
    fun earlierEliminationsAreExplainedAndRetainedOnlyAcrossTheProvenMove() {
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_COLUMN)
        val identity = HintTestSupport.identity()
        val state = TemporaryHintState.start(identity, board.values)
        val pair = HintTestSupport.elimination(engine.findHint(board))
        val applied = requireNotNull(EliminationHintApplier.apply(board, state, pair))
        val next = HintTestSupport.placement(engine.findHint(board, applied.eliminatedCandidates))
        assertEquals(HintTechnique.HIDDEN_SINGLE, next.technique)
        assertTrue(next.presentation.reasoning.contains("Earlier eliminations"))
        val placed = board.copy(values = board.values.toMutableList().apply { set(next.targetIndex, next.answer) })
        val carried = requireNotNull(applied.afterPlacement(identity, placed, next))
        assertEquals(applied.eliminatedCandidates - next.targetIndex, carried.eliminatedCandidates)
        assertNull(applied.afterPlacement(identity, board, next))
        assertNull(applied.afterPlacement(identity.copy(level = 9), placed, next))
        val altered = pair.copy(eliminations = listOf(CellElimination(31, setOf(board.solution[31]))))
        assertNull(EliminationHintApplier.apply(board, state, altered))
    }

    @Test
    fun finalHintAwardsOnlyPuzzleCompletionAndCannotReplayOrRedirect() {
        val grid = HintTestSupport.solvedWithEmpty(0)
        val session = SudokuGameSession(TestPuzzles.easyPuzzle.copy(initial = SudokuBoard.fromGridString(grid)))
        val hint = HintTestSupport.placement(engine.findHint(HintTestSupport.board(grid)))
        assertFalse(session.useHint(hint.copy(answer = 9)).changed)
        assertFalse(session.useHint(hint.copy(targetIndex = 1)).changed)
        val outcome = session.useHint(hint)
        assertTrue(outcome.completed)
        assertEquals(ScoreEventType.PUZZLE_COMPLETION, outcome.scoreEvents.single().type)
        val snapshot = session.snapshot()
        assertEquals(1, snapshot.hintsUsed)
        assertEquals(setOf(0), snapshot.hintedIndices)
        assertEquals(0, snapshot.scoreBreakdown.manualEntryPoints)
        assertEquals(0, snapshot.scoreBreakdown.rowBonusPoints)
        assertEquals(0, snapshot.scoreBreakdown.columnBonusPoints)
        assertEquals(0, snapshot.scoreBreakdown.boxBonusPoints)
        assertFalse(session.useHint(hint).changed)
        assertEquals(snapshot, session.snapshot())
    }
}
