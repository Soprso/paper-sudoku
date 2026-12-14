package com.paper.sudoku.hints

import com.paper.sudoku.domain.engine.SudokuDifficultyClassifier
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.hints.*
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard
import org.junit.Assert.*
import org.junit.Test

class AdvancedHintTest {
    private val xWing =
        "530008902602105340098000500050061400020800700003904000961007000080010005045200070"
    private val swordfish =
        "530600000070100000090000500859001023000003091000004000061000080080419035000086070"
    private val xyWing =
        "530670912670195300000340060000000000400053000703000006000000280287400600040200079"

    private fun engine(detector: HintTechniqueDetector) =
        SudokuHintEngine(HintTechniqueRegistry.Companion.Builder().register(detector).build())

    private fun checkPattern(
        grid: String, detector: HintTechniqueDetector, technique: HintTechnique,
        pattern: Set<Int>, targets: Set<Int>, digit: Int
    ): SudokuHint.Elimination {
        val board = HintTestSupport.board(grid)
        val engine = engine(detector)
        val hint = HintTestSupport.elimination(engine.findHint(board))
        assertEquals(technique, hint.technique)
        assertEquals(pattern, hint.patternIndices)
        assertEquals(setOf(digit), hint.patternDigits)
        assertEquals(targets.associateWith { setOf(digit) }, hint.eliminations.associate { it.index to it.digits })
        val analyzer = SudokuCandidateAnalyzer(board)
        assertEquals((pattern + targets).associateWith(analyzer::candidates), hint.candidateEvidence)
        val initial = SudokuBoard.fromGridString(grid)
        for (cell in targets) {
            assertTrue(digit in analyzer.candidates(cell))
            // Independent contradiction check, not just agreement with one solution.
            assertFalse(SudokuSolver.isSolvable(initial.withValue(cell, digit)))
            assertTrue(hint.presentation.answer.contains(cellDisplayName(cell)))
        }
        assertEquals(4, (1..4).map(hint.presentation::textAt).distinct().size)
        assertFalse(hint.presentation.gentle.contains(technique.displayName))
        assertTrue(hint.presentation.technique.contains(technique.displayName))
        assertTrue(hint.presentation.reasoning.contains(digit.toString()))
        val state = TemporaryHintState.start(HintTestSupport.identity(), board.values)
        val applied = requireNotNull(EliminationHintApplier.apply(board, state, hint))
        assertNull(EliminationHintApplier.apply(board, applied, hint))
        assertNotEquals(HintResult.HintAvailable(hint), engine.findHint(board, applied.eliminatedCandidates))
        return hint
    }

    @Test
    fun xWingReservesBothColumns() {
        val hint = checkPattern(xWing, FishDetector(2), HintTechnique.X_WING,
            setOf(40, 43, 49, 52), setOf(58), 5)
        assertEquals(listOf("Row 5", "Row 6", "Column 5", "Column 8"), hint.focusUnits.map { it.title })
    }

    @Test
    fun swordfishAllowsSevenCornersAndThreeTargets() {
        val hint = checkPattern(swordfish, FishDetector(3), HintTechnique.SWORDFISH,
            setOf(13, 14, 39, 40, 57, 58, 59), setOf(48, 49, 75), 5)
        assertEquals(6, hint.focusUnits.size)
    }

    @Test
    fun xyWingEliminatesOnlyWhereBothWingsAreVisible() {
        val hint = checkPattern(xyWing, XYWingDetector(), HintTechnique.XY_WING,
            setOf(70, 67, 78), setOf(71, 76, 77), 1)
        assertEquals(70, hint.pivot)
        assertEquals(setOf(3, 5), hint.candidateEvidence[70])
        assertEquals(setOf(1, 3), hint.candidateEvidence[67])
        assertEquals(setOf(1, 5), hint.candidateEvidence[78])
        assertTrue(hint.presentation.reasoning.contains("both wings"))
    }

