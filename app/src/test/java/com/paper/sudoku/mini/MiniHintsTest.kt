package com.paper.sudoku.mini

import com.paper.sudoku.domain.hints.*
import com.paper.sudoku.domain.mini.*
import com.paper.sudoku.presentation.game.HintDialogState
import org.junit.Assert.*
import org.junit.Test

class MiniHintsTest {
    private fun placement(grid: List<Int>, expected: HintTechnique): SudokuHint.Placement {
        val board = MiniPosition(grid)
        val result = MiniHints.find(board, solved) as HintResult.HintAvailable
        val hint = result.hint as SudokuHint.Placement
        assertEquals(expected, hint.technique)
        assertEquals(solved[hint.targetIndex], hint.answer)
        assertTrue(hint.answer in hint.candidates)
        assertTrue(hint.focusIndices.all { it in 0..35 })
        assertEquals(4, (1..4).map { hint.presentation.textAt(it) }.distinct().size)
        val dialog = HintDialogState(1, result, board)
        assertEquals(2, dialog.reopen(board)?.level)
        assertNull(dialog.reopen(MiniPosition(solved)))
        return hint
    }

    @Test fun `last cell uses six column coordinates`() {
        val hint = placement(solved.dropLast(1) + 0, HintTechnique.LAST_REMAINING_CELL)
        assertEquals("Row 6, Column 6", hint.targetLabel)
        assertEquals(5, hint.answer)
    }

    @Test fun `naked single has one candidate`() {
        val hint = placement("000056450100034060560230045012600005".grid(), HintTechnique.NAKED_SINGLE)
        assertEquals(setOf(hint.answer), hint.candidates)
    }

    @Test fun `hidden single is sole position in unit`() {
        val grid = "100000006120000500060004040002610000".grid()
        val hint = placement(grid, HintTechnique.HIDDEN_SINGLE)
        assertTrue(hint.candidates.size > 1)
        assertEquals(listOf(hint.targetIndex), hint.focusIndices.filter { hint.answer in MiniRules.candidates(grid, it) })
    }

    @Test fun `two box band transfer excludes only same row in opposite box`() {
        val game = MiniSession(MiniSnapshot(MiniPuzzle(
            "000045540300010400400002000600160000".grid(), "631245542361213456456132325614164523".grid()
        )))
        game.selectCell(8)
        assertTrue(game.togglePencilNote(6).changed)
        val before = game.snapshot()
        val hint = (game.hint() as HintResult.HintAvailable).hint as SudokuHint.Elimination
        assertEquals(HintTechnique.MINI_BAND_TRANSFER, hint.technique)
        assertEquals(setOf(10, 11), hint.patternIndices)
        assertEquals(listOf(CellElimination(8, setOf(6))), hint.eliminations)
        assertTrue(game.eliminate(hint).changed)
        assertFalse(game.eliminate(hint).changed)
        assertEquals(before.grid, game.snapshot().grid)
        assertEquals(before.notes, game.snapshot().notes)
        assertEquals(1, game.snapshot().hintsUsed)
        assertEquals(0, game.currentScore)
        assertNotEquals(hint, (MiniSession(game.snapshot()).hint() as HintResult.HintAvailable).hint)
    }

    @Test fun `vertical pointing is limited to two box positions`() {
        val puzzle = MiniPuzzle("000506000040050003002100014600060000".grid(),
            "143526526341451263632154214635365412".grid())
        val hint = (MiniHints.find(MiniPosition(puzzle.clues), puzzle.solution) as
            HintResult.HintAvailable).hint as SudokuHint.Elimination
        assertEquals(HintTechnique.POINTING_PAIR, hint.technique)
        assertEquals(setOf(24, 30), hint.patternIndices)
        assertEquals(listOf(0, 6).map { CellElimination(it, setOf(2)) }, hint.eliminations)
        assertTrue(hint.eliminationSummary.contains("Row 2, Column 1"))
    }

    @Test fun `naked pair reserves digits without removing them from the pair`() {
        val excluded = setOf(3,4,5,6)
        val position = MiniPosition(List(36) { 0 }, mapOf(0 to excluded, 1 to excluded))
        val step = MiniHints.deduce(position) as SudokuHint.Elimination
        assertEquals(HintTechnique.NAKED_PAIR, step.technique)
        assertEquals(setOf(0, 1), step.patternIndices)
        assertEquals((2..5).map { CellElimination(it, setOf(1, 2)) }, step.eliminations)
    }

    @Test fun `contradiction requires all continuations to fail`() {
        val grid = "000506000040050003002100014600060000".grid()
        assertTrue(2 in MiniRules.candidates(grid, 0))
        assertNotNull(MiniHints.contradiction(grid, 0, 2))
        assertNull(MiniHints.contradiction(grid, 0, 1))
        assertNull(MiniHints.contradiction(List(36) { 0 }, 0, 2))
    }

    @Test fun `wrong entries invalid eliminations and stale hints are refused`() {
        val game = MiniSession(MiniSnapshot(MiniPuzzle(solved.dropLast(1) + 0, solved)))
        val hint = (game.hint() as HintResult.HintAvailable).hint as SudokuHint.Placement
        game.selectCell(35)
        game.enterValue(6)
        assertTrue(game.hint() is HintResult.Unavailable)
        assertFalse(game.useHint(hint).changed)
        val invalid = MiniPosition(solved.dropLast(1) + 0, mapOf(35 to setOf(5)))
        assertTrue(MiniHints.find(invalid, solved) is HintResult.Unavailable)
    }
}
