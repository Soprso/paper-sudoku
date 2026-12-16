package com.paper.sudoku.hex

import com.paper.sudoku.domain.hex.*
import com.paper.sudoku.domain.hints.*
import com.paper.sudoku.domain.board.*
import com.paper.sudoku.domain.model.BoardGeometry.HEX
import com.paper.sudoku.domain.model.Difficulty
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class HexRulesTest {
    private val solved = HEX.indices.map { (it / 16 * 4 + it / 64 + it % 16) % 16 + 1 }

    @Test fun symbolsAndUnits() {
        assertEquals("0123456789ABCDEFG", HEX.encode((0..16).toList()))
        assertEquals(solved, HEX.decode(HEX.encode(solved)))
        assertThrows(IllegalArgumentException::class.java) { HEX.decode("H") }
        assertThrows(IllegalArgumentException::class.java) { HEX.symbol(17) }
        assertTrue(HexRules.complete(solved))
        for (peer in listOf(15, 240, 51)) {
            val grid = MutableList(256) { 0 }
            grid[peer] = 16
            assertEquals((1..15).toSet(), HexRules.candidates(grid, 0))
            grid[0] = 16
            assertEquals(setOf(0, peer), HexRules.conflicts(grid))
            assertEquals(0, HexRules.countSolutions(grid))
        }
        assertEquals(39, HEX.peers[255].size)
        assertEquals(2, HexRules.countSolutions(solved.map { if (it <= 2) 0 else it }))
        assertEquals(2, HexRules.countSolutions(List(256) { 0 }))
        assertNull(HexRules.solveUnique(solved.map { if (it <= 2) 0 else it }))
        assertNull(HexRules.solveUnique(List(256) { 1 }))
        assertThrows(IllegalArgumentException::class.java) { BoardPuzzle(List(256) { 0 }, solved, HEX) }
    }

    @Test fun pairsTriplesAndLockedCandidatesHaveExactEvidence() {
        // Start with a full candidate grid and supply previously proven removals.
        // Pattern cells span boxes, so no pointing deduction can mask a subset.
        fun step(removed: Map<Int, Set<Int>>): SudokuHint.Elimination {
            val result = HexHints.find(BoardPosition(List(256) { 0 }, removed), solved)
            return (result as HintResult.HintAvailable).hint as SudokuHint.Elimination
        }
        val row = HEX.rows.first()
        for (n in 2..3) {
            val cells = listOf(0, 5, 15).take(n).toSet()
            val digits = cells.map { solved[it] }.toSet()
            val others = HEX.digits.toSet() - digits
            val naked = step(cells.associateWith { others })
            assertEquals(if (n == 2) HintTechnique.NAKED_PAIR else HintTechnique.NAKED_TRIPLE, naked.technique)
            assertEquals(cells, naked.patternIndices)
            assertEquals((row - cells).associateWith { digits }, naked.eliminations.associate { it.index to it.digits })
            val hidden = step((row - cells).associateWith { digits })
            assertEquals(if (n == 2) HintTechnique.HIDDEN_PAIR else HintTechnique.HIDDEN_TRIPLE, hidden.technique)
            assertEquals(cells.associateWith { others }, hidden.eliminations.associate { it.index to it.digits })
        }
        val locked = step((0..11).associateWith { setOf(16) })
        assertEquals(HintTechnique.BOX_LINE_REDUCTION, locked.technique)
        assertEquals((HEX.boxes[3] - row.toSet()).toSet(), locked.eliminationIndices)
        assertTrue("G" in locked.eliminationSummary)
        val pointing = step((HEX.boxes[3] - row.toSet()).associateWith { setOf(16) })
        assertEquals((0..11).toSet(), pointing.eliminationIndices)
    }

    @Test fun placementAndScoringAtTheLastCell() {
        val puzzle = BoardPuzzle(solved.dropLast(1) + 0, solved, HEX)
        val session = BoardSession(BoardSnapshot(puzzle))
        session.selectCell(255)
        assertFalse(session.enterValue(17).changed)
        val hint = (session.hint() as HintResult.HintAvailable).hint as SudokuHint.Placement
        assertEquals(255, hint.targetIndex)
        assertEquals(HintTechnique.NAKED_SINGLE, hint.technique)
        assertEquals("Row 16, Column 16", hint.cellName)
        assertEquals(200, session.useHint(hint).scoreEarned)
        assertFalse(session.useHint(hint).changed)
        val manual = BoardSession(BoardSnapshot(puzzle))
        manual.selectCell(255)
        assertEquals(360, manual.enterValue(solved.last()).scoreEarned)
        assertFalse(manual.undo().changed)
    }

    @Test fun generatedBoardsSolveUsingOnlyVerifiedSteps() {
        val generator = HexGenerator(Random(123))
        val history = mutableSetOf<String>()
        val levels = mutableSetOf<Difficulty>()
        repeat(12) {
            val puzzle = generator.generate(history)
            assertTrue(history.add(puzzle.key))
            assertEquals(1, HexRules.countSolutions(puzzle.clues))
            assertEquals(puzzle.solution, HexRules.solveUnique(puzzle.clues))
            assertTrue(HexRules.complete(puzzle.solution))
            var rating = Difficulty.EASY
            val session = BoardSession(BoardSnapshot(puzzle))
            while (0 in session.snapshot().grid) {
                val step = (session.hint() as HintResult.HintAvailable).hint
                when (step) {
                    is SudokuHint.Placement -> {
                        assertEquals(puzzle.solution[step.targetIndex], step.answer)
                        if (step.technique == HintTechnique.HIDDEN_SINGLE) rating = maxOf(rating, Difficulty.MEDIUM)
                        assertTrue(session.useHint(step).changed)
                    }
                    is SudokuHint.Elimination -> {
                        assertTrue(step.eliminations.all { e -> puzzle.solution[e.index] !in e.digits })
                        rating = maxOf(rating, when (step.technique) {
                            HintTechnique.NAKED_PAIR, HintTechnique.BOX_LINE_REDUCTION -> Difficulty.HARD
                            else -> Difficulty.DIABOLICAL
                        })
                        assertTrue(session.eliminate(step).changed)
                    }
                }
            }
            assertEquals(puzzle.solution, session.snapshot().grid)
            assertEquals(rating, HexHints.evaluate(puzzle))
            levels += rating
        }
        assertTrue(levels.toString(), levels.size >= 2)
    }
}