    @Test
    fun columnFishUseOnlyCrossingRowsAndRequireAnEffectiveElimination() {
        val board = HintTestSupport.board("0".repeat(81))
        // 5 occurs in the reference solution at row 0 col 0, row 1 col 5, row 2 col 6.
        for (size in 2..3) {
            val columns = listOf(0, 5, 6).take(size)
            val restrictions = (0..80).filter { it % 9 in columns && it / 9 >= size }
                .associateWith { setOf(5) }
            val detector = FishDetector(size)
            fun detect(exclusions: Map<Int, Set<Int>>) =
                detector.findHint(board, SudokuCandidateAnalyzer(board, exclusions), null)
            val step = requireNotNull(detect(restrictions))
            assertEquals(HintUnitType.COLUMN, step.unit.type)
            val expected = (0..80).filter { it / 9 < size && it % 9 !in columns }
            assertEquals(expected, step.eliminations.map { it.index })
            assertNull(detect(restrictions - (size * 9))) // extra crossing line
            assertNull(detect(restrictions + expected.associateWith { setOf(5) }))
        }
    }

    @Test
    fun xyWingNeedsTwoDifferentLinksAndBivalueCells() {
        val board = HintTestSupport.board("0".repeat(81))
        fun detect(pivot: Set<Int>, a: Set<Int>, b: Set<Int>) =
            XYWingDetector().findHint(board, SudokuCandidateAnalyzer(board,
                mapOf(70 to pivot, 67 to a, 78 to b).mapValues { (1..9).toSet() - it.value }
            ), null)
        assertNotNull(detect(setOf(3, 5), setOf(1, 3), setOf(1, 5)))
        assertNull(detect(setOf(3, 5, 8), setOf(1, 3), setOf(1, 5)))
        assertNull(detect(setOf(3, 5), setOf(1, 3), setOf(1, 3)))
        assertNull(detect(setOf(3, 5), setOf(1, 3), setOf(5, 8)))
    }

    @Test
    fun classifierAndTutorAgreeOnHardAndDiabolicalSolvesAndStalledPuzzle() {
        checkSolve("000040163040000000601090000008070000003502001000400830005000009300001080800000706",
            Difficulty.HARD, HintTechnique.HIDDEN_TRIPLE)
        checkSolve("004000000100040530000050007600002008240001070015800200063005000050060000000020400",
            Difficulty.DIABOLICAL, HintTechnique.XY_WING)
        checkSolve("002010000000000002006500080005070900010080000200003040000800519007050060900400007",
            null, HintTechnique.X_WING)
        checkSolve("850190000760500030000003500002080900300200045600000308000700000900008400001000000",
            null, HintTechnique.SWORDFISH)
    }

    private fun checkSolve(grid: String, expected: Difficulty?, required: HintTechnique) {
        val initial = SudokuBoard.fromGridString(grid)
        assertEquals(expected, SudokuDifficultyClassifier().classify(initial))
        assertTrue(SudokuSolver.hasUniqueSolution(initial))
        val solution = requireNotNull(SudokuSolver.solve(initial)).values
        val engine = SudokuHintEngine()
        val values = initial.values.toMutableList()
        val eliminations = mutableMapOf<Int, Set<Int>>()
        val techniques = mutableSetOf<HintTechnique>()
        for (step in 0..729) {
            val board = HintBoard(values.toList(), solution)
            when (val result = engine.findHint(board, eliminations)) {
                is HintResult.Unavailable -> {
                    assertTrue(required in techniques)
                    if (expected == null) {
                        assertEquals(HintUnavailableReason.NO_DEDUCTION, result.reason)
                        assertNotEquals(solution, values)
                    } else {
                        assertEquals(HintUnavailableReason.BOARD_COMPLETED, result.reason)
                        assertEquals(solution, values)
                        assertEquals(expected, techniques.maxOf { it.difficulty })
                    }
                    return
                }
                is HintResult.HintAvailable -> {
                    techniques += result.hint.technique
                    when (val hint = result.hint) {
                        is SudokuHint.Placement -> {
                            assertEquals(0, values[hint.targetIndex])
                            assertEquals(solution[hint.targetIndex], hint.answer)
                            values[hint.targetIndex] = hint.answer
                            eliminations.remove(hint.targetIndex)
                        }
                        is SudokuHint.Elimination -> for ((cell, digits) in hint.eliminations) {
                            assertFalse(solution[cell] in digits)
                            assertTrue(eliminations[cell].orEmpty().intersect(digits).isEmpty())
                            eliminations[cell] = eliminations[cell].orEmpty() + digits
                        }
                    }
                }
            }
        }
        fail("No logical progress")
    }
}
