package com.paper.sudoku.domain.hints

/**
 * Box-Line Reduction (Claiming): if all candidate positions for a digit in a
 * row or column lie inside one 3×3 box, that digit can be eliminated from the
 * rest of the box outside the source line.
 *
 * This is the converse of the pointing techniques: the line claims the digit
 * for the box, rather than the box pointing it along the line.
 */
class BoxLineReductionDetector : HintTechniqueDetector {
    override val id = "box_line_reduction"
    override val displayName = "Box-Line Reduction"
    override val priority = 80

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): EliminationDeduction? {
        var best: EliminationDeduction? = null
        for (unit in HintUnit.all()) {
            if (unit.type == HintUnitType.BOX) continue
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

    /** First effective Box-Line Reduction in [unit], or null. */
    fun findInUnit(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit
    ): EliminationDeduction? {
        require(unit.type == HintUnitType.ROW || unit.type == HintUnitType.COLUMN) {
            "Box-Line Reduction only operates on rows and columns."
        }

        val lineCells = unit.cells.toSet()

        for (digit in 1..9) {
            val positionsInLine = analyzer.positions(unit, digit)
            // One position is a Hidden Single; four or more cannot fit one box.
            if (positionsInLine.size !in 2..3) continue

            val boxIndices = positionsInLine.map { HintUnit.boxOf(it) }.toSet()
            if (boxIndices.size != 1) continue
            val boxUnit = HintUnit(HintUnitType.BOX, boxIndices.single())

            val eliminations = buildList {
                for (cell in analyzer.unitEmptyCells(boxUnit)) {
                    if (cell in lineCells) continue
                    if (digit in analyzer.candidates(cell)) {
                        add(CellElimination(cell, setOf(digit)))
                    }
                }
            }
            // A pattern with nothing to remove is not a useful hint.
            if (eliminations.isEmpty()) continue
            if (!SudokuHintVerification.verifyBoxLineReduction(
                    board = board,
                    analyzer = analyzer,
                    lineUnit = unit,
                    boxUnit = boxUnit,
                    digit = digit,
                    patternIndices = positionsInLine.toSet(),
                    eliminations = eliminations
                )
            ) {
                continue
            }

            return EliminationDeduction(
                technique = HintTechnique.BOX_LINE_REDUCTION,
                unit = unit,
                patternIndices = positionsInLine.toSet(),
                pairDigits = setOf(digit),
                eliminations = eliminations,
                candidateEvidence = EliminationDetectorSupport.evidenceFor(
                    analyzer = analyzer,
                    patternIndices = positionsInLine.toSet(),
                    eliminations = eliminations
                )
            )
        }
        return null
    }
}
