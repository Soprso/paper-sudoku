package com.paper.sudoku.domain.hints

/**
 * Naked Triple: three empty cells in one unit whose candidates together contain
 * exactly three distinct digits. Those digits can be removed from every other
 * empty cell of the unit.
 *
 * Each participating cell has two or three candidates. A degenerate pattern
 * with an identical two-digit subset is left to [NakedPairDetector].
 */
class NakedTripleDetector : HintTechniqueDetector {
    override val id = "naked_triple"
    override val displayName = "Naked Triple"
    override val priority = 90

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): EliminationDeduction? {
        var best: EliminationDeduction? = null
        for (unit in HintUnit.all()) {
            val deduction = findInUnit(board, analyzer, unit) ?: continue
            if (EliminationDetectorSupport.isBetter(
                    candidatePattern = deduction.patternIndices,
                    currentPattern = best?.patternIndices,
                    preferredCell = preferredCell
                )
            ) {
                best = deduction
            }
        }
        return best
    }

    /** First effective Naked Triple in [unit], or null. */
    fun findInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): EliminationDeduction? {
        val emptyCells = analyzer.unitEmptyCells(unit)
        val eligible = emptyCells.filter { analyzer.candidates(it).size in 2..3 }
        if (eligible.size < 3) return null

        for (first in 0 until eligible.size - 2) {
            for (second in first + 1 until eligible.size - 1) {
                for (third in second + 1 until eligible.size) {
                    val pattern = setOf(eligible[first], eligible[second], eligible[third])
                    val patternCandidates = pattern.map { analyzer.candidates(it) }

                    // A duplicated pair is a Naked Pair, not a Naked Triple.
                    if (hasIdenticalCandidatePair(patternCandidates)) continue

                    val tripleDigits = patternCandidates.flatten().toSet()
                    if (tripleDigits.size != 3) continue

                    val eliminations = buildList {
                        for (other in emptyCells) {
                            if (other in pattern) continue
                            val removable = analyzer.candidates(other) intersect tripleDigits
                            if (removable.isNotEmpty()) {
                                add(CellElimination(other, removable))
                            }
                        }
                    }
                    // An ineffective triple teaches nothing.
                    if (eliminations.isEmpty()) continue
                    if (!SudokuHintVerification.verifyNakedTriple(
                            board = board,
                            analyzer = analyzer,
                            unit = unit,
                            patternIndices = pattern,
                            tripleDigits = tripleDigits,
                            eliminations = eliminations
                        )
                    ) {
                        continue
                    }

                    return EliminationDeduction(
                        technique = HintTechnique.NAKED_TRIPLE,
                        unit = unit,
                        patternIndices = pattern,
                        pairDigits = tripleDigits,
                        eliminations = eliminations,
                        candidateEvidence = EliminationDetectorSupport.evidenceFor(
                            analyzer = analyzer,
                            patternIndices = pattern,
                            eliminations = eliminations
                        )
                    )
                }
            }
        }
        return null
    }

    private fun hasIdenticalCandidatePair(candidates: List<Set<Int>>): Boolean =
        candidates.indices.any { first ->
            (first + 1 until candidates.size).any { second ->
                candidates[first].size == 2 && candidates[first] == candidates[second]
            }
        }
}
