package com.paper.sudoku.engine

import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.domain.engine.PuzzleSeeds
import com.paper.sudoku.domain.engine.SudokuGenerator
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.engine.puzzleFingerprint
import com.paper.sudoku.domain.model.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PuzzleDiversityTest {
    private val generator = SudokuGenerator()

    @Test
    fun consecutiveLevelsAndDatesHaveIndependentRetryStreams() {
        val seeds = mutableSetOf<Long>()
        for (difficulty in Difficulty.entries) {
            for (key in 1..20) {
                for (request in listOf(
                    PuzzleRepository.levelSeed(difficulty, key),
                    PuzzleRepository.dailySeed(LocalDate.ofEpochDay(key.toLong()), difficulty)
                )) {
                    for (retry in 0..3) {
                        val candidate = PuzzleSeeds.candidate(difficulty, request, retry)
                        assertTrue(seeds.add(candidate))
                        for (attempt in 0..99) {
                            assertTrue(seeds.add(PuzzleSeeds.attempt(difficulty, candidate, attempt)))
                        }
                    }
                }
            }
        }
    }

    @Test
    fun regenerationIsStableAcrossInstances() {
        for (difficulty in Difficulty.entries) {
            val seed = PuzzleRepository.levelSeed(difficulty, 37)
            assertEquals(generator.generate(difficulty, seed), SudokuGenerator().generate(difficulty, seed))
        }
        val date = LocalDate.of(2026, 1, 1)
        val difficulty = Difficulty.forDailyDate(date.toEpochDay())
        val seed = PuzzleRepository.dailySeed(date, difficulty)
        assertEquals(generator.generate(difficulty, seed), SudokuGenerator().generate(difficulty, seed))
    }

    @Test
    fun consecutiveClassicBoardsAndDailyDatesAreDistinctAndSolvable() {
        val fingerprints = mutableSetOf<List<Byte>>()
        fun verify(difficulty: Difficulty, seed: Long) {
            val result = generator.generate(difficulty, seed)
            val board = result.initial
            assertTrue("$difficulty seed=$seed", fingerprints.add(puzzleFingerprint(board.toGridString()).toList()))
            assertEquals(1, SudokuSolver.countSolutions(board, 2))
            assertEquals(result.solution, SudokuSolver.solve(board))
            assertTrue(board.filledCount in SudokuGenerator.CLUE_RANGES.getValue(difficulty))
            assertEquals(difficulty, result.difficulty)
            val measured = generator.classify(board)
            assertEquals(measured, result.classifiedDifficulty)
            assertTrue(measured == difficulty || (difficulty == Difficulty.DIABOLICAL && measured == null))
        }
        for (difficulty in Difficulty.entries) {
            for (level in 1..100) verify(difficulty, PuzzleRepository.levelSeed(difficulty, level))
        }
        for (offset in 0L until 90L) {
            val date = LocalDate.of(2026, 1, 1).plusDays(offset)
            val difficulty = Difficulty.forDailyDate(date.toEpochDay())
            verify(difficulty, PuzzleRepository.dailySeed(date, difficulty))
        }
    }
}
