package com.paper.sudoku

import com.paper.sudoku.data.repository.*
import com.paper.sudoku.domain.game.PlaySession
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.board.BoardPuzzle
import com.paper.sudoku.domain.board.BoardSnapshot
import com.paper.sudoku.domain.board.BoardSession
import com.paper.sudoku.domain.board.BoardResult
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.domain.retention.*
import java.time.LocalDate
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FutureSightTest {
    @get:Rule val files = TemporaryFolder()

    @Test fun startupOrdering() {
        for (notify in listOf(false, true)) for (daily in listOf(false, true)) {
            assertEquals(StartupPopup.NONE, startupPopup(false, false, notify, daily))
            assertEquals(StartupPopup.NONE, startupPopup(true, true, notify, daily))
        }
        assertEquals(StartupPopup.NOTIFICATION, startupPopup(true, false, true, true))
        assertEquals(StartupPopup.NOTIFICATION, startupPopup(true, false, true, false))
        assertEquals(StartupPopup.DAILY, startupPopup(true, false, false, true))
        assertEquals(StartupPopup.NONE, startupPopup(true, false, false, false))
    }

    @Test fun oneFrameDeliveryAndInterruptions() {
        for (g in BoardGeometry.entries) {
            val digits = g.indices.map { (g.row(it) * g.boxWidth + g.row(it) / g.boxHeight + g.col(it)) % g.size + 1 }
            var count = 0
            var now = 10L
            fun start() = SightReveal(g, digits) { count++; true }
            val cancelled = start()
            cancelled.finish()
            assertEquals(0L, cancelled.remaining { now })
            val reveal = start()
            now += 5000
            assertEquals(0, count)
            repeat(10) { assertEquals(3000L, reveal.remaining { now }) }
            now += 2999
            assertEquals(1L, reveal.remaining { now })
            now++
            assertEquals(0L, reveal.remaining { now })
            assertEquals(1, count)
            val interrupted = start()
            interrupted.remaining { now }
            interrupted.finish()
            assertEquals(0L, interrupted.remaining { now })
            assertEquals(2, count)
            assertEquals(0L, SightReveal(g, digits) { false }.remaining { now })
        }
    }

    @Test fun uidIsolationDurabilityAndReplay() {
        var uid: String? = null
        fun wallet() = SightFixture(files.root) { uid }
        val id = UUID.randomUUID()
        val a = wallet()
        assertFalse(a.consume("one", "puzzle", id))
        uid = "one"
        val initial = a.balance("one")
        assertTrue(a.consume("one", "puzzle", id))
        val restored = wallet()
        assertFalse(restored.consume("one", "puzzle", id))
        assertEquals(initial - 1, restored.balance("one"))
        assertTrue(restored.assisted("one", "puzzle"))
        assertFalse(restored.assisted("one", "other"))
        uid = "two"
        assertEquals(initial, restored.balance("two"))
        assertFalse(restored.consume("one", "puzzle", UUID.randomUUID()))
        repeat(initial) { assertTrue(restored.consume("two", "puzzle", UUID.randomUUID())) }
        assertFalse(restored.consume("two", "puzzle", UUID.randomUUID()))
    }

    @Test fun liveSessionRemainsEditableWithNotesMistakesAndUndo() {
        for (g in BoardGeometry.entries) {
            val solution = if (g == BoardGeometry.CLASSIC) TestPuzzles.easyPuzzle.solution.values else
                g.indices.map { (g.row(it) * g.boxWidth + g.row(it) / g.boxHeight + g.col(it)) % g.size + 1 }
            val game: PlaySession = if (g == BoardGeometry.CLASSIC) SudokuGameSession(TestPuzzles.easyPuzzle)
                else BoardSession(BoardSnapshot(BoardPuzzle(solution.mapIndexed { i, v -> if (i < 2) 0 else v }, solution, g)))
            val (first, second) = g.indices.filter { game.snapshot().grid[it] == 0 }
            game.selectCell(first)
            assertTrue(game.enterValue(g.digits.first { it != solution[first] && it != solution[second] }).mistakeAdded)
            game.selectCell(second)
            assertTrue(game.togglePencilNote(solution[second]).changed)
            val before = game.snapshot()
            val reveal = checkNotNull(game.prepareReveal { true })
            assertEquals(solution, reveal.digits)
            reveal.remaining { 0L }
            reveal.remaining { 3000L }
            assertEquals(before, game.snapshot())
            assertEquals(second, game.selectedIndex)
            assertTrue(game.undo().changed)
            assertTrue(game.snapshot().cell(second).notes.isEmpty())
            assertEquals(1, game.snapshot().mistakes)
        }
    }

    @Test fun assistedCompletionAndModes() {
        assertEquals(setOf(GameMode.LEVEL, GameMode.REPLAY), GameMode.entries.filter(::supportsSight).toSet())
        val win = BoardResult(Difficulty.EASY, 123, 0, LocalDate.now(), 100, 0, 0)
        val stats = BoardStatistics(listOf(win, win.copy(futureSight = true)))
        assertEquals(1, stats.noHints)
        assertEquals(200, stats.points)
    }
}
