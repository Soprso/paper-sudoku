package com.paper.sudoku.domain.hints

import kotlin.math.abs

/**
 * Naked Pair: two empty cells in one unit with exactly the same two candidates.
 * Those digits can be removed from every other empty cell of the unit.
 */
class NakedPairDetector : HintTechniqueDetector {
    override val id = "naked_pair"
    override val displayName = "Naked Pair"
    override val priority = 50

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

    /** First effective Naked Pair in [unit], or null. Exposed for focused tests. */
    fun findInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): EliminationDeduction? {
        val emptyCells = analyzer.unitEmptyCells(unit)
        val byPair = LinkedHashMap<Pair<Int, Int>, MutableList<Int>>()
        for (index in emptyCells) {
            val candidates = analyzer.candidates(index)
            if (candidates.size != 2) continue
            val sorted = candidates.sorted()
            byPair.getOrPut(sorted[0] to sorted[1]) { mutableListOf() }.add(index)
        }

        for ((pair, cells) in byPair) {
            // A consistent board never has more than two such cells; require
            // exactly two so three-candidate or over-constrained patterns can
            // never masquerade as a Naked Pair.
            if (cells.size != 2) continue
            val pattern = cells.toSet()
            val pairDigits = setOf(pair.first, pair.second)

            val eliminations = buildList {
                for (other in emptyCells) {
                    if (other in pattern) continue
                    val removable = analyzer.candidates(other) intersect pairDigits
                    if (removable.isNotEmpty()) add(CellElimination(other, removable))
                }
            }
            // An ineffective pair is not a hint: there is nothing to teach.
            if (eliminations.isEmpty()) continue
            if (!SudokuHintVerification.verifyNakedPair(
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
                technique = HintTechnique.NAKED_PAIR,
                unit = unit,
                patternIndices = pattern,
                pairDigits = pairDigits,
                eliminations = eliminations,
                candidateEvidence = evidenceFor(analyzer, pattern, eliminations)
            )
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