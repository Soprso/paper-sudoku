package com.paper.sudoku.game

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.RewardedHintAllowance
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.hints.*
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.game.GameUiState
import com.paper.sudoku.presentation.game.freeHintBadge
import org.junit.Assert.*
import org.junit.Test

class FreeHintBadgeTest {
    private fun badge(session: SudokuGameSession) = GameUiState(
        isLoading = false, hintAllowance = RewardedHintAllowance().snapshot(session.currentHintsUsed)
    ).freeHintBadge

    @Test fun onlyAppliedHintsSpendAllowanceAcrossRestores() {
        var game = SudokuGameSession(TestPuzzles.easyPuzzle)
        val other = SudokuGameSession(TestPuzzles.easyPuzzle)
        repeat(3) { spent ->
            val board = HintBoard(game.snapshot().grid, TestPuzzles.solvedBoard.values)
            val hint = (SudokuHintEngine().findHint(board) as HintResult.HintAvailable).hint as SudokuHint.Placement
            assertEquals((3 - spent).toString(), badge(game))
            assertTrue(game.useHint(hint).changed)
            assertFalse(game.useHint(hint).changed)
            game.selectCell(hint.targetIndex)
            game.eraseSelected()
            game.undo()
            game = SudokuGameSession(TestPuzzles.easyPuzzle, game.snapshot())
            assertEquals((2 - spent).toString(), badge(game))
            assertEquals("3", badge(other))
        }
        game.recordEliminationHint()
        assertEquals("0", badge(game))
    }

    @Test fun reviewAndInactiveBoardsHaveNoBadge() {
        for (geometry in BoardGeometry.entries) {
            val state = GameUiState(isLoading = false, geometry = geometry,
                hintAllowance = RewardedHintAllowance(restoredBonus = true).snapshot(3))
            assertEquals("0", state.freeHintBadge)
            assertNull(state.copy(isReview = true).freeHintBadge)
            assertNull(state.copy(status = GameStatus.COMPLETED).freeHintBadge)
            assertNull(state.copy(status = GameStatus.FAILED).freeHintBadge)
        }
    }
}
