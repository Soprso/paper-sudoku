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

    /**
     * A Pointing Pair needs exactly two candidate positions for a digit within
     * a box, both confined to the same row or same column. Eliminations must
     * target that digit in other cells of that row/column outside the box.
     *
     * [boxUnit] is the source 3×3 box. [lineUnit] is the row or column where
     * eliminations occur. [digit] is the pointing digit. [patternIndices] are
     * the two cells in the box. [eliminations] are the cells outside the box
     * in [lineUnit] where [digit] is removed.
     */
    fun verifyPointingPair(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        boxUnit: HintUnit,
        lineUnit: HintUnit,
        digit: Int,
        patternIndices: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (!isValidDigit(digit)) return false
        if (boxUnit.type != HintUnitType.BOX) return false
        if (lineUnit.type != HintUnitType.ROW && lineUnit.type != HintUnitType.COLUMN) return false
        if (patternIndices.size != 2) return false
        if (!boxUnit.cells.toSet().containsAll(patternIndices)) return false
        if (analyzer.positions(boxUnit, digit).toSet() != patternIndices) return false
        if (!patternIndices.all { !board.isFilled(it) }) return false
        if (!patternIndices.all { digit in analyzer.candidates(it) }) return false

        // Both pattern cells must be in the same row or same column
        val rows = patternIndices.map { it / 9 }.toSet()
        val cols = patternIndices.map { it % 9 }.toSet()
        val sameRow = rows.size == 1
        val sameCol = cols.size == 1
        if (!sameRow && !sameCol) return false

        // Verify lineUnit matches the confined line
        if (sameRow && (lineUnit.type != HintUnitType.ROW || lineUnit.index != rows.single())) return false
        if (sameCol && (lineUnit.type != HintUnitType.COLUMN || lineUnit.index != cols.single())) return false

        // Expected eliminations: digit in lineUnit cells outside the box
        val boxCells = boxUnit.cells.toSet()
        val expected = buildMap {
            for (cell in analyzer.unitEmptyCells(lineUnit)) {
                if (cell in boxCells) continue
                if (digit in analyzer.candidates(cell)) put(cell, setOf(digit))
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
     * A Pointing Triple needs exactly three candidate positions for a digit
     * within a box, all confined to the same row or same column. Eliminations
     * must target that digit in other cells of that line outside the box.
     */
    fun verifyPointingTriple(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        boxUnit: HintUnit,
        lineUnit: HintUnit,
        digit: Int,
        patternIndices: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (!isValidDigit(digit)) return false
        if (boxUnit.type != HintUnitType.BOX) return false
        if (lineUnit.type != HintUnitType.ROW && lineUnit.type != HintUnitType.COLUMN) return false
        if (patternIndices.size != 3) return false
        if (!boxUnit.cells.toSet().containsAll(patternIndices)) return false
        if (!verifyPatternCells(board, patternIndices)) return false
        if (analyzer.positions(boxUnit, digit).toSet() != patternIndices) return false
        if (!patternIndices.all { digit in analyzer.candidates(it) }) return false

        val rows = patternIndices.map { it / 9 }.toSet()
        val cols = patternIndices.map { it % 9 }.toSet()
        val sameRow = rows.size == 1
        val sameCol = cols.size == 1
        if (!sameRow && !sameCol) return false
        if (sameRow && (lineUnit.type != HintUnitType.ROW || lineUnit.index != rows.single())) {
            return false
        }
        if (sameCol && (lineUnit.type != HintUnitType.COLUMN || lineUnit.index != cols.single())) {
            return false
        }

        val boxCells = boxUnit.cells.toSet()
        val expected = buildMap {
            for (cell in analyzer.unitEmptyCells(lineUnit)) {
                if (cell in boxCells) continue
                if (digit in analyzer.candidates(cell)) put(cell, setOf(digit))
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
     * Box-Line Reduction (Claiming) needs all candidate positions of a digit in
     * a row or column to sit inside one 3×3 box. Eliminations must target that
     * digit in the rest of the box, outside the source line.
     */
    fun verifyBoxLineReduction(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        lineUnit: HintUnit,
        boxUnit: HintUnit,
        digit: Int,
        patternIndices: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (!isValidDigit(digit)) return false
        if (lineUnit.type != HintUnitType.ROW && lineUnit.type != HintUnitType.COLUMN) return false
        if (boxUnit.type != HintUnitType.BOX) return false
        if (patternIndices.size !in 2..3) return false
        if (!lineUnit.cells.toSet().containsAll(patternIndices)) return false
        if (!verifyPatternCells(board, patternIndices)) return false
        if (analyzer.positions(lineUnit, digit).toSet() != patternIndices) return false
        if (!patternIndices.all { HintUnit.boxOf(it) == boxUnit.index }) return false

        val lineCells = lineUnit.cells.toSet()
        val expected = buildMap {
            for (cell in analyzer.unitEmptyCells(boxUnit)) {
                if (cell in lineCells) continue
                if (digit in analyzer.candidates(cell)) put(cell, setOf(digit))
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
     * A Naked Triple needs three unit cells with two or three candidates each
     * whose combined candidates are exactly three digits. Eliminations must
     * remove those digits from every other empty cell of the unit that still
     * has them.
     */
    fun verifyNakedTriple(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit,
        patternIndices: Set<Int>,
        tripleDigits: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (tripleDigits.size != 3) return false
        if (patternIndices.size != 3) return false
        if (!unit.cells.toSet().containsAll(patternIndices)) return false
        if (!verifyPatternCells(board, patternIndices)) return false

        val patternCandidates = patternIndices.map { analyzer.candidates(it) }
        if (patternCandidates.any { it.size !in 2..3 }) return false
        if (patternCandidates.any { !tripleDigits.containsAll(it) }) return false
        if (patternCandidates.flatten().toSet() != tripleDigits) return false
        // A pair of identical cells is better explained as a Naked Pair.
        if (hasIdenticalCandidatePair(patternCandidates)) return false

        val expected = buildMap {
            for (cell in analyzer.unitEmptyCells(unit)) {
                if (cell in patternIndices) continue
                val removable = analyzer.candidates(cell) intersect tripleDigits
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
     * A Hidden Triple needs three digits whose combined candidate positions in
     * a unit are exactly three cells. Eliminations must remove every candidate
     * outside those three digits from exactly those cells.
     */
    fun verifyHiddenTriple(
        board: HintBoard,
        analyzer: SudokuCandidateAnalyzer,
        unit: HintUnit,
        patternIndices: Set<Int>,
        tripleDigits: Set<Int>,
        eliminations: List<CellElimination>
    ): Boolean {
        if (tripleDigits.size != 3) return false
        if (patternIndices.size != 3) return false
        if (!unit.cells.toSet().containsAll(patternIndices)) return false
        if (!verifyPatternCells(board, patternIndices)) return false

        val positions = tripleDigits.associateWith { analyzer.positions(unit, it).toSet() }
        if (positions.values.any { it.size !in 2..3 }) return false
        if (positions.values.flatten().toSet() != patternIndices) return false
        // Two digits sharing exactly two cells is better explained as a Hidden Pair.
        if (hasHiddenPairSubset(positions.values.toList())) return false

        val expected = buildMap {
            for (cell in patternIndices) {
                val extras = analyzer.candidates(cell) - tripleDigits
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

    private fun hasIdenticalCandidatePair(candidates: List<Set<Int>>): Boolean =
        candidates.indices.any { first ->
            (first + 1 until candidates.size).any { second ->
                candidates[first].size == 2 && candidates[first] == candidates[second]
            }
        }

    private fun hasHiddenPairSubset(positionSets: List<Set<Int>>): Boolean =
        positionSets.indices.any { first ->
            (first + 1 until positionSets.size).any { second ->
                positionSets[first] == positionSets[second] && positionSets[first].size == 2
            }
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
