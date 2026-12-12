package com.paper.sudoku.domain.hints

/**
 * Defensive checks shared by every hint technique.
 *
 * The engine derives a deduction first and uses these helpers only to reject a
 * malformed or contradictory result. The stored solution is never used to
 * invent or select a deduction.
 */
object SudokuHintVerification {

    fun isValidCell(index: Int): Boolean = index in 0 until 81

    fun isValidDigit(digit: Int): Boolean = digit in 1..9

    /**
     * A placement is valid only when it targets an empty cell, the answer is a
     * real candidate for that cell, and the stored solution agrees.
     */
    fun verifyPlacement(
        board: HintBoard,
        targetIndex: Int,
        answer: Int,
        candidates: Set<Int>
    ): Boolean {
        if (!isValidCell(targetIndex)) return false
        if (!isValidDigit(answer)) return false
        if (board.isFilled(targetIndex)) return false
        if (candidates.isEmpty() || answer !in candidates) return false
        return board.solution[targetIndex] == answer
    }

    /**
     * Pattern cells must be real, distinct, and empty. Technique-specific
     * pattern rules (pair/triple/line relationships) are checked by the caller.
     */
    fun verifyPatternCells(board: HintBoard, patternIndices: Set<Int>): Boolean =
        patternIndices.isNotEmpty() &&
            patternIndices.all { isValidCell(it) && !board.isFilled(it) }

    /**
     * Structural checks for an elimination: valid unique empty cells, valid
     * digits, and at least one digit that is actually a candidate in its cell.
     */
    fun verifyEliminationStructure(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        eliminations: List<CellElimination>
    ): Boolean {
        if (eliminations.isEmpty()) return false
        val seen = HashSet<Int>(eliminations.size)
        var effective = false
        for (elimination in eliminations) {
            if (!isValidCell(elimination.index)) return false
            if (!seen.add(elimination.index)) return false
            if (board.isFilled(elimination.index)) return false
            if (elimination.digits.isEmpty()) return false

            val candidates = analyzer.candidatesMap()[elimination.index].orEmpty()
            if (candidates.isEmpty()) return false
            for (digit in elimination.digits) {
                if (!isValidDigit(digit)) return false
                if (digit !in candidates) return false
                effective = true
            }
        }
        return effective
    }

    /** No elimination may remove the cell's verified solution digit. */
    fun verifyEliminationSolution(
        board: HintBoard,
        eliminations: List<CellElimination>
    ): Boolean {
        if (eliminations.isEmpty()) return false
        for (elimination in eliminations) {
            if (!isValidCell(elimination.index)) return false
            for (digit in elimination.digits) {
                if (board.solution[elimination.index] == digit) return false
            }
        }
        return true
    }

    /**
     * Full elimination verification.
     *
     * [patternIsValid] carries the technique-specific pattern proof (for
     * example, that two cells really share the same two candidates). The
     * generic checks here cover indices, empty targets, real candidates,
     * effective eliminations, and solution agreement.
     */
    fun verifyElimination(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        eliminations: List<CellElimination>,
        patternIndices: Set<Int>,
        patternIsValid: Boolean
    ): Boolean {
        if (!patternIsValid) return false
        if (!verifyPatternCells(board, patternIndices)) return false
        if (!verifyEliminationStructure(board, analyzer, eliminations)) return false
        return verifyEliminationSolution(board, eliminations)
    }

    /**
     * A Naked Pair needs exactly two unit cells that each have exactly the same
     * two candidates, and the elimination list must cover every other cell in
     * that unit that still holds either digit.
     */
    fun verifyNakedPair(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit,
        patternIndices: Set<Int>,
        pairDigits: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (pairDigits.size != 2) return false
        if (patternIndices.size != 2) return false
        if (!unit.cells.toSet().containsAll(patternIndices)) return false
        if (!patternIndices.all { cell ->
                !board.isFilled(cell) && analyzer.candidates(cell) == pairDigits
            }
        ) {
            return false
        }

        val expected = buildMap {
            for (cell in analyzer.unitEmptyCells(unit)) {
                if (cell in patternIndices) continue
                val removable = analyzer.candidates(cell) intersect pairDigits
                if (removable.isNotEmpty()) put(cell, removable)
            }
        }
        if (expected.isEmpty()) return false
        if (!matchesExpectedEliminations(eliminations, expected)) return false

        return verifyElimination(
            board = board,
            analyzer = analyzer,
            eliminations = eliminations,
            patternIndices = patternIndices,
            patternIsValid = true
        )
    }

    /**
     * A Hidden Pair needs two digits whose candidate positions in the unit are
     * exactly the same two empty cells. The eliminations must remove every
     * candidate outside those two digits from exactly those two cells.
     */
    fun verifyHiddenPair(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit,
        patternIndices: Set<Int>,
        pairDigits: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (pairDigits.size != 2) return false
        if (patternIndices.size != 2) return false
        if (!unit.cells.toSet().containsAll(patternIndices)) return false

        for (digit in pairDigits) {
            if (analyzer.positions(unit, digit).toSet() != patternIndices) return false
        }

        val expected = buildMap {
            for (cell in patternIndices) {
                if (board.isFilled(cell)) return false
                val candidates = analyzer.candidates(cell)
                if (!candidates.containsAll(pairDigits)) return false
                val extras = candidates - pairDigits
                if (extras.isNotEmpty()) put(cell, extras)
            }
        }
        if (expected.isEmpty()) return false
        if (!matchesExpectedEliminations(eliminations, expected)) return false

        return verifyElimination(
            board = board,
            analyzer = analyzer,
            eliminations = eliminations,
            patternIndices = patternIndices,
            patternIsValid = true
        )
    }

    private fun matchesExpectedEliminations(
        eliminations: List<CellElimination>,
        expected: Map<Int, Set<Int>>
    ): Boolean {
        if (eliminations.any { it.index !in expected }) return false
        if (eliminations.map { it.index }.toSet().size != eliminations.size) return false
        if (eliminations.size != expected.size) return false
        return eliminations.all { it.digits == expected[it.index] }
    }
}
