package com.paper.sudoku.hints

import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.HintUnit
import com.paper.sudoku.domain.hints.HintUnitType
import com.paper.sudoku.domain.hints.PairTechniques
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
        assertEquals(setOf(21, 23), hint.patternIndices)
        assertEquals(1, hint.eliminations.size)
        assertEquals(19, hint.eliminations.single().index)
        assertEquals(setOf(2, 3), hint.eliminations.single().digits)

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.ROW, unit.type)
        assertEquals(2, unit.index)
        assertEquals("Row 3", unit.title)

        assertEquals(setOf(2, 3), hint.candidateEvidence.getValue(21))
        assertEquals(setOf(2, 3), hint.candidateEvidence.getValue(23))
        assertTrue(hint.candidateEvidence.getValue(19).containsAll(setOf(2, 3)))
    }

    @Test
    fun columnNakedPairIsDetectedWithMultipleAffectedCells() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_COLUMN)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.NAKED_PAIR, hint.technique)
        assertEquals(setOf(32, 68), hint.patternIndices)
        assertEquals(2, hint.eliminations.size)
        assertEquals(2, hint.eliminationIndices.size)
        assertTrue(5 in hint.eliminationIndices)
        assertTrue(23 in hint.eliminationIndices)
        assertTrue(hint.eliminations.all { it.digits == setOf(1) })

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.COLUMN, unit.type)
        assertEquals(5, unit.index)
        assertEquals("Column 6", unit.title)
    }

    @Test
    fun boxNakedPairIsDetected() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_BOX)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.NAKED_PAIR, hint.technique)
        assertEquals(setOf(3, 5), hint.patternIndices)
        assertEquals(setOf(22, 23), hint.eliminationIndices)
        assertTrue(hint.eliminations.all { it.digits == setOf(8) })

        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.BOX, unit.type)
        assertEquals(1, unit.index)
        assertEquals("Box 2", unit.title)
    }

    @Test
    fun nakedPairExplanationIsGeneratedFromEvidence() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)
        val hint = HintTestSupport.elimination(engine.findHint(board))
        val presentation = hint.presentation

        assertTrue(presentation.gentle.contains("Row 3"))
        assertFalse(presentation.gentle.contains("Row 3, Column"))
        assertTrue(presentation.technique.contains("Naked Pair"))
        assertTrue(presentation.technique.contains("2 and 3"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 4"))
        assertTrue(presentation.reasoning.contains("Row 3, Column 6"))
        assertTrue(presentation.answer.contains("Row 3, Column 2"))
        assertEquals("Remove 2 and 3", hint.targetLabel)
        assertTrue(hint.eliminationSummary.contains("remove 2 and 3"))
        assertTrue(hint.eliminationSummary.contains("Row 3, Column 2"))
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
        val board = HintTestSupport.board(HintTestSupport.HIDDEN_PAIR_BOX)
        val hint = HintTestSupport.elimination(engine.findHint(board))

        assertEquals(HintTechnique.HIDDEN_PAIR, hint.technique)
        assertEquals(setOf(29, 47), hint.patternIndices)
        assertEquals(
            mapOf(29 to setOf(5, 6), 47 to setOf(5, 6)),
            hint.eliminations.associate { it.index to it.digits }
        )
        val unit = hint.focusUnits.single()
        assertEquals(HintUnitType.BOX, unit.type)
        assertEquals(3, unit.index)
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
        assertNull(PairTechniques.nakedPairInUnit(board, analyzer, row))
    }

    @Test
    fun differentTwoCandidateSetsAreNotTreatedAsANakedPair() {
        val board = HintTestSupport.board(HintTestSupport.DIFFERENT_SETS_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 0)

        assertEquals(setOf(0, 3, 6), analyzer.unitEmptyCells(row).toSet())
        assertEquals(setOf(5, 6), analyzer.candidates(0))
        assertEquals(setOf(5, 9), analyzer.candidates(6))
        assertNull(PairTechniques.nakedPairInUnit(board, analyzer, row))
    }

    @Test
    fun aPairWithNoEffectiveEliminationIsRejected() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_NO_EFFECT_ROW)
        val analyzer = SudokuCandidateAnalyzer(board)
        val row = HintUnit(HintUnitType.ROW, 6)

        assertEquals(setOf(60, 62), analyzer.unitEmptyCells(row).toSet())
        assertEquals(setOf(2, 4), analyzer.candidates(60))
        assertEquals(setOf(2, 4), analyzer.candidates(62))
        assertNull(PairTechniques.nakedPairInUnit(board, analyzer, row))
    }

    @Test
    fun pairDetectionPrefersAPatternNearTheSelectedCell() {
        val board = HintTestSupport.board(HintTestSupport.NAKED_PAIR_ROW)

        val first = HintTestSupport.elimination(engine.findHint(board))
        assertEquals(2, first.focusUnits.single().index)

        val nearSelection = HintTestSupport.elimination(
            engine.findHint(board, preferredCell = 63)
        )
        assertEquals(HintTechnique.NAKED_PAIR, nearSelection.technique)
        assertEquals(7, nearSelection.focusUnits.single().index)
        assertEquals(setOf(63, 68), nearSelection.patternIndices)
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
