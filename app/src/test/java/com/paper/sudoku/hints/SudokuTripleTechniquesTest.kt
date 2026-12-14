package com.paper.sudoku.hints

import com.paper.sudoku.domain.hints.BoxLineReductionDetector
import com.paper.sudoku.domain.hints.EliminationHintApplier
import com.paper.sudoku.domain.hints.HiddenTripleDetector
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.HintTechniqueDetector
import com.paper.sudoku.domain.hints.HintTechniqueRegistry
import com.paper.sudoku.domain.hints.HintUnit
import com.paper.sudoku.domain.hints.HintUnitType
import com.paper.sudoku.domain.hints.NakedTripleDetector
import com.paper.sudoku.domain.hints.PointingPairDetector
import com.paper.sudoku.domain.hints.PointingTripleDetector
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import com.paper.sudoku.domain.hints.SudokuHintEngine
import com.paper.sudoku.domain.hints.SudokuHintVerification
import com.paper.sudoku.domain.hints.TemporaryHintState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 4: Pointing Triple, Box-Line Reduction, Naked Triple and Hidden Triple.
 *
 * Detection is asserted directly against each detector with small, deterministic
 * board fixtures. The four-step copy is asserted through an engine built from a
 * single detector, so the test does not depend on the priority chain hiding the
 * technique behind an easier deduction.
 */
class SudokuTripleTechniquesTest {

    private val standardEngine = SudokuHintEngine()

    private fun engineFor(detector: HintTechniqueDetector): SudokuHintEngine =
        SudokuHintEngine(
            HintTechniqueRegistry.Companion.Builder()
                .register(detector)
                .build()
        )

    // ────────────────────────────────────────────────────────────────────────
    // Pointing Triple
    // ────────────────────────────────────────────────────────────────────────

    @Test
    fun pointingTripleRowIsDetectedWithExactEliminations() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_TRIPLE_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = requireNotNull(
            PointingTripleDetector().findInBox(
                board,
                analyzer,
                HintUnit(HintUnitType.BOX, 8)
            )
        )

        assertEquals(HintTechnique.POINTING_TRIPLE, deduction.technique)
        assertEquals(HintUnitType.ROW, deduction.unit.type)
        assertEquals(8, deduction.unit.index)
        assertEquals(setOf(7), deduction.pairDigits)
        assertEquals(setOf(78, 79, 80), deduction.patternIndices)
        assertEquals(
            mapOf(76 to setOf(7), 77 to setOf(7)),
            deduction.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun pointingTripleColumnIsDetectedWithExactEliminations() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_TRIPLE_COLUMN)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = requireNotNull(
            PointingTripleDetector().findInBox(
                board,
                analyzer,
                HintUnit(HintUnitType.BOX, 4)
            )
        )

        assertEquals(HintTechnique.POINTING_TRIPLE, deduction.technique)
        assertEquals(HintUnitType.COLUMN, deduction.unit.type)
        assertEquals(5, deduction.unit.index)
        assertEquals(setOf(32, 41, 50), deduction.patternIndices)
        assertEquals(
            mapOf(23 to setOf(4)),
            deduction.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun pointingTripleRequiresExactlyThreePositions() {
        // A Pointing Pair has two positions in the same line. It must not be
        // reported as a Pointing Triple.
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = PointingTripleDetector().findInBox(
            board,
            analyzer,
            HintUnit(HintUnitType.BOX, 0)
        )

        assertNull(deduction)
    }

    @Test
    fun nakedTripleChoosesDeterministicallyAndHonoursPreferredCell() {
        // The fixture contains a Naked Triple in column 1 (pattern 27,36,45)
        // that is also a Naked Triple in box 4 with the same three cells, plus
        // an independent triple in box 7 (pattern 55,64,73).
        val board = HintTestSupport.board(HintTestSupport.NAKED_TRIPLE_BOX)
        val detector = NakedTripleDetector()

        val first = requireNotNull(
            detector.findHint(board, SudokuCandidateAnalyzer(board), preferredCell = null)
        )
        assertEquals(HintUnitType.COLUMN, first.unit.type)
        assertEquals(0, first.unit.index)
        assertEquals(setOf(27, 36, 45), first.patternIndices)

        val nearCell73 = requireNotNull(
            detector.findHint(board, SudokuCandidateAnalyzer(board), preferredCell = 73)
        )
        assertEquals(HintUnitType.BOX, nearCell73.unit.type)
        assertEquals(6, nearCell73.unit.index)
        assertEquals(setOf(55, 64, 73), nearCell73.patternIndices)
        assertEquals(setOf(4, 6, 8), nearCell73.pairDigits)
    }

    @Test
    fun pointingTripleExplanationDescribesTheBoxAndLine() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_TRIPLE_ROW)
        val hint = HintTestSupport.elimination(
            engineFor(PointingTripleDetector()).findHint(board)
        )
        val presentation = hint.presentation

