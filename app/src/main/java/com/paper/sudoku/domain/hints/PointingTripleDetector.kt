package com.paper.sudoku.domain.hints

/**
 * Pointing Triple: within a 3×3 box, if all candidate positions for a digit lie
 * in exactly three cells that share the same row or column, that digit can be
 * eliminated from the rest of that line outside the box.
 *
 * This is the three-cell counterpart to [PointingPairDetector]. The two
 * detectors never overlap because each requires an exact candidate count.
 */
class PointingTripleDetector : HintTechniqueDetector {
    override val id = "pointing_triple"
    override val displayName = "Pointing Triple"
    override val priority = 70

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): EliminationDeduction? {
        var best: EliminationDeduction? = null
        for (box in 0..8) {
            val deduction = findInBox(
                board = board,
                analyzer = analyzer,
                boxUnit = HintUnit(HintUnitType.BOX, box)
            ) ?: continue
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

    /** First effective Pointing Triple in [boxUnit], or null. */
    fun findInBox(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        boxUnit: HintUnit
    ): EliminationDeduction? {
        require(boxUnit.type == HintUnitType.BOX) {
            "Pointing Triple only operates on boxes."
        }

        val boxCells = boxUnit.cells.toSet()
        val emptyInBox = analyzer.unitEmptyCells(boxUnit)

        for (digit in 1..9) {
            val positionsInBox = emptyInBox.filter { digit in analyzer.candidates(it) }
            // Exactly three positions keeps this separate from Pointing Pair.
            if (positionsInBox.size != 3) continue

            val rows = positionsInBox.map { it / 9 }.toSet()
            val cols = positionsInBox.map { it % 9 }.toSet()
            val lineUnit = when {
                rows.size == 1 -> HintUnit(HintUnitType.ROW, rows.single())
                cols.size == 1 -> HintUnit(HintUnitType.COLUMN, cols.single())
                else -> continue
            }

            val eliminations = buildList {
                for (cell in analyzer.unitEmptyCells(lineUnit)) {
                    if (cell in boxCells) continue
                    if (digit in analyzer.candidates(cell)) {
                        add(CellElimination(cell, setOf(digit)))
                    }
                }
            }
            // A pattern with nothing to remove is not a useful hint.
            if (eliminations.isEmpty()) continue
            if (!SudokuHintVerification.verifyPointingTriple(
                    board = board,
                    analyzer = analyzer,
                    boxUnit = boxUnit,
                    lineUnit = lineUnit,
                    digit = digit,
                    patternIndices = positionsInBox.toSet(),
                    eliminations = eliminations
                )
            ) {
                continue
            }

            return EliminationDeduction(
                technique = HintTechnique.POINTING_TRIPLE,
                unit = lineUnit,
                patternIndices = positionsInBox.toSet(),
                pairDigits = setOf(digit),
                eliminations = eliminations,
                candidateEvidence = EliminationDetectorSupport.evidenceFor(
                    analyzer = analyzer,
                    patternIndices = positionsInBox.toSet(),
                    eliminations = eliminations
                )
            )
        }
        return null
    }
}
