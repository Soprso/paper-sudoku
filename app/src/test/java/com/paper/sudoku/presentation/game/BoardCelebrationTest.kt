package com.paper.sudoku.presentation.game

import com.paper.sudoku.domain.model.BoardGeometry
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class BoardCelebrationTest {
    @Test fun finalSweepVisitsEveryCellAndLeavesNoTransientState() = runTest {
        for (g in BoardGeometry.entries) {
            val glow = mutableStateMapOf<Int, Float>()
            val scale = mutableStateMapOf<Int, Float>()
            val visited = mutableSetOf<Int>()
            val clock = object : MonotonicFrameClock {
                var time = 0L
                override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
                    scale.forEach { (cell, value) -> if (value > 1f) visited.add(cell) }
                    time += 16_000_000L
                    return onFrame(time)
                }
            }
            withContext(clock) {
                playCompletionWave(LineCompletionEvent("end", row = 0, geometry = g,
                    celebrateBoard = true, sourceCell = 0), glow, scale)
            }
            assertEquals(g.indices.toSet(), visited)
            assertTrue(glow.isEmpty() && scale.isEmpty())
        }
    }

    @Test fun onlyCorrectCopiesCompleteAKeyAndEditsReopenIt() {
        for (g in BoardGeometry.entries) {
            val grid = g.indices.map { (g.row(it) * g.boxWidth + g.row(it) / g.boxHeight + g.col(it)) % g.size + 1 }
                .toMutableList()
            val last = grid.indexOfLast { it == g.size }
            val all = g.digits.toSet()
            assertEquals(all, completedSymbols(g, grid, emptySet()))
            grid[last] = 0
            assertEquals(all - g.size, completedSymbols(g, grid, emptySet()))
            val wrong = grid.indexOf(1)
            grid[wrong] = g.size
            assertEquals(all - g.size - 1, completedSymbols(g, grid, setOf(wrong)))
            grid[wrong] = 1
            grid[last] = g.size
            assertEquals(all, completedSymbols(g, grid, emptySet()))
        }
    }

    @Test fun simultaneousCompletionsProduceOneNonRepeatingEventWithDisjointWaves() {
        for (g in BoardGeometry.entries) {
            for (box in listOf(null, 0)) {
                val seen = mutableSetOf<String>()
                val event = LineCompletionEvent("start", 0, 0, box, geometry = g, sourceCell = 0)
                val first = requireNotNull(event.takeUnseen(seen))
                assertEquals(if (box == null) 2 else 3, first.units)
                val cells = buildCompletionPhases(first).flatten()
                assertEquals(cells.size, cells.distinct().size)
                assertEquals(1, cells.count { it == 0 })
                assertNull(event.takeUnseen(seen))
                val next = event.copy(puzzleKey = "next").takeUnseen(seen)
                assertEquals(first.units, requireNotNull(next).units)
                val previous = Flourish(first, null).text
                assertNotEquals(previous, Flourish(next, previous).text)
            }
        }
    }
}
