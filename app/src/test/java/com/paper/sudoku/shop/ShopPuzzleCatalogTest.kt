package com.paper.sudoku.shop

import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.engine.SudokuValidator
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.SudokuHintEngine
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.shop.ShopPuzzle
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import com.paper.sudoku.domain.shop.ShopTechnique
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the stored Puzzle Shop collection against the real engine.
 *
 * The key test does not trust the recorded tags: it runs the app's own
 * [SudokuHintEngine] over every board exactly the way gameplay does (placement
 * hints fill a cell and clear temporary eliminations; elimination hints extend
 * the temporary logical state) and compares the techniques actually used with
 * the documented tags.
 */
class ShopPuzzleCatalogTest {

    private val catalog = ShopPuzzleCatalog.all
    private val engine = SudokuHintEngine()

    @Test
    fun collectionHasTwentyToThirtyPuzzles() {
        assertTrue("Expected 20-30 curated puzzles, found ${catalog.size}", catalog.size in 20..30)
    }

    @Test
    fun everyPuzzleHasEightyOneGivensAndVerbatimSolution() {
        catalog.forEach { puzzle ->
            assertEquals("${puzzle.id} grid length", 81, puzzle.grid.length)
            assertEquals("${puzzle.id} solution length", 81, puzzle.solution.length)
            assertTrue("${puzzle.id} grid characters", puzzle.grid.all { it in '0'..'9' })
            assertTrue("${puzzle.id} solution characters", puzzle.solution.all { it in '1'..'9' })
            assertTrue("${puzzle.id} needs givens", puzzle.clues > 0)
        }
    }

    @Test
    fun everySolutionIsCompleteValidAndMatchesTheGivens() {
        catalog.forEach { puzzle ->
            val domain = puzzle.toPuzzle()
            assertTrue("${puzzle.id} solution complete", domain.solution.isComplete)
            assertTrue(
                "${puzzle.id} solution valid",
                SudokuValidator.isCompleteAndValid(domain.solution)
            )
            assertTrue(
                "${puzzle.id} givens must agree with the solution",
                domain.initial.cluesMatch(domain.solution)
            )
            assertTrue(
                "${puzzle.id} givens must be structurally valid",
                SudokuValidator.isStructurallyValid(domain.initial)
            )
        }
    }

    @Test
    fun everyPuzzleHasExactlyOneSolution() {
        catalog.forEach { puzzle ->
            assertTrue(
                "${puzzle.id} must have a unique solution",
                SudokuSolver.hasUniqueSolution(puzzle.toPuzzle().initial)
            )
        }
    }

    @Test
    fun identifiersTitlesAndGridsAreUnique() {
        assertEquals(catalog.size, catalog.map { it.id }.distinct().size)
        assertEquals(catalog.size, catalog.map { it.title }.distinct().size)
        assertEquals(catalog.size, catalog.map { it.grid }.distinct().size)
        catalog.forEach {
            assertTrue("${it.id} must be addressable", ShopPuzzleCatalog.byId(it.id) === it)
            assertTrue(
                "${it.id} must be found by grid",
                ShopPuzzleCatalog.findByGrid(it.grid) === it
            )
        }
    }

    @Test
    fun everyPuzzleIsHardOrDiabolicalAndTagged() {
        catalog.forEach { puzzle ->
            assertTrue(
                "${puzzle.id} should be Hard or Diabolical, was ${puzzle.difficulty}",
                puzzle.difficulty == Difficulty.HARD || puzzle.difficulty == Difficulty.DIABOLICAL
            )
            assertTrue("${puzzle.id} needs technique tags", puzzle.techniques.isNotEmpty())
            assertTrue(
                "${puzzle.id} must document at least one advanced technique",
                puzzle.advancedTechniques.isNotEmpty()
            )
            assertTrue(
                "${puzzle.id} tags must be unique",
                puzzle.techniques.distinct().size == puzzle.techniques.size
            )
            assertNotNull("${puzzle.id} complexity", puzzle.complexity)
        }
    }

    @Test
    fun difficultyLabelsAreSupportedByTheExistingClassifier() {
        val classifier = com.paper.sudoku.domain.engine.SudokuDifficultyClassifier()
        catalog.forEach { puzzle ->
            val measured = classifier.classify(puzzle.toPuzzle().initial)
            assertTrue(
                "${puzzle.id} must not classify easier than Hard (was $measured)",
                measured == null || measured.ordinal >= Difficulty.HARD.ordinal
            )
            if (measured != null) {
                assertTrue(
                    "${puzzle.id} label ${puzzle.difficulty} is easier than its measured $measured",
                    puzzle.difficulty.ordinal >= measured.ordinal
                )
            }
        }
    }

