package com.paper.sudoku.hints

import com.paper.sudoku.domain.hints.CellElimination
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import com.paper.sudoku.domain.hints.SudokuHintVerification
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SudokuHintVerificationTest {

    private val emptyBoard = HintTestSupport.board("0".repeat(81))
    private val oneEmptyBoard = HintTestSupport.board(HintTestSupport.solvedWithEmpty(0))
    private val solvedBoard = HintTestSupport.board(HintTestSupport.SOLVED)

    @Test
    fun placementAcceptsOnlyAnEmptyCellWithARealMatchingCandidate() {
        assertTrue(
            SudokuHintVerification.verifyPlacement(
                board = oneEmptyBoard,
                targetIndex = 0,
                answer = 5,
                candidates = setOf(5)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyPlacement(
                board = oneEmptyBoard,
                targetIndex = 0,
                answer = 4,
                candidates = setOf(5)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyPlacement(
                board = oneEmptyBoard,
                targetIndex = 0,
                answer = 5,
                candidates = setOf(4)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyPlacement(
                board = solvedBoard,
                targetIndex = 0,
                answer = 5,
                candidates = setOf(5)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyPlacement(
                board = oneEmptyBoard,
                targetIndex = 81,
                answer = 5,
                candidates = setOf(5)
            )
        )
    }

    @Test
    fun eliminationRequiresEmptyCellsRealCandidatesAndAnEffectiveRemoval() {
        val analyzer = SudokuCandidateAnalyzer(emptyBoard)
        val valid = CellElimination(index = 0, digits = setOf(1))

        assertTrue(
            SudokuHintVerification.verifyEliminationStructure(
                board = emptyBoard,
                analyzer = analyzer,
                eliminations = listOf(valid)
            )
        )
        assertTrue(
            SudokuHintVerification.verifyEliminationSolution(
                board = emptyBoard,
                eliminations = listOf(valid)
            )
        )
        assertTrue(
            SudokuHintVerification.verifyElimination(
                board = emptyBoard,
                analyzer = analyzer,
                eliminations = listOf(valid),
                patternIndices = setOf(0, 1),
                patternIsValid = true
            )
        )
    }

    @Test
    fun eliminationRejectsTheVerifiedSolutionDigit() {
        val analyzer = SudokuCandidateAnalyzer(emptyBoard)
        val removesSolution = CellElimination(index = 0, digits = setOf(5))

        assertTrue(
            SudokuHintVerification.verifyEliminationStructure(
                board = emptyBoard,
                analyzer = analyzer,
                eliminations = listOf(removesSolution)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyEliminationSolution(
                board = emptyBoard,
                eliminations = listOf(removesSolution)
            )
        )
        assertFalse(
            SudokuHintVerification.verifyElimination(
                board = emptyBoard,
                analyzer = analyzer,
                eliminations = listOf(removesSolution),
                patternIndices = setOf(0, 1),
                patternIsValid = true
            )
        )
    }

    @Test
    fun eliminationRejectsFilledCellsNonCandidatesAndDuplicateTargets() {
        val oneEmptyAnalyzer = SudokuCandidateAnalyzer(oneEmptyBoard)
        val notACandidate = CellElimination(index = 0, digits = setOf(1))
        assertFalse(
            SudokuHintVerification.verifyEliminationStructure(
                board = oneEmptyBoard,
                analyzer = oneEmptyAnalyzer,
                eliminations = listOf(notACandidate)
            )
        )

        val solvedAnalyzer = SudokuCandidateAnalyzer(solvedBoard)
        val filledTarget = CellElimination(index = 0, digits = setOf(1))
        assertFalse(
            SudokuHintVerification.verifyEliminationStructure(
                board = solvedBoard,
                analyzer = solvedAnalyzer,
                eliminations = listOf(filledTarget)
            )
        )

        val duplicateTargets = listOf(
            CellElimination(index = 0, digits = setOf(1)),
            CellElimination(index = 0, digits = setOf(2))
        )
        assertFalse(
            SudokuHintVerification.verifyEliminationStructure(
                board = emptyBoard,
                analyzer = SudokuCandidateAnalyzer(emptyBoard),
                eliminations = duplicateTargets
            )
        )
    }

    @Test
    fun eliminationRejectsMissingPatternOrInvalidPatternProof() {
        val analyzer = SudokuCandidateAnalyzer(emptyBoard)
        val valid = CellElimination(index = 0, digits = setOf(1))

        assertFalse(
            SudokuHintVerification.verifyElimination(
                board = emptyBoard,
                analyzer = analyzer,
                eliminations = listOf(valid),
                patternIndices = emptySet(),
                patternIsValid = true
            )
        )
        assertFalse(
            SudokuHintVerification.verifyElimination(
                board = emptyBoard,
                analyzer = analyzer,
                eliminations = listOf(valid),
                patternIndices = setOf(0, 1),
                patternIsValid = false
            )
        )
    }

    @Test
    fun eliminationModelRejectsInvalidIndicesDigitsAndEmptySets() {
        assertThrows(IllegalArgumentException::class.java) {
            CellElimination(index = 81, digits = setOf(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            CellElimination(index = 0, digits = emptySet())
        }
        assertThrows(IllegalArgumentException::class.java) {
            CellElimination(index = 0, digits = setOf(0))
        }
    }
}
