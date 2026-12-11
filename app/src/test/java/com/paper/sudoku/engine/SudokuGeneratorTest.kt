package com.paper.sudoku.engine

import com.paper.sudoku.domain.engine.SudokuGenerator
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.engine.SudokuValidator
import com.paper.sudoku.domain.model.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuGeneratorTest {

    private val generator = SudokuGenerator()

    @Test
    fun generatedEasyPuzzleIsUniqueAndConsistent() {
        val generated = generator.generate(Difficulty.EASY, seed = 42L)
        assertEquals(81, generated.solution.values.size)
        assertTrue(generated.solution.isComplete)
        assertTrue(SudokuValidator.isCompleteAndValid(generated.solution))
        assertTrue(generated.initial.cluesMatch(generated.solution))
        assertTrue(SudokuValidator.isStructurallyValid(generated.initial))
        assertEquals(1, SudokuSolver.countSolutions(generated.initial, limit = 2))
        assertTrue(generated.initial.filledCount in SudokuGenerator.CLUE_RANGES.getValue(Difficulty.EASY))
        assertNotNull(generated.classifiedDifficulty)
        assertEquals(Difficulty.EASY, generated.difficulty)
    }

    @Test
    fun generatingSameSeedProducesSamePuzzle() {
        val first = generator.generate(Difficulty.EASY, seed = 2024L)
        val second = generator.generate(Difficulty.EASY, seed = 2024L)
        assertEquals(first.initial, second.initial)
        assertEquals(first.solution, second.solution)
    }

    @Test
    fun generatedPuzzleCanBeSolvedToStoredSolution() {
        val generated = generator.generate(Difficulty.EASY, seed = 7L)
        assertEquals(generated.solution, SudokuSolver.solve(generated.initial))
    }

    @Test
    fun everyDifficultyProducesVerifiedUniquePuzzle() {
        listOf(Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD).forEach { difficulty ->
            val generated = generator.generate(difficulty, seed = 500L + difficulty.ordinal)
            assertTrue(
                "$difficulty solution must be complete and valid",
                SudokuValidator.isCompleteAndValid(generated.solution)
            )
            assertTrue(
                "$difficulty clues must match its solution",
                generated.initial.cluesMatch(generated.solution)
            )
            assertTrue(
                "$difficulty puzzle must be structurally valid",
                SudokuValidator.isStructurallyValid(generated.initial)
            )
            assertEquals(
                "$difficulty puzzle must have exactly one solution",
                1,
                SudokuSolver.countSolutions(generated.initial, limit = 2)
            )
            assertEquals(generated.solution, SudokuSolver.solve(generated.initial))
            assertTrue(
                "$difficulty label must never overstate the measured difficulty",
                generated.difficulty == difficulty ||
                    generated.difficulty == generated.classifiedDifficulty
            )
        }
    }
}