    @Test
    fun everyDocumentedTechniqueIsUsedOnTheVerifiedSolvingPath() {
        catalog.forEach { puzzle ->
            val run = solveWithEngine(puzzle)
            assertTrue(
                "${puzzle.id} should be solvable by the hint engine: ${run.failure ?: ""}",
                run.solved
            )
            val advancedUsed = run.used
                .map { it.name.lowercase() }
                .filter { id -> ShopTechnique.fromId(id)?.isAdvanced == true }
                .toSet()
            val documented = puzzle.techniques.map { it.id }.toSet()

            assertEquals(
                "${puzzle.id} must use exactly the advanced techniques it documents",
                documented,
                advancedUsed
            )
        }
    }

    @Test
    fun collectionCoversEveryAdvancedTechnique() {
        val usage = mutableMapOf<ShopTechnique, Int>()
        catalog.forEach { puzzle ->
            val run = solveWithEngine(puzzle)
            assertTrue("${puzzle.id} should solve", run.solved)
            run.used.map { it.name.lowercase() }.toSet().forEach { id ->
                ShopTechnique.fromId(id)?.takeIf { it.isAdvanced }?.let { technique ->
                    usage[technique] = (usage[technique] ?: 0) + 1
                }
            }
        }

        val required = listOf(
            ShopTechnique.POINTING_TRIPLE,
            ShopTechnique.BOX_LINE_REDUCTION,
            ShopTechnique.NAKED_TRIPLE,
            ShopTechnique.HIDDEN_TRIPLE
        )
        required.forEach { technique ->
            val count = usage[technique] ?: 0
            assertTrue(
                "Expected multiple boards exercising ${technique.displayName}, found $count",
                count >= 3
            )
        }
    }

    @Test
    fun shopPuzzlesDoNotCarryDailyOrLevelIdentity() {
        catalog.forEach { puzzle ->
            val domain = puzzle.toPuzzle()
            assertEquals("${puzzle.id} must not be a stored level", null, domain.level)
            assertEquals("${puzzle.id} must not be a daily puzzle", null, domain.dailyDate)
            assertEquals("${puzzle.id} must not claim a stored puzzle row", 0L, domain.sourceId)
        }
    }

    private data class EngineRun(
        val solved: Boolean,
        val used: List<com.paper.sudoku.domain.hints.HintTechnique>,
        val failure: String?
    )

    /**
     * Runs the real hint engine greedily, mirroring GameViewModel: a placement
     * fills the cell while retaining other proven eliminations; an elimination extends
     * the temporary candidate state and never touches the board.
     */
    private fun solveWithEngine(puzzle: ShopPuzzle): EngineRun {
        val domain = puzzle.toPuzzle()
        val values = domain.initial.values.toMutableList()
        val givens = (0 until 81).filter { domain.initial[it] != 0 }.toSet()
        val eliminated = mutableMapOf<Int, Set<Int>>()
        val used = mutableListOf<com.paper.sudoku.domain.hints.HintTechnique>()

        repeat(4000) {
            if (values.none { it == 0 }) {
                return EngineRun(
                    solved = values == domain.solution.values,
                    used = used,
                    failure = if (values == domain.solution.values) null else "wrong final grid"
                )
            }
            val board = HintBoard(
                values = values.toList(),
                solution = domain.solution.values,
                givenIndices = givens
            )
            val result = engine.findHint(board, eliminated)
            if (result !is HintResult.HintAvailable) {
                val reason = (result as HintResult.Unavailable).reason
                return EngineRun(false, used, "no hint at step ${used.size}: $reason")
            }
            val hint = result.hint
            used += hint.technique
            when (hint) {
                is SudokuHint.Placement -> {
                    check(values[hint.targetIndex] == 0) {
                        "${puzzle.id}: placement targeted a filled cell"
                    }
                    values[hint.targetIndex] = hint.answer
                    eliminated.remove(hint.targetIndex)
                }

                is SudokuHint.Elimination -> {
                    hint.eliminations.forEach { elimination ->
                        eliminated[elimination.index] =
                            eliminated[elimination.index].orEmpty() + elimination.digits
                    }
                }
            }
        }
        return EngineRun(false, used, "step limit")
    }
}
