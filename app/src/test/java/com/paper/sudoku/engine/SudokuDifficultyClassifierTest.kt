package com.paper.sudoku.engine

import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.domain.engine.SudokuDifficultyClassifier
import com.paper.sudoku.domain.model.Difficulty
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SudokuDifficultyClassifierTest {

    private val classifier = SudokuDifficultyClassifier()

    @Test
    fun completedBoardNeedsNoTechnique() {
        assertEquals(Difficulty.EASY, classifier.classify(TestPuzzles.solvedBoard))
    }

    @Test
    fun easyPuzzleIsClassifiedAsEasy() {
        assertEquals(Difficulty.EASY, classifier.classify(TestPuzzles.easyInitial))
    }

    @Test
    fun structurallyInvalidBoardIsNotClassified() {
        assertNull(classifier.classify(TestPuzzles.emptyRowConflict()))
        assertNull(classifier.classify(TestPuzzles.emptyBoxConflict()))
        assertNull(classifier.classify(TestPuzzles.emptyColumnConflict()))
    }

    @Test
    fun unsolvableBoardIsNotClassified() {
        assertNull(classifier.classify(TestPuzzles.unsolvableBoard()))
    }

    @Test
    fun classificationAlwaysHasAValidDifficultyWhenSolvable() {
        assertNotNull(classifier.classify(TestPuzzles.easyInitial))
    }
}
