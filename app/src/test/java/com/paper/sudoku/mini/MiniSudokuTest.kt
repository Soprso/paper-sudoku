package com.paper.sudoku.mini

import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.mini.*
import com.paper.sudoku.domain.model.BoardGeometry.MINI
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.game.LineCompletionEvent
import com.paper.sudoku.presentation.game.buildCompletionPhases
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

internal fun String.grid() = map { it.digitToInt() }
internal val solved = "123456456123234561561234345612612345".grid()

class MiniSudokuTest {
    private fun session(vararg holes: Int) = MiniSession(MiniSnapshot(
        MiniPuzzle(solved.mapIndexed { i, d -> if (i in holes) 0 else d }, solved)
    ))

    @Test fun `six rows columns and rectangular boxes detect both duplicates`() {
        assertTrue(MiniRules.complete(solved))
        assertFalse(MiniRules.complete(solved.dropLast(1) + 0))
        for (peer in listOf(5, 30, 8)) {
            val grid = MutableList(36) { 0 }.apply { this[0] = 6; this[peer] = 6 }
            assertEquals(setOf(0, peer), MiniRules.conflicts(grid))
            assertEquals(0, MiniRules.countSolutions(grid))
        }
        assertEquals(2, MiniRules.countSolutions(List(36) { 0 }))
        assertEquals(0, MiniRules.countSolutions(List(36) { 7 }))
        assertEquals(listOf(24,25,26,30,31,32), MINI.boxes[4])
        val grid = MutableList(36) { 0 }.apply { this[5] = 2; this[30] = 4; this[8] = 6 }
        assertEquals(setOf(1,3,5), MiniRules.candidates(grid, 0))
    }

    @Test fun `notes mistakes undo erase and locks use actual peers`() {
        val game = session(0, 8, 3, 18)
        game.selectCell(8)
        assertFalse(game.togglePencilNote(7).changed)
        assertFalse(game.togglePencilNote(2).changed)
        assertTrue(game.togglePencilNote(6).changed)
        game.selectCell(0)
        assertTrue(game.enterValue(6).mistakeAdded)
        assertTrue(game.snapshot().notes.isEmpty())
        assertEquals(setOf(0), game.incorrectIndices())
        assertTrue(game.conflictIndices().contains(0))
        assertTrue(game.eraseSelected().changed)
        assertTrue(game.undo().changed)
        assertEquals(6, game.snapshot().grid[0])
        assertTrue(game.undo().changed)
        assertEquals(0, game.snapshot().mistakes)
        assertEquals(setOf(6), game.snapshot().notes[8])
        assertEquals(10, game.enterValue(1).scoreEarned)
        assertTrue(game.snapshot().cell(0).locked)
        assertFalse(game.undo().changed)
        assertFalse(game.eraseSelected().changed)
        assertEquals(0, game.enterValue(1).scoreEarned)
    }

    @Test fun `mistake limit ends attempt`() {
        val game = session(35)
        game.mistakeLimit = 1
        game.selectCell(35)
        assertTrue(game.enterValue(6).outOfMistakes)
        assertEquals(GameStatus.FAILED, game.currentStatus)
        assertFalse(game.enterValue(5).changed)
    }

    @Test fun `auto removal respects the setting and rectangular box boundaries`() {
        // 0 and 8 share only their box. Remove the other 1s that block 8.
        for (enabled in listOf(false, true)) {
            val game = session(0, 8, 9, 20)
            game.autoRemoveConflictingNotes = enabled
            game.selectCell(8)
            assertTrue(game.togglePencilNote(1).changed)
            game.selectCell(0)
            game.enterValue(1)
            assertEquals(!enabled, 1 in game.snapshot().cell(8).notes)
        }
    }

    @Test fun `unsolvable and ambiguous givens cannot become a puzzle`() {
        assertThrows(IllegalArgumentException::class.java) { MiniPuzzle(List(36) { 0 }, solved) }
        assertThrows(IllegalArgumentException::class.java) { MiniPuzzle(listOf(2) + solved.drop(1), solved) }
        // No duplicate givens, but the last space in row 1 cannot accept 6.
        val blocked = "123450000006000000000000000000000000".grid()
        assertTrue(MiniRules.conflicts(blocked).isEmpty())
        assertEquals(0, MiniRules.countSolutions(blocked))
    }

    @Test fun `manual final entry earns all three units and board exactly once`() {
        val game = session(35)
        game.selectCell(35)
        assertFalse(game.isNumberComplete(5))
        val result = game.enterValue(5)
        assertTrue(result.completed)
        assertEquals(360, result.scoreEarned)
        assertEquals(5, result.scoreEvents.size)
        assertTrue(game.isNumberComplete(5))
        assertEquals(35, game.snapshot().cell(35).index)
        assertEquals(GameStatus.COMPLETED, game.currentStatus)
        assertFalse(game.enterValue(5).changed)
    }

    @Test fun `hint can finish board but cannot earn manual awards even after restore`() {
        val game = session(0, 1)
        fun reveal(g: MiniSession) = g.useHint((g.hint() as HintResult.HintAvailable).hint as SudokuHint.Placement)
        assertEquals(0, reveal(game).scoreEarned)
        val restored = MiniSession(game.snapshot())
        val last = restored.snapshot().grid.indexOf(0)
        restored.selectCell(last)
        val result = restored.enterValue(solved[last])
        assertEquals(260, result.scoreEarned) // entry, unassisted column, puzzle
        assertTrue(result.scoreEvents.none { it.type == ScoreEventType.SUBGRID_COMPLETION ||
            it.type == ScoreEventType.ROW_COMPLETION })
        val final = reveal(session(35))
        assertTrue(final.completed)
        assertEquals(200, final.scoreEarned)
        assertEquals(setOf(5), final.completedSubgrids)
    }

    @Test fun `wave phases stay inside board and visit overlapping cells once`() {
        val seen = mutableSetOf<String>()
        for (i in MINI.indices) {
            val event = LineCompletionEvent("test$i", MINI.row(i), MINI.col(i), MINI.box(i), geometry = MINI)
            assertEquals(MINI.boxes[MINI.box(i)].toSet(), event.subgridCells().toSet())
            val cells = buildCompletionPhases(event).flatten()
            assertEquals(MINI.peers[i] + i, cells.toSet())
            assertEquals(cells.distinct(), cells)
            assertNotNull(event.takeUnseen(seen))
            assertNull(event.takeUnseen(seen))
        }
    }

    @Test fun `same random stream cannot replay history`() {
        val first = MiniGenerator(Random(75)).generate(emptySet())
        val next = MiniGenerator(Random(75)).generate(setOf(first.key))
        assertNotEquals(first.key, next.key)
    }

    @Test fun `three seeded batches independently verify uniqueness variation and complete hint paths`() {
        val history = mutableSetOf<String>()
        val costs = mutableSetOf<Int>()
        val counts = mutableSetOf<Int>()
        for (seed in listOf(7, 42, 935)) {
            val generator = MiniGenerator(Random(seed))
            repeat(60) {
                val puzzle = generator.generate(history)
                assertTrue(history.add(puzzle.key))
                assertTrue(MiniRules.complete(puzzle.solution))
                assertEquals(1, MiniRules.countSolutions(puzzle.clues))
                assertEquals(listOf(puzzle.solution), enumerate(puzzle.clues))
                costs += generator.logicalCost(puzzle)
                counts += puzzle.clues.count { it != 0 }
                val game = MiniSession(MiniSnapshot(puzzle))
                while (game.currentStatus == GameStatus.IN_PROGRESS) {
                    assertTrue(game.snapshot().hintsUsed < 216)
                    val result = game.hint() as HintResult.HintAvailable
                    assertEquals(result, game.hint())
                    when (val step = result.hint) {
                        is SudokuHint.Placement -> {
                            assertEquals(puzzle.solution[step.targetIndex], step.answer)
                            assertTrue(game.useHint(step).changed)
                        }
                        is SudokuHint.Elimination -> {
                            for ((i, digits) in step.eliminations) {
                                assertFalse(puzzle.solution[i] in digits)
                                assertTrue(step.candidateEvidence.getValue(i).containsAll(digits))
                            }
                            assertTrue(game.eliminate(step).changed)
                            assertFalse(game.eliminate(step).changed)
                        }
                    }
                }
                assertEquals(puzzle.solution, game.snapshot().grid)
                assertEquals(200, game.currentScore)
            }
        }
        assertTrue(counts.size >= 8)
        assertTrue(0 in costs && costs.any { it >= 4 })
    }

    // Independent row-major enumerator, no production geometry or bit masks.
    private fun enumerate(clues: List<Int>): List<List<Int>> {
        val board = clues.toMutableList()
        val answers = mutableListOf<List<Int>>()
        fun visit() {
            val i = board.indexOf(0)
            if (i == -1) {
                answers.add(board.toList())
                return
            }
            for (d in 1..6) {
                if (board.indices.any { j -> board[j] == d &&
                    (i / 6 == j / 6 || i % 6 == j % 6 ||
                        (i / 12 == j / 12 && i % 6 / 3 == j % 6 / 3)) }) continue
                board[i] = d
                visit()
                board[i] = 0
                if (answers.size >= 2) return
            }
        }
        visit()
        return answers
    }
}