        assertEquals(HintTechnique.POINTING_TRIPLE, hint.technique)
        assertTrue(presentation.gentle.contains("highlighted row"))
        assertTrue(presentation.gentle.contains("Three cells"))
        assertTrue(presentation.technique.contains("Pointing Triple"))
        assertTrue(presentation.technique.contains("Box 9"))
        assertTrue(presentation.technique.contains("7"))
        assertTrue(presentation.technique.contains("same row"))
        assertTrue(presentation.reasoning.contains("Row 9, Column 7"))
        assertTrue(presentation.reasoning.contains("Row 9, Column 8"))
        assertTrue(presentation.reasoning.contains("Row 9, Column 9"))
        assertTrue(presentation.answer.contains("Rule out candidate 7"))
        assertTrue(presentation.answer.contains("one of those three cells"))
        assertFalse(presentation.answer.contains("only possibility"))
        assertEquals("Rule out candidate 7 elsewhere in Row 9", hint.targetLabel)
        assertEquals(1, hint.focusUnits.size)
        assertEquals(HintUnitType.ROW, hint.focusUnits.single().type)
    }

    @Test
    fun pointingTripleVerifierRejectsAPairShapedPattern() {
        val board = HintTestSupport.board(HintTestSupport.POINTING_PAIR_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val pair = requireNotNull(
            PointingPairDetector().findInBox(
                board,
                analyzer,
                HintUnit(HintUnitType.BOX, 0)
            )
        )

        assertFalse(
            SudokuHintVerification.verifyPointingTriple(
                board = board,
                analyzer = analyzer,
                boxUnit = HintUnit(HintUnitType.BOX, 0),
                lineUnit = pair.unit,
                digit = 9,
                patternIndices = pair.patternIndices,
                eliminations = pair.eliminations
            )
        )
    }

    // ────────────────────────────────────────────────────────────────────────
    // Box-Line Reduction (Claiming)
    // ────────────────────────────────────────────────────────────────────────

    @Test
    fun boxLineReductionRowIsDetectedWithExactEliminations() {
        val board = HintTestSupport.board(HintTestSupport.BOX_LINE_REDUCTION_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = requireNotNull(
            BoxLineReductionDetector().findInUnit(
                board,
                analyzer,
                HintUnit(HintUnitType.ROW, 0)
            )
        )

        assertEquals(HintTechnique.BOX_LINE_REDUCTION, deduction.technique)
        assertEquals(HintUnitType.ROW, deduction.unit.type)
        assertEquals(0, deduction.unit.index)
        assertEquals(setOf(4), deduction.pairDigits)
        assertEquals(setOf(0, 2), deduction.patternIndices)
        assertEquals(
            mapOf(20 to setOf(4)),
            deduction.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun boxLineReductionColumnIsDetectedWithExactEliminations() {
        val board = HintTestSupport.board(HintTestSupport.BOX_LINE_REDUCTION_COLUMN)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = requireNotNull(
            BoxLineReductionDetector().findInUnit(
                board,
                analyzer,
                HintUnit(HintUnitType.COLUMN, 3)
            )
        )

        assertEquals(HintTechnique.BOX_LINE_REDUCTION, deduction.technique)
        assertEquals(HintUnitType.COLUMN, deduction.unit.type)
        assertEquals(3, deduction.unit.index)
        assertEquals(setOf(1), deduction.pairDigits)
        assertEquals(setOf(3, 12), deduction.patternIndices)
        assertEquals(
            mapOf(
                4 to setOf(1),
                5 to setOf(1),
                22 to setOf(1),
                23 to setOf(1)
            ),
            deduction.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun boxLineReductionRejectsPositionsSpanningTwoBoxes() {
        val board = HintTestSupport.board(HintTestSupport.EASY_PUZZLE)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 0)

        // Digit 1 has candidates at 2, 6 and 7 in row 1; they span boxes 1 and 3,
        // so they cannot be claimed by a single box.
        val positions = analyzer.positions(row, 1).toSet()
        assertEquals(setOf(2, 6, 7), positions)
        assertTrue(positions.map { HintUnit.boxOf(it) }.toSet().size > 1)
        assertNull(BoxLineReductionDetector().findInUnit(board, analyzer, row))

        assertFalse(
            SudokuHintVerification.verifyBoxLineReduction(
                board = board,
                analyzer = analyzer,
                lineUnit = row,
                boxUnit = HintUnit(HintUnitType.BOX, 0),
                digit = 1,
                patternIndices = positions,
                eliminations = emptyList()
            )
        )
    }

    @Test
    fun boxLineReductionExplanationDescribesTheLineAndBox() {
        val board = HintTestSupport.board(HintTestSupport.BOX_LINE_REDUCTION_ROW)
        val hint = HintTestSupport.elimination(
            engineFor(BoxLineReductionDetector()).findHint(board)
        )
        val presentation = hint.presentation

        assertEquals(HintTechnique.BOX_LINE_REDUCTION, hint.technique)
        assertTrue(presentation.gentle.contains("Row 1"))
        assertTrue(presentation.technique.contains("Box-Line Reduction"))
        assertTrue(presentation.technique.contains("Box 1"))
        assertTrue(presentation.technique.contains("4"))
        assertTrue(presentation.reasoning.contains("Row 1, Column 1"))
        assertTrue(presentation.reasoning.contains("Row 1, Column 3"))
        assertTrue(presentation.answer.contains("Rule out candidate 4"))
        assertTrue(presentation.answer.contains("one of those cells"))
        assertEquals("Rule out candidate 4 elsewhere in Box 1", hint.targetLabel)
        assertEquals(2, hint.focusUnits.size)
        assertEquals(HintUnitType.ROW, hint.focusUnits[0].type)
        assertEquals(HintUnitType.BOX, hint.focusUnits[1].type)
    }

    // ────────────────────────────────────────────────────────────────────────
    // Naked Triple
    // ────────────────────────────────────────────────────────────────────────

    @Test
    fun nakedTripleRowIsDetectedWithExactEliminations() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_TRIPLE_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = requireNotNull(
            NakedTripleDetector().findInUnit(
                board,
                analyzer,
                HintUnit(HintUnitType.ROW, 3)
            )
        )

        assertEquals(HintTechnique.NAKED_TRIPLE, deduction.technique)
        assertEquals(setOf(2, 3, 8), deduction.pairDigits)
        assertEquals(setOf(27, 34, 35), deduction.patternIndices)
        assertEquals(
            mapOf(28 to setOf(8), 31 to setOf(2, 8)),
            deduction.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun nakedTripleColumnAndBoxAreDetected() {
        val columnBoard = HintTestSupport.board(HintTestSupport.NAKED_TRIPLE_COLUMN)
        val columnAnalyzer = SudokuCandidateAnalyzer(columnBoard)
        val columnTriple = requireNotNull(
            NakedTripleDetector().findInUnit(
                columnBoard,
                columnAnalyzer,
                HintUnit(HintUnitType.COLUMN, 5)
            )
        )
        assertEquals(setOf(4, 5, 6), columnTriple.pairDigits)
        assertEquals(setOf(14, 50, 77), columnTriple.patternIndices)
        assertEquals(
            mapOf(68 to setOf(4, 6)),
            columnTriple.eliminations.associate { it.index to it.digits }
        )

        val boxBoard = HintTestSupport.board(HintTestSupport.NAKED_TRIPLE_BOX)
        val boxAnalyzer = SudokuCandidateAnalyzer(boxBoard)
        val boxTriple = requireNotNull(
            NakedTripleDetector().findInUnit(
                boxBoard,
                boxAnalyzer,
                HintUnit(HintUnitType.BOX, 3)
            )
        )
        assertEquals(setOf(4, 7, 8), boxTriple.pairDigits)
        assertEquals(setOf(27, 36, 45), boxTriple.patternIndices)
        assertEquals(
            mapOf(29 to setOf(4, 8), 47 to setOf(8)),
            boxTriple.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun nakedTripleRejectsADegeneratePair() {
        // Row 1 has three cells that all contain {3,4,9}. Duplicated candidate
        // sets are a Naked Pair pattern, not a Naked Triple.
        val board = HintTestSupport.board(HintTestSupport.THREE_CANDIDATE_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 0)

        assertEquals(setOf(3, 4, 9), analyzer.candidates(1))
        assertEquals(setOf(3, 4, 9), analyzer.candidates(2))
        assertEquals(setOf(3, 4, 9), analyzer.candidates(6))
        assertNull(NakedTripleDetector().findInUnit(board, analyzer, row))
    }

    @Test
    fun nakedTripleExplanationDescribesTheThreeCells() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_TRIPLE_ROW)
        val hint = HintTestSupport.elimination(
            engineFor(NakedTripleDetector()).findHint(board)
        )
        val presentation = hint.presentation

        assertEquals(HintTechnique.NAKED_TRIPLE, hint.technique)
        assertTrue(presentation.gentle.contains("Row 4"))
        assertTrue(presentation.technique.contains("Naked Triple"))
        assertTrue(presentation.technique.contains("2, 3 and 8"))
        assertTrue(presentation.reasoning.contains("Row 4, Column 1"))
        assertTrue(presentation.reasoning.contains("Row 4, Column 8"))
        assertTrue(presentation.reasoning.contains("Row 4, Column 9"))
        assertTrue(presentation.answer.contains("Remove candidate 8 from Row 4, Column 2"))
        assertTrue(
            presentation.answer.contains(
                "Remove candidates 2 and 8 from Row 4, Column 5"
            )
        )
        assertTrue(presentation.answer.contains("We don't yet know"))
        assertFalse(presentation.answer.contains("must occupy that cell"))
        assertEquals("Remove candidates from 2 cells", hint.targetLabel)
    }

    // ────────────────────────────────────────────────────────────────────────
    // Hidden Triple
    // ────────────────────────────────────────────────────────────────────────

    @Test
    fun hiddenTripleRowIsDetectedWithExactEliminations() {
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_TRIPLE_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val deduction = requireNotNull(
            HiddenTripleDetector().findInUnit(
                board,
                analyzer,
                HintUnit(HintUnitType.ROW, 2)
            )
        )

        assertEquals(HintTechnique.HIDDEN_TRIPLE, deduction.technique)
        assertEquals(setOf(2, 4, 8), deduction.pairDigits)
        assertEquals(setOf(20, 22, 23), deduction.patternIndices)
        assertEquals(
            mapOf(
                20 to setOf(5, 6),
                22 to setOf(5, 6, 7),
                23 to setOf(5, 6)
            ),
            deduction.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun hiddenTripleColumnAndBoxAreDetected() {
        val columnBoard = HintTestSupport.board(HintTestSupport.HIDDEN_TRIPLE_COLUMN)
        val columnAnalyzer = SudokuCandidateAnalyzer(columnBoard)
        val columnTriple = requireNotNull(
            HiddenTripleDetector().findInUnit(
                columnBoard,
                columnAnalyzer,
                HintUnit(HintUnitType.COLUMN, 7)
            )
        )
        assertEquals(setOf(2, 5, 6), columnTriple.pairDigits)
        assertEquals(setOf(25, 34, 52), columnTriple.patternIndices)
        assertEquals(
            mapOf(34 to setOf(7, 9), 52 to setOf(7, 9)),
            columnTriple.eliminations.associate { it.index to it.digits }
        )

        val boxBoard = HintTestSupport.board(HintTestSupport.HIDDEN_TRIPLE_BOX)
        val boxAnalyzer = SudokuCandidateAnalyzer(boxBoard)
        val boxTriple = requireNotNull(
            HiddenTripleDetector().findInUnit(
                boxBoard,
                boxAnalyzer,
                HintUnit(HintUnitType.BOX, 4)
            )
        )
        assertEquals(setOf(1, 2, 6), boxTriple.pairDigits)
        assertEquals(setOf(31, 32, 49), boxTriple.patternIndices)
        assertEquals(
            mapOf(31 to setOf(9), 32 to setOf(7, 9), 49 to setOf(9)),
            boxTriple.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun hiddenTripleRejectsAHiddenPair() {
        // Row 9 contains a Hidden Pair of {4,5} in cells 73 and 74. That position
        // must stay with Hidden Pair instead of being widened into a triple.
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)

        assertNull(
            HiddenTripleDetector().findInUnit(
                board,
                analyzer,
                HintUnit(HintUnitType.ROW, 8)
            )
        )
    }

    @Test
    fun hiddenTripleExplanationDescribesTheThreeDigits() {
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_TRIPLE_ROW)
        val hint = HintTestSupport.elimination(
            engineFor(HiddenTripleDetector()).findHint(board)
        )
        val presentation = hint.presentation

        assertEquals(HintTechnique.HIDDEN_TRIPLE, hint.technique)
        assertTrue(presentation.gentle.contains("Row 3"))
        assertTrue(presentation.technique.contains("Hidden Triple"))
        assertTrue(presentation.technique.contains("2, 4 and 8"))
        assertTrue(presentation.technique.contains("Those cells may also contain"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 3"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 5"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 6"))
        assertTrue(presentation.answer.contains("Remove candidates 5 and 6 from Row 3, Column 3"))
        assertTrue(
            presentation.answer.contains(
                "Remove candidates 5, 6 and 7 from Row 3, Column 5"
            )
        )
        assertTrue(presentation.answer.contains("Keep 2, 4 and 8"))
        assertEquals("Remove extra candidates from 3 cells", hint.targetLabel)
    }

    // ────────────────────────────────────────────────────────────────────────
    // Registry, verification and session safety
    // ────────────────────────────────────────────────────────────────────────

    @Test
    fun standardRegistryIncludesPhase4TechniquesInPriorityOrder() {
        val detectors = HintTechniqueRegistry.standard().orderedDetectors
        val byId = detectors.associateBy { it.id }

        assertEquals(10, byId.getValue("last_remaining_cell").priority)
        assertEquals(20, byId.getValue("naked_single").priority)
        assertEquals(30, byId.getValue("hidden_single").priority)
        assertEquals(65, byId.getValue("pointing_pair").priority)
        assertEquals(50, byId.getValue("naked_pair").priority)
        assertEquals(60, byId.getValue("hidden_pair").priority)

        assertEquals(70, byId.getValue("pointing_triple").priority)
        assertEquals(80, byId.getValue("box_line_reduction").priority)
        assertEquals(90, byId.getValue("naked_triple").priority)
        assertEquals(100, byId.getValue("hidden_triple").priority)

        assertEquals(
            listOf(
                "last_remaining_cell",
                "naked_single",
                "hidden_single",
                "naked_pair",
                "hidden_pair",
                "pointing_pair",
                "pointing_triple",
                "box_line_reduction",
                "naked_triple",
                "hidden_triple",
                "x_wing",
                "swordfish",
                "xy_wing"
            ),
            detectors.map { it.id }
        )
    }

    @Test
    fun standardEngineReachesClaimingAndRecognizesComplementaryTriples() {
        val claiming = HintTestSupport.elimination(
            standardEngine.findHint(
                HintTestSupport.board(HintTestSupport.BOX_LINE_REDUCTION_COLUMN)
            )
        )
        assertEquals(HintTechnique.BOX_LINE_REDUCTION, claiming.technique)
        assertEquals(setOf(3, 12), claiming.patternIndices)
        assertEquals(
            mapOf(
                4 to setOf(1),
                5 to setOf(1),
                22 to setOf(1),
                23 to setOf(1)
            ),
            claiming.eliminations.associate { it.index to it.digits }
        )

        val board = HintTestSupport.board(HintTestSupport.HIDDEN_TRIPLE_ROW)
        // Two cells with identical THREE-digit sets do not constitute a naked pair.
        val naked = HintTestSupport.elimination(engineFor(NakedTripleDetector()).findHint(board))
        assertEquals(HintTechnique.NAKED_TRIPLE, naked.technique)
        assertEquals(setOf(24, 25, 26), naked.patternIndices)
        val hidden = HintTestSupport.elimination(standardEngine.findHint(board))
        assertEquals(naked.eliminations.toSet(), hidden.eliminations.toSet())
        assertEquals(HintTechnique.HIDDEN_TRIPLE, hidden.technique)
        assertEquals(setOf(20, 22, 23), hidden.patternIndices)
        assertEquals(
            mapOf(
                20 to setOf(5, 6),
                22 to setOf(5, 6, 7),
                23 to setOf(5, 6)
            ),
            hidden.eliminations.associate { it.index to it.digits }
        )
    }

    @Test
    fun verifiersRejectEmptyEliminationsAndMismatchedDigits() {
        val pointingBoard = HintTestSupport.board(HintTestSupport.POINTING_TRIPLE_ROW)
        val pointingAnalyzer = SudokuCandidateAnalyzer(pointingBoard)
        val pointing = requireNotNull(
            PointingTripleDetector().findInBox(
                pointingBoard,
                pointingAnalyzer,
                HintUnit(HintUnitType.BOX, 8)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyPointingTriple(
                board = pointingBoard,
                analyzer = pointingAnalyzer,
                boxUnit = HintUnit(HintUnitType.BOX, 8),
                lineUnit = pointing.unit,
                digit = 7,
                patternIndices = pointing.patternIndices,
                eliminations = emptyList()
            )
        )

        val claimingBoard = HintTestSupport.board(HintTestSupport.BOX_LINE_REDUCTION_ROW)
        val claimingAnalyzer = SudokuCandidateAnalyzer(claimingBoard)
        val claiming = requireNotNull(
            BoxLineReductionDetector().findInUnit(
                claimingBoard,
                claimingAnalyzer,
                HintUnit(HintUnitType.ROW, 0)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyBoxLineReduction(
                board = claimingBoard,
                analyzer = claimingAnalyzer,
                lineUnit = claiming.unit,
                boxUnit = HintUnit(HintUnitType.BOX, 0),
                digit = 4,
                patternIndices = claiming.patternIndices,
                eliminations = emptyList()
            )
        )

        val nakedBoard = HintTestSupport.board(HintTestSupport.NAKED_TRIPLE_ROW)
        val nakedAnalyzer = SudokuCandidateAnalyzer(nakedBoard)
        val naked = requireNotNull(
            NakedTripleDetector().findInUnit(
                nakedBoard,
                nakedAnalyzer,
                HintUnit(HintUnitType.ROW, 3)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyNakedTriple(
                board = nakedBoard,
                analyzer = nakedAnalyzer,
                unit = naked.unit,
                patternIndices = naked.patternIndices,
                tripleDigits = naked.pairDigits,
                eliminations = emptyList()
            )
        )
        assertFalse(
            SudokuHintVerification.verifyNakedTriple(
                board = nakedBoard,
                analyzer = nakedAnalyzer,
                unit = naked.unit,
                patternIndices = naked.patternIndices,
                tripleDigits = setOf(1, 2, 3),
                eliminations = naked.eliminations
            )
        )

        val hiddenBoard = HintTestSupport.board(HintTestSupport.HIDDEN_TRIPLE_ROW)
        val hiddenAnalyzer = SudokuCandidateAnalyzer(hiddenBoard)
        val hidden = requireNotNull(
            HiddenTripleDetector().findInUnit(
                hiddenBoard,
                hiddenAnalyzer,
                HintUnit(HintUnitType.ROW, 2)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyHiddenTriple(
                board = hiddenBoard,
                analyzer = hiddenAnalyzer,
                unit = hidden.unit,
                patternIndices = hidden.patternIndices,
                tripleDigits = hidden.pairDigits,
                eliminations = emptyList()
            )
        )
        assertFalse(
            SudokuHintVerification.verifyHiddenTriple(
                board = hiddenBoard,
                analyzer = hiddenAnalyzer,
                unit = hidden.unit,
                patternIndices = hidden.patternIndices,
                tripleDigits = setOf(1, 2, 3),
                eliminations = hidden.eliminations
            )
        )
    }

    @Test
    fun phase4EliminationFeedsTheNextHintWithoutTouchingTheBoard() {
        // Supply the 1 at index 7 to remove a second valid triple in row three.
        val grid = HintTestSupport.NAKED_TRIPLE_COLUMN.replaceRange(7, 8, "1")
        val board = HintTestSupport.board(grid)
        val engine = engineFor(NakedTripleDetector())
        val identity = HintTestSupport.identity("phase4-session")
        val state = TemporaryHintState.start(identity, board.values)

        val first = HintTestSupport.elimination(engine.findHint(board))
        assertEquals(HintTechnique.NAKED_TRIPLE, first.technique)
        assertEquals(mapOf(68 to setOf(4, 6)), first.eliminations.associate { it.index to it.digits })

        val applied = requireNotNull(EliminationHintApplier.apply(board, state, first))
        val analyzer = SudokuCandidateAnalyzer(board, applied.eliminatedCandidates)
        assertFalse(4 in analyzer.candidates(68))
        assertFalse(6 in analyzer.candidates(68))

        // The only elimination cell is now empty of the triple digits, so the
        // same deduction must not be offered again.
        val next = engine.findHint(board, applied.eliminatedCandidates)
        assertTrue(next is HintResult.Unavailable)
        assertNull(EliminationHintApplier.apply(board, applied, first))

        // The player's board is untouched: only the in-memory hint state changed.
        assertEquals(board.values, HintTestSupport.board(grid).values)
        assertNotNull(applied)
    }
}
