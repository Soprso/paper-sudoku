package com.paper.sudoku.game

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.board.*
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.hex.HexRules
import com.paper.sudoku.domain.mini.MiniRules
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

    @Test fun everyModeAndDifficulty() {
        for (mode in GameMode.entries) for (difficulty in Difficulty.entries) {
            val game = SudokuGameSession(puzzle.copy(difficulty = difficulty), mode = mode)
            assertTrue(game.fastPencil().changed)
        }
        assertTrue(SudokuGameSession(puzzle.copy(dailyDate = LocalDate.of(2026, 1, 1))).fastPencil().changed)
    }

    @Test fun numberedBoardsUseTheirOwnPeersAndUndoAsOneMove() {
        for (g in listOf(BoardGeometry.MINI, BoardGeometry.HEX)) {
            val solved = g.indices.map { (g.row(it) * g.boxWidth + g.row(it) / g.boxHeight + g.col(it)) % g.size + 1 }
            val holes = setOf(0, 1, g.size * g.boxHeight, g.indices.last)
            val clues = solved.mapIndexed { i, v -> if (i in holes) 0 else v }
            val game = BoardSession(BoardSnapshot(BoardPuzzle(clues, solved, g)))
            game.selectCell(0)
            game.togglePencilNote(1)
            val original = game.snapshot()
            assertTrue(game.fastPencil().changed)
            val after = game.snapshot()
            assertEquals(clues, after.grid)
            assertEquals(holes, after.notes.keys)
            assertEquals(setOf(1, 2), after.notes[0])
            assertEquals(1, after.notes.getValue(g.indices.last).size)
            for (i in holes) {
                val expected = if (g == BoardGeometry.MINI) MiniRules.candidates(clues, i) else HexRules.candidates(clues, i)
                assertEquals(expected, after.notes[i])
            }
            assertFalse(game.fastPencil().changed)
            assertTrue(game.undo().changed)
            assertEquals(original, game.snapshot())
        }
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
        assertEquals(before, game.snapshot())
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
    }

    @Test fun evenASingletonStaysANoteAndCompletionDisablesTheTool() {
        val game = SudokuGameSession(puzzle.copy(initial = puzzle.solution.withValue(2, 0)))
        game.fastPencil()
        assertEquals(setOf(4), game.snapshot().notes[2])
        assertEquals(GameStatus.IN_PROGRESS, game.currentStatus)
        game.selectCell(2)
        assertTrue(game.enterValue(4).completed)
        assertFalse(game.fastPencil().changed)
    }

}
