package com.paper.sudoku.game

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.SudokuHintEngine
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuBoard
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class FastPencilTest {
    private val puzzle = TestPuzzles.easyPuzzle

    @Test fun onlyEasyAndMediumClassicLevelsAndTheirReplays() {
        for (mode in GameMode.entries) for (difficulty in Difficulty.entries) {
            val game = SudokuGameSession(puzzle.copy(difficulty = difficulty), mode = mode)
            val allowed = mode in listOf(GameMode.LEVEL, GameMode.REPLAY) &&
                difficulty in listOf(Difficulty.EASY, Difficulty.MEDIUM)
            assertEquals(allowed, game.fastPencilAllowance != null)
            assertEquals(allowed, game.fastPencil().changed)
        }
        assertFalse(SudokuGameSession(puzzle.copy(dailyDate = LocalDate.of(2026, 1, 1))).fastPencil().changed)
    }

    @Test fun usesLiveGridIncludingMistakesAndMergesManualNotesAsOneUndoStep() {
        val game = SudokuGameSession(puzzle)
        game.selectCell(2)
        game.enterValue(1) // wrong but visible; excludes 1 from its peers
        game.selectCell(3)
        game.enterValue(puzzle.solution[3])
        game.selectCell(5)
        game.togglePencilNote(5) // existing conflicting manual note
        game.togglePencilNote(8)
        val before = game.snapshot()
        val board = SudokuBoard.fromValues(before.grid)
        assertTrue(game.fastPencil().changed)
        val filled = game.snapshot()
        assertEquals(before.grid, filled.grid)
        assertEquals(before.score, filled.score)
        assertEquals(before.mistakes, filled.mistakes)
        assertEquals(before.moveCount + 1, filled.moveCount)
        for (i in before.grid.indices) {
            val legal = (1..9).filter { board.isValidPlacement(i / 9, i % 9, it) }
            assertEquals("cell $i", before.notes[i].orEmpty() + legal, filled.notes[i].orEmpty())
        }
        assertFalse(game.fastPencil().changed)
        assertEquals(filled, game.snapshot())
        assertTrue(game.undo().changed)
        assertEquals(before.copy(fastPencilUses = 1), game.snapshot())
        assertEquals(5, game.selectedIndex)
    }

    @Test fun undoNeverRestoresNotesOverAHint() {
        val game = SudokuGameSession(puzzle)
        val board = HintBoard(puzzle.initial.values, puzzle.solution.values)
        val hint = (SudokuHintEngine().findHint(board) as HintResult.HintAvailable).hint as SudokuHint.Placement
        game.fastPencil()
        game.useHint(hint)
        assertTrue(game.undo().changed)
        assertEquals(hint.answer, game.snapshot().grid[hint.targetIndex])
        assertTrue(game.snapshot().notes.isEmpty())
        assertEquals(1, game.currentHintsUsed)
        assertEquals(2, game.fastPencilAllowance!!.freeHintsRemaining)
    }

    @Test fun threeUsesPerAttemptAndOnlyConfirmedAdsUnlockOneMore() {
        val game = SudokuGameSession(puzzle)
        assertNull(game.beginFastPencilAd())
        repeat(3) {
            assertTrue(game.fastPencil().changed)
            assertTrue(game.undo().changed)
        }
        assertFalse(game.fastPencil().changed)
        val dismissed = game.beginFastPencilAd()!!
        assertNull(game.beginFastPencilAd())
        assertFalse(dismissed.close())
        val failed = game.beginFastPencilAd()!!
        dismissed.earned()
        assertFalse(game.fastPencil().changed)
        failed.earned()
        assertFalse(failed.close(failed = true))
        assertTrue(game.fastPencilAllowance!!.requiresReward)
        val ad = game.beginFastPencilAd()!!
        ad.earned()
        ad.earned()
        assertFalse(game.fastPencil().changed)
        assertTrue(ad.close())
        assertFalse(ad.close())
        val resumed = SudokuGameSession(puzzle, game.snapshot())
        assertTrue(resumed.fastPencil().changed)
        resumed.undo()
        assertFalse(resumed.fastPencil().changed)
        assertEquals(4, resumed.snapshot().fastPencilUses)
        assertEquals(0, resumed.currentHintsUsed)
    }

    @Test fun evenASingletonStaysANoteAndCompletionDisablesTheTool() {
        val game = SudokuGameSession(puzzle.copy(initial = puzzle.solution.withValue(2, 0)))
        game.fastPencil()
        assertEquals(setOf(4), game.snapshot().notes[2])
        assertEquals(GameStatus.IN_PROGRESS, game.currentStatus)
        game.selectCell(2)
        assertTrue(game.enterValue(4).completed)
        assertNull(game.fastPencilAllowance)
        assertFalse(game.fastPencil().changed)
    }

    @Test fun noOfferForFullNotesAndRewardRechecksTheBoardAfterTheAd() {
        val game = SudokuGameSession(puzzle)
        repeat(2) {
            game.fastPencil()
            game.undo()
        }
        game.fastPencil()
        assertFalse(game.hasMissingCandidates())
        assertNull(game.beginFastPencilAd())
        game.undo()
        val ad = game.beginFastPencilAd()!!
        game.selectCell(2)
        game.enterValue(1)
        ad.earned()
        assertTrue(ad.close())
        assertTrue(game.fastPencil().changed)
        val snapshot = game.snapshot()
        assertFalse(2 in snapshot.notes)
        assertTrue(SudokuBoard.peers(2).none { 1 in snapshot.notes[it].orEmpty() })
    }
}
