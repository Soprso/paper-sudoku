package com.paper.sudoku.domain.hints

import kotlin.math.abs

/**
 * Pointing Pair (and Pointing Triple): within a 3×3 box, if all candidate
 * positions for a particular digit lie in the same row or the same column,
 * that digit can be eliminated from the rest of that row or column outside
 * the box.
 *
 * This detector specifically requires exactly TWO candidate positions for the
 * Pointing Pair technique. A future detector can handle three (Pointing Triple).
 */
class PointingPairDetector : HintTechniqueDetector {
    override val id = "pointing_pair"
    override val displayName = "Pointing Pair"
    override val priority = 40

    override fun findHint(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        preferredCell: Int?
    ): EliminationDeduction? {
        var best: EliminationDeduction? = null
        for (box in 0..8) {
            val unit = HintUnit(HintUnitType.BOX, box)
            val deduction = findInBox(board, analyzer, unit) ?: continue
            if (isBetter(deduction, best, preferredCell)) best = deduction
        }
        return best
    }

    /**
     * Searches a single box for pointing pairs.
     *
     * For each digit 1-9, finds all empty cells in the box where that digit
     * is a candidate. If exactly two such cells exist and they share the same
     * row or same column, eliminates that digit from other cells in that
     * row/column outside the box.
     */
    fun findInBox(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        boxUnit: HintUnit
    ): EliminationDeduction? {
        require(boxUnit.type == HintUnitType.BOX) { "Pointing Pair only operates on boxes." }

        val boxCells = boxUnit.cells.toSet()
        val emptyInBox = analyzer.unitEmptyCells(boxUnit)

        // Check each digit 1-9
        for (digit in 1..9) {
            // Find all empty cells in this box where digit is a candidate
            val positionsInBox = emptyInBox.filter { digit in analyzer.candidates(it) }

            // Pointing Pair requires exactly two positions
            if (positionsInBox.size != 2) continue

            val pos1 = positionsInBox[0]
            val pos2 = positionsInBox[1]

            // Skip if these cells form a naked pair (both have same two candidates)
            val c1 = analyzer.candidates(pos1)
            val c2 = analyzer.candidates(pos2)
            if (c1.size == 2 && c1 == c2) continue

            val row1 = pos1 / 9
            val col1 = pos1 % 9
            val row2 = pos2 / 9
            val col2 = pos2 % 9

            // Check if both positions are in the same row
            if (row1 == row2) {
                val row = row1
                val rowUnit = HintUnit(HintUnitType.ROW, row)
                val eliminations = findRowEliminations(board, analyzer, rowUnit, boxCells, digit)
                if (eliminations.isNotEmpty()) {
                    if (!SudokuHintVerification.verifyPointingPair(
                            board = board,
                            analyzer = analyzer,
                            boxUnit = boxUnit,
                            lineUnit = rowUnit,
                            digit = digit,
                            patternIndices = positionsInBox.toSet(),
                            eliminations = eliminations
                        )
                    ) {
                        continue
                    }

                    return EliminationDeduction(
                        technique = HintTechnique.POINTING_PAIR,
                        unit = rowUnit,  // The line (row/column) where eliminations happen
                        patternIndices = positionsInBox.toSet(),
                        pairDigits = setOf(digit),
                        eliminations = eliminations,
                        candidateEvidence = evidenceFor(analyzer, positionsInBox.toSet(), eliminations)
                    )
                }
            }

            // Check if both positions are in the same column
            if (col1 == col2) {
                val column = col1
                val colUnit = HintUnit(HintUnitType.COLUMN, column)
                val eliminations = findColumnEliminations(board, analyzer, colUnit, boxCells, digit)
                if (eliminations.isNotEmpty()) {
                    if (!SudokuHintVerification.verifyPointingPair(
                            board = board,
                            analyzer = analyzer,
                            boxUnit = boxUnit,
                            lineUnit = colUnit,
                            digit = digit,
                            patternIndices = positionsInBox.toSet(),
                            eliminations = eliminations
                        )
                    ) {
                        continue
                    }

                    return EliminationDeduction(
                        technique = HintTechnique.POINTING_PAIR,
                        unit = colUnit,
                        patternIndices = positionsInBox.toSet(),
                        pairDigits = setOf(digit),
                        eliminations = eliminations,
                        candidateEvidence = evidenceFor(analyzer, positionsInBox.toSet(), eliminations)
                    )
                }
            }
        }
        return null
    }

    /** Finds elimination targets in a row outside the source box. */
    private fun findRowEliminations(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        rowUnit: HintUnit,
        boxCells: Set<Int>,
        digit: Int
    ): List<CellElimination> {
        val emptyInRow = analyzer.unitEmptyCells(rowUnit)
        return buildList {
            for (cell in emptyInRow) {
                if (cell in boxCells) continue  // Only eliminate OUTSIDE the box
                if (digit in analyzer.candidates(cell)) {
                    add(CellElimination(cell, setOf(digit)))
                }
            }
        }
    }

    /** Finds elimination targets in a column outside the source box. */
    private fun findColumnEliminations(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        colUnit: HintUnit,
        boxCells: Set<Int>,
        digit: Int
    ): List<CellElimination> {
        val emptyInCol = analyzer.unitEmptyCells(colUnit)
        return buildList {
            for (cell in emptyInCol) {
                if (cell in boxCells) continue  // Only eliminate OUTSIDE the box
                if (digit in analyzer.candidates(cell)) {
                    add(CellElimination(cell, setOf(digit)))
                }
            }
        }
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