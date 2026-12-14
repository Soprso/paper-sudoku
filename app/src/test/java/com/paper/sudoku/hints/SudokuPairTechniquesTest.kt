package com.paper.sudoku.hints

import com.paper.sudoku.domain.hints.HiddenPairDetector
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.HintUnit
import com.paper.sudoku.domain.hints.HintUnitType
import com.paper.sudoku.domain.hints.NakedPairDetector
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import com.paper.sudoku.domain.hints.SudokuHintEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuPairTechniquesTest {

    private val engine = SudokuHintEngine()

    @Test
    fun rowNakedPairIsDetectedWithItsEliminations() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.NAKED_PAIR, hint.technique)
        assertEquals(setOf(0, 2), hint.patternIndices)
        assertEquals(4, hint.eliminations.size)
        assertEquals(setOf(3, 5, 6, 7), hint.eliminationIndices)

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.ROW, unit.type)
        assertEquals(0, unit.index)
        assertEquals("Row 1", unit.title)

        assertEquals(setOf(4, 5), hint.candidateEvidence.getValue(0))
        assertEquals(setOf(4, 5), hint.candidateEvidence.getValue(2))
        // Each elimination cell only loses the candidates it actually has from the naked pair
        assertEquals(setOf(5), hint.eliminations.first { it.index == 3 }.digits)
        assertEquals(setOf(5), hint.eliminations.first { it.index == 5 }.digits)
        assertEquals(setOf(4, 5), hint.eliminations.first { it.index == 6 }.digits)
        assertEquals(setOf(4), hint.eliminations.first { it.index == 7 }.digits)
    }

    @Test
    fun columnNakedPairIsDetectedWithMultipleAffectedCells() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_COLUMN)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.NAKED_PAIR, hint.technique)
        assertEquals(setOf(69, 78), hint.patternIndices)
        assertEquals(1, hint.eliminations.size)
        assertEquals(33, hint.eliminations.single().index)
        assertEquals(setOf(1), hint.eliminations.single().digits)

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.COLUMN, unit.type)
        assertEquals(6, unit.index)
        assertEquals("Column 7", unit.title)

        assertEquals(setOf(1, 6), hint.candidateEvidence.getValue(69))
        assertEquals(setOf(1, 6), hint.candidateEvidence.getValue(78))
        // Cell 33 has candidates {1, 3, 4}, only 1 is in the naked pair
        assertTrue(hint.candidateEvidence.getValue(33).contains(1))
        assertFalse(hint.candidateEvidence.getValue(33).contains(6))
    }

    @Test
    fun boxNakedPairIsDetected() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_BOX)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.NAKED_PAIR, hint.technique)
        assertEquals(setOf(58, 76), hint.patternIndices)
        assertEquals(setOf(59, 68, 75, 77), hint.eliminationIndices)
        assertTrue(hint.eliminations.all { it.digits == setOf(8) })

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.BOX, unit.type)
        assertEquals(7, unit.index)
        assertEquals("Box 8", unit.title)

        assertEquals(setOf(3, 8), hint.candidateEvidence.getValue(58))
        assertEquals(setOf(3, 8), hint.candidateEvidence.getValue(76))
        assertTrue(hint.candidateEvidence.getValue(59).contains(8))
        assertTrue(hint.candidateEvidence.getValue(68).contains(8))
        assertTrue(hint.candidateEvidence.getValue(75).contains(8))
        assertTrue(hint.candidateEvidence.getValue(77).contains(8))
    }

    @Test
    fun nakedPairExplanationIsGeneratedFromEvidence() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val hint = HintTestSupport.elimination(engine.findHint(board))
        val presentation = hint.presentation

        assertTrue(presentation.gentle.contains("Row 1"))
        assertFalse(presentation.gentle.contains("Row 1, Column"))
        assertTrue(presentation.technique.contains("Naked Pair"))
        assertTrue(presentation.technique.contains("4 and 5"))
        assertTrue(presentation.reasoning.contains("Row 1, Column 1"))
        assertTrue(presentation.reasoning.contains("Row 1, Column 3"))
        assertTrue(presentation.answer.contains("Row 1, Column 4"))
        assertTrue(
            presentation.answer,
            presentation.answer.contains("Remove candidate 5 from Row 1, Column 4")
        )
        assertTrue(
            presentation.answer,
            presentation.answer.contains("Remove candidates 4 and 5 from Row 1, Column 7")
        )
        assertTrue(presentation.answer.contains("We don't yet know"))
        assertFalse(presentation.answer.contains("Remove 4 and 5 from"))
        assertEquals("Remove candidates from 4 cells", hint.targetLabel)
        assertTrue(hint.eliminationSummary.contains("candidates 4 and 5"))
        assertTrue(hint.eliminationSummary.contains("Row 1, Column 4"))
    }

    @Test
    fun rowHiddenPairIsDetectedWithExtraCandidatesRemoved() {
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_ROW)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.HIDDEN_PAIR, hint.technique)
        assertEquals(setOf(73, 74), hint.patternIndices)
        assertEquals(2, hint.eliminations.size)
        assertEquals(
            mapOf(73 to setOf(1, 9), 74 to setOf(1, 7, 9)),
            hint.eliminations.associate { it.index to it.digits }
        )

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.ROW, unit.type)
        assertEquals(8, unit.index)
        assertEquals("Row 9", unit.title)

        assertTrue(hint.candidateEvidence.getValue(73).containsAll(setOf(4, 5)))
        assertTrue(hint.candidateEvidence.getValue(74).containsAll(setOf(4, 5)))
        assertTrue(hint.presentation.technique.contains("Hidden Pair"))
        assertTrue(hint.presentation.reasoning.contains("4 and 5"))
        assertTrue(hint.presentation.reasoning.contains("Row 9, Column 2"))
        assertTrue(hint.presentation.reasoning.contains("Row 9, Column 3"))
    }

    @Test
    fun columnHiddenPairIsDetected() {
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_COLUMN)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.HIDDEN_PAIR, hint.technique)
        assertEquals(setOf(31, 49), hint.patternIndices)
        assertEquals(
            mapOf(31 to setOf(7, 8), 49 to setOf(3, 4, 8)),
            hint.eliminations.associate { it.index to it.digits }
        )
        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.COLUMN, unit.type)
        assertEquals(4, unit.index)
        assertEquals("Column 5", unit.title)
    }

    @Test
    fun boxHiddenPairIsDetected() {
        // This board also contains a higher-priority Pointing Pair, so the
        // box Hidden Pair is verified directly against the detector rather than
        // through the engine's priority chain.
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_BOX)
        val analyzer = SudokuCandidateAnalyzer(board)
        val unit = HintUnit(HintUnitType.BOX, 3)

        val detection = HiddenPairDetector().findInUnit(board, analyzer, unit)
        requireNotNull(detection) { "Expected a Hidden Pair in box 4" }

        assertEquals(HintTechnique.HIDDEN_PAIR, detection.technique)
        assertEquals(unit, detection.unit)
        assertEquals(setOf(29, 47), detection.patternIndices)
        assertEquals(
            mapOf(29 to setOf(5, 6), 47 to setOf(5, 6)),
            detection.eliminations.associate { it.index to it.digits }
        )
        assertEquals("Box 4", unit.title)
    }

    @Test
    fun threeCandidateCellsAreNotTreatedAsANakedPair() {
        val board = HintTestSupport.board(HintTestSupport.THREE_CANDIDATE_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 0)

        assertEquals(setOf(1, 2, 6), analyzer.unitEmptyCells(row).toSet())
        assertEquals(setOf(3, 4, 9), analyzer.candidates(1))
        assertEquals(setOf(3, 4, 9), analyzer.candidates(2))
        assertEquals(setOf(3, 4, 9), analyzer.candidates(6))
        assertNull(NakedPairDetector().findInUnit(board, analyzer, row))
    }

    @Test
    fun differentTwoCandidateSetsAreNotTreatedAsANakedPair() {
        val board = HintTestSupport.board(HintTestSupport.DIFFERENT_SETS_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 0)

        assertEquals(setOf(0, 3, 6), analyzer.unitEmptyCells(row).toSet())
        assertEquals(setOf(5, 6), analyzer.candidates(0))
        assertEquals(setOf(5, 9), analyzer.candidates(6))
        assertNull(NakedPairDetector().findInUnit(board, analyzer, row))
    }

    @Test
    fun aPairWithNoEffectiveEliminationIsRejected() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_NO_EFFECT_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 6)

        assertEquals(setOf(60, 62), analyzer.unitEmptyCells(row).toSet())
        assertEquals(setOf(2, 4), analyzer.candidates(60))
        assertEquals(setOf(2, 4), analyzer.candidates(62))
        assertNull(NakedPairDetector().findInUnit(board, analyzer, row))
    }

    @Test
    fun pairDetectionPrefersAPatternNearTheSelectedCell() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)

        val first = HintTestSupport.elimination(engine.findHint(board))
        assertEquals(0, first.focusUnits.single().index)

        // The second NP in the new board is in row 3 (0-based), cells 28,31 with digits {6,5}, elimination at 32
        val nearSelection = HintTestSupport.elimination(
            engine.findHint(board, preferredCell = 32)
        )
        assertEquals(HintTechnique.NAKED_PAIR, nearSelection.technique)
        assertEquals(3, nearSelection.focusUnits.single().index)
        assertEquals(setOf(28, 31), nearSelection.patternIndices)
    }

    @Test
    fun noPairEliminationEverRemovesTheSolutionDigit() {
        val fixtures = listOf(
            HintTestSupport.NAKED_PAIR_ROW,
            HintTestSupport.NAKED_PAIR_COLUMN,
            HintTestSupport.NAKED_PAIR_BOX,
            HintTestSupport.HIDDEN_PAIR_ROW,
            HintTestSupport.HIDDEN_PAIR_COLUMN,
            HintTestSupport.HIDDEN_PAIR_BOX
        )

        for (values in fixtures) {
            val board = HintTestSupport.board(values)
            val hint = HintTestSupport.elimination(engine.findHint(board))
            for (elimination in hint.eliminations) {
                assertFalse(
                    "Eliminated the solution digit at ${elimination.index}",
                    board.solution[elimination.index] in elimination.digits
                )
            }
        }
    }
}
