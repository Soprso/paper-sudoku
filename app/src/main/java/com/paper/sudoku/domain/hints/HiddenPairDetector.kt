package com.paper.sudoku.domain.hints

import kotlin.math.abs

/**
 * Hidden Pair: two digits that can appear only in the same two cells of a unit.
 * Both cells are reduced to just those two digits.
 */
class HiddenPairDetector : HintTechniqueDetector {
    override val id = "hidden_pair"
    override val displayName = "Hidden Pair"
    override val priority = 60

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): EliminationDeduction? {
        var best: EliminationDeduction? = null
        for (unit in HintUnit.all()) {
            val deduction = findInUnit(board, analyzer, unit) ?: continue
            if (isBetter(deduction, best, preferredCell)) best = deduction
        }
        return best
    }

    /** First effective Hidden Pair in [unit], or null. Exposed for focused tests. */
    fun findInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): EliminationDeduction? {
        val emptyCells = analyzer.unitEmptyCells(unit)
        if (emptyCells.size < 2) return null

        for (first in 1..8) {
            val firstPositions = analyzer.positions(unit, first)
            if (firstPositions.size != 2) continue
            for (second in first + 1..9) {
                val secondPositions = analyzer.positions(unit, second)
                if (firstPositions != secondPositions) continue

                val pattern = firstPositions.toSet()
                val pairDigits = setOf(first, second)
                val eliminations = buildList {
                    for (cell in pattern) {
                        val extras = analyzer.candidates(cell) - pairDigits
                        if (extras.isNotEmpty()) add(CellElimination(cell, extras))
                    }
                }
                // If the two cells already contain only the pair, there is
                // nothing to remove; that position is better explained as a
                // Naked Pair (if useful) and must not repeat a prior hint.
                if (eliminations.isEmpty()) continue
                if (!SudokuHintVerification.verifyHiddenPair(
                        board = board,
                        analyzer = analyzer,
                        unit = unit,
                        patternIndices = pattern,
                        pairDigits = pairDigits,
                        eliminations = eliminations
                    )
                ) {
                    continue
                }

                return EliminationDeduction(
                    technique = HintTechnique.HIDDEN_PAIR,
                    unit = unit,
                    patternIndices = pattern,
                    pairDigits = pairDigits,
                    eliminations = eliminations,
                    candidateEvidence = evidenceFor(analyzer, pattern, eliminations)
                )
            }
        }
        return null
    }

    private fun evidenceFor(
        analyzer: SudokuCandidateAnalyzer,
        patternIndices: Set<Int>,
        eliminations: List<CellElimination>
    ): Map<Int, Set<Int>> {
        val cells = patternIndices + eliminations.map { it.index }
        return buildMap {
            for (cell in cells) put(cell, analyzer.candidates(cell))
        }
    }

    private fun isBetter(
        candidate: EliminationDeduction,
        current: EliminationDeduction?,
        preferredCell: Int?
    ): Boolean {
        if (current == null) return true
        if (preferredCell == null || preferredCell !in 0 until 81) return false
        return distanceTo(candidate.patternIndices, preferredCell) <
            distanceTo(current.patternIndices, preferredCell)
    }

    private fun distanceTo(patternIndices: Set<Int>, cell: Int): Int {
        val row = cell / 9
        val column = cell % 9
        val nearest = patternIndices.minByOrNull { index ->
            abs(index / 9 - row) + abs(index % 9 - column)
        }
        if (nearest == null) return Int.MAX_VALUE
        return abs(nearest / 9 - row) + abs(nearest % 9 - column)
    }
}