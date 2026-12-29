package com.paper.sudoku.presentation

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.presentation.practice.*
import org.junit.Assert.*
import org.junit.Test

class PracticeTest {
    @Test fun allLessonsCanBeCompletedAndRecreated() {
        val milestones = mutableListOf<String>()
        lessons.forEachIndexed { index, lesson ->
            var p = Practice(index)
            for (step in lesson.steps) {
                assertEquals(step, p.current)
                assertNull(p.milestone())
                assertNull(p.milestone(finish = true))
                assertEquals(p.cells, Practice(index, p.step).cells)
                p = when (val task = step.task) {
                    is Task.Place -> {
                        assertEquals(task.index, p.selected)
                        val answer = TestPuzzles.solvedBoard[task.index]
                        assertEquals(p, p.number(answer % 9 + 1))
                        p.number(answer)
                    }
                    is Task.Mark -> p.number(task.digit)
                    is Task.TryRepeat -> p.number(task.digit).also { assertTrue(it.cells.first().isError) }
                    else -> p.advance(task)
                }
            }
            assertNull(p.current)
            p.milestone()?.let(milestones::add)
            p.milestone(finish = true)?.let(milestones::add)
            if (index == lessons.lastIndex) assertEquals(TestPuzzles.solvedBoard.values, p.cells.map { it.value })
        }
        assertEquals(listOf("guide_box", "guide_fix", "guide_notes", "guide_finish"), milestones)
    }

    @Test fun practiceToolsHaveLocalEffectsOnly() {
        fun lesson(tool: Tool) = lessons.indices.map { Practice(it) }.first { tool in it.tools }
        val initial = lesson(Tool.HINT)
        assertEquals(2, initial.advance(Task.Use(Tool.HINT)).hints)
        assertEquals(3, lesson(Tool.HINT).hints)
        val erased = lesson(Tool.ERASE).advance(Task.Use(Tool.ERASE))
        assertTrue(erased.cells.first().notes.isEmpty())
        assertEquals(setOf(3), erased.advance(Task.Use(Tool.UNDO)).cells.first().notes)
        val notes = lesson(Tool.NOTES).advance(Task.Use(Tool.NOTES)).number(3).number(5)
        assertEquals(setOf(3, 5), notes.cells.first().notes)
        val fast = lesson(Tool.FAST).advance(Task.Use(Tool.FAST))
        assertEquals(setOf(3, 5), fast.cells.first().notes)
        assertTrue(fast.cells.filter { it.given }.all { it.notes.isEmpty() })
    }
}
