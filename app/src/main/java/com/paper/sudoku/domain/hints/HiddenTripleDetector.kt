package com.paper.sudoku.domain.hints

/**
 * Hidden Triple: three digits in one unit whose candidate positions are
 * confined to exactly the same three cells. Every other candidate in those
 * cells can be removed.
 *
 * The two cells of a Hidden Pair are deliberately excluded: that position is
 * better explained as [HiddenPairDetector], which runs earlier.
 */
class HiddenTripleDetector : HintTechniqueDetector {
    override val id = "hidden_triple"
    override val displayName = "Hidden Triple"
    override val priority = 100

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

    /** First effective Hidden Triple in [unit], or null. */
    fun findInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): EliminationDeduction? {
        val emptyCells = analyzer.unitEmptyCells(unit)
        if (emptyCells.size < 3) return null

        val positions = (1..9).associateWith { analyzer.positions(unit, it).toSet() }

        for (first in 1..7) {
            val firstPositions = positions.getValue(first)
            if (firstPositions.size !in 2..3) continue
            for (second in first + 1..8) {
                val secondPositions = positions.getValue(second)
                if (secondPositions.size !in 2..3) continue
                for (third in second + 1..9) {
                    val thirdPositions = positions.getValue(third)
                    if (thirdPositions.size !in 2..3) continue

                    val tripleDigits = setOf(first, second, third)
                    val pattern = buildSet {
                        addAll(firstPositions)
                        addAll(secondPositions)
                        addAll(thirdPositions)
                    }
                    if (pattern.size != 3) continue

                    // Two digits sharing exactly two cells is a Hidden Pair.
                    if (hasHiddenPairSubset(firstPositions, secondPositions, thirdPositions)) {
                        continue
                    }

                    val eliminations = buildList {
                        for (cell in pattern) {
                            val extras = analyzer.candidates(cell) - tripleDigits
                            if (extras.isNotEmpty()) {
                                add(CellElimination(cell, extras))
                            }
                        }
                    }
                    // If the cells already contain only the triple, there is
                    // nothing to remove (that position is a Naked Triple).
                    if (eliminations.isEmpty()) continue
                    if (!SudokuHintVerification.verifyHiddenTriple(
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
                        technique = HintTechnique.HIDDEN_TRIPLE,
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

    private fun hasHiddenPairSubset(
        first: Set<Int>,
        second: Set<Int>,
        third: Set<Int>
    ): Boolean =
        (first == second && first.size == 2) ||
            (first == third && first.size == 2) ||
            (second == third && second.size == 2)
}
