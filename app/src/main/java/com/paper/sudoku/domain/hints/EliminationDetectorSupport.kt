package com.paper.sudoku.domain.hints

import kotlin.math.abs

/**
 * Small shared helpers for the box/line and triple elimination detectors.
 *
 * Keeping these here avoids duplicating candidate-evidence and
 * nearest-selection logic in every detector while leaving the existing pair
 * and pointing-pair detectors untouched.
 */
internal object EliminationDetectorSupport {

    /** Candidate evidence for every pattern and elimination cell. */
    fun evidenceFor(
        analyzer: SudokuCandidateAnalyzer,
        patternIndices: Set<Int>,
        eliminations: List<CellElimination>
    ): Map<Int, Set<Int>> {
        val cells = patternIndices + eliminations.map { it.index }
        return buildMap {
            for (cell in cells) put(cell, analyzer.candidates(cell))
        }
    }

    /** True when [candidatePattern] is closer to the player's selected cell. */
    fun isBetter(
        candidatePattern: Set<Int>,
        currentPattern: Set<Int>?,
        preferredCell: Int?
    ): Boolean {
        if (currentPattern == null) return true
        if (preferredCell == null || preferredCell !in 0 until 81) return false
        return distanceTo(candidatePattern, preferredCell) <
            distanceTo(currentPattern, preferredCell)
    }

    private fun distanceTo(patternIndices: Set<Int>, cell: Int): Int {
        val row = cell / 9
        val column = cell % 9
        return patternIndices.minOfOrNull { index ->
            abs(index / 9 - row) + abs(index % 9 - column)
        } ?: Int.MAX_VALUE
    }
}
