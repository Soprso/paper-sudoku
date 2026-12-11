package com.paper.sudoku.domain.engine

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GeneratedPuzzle
import com.paper.sudoku.domain.model.SudokuBoard
import kotlin.random.Random

/** Signals that no puzzle satisfying the requested difficulty could be generated. */
class PuzzleGenerationException(message: String) : IllegalStateException(message)

/** Abstraction so repositories and tests can swap the puzzle source. */
fun interface PuzzleSource {
    fun generate(difficulty: Difficulty, seed: Long): GeneratedPuzzle
}

/**
 * Generates puzzles by creating a random complete grid, carving cells while
 * checking unique solvability, and classifying the logic required.
 *
 * A returned puzzle always keeps the requested [Difficulty]. If no attempt
 * produces a puzzle that classifies as the requested difficulty, generation
 * fails with [PuzzleGenerationException] instead of relabelling a puzzle.
 *
 * Generation is CPU bound; callers should run it on Dispatchers.Default.
 */
class SudokuGenerator(
    private val classifier: SudokuDifficultyClassifier = SudokuDifficultyClassifier()
) : PuzzleSource {

    override fun generate(difficulty: Difficulty, seed: Long): GeneratedPuzzle {
        // Exact technique-based tiers can be uncommon in a random carve. Give
        // ordinary tiers enough independent boards/carving orders to find one
        // rather than making valid requests fail after a few dozen tries.
        val attempts = when (difficulty) {
            Difficulty.EASY -> 100
            Difficulty.MEDIUM -> 1_000
            Difficulty.HARD -> 1_000
            Difficulty.DIABOLICAL -> 100
        }

        repeat(attempts) { attempt ->
            // Each attempt gets its own derived seed, so a classification
            // mismatch is retried with a genuinely different random stream.
            val random = Random(seed + attempt * ATTEMPT_SEED_STRIDE)
            val solution = generateSolvedGrid(random)
            val range = CLUE_RANGES.getValue(difficulty)
            // Carve toward the more demanding end of each tier: clue-dense
            // boards are overwhelmingly solved by singles and cannot satisfy
            // the technique-based medium/hard classification.
            val targetRange = when (difficulty) {
                Difficulty.EASY -> range
                Difficulty.MEDIUM -> 27..33
                Difficulty.HARD -> 22..28
                Difficulty.DIABOLICAL -> range
            }
            val target = targetRange.first +
                random.nextInt(targetRange.last - targetRange.first + 1)
            val initial = carveUnique(solution, target, random)
            if (initial.filledCount !in range) return@repeat

            val classified = classifier.classify(initial)
            if (classified.satisfies(difficulty)) {
                return GeneratedPuzzle(
                    initial = initial,
                    solution = solution,
                    difficulty = difficulty,
                    classifiedDifficulty = classified
                )
            }
        }

        throw PuzzleGenerationException(
            "Could not generate a $difficulty puzzle after $attempts attempts " +
                "(seed=$seed). Nothing was stored."
        )
    }

    /**
     * A null classification means the classifier ran out of implemented
     * techniques. For Diabolical that is at least as hard as the requested
     * tier, so it is acceptable; every other difficulty must match exactly.
     */
    private fun Difficulty?.satisfies(requested: Difficulty): Boolean =
        this == requested || (requested == Difficulty.DIABOLICAL && this == null)

    fun classify(board: SudokuBoard): Difficulty? = classifier.classify(board)

    private fun generateSolvedGrid(random: Random): SudokuBoard {
        val values = IntArray(SudokuBoard.CELL_COUNT)
        val rowMasks = IntArray(9)
        val colMasks = IntArray(9)
        val boxMasks = IntArray(9)

        // Fill the three diagonal-independent boxes first, making the remaining
        // randomized backtracking very quick.
        for (box in intArrayOf(0, 4, 8)) {
            val startRow = (box / 3) * 3
            val startCol = (box % 3) * 3
            val digits = (1..9).shuffled(random)
            for (offset in 0 until 9) {
                val row = startRow + offset / 3
                val col = startCol + offset % 3
                val digit = digits[offset]
                val index = row * 9 + col
                values[index] = digit
                val bit = 1 shl digit
                rowMasks[row] = rowMasks[row] or bit
                colMasks[col] = colMasks[col] or bit
                boxMasks[box] = boxMasks[box] or bit
            }
        }

        fun fill(): Boolean {
            var bestIndex = -1
            var bestMask = 0
            var bestCount = 10
            for (index in 0 until 81) {
                if (values[index] != 0) continue
                val row = index / 9
                val col = index % 9
                val box = SudokuBoard.boxOf(index)
                val mask = ALL_DIGITS and
                    (rowMasks[row] or colMasks[col] or boxMasks[box]).inv()
                val count = Integer.bitCount(mask)
                if (count == 0) return false
                if (count < bestCount) {
                    bestIndex = index
                    bestMask = mask
                    bestCount = count
                }
            }
            if (bestIndex == -1) return true

            val row = bestIndex / 9
            val col = bestIndex % 9
            val box = SudokuBoard.boxOf(bestIndex)
            val candidates = mutableListOf<Int>()
            var mask = bestMask
            while (mask != 0) {
                val bit = mask and -mask
                mask = mask xor bit
                candidates.add(Integer.numberOfTrailingZeros(bit))
            }
            candidates.shuffle(random)
            for (digit in candidates) {
                val bit = 1 shl digit
                values[bestIndex] = digit
                rowMasks[row] = rowMasks[row] or bit
                colMasks[col] = colMasks[col] or bit
                boxMasks[box] = boxMasks[box] or bit
                if (fill()) return true
                values[bestIndex] = 0
                rowMasks[row] = rowMasks[row] and bit.inv()
                colMasks[col] = colMasks[col] and bit.inv()
                boxMasks[box] = boxMasks[box] and bit.inv()
            }
            return false
        }

        check(fill()) { "Failed to generate a complete Sudoku grid." }
        return SudokuBoard.fromValues(values.toList())
    }

    private fun carveUnique(
        solution: SudokuBoard,
        targetClues: Int,
        random: Random
    ): SudokuBoard {
        var puzzle = solution
        val order = (0 until SudokuBoard.CELL_COUNT).shuffled(random)
        for (index in order) {
            if (puzzle.filledCount <= targetClues) break
            if (puzzle[index] == 0) continue
            val trial = puzzle.withValue(index, 0)
            if (SudokuSolver.countSolutions(trial, limit = 2) == 1) {
                puzzle = trial
            }
        }
        return puzzle
    }

    companion object {
        private const val ALL_DIGITS = 0x3FE
        private const val ATTEMPT_SEED_STRIDE = 1_000_003L
        val CLUE_RANGES: Map<Difficulty, IntRange> = mapOf(
            Difficulty.EASY to 38..42,
            Difficulty.MEDIUM to 27..36,
            Difficulty.HARD to 22..31,
            Difficulty.DIABOLICAL to 23..27
        )
    }
}
