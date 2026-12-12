package com.paper.sudoku.domain.hints

import kotlin.math.abs

/**
 * A pair-pattern deduction before it is turned into player-facing copy.
 *
 * It is kept separate from [SudokuHint.Elimination] so the engine can choose
 * between candidate units using the player's selected cell without duplicating
 * any candidate logic.
 */
internal data class PairDeduction(
    val technique: HintTechnique,
    val unit: HintUnit,
    val patternIndices: Set<Int>,
    val pairDigits: Set<Int>,
    val eliminations: List<CellElimination>,
    val candidateEvidence: Map<Int, Set<Int>>
) {
    init {
        require(technique == HintTechnique.NAKED_PAIR || technique == HintTechnique.HIDDEN_PAIR) {
            "PairDeduction only supports Naked Pair and Hidden Pair."
        }
    }
}

/**
 * Detection for the first two intermediate techniques.
 *
 * Every candidate set comes from the shared [SudokuCandidateAnalyzer], which
 * already includes the player's temporary logical eliminations. That is what
 * makes the next hint build on the previous one and prevents an already-applied
 * elimination from being suggested again.
 */
internal object PairTechniques {

    /**
     * Naked Pair: two empty cells in one unit with exactly the same two
     * candidates. Those digits can be removed from every other empty cell of
     * the unit.
     */
    fun findNakedPair(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int? = null
    ): PairDeduction? {
        var best: PairDeduction? = null
        for (unit in HintUnit.all()) {
            val deduction = nakedPairInUnit(board, analyzer, unit) ?: continue
            if (isBetter(deduction, best, preferredCell)) best = deduction
        }
        return best
    }

    /**
     * Hidden Pair: two digits that can appear only in the same two cells of a
     * unit. Both cells are reduced to just those two digits.
     */
    fun findHiddenPair(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int? = null
    ): PairDeduction? {
        var best: PairDeduction? = null
        for (unit in HintUnit.all()) {
            val deduction = hiddenPairInUnit(board, analyzer, unit) ?: continue
            if (isBetter(deduction, best, preferredCell)) best = deduction
        }
        return best
    }

    /** First effective Naked Pair in [unit], or null. Exposed for focused tests. */
    fun nakedPairInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): PairDeduction? {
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

            return PairDeduction(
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

    /** First effective Hidden Pair in [unit], or null. Exposed for focused tests. */
    fun hiddenPairInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): PairDeduction? {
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

                return PairDeduction(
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
        candidate: PairDeduction,
        current: PairDeduction?,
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
        return patternIndices.minOfOrNull { index ->
            abs(index / 9 - row) + abs(index % 9 - column)
        } ?: Int.MAX_VALUE
    }
}
