package com.paper.sudoku.domain.hints

/**
 * One consistent candidate calculation for the hint engine.
 *
 * Candidates are computed from *trusted* cells only: givens, correct player
 * entries, and hint-filled cells. Incorrect player entries are deliberately
 * ignored as constraints, because a wrong number must not be able to force a
 * "logical" conclusion. Pencil notes are never consulted; they are the player's
 * annotations, not the mathematical candidate set.
 *
 * [temporaryEliminations] carries logical eliminations that earlier hints have
 * already established. They only narrow the candidates used for the next
 * deduction; they are never written to the board or the player's notes. The
 * verified solution digit is always kept as a candidate, so a malformed
 * temporary elimination can never erase the true answer.
 */
class SudokuCandidateAnalyzer internal constructor(
    private val board: HintBoard,
    private val temporaryEliminations: Map<Int, Set<Int>>,
    workingSet: LogicalCandidates?
) {
    constructor(board: HintBoard, temporaryEliminations: Map<Int, Set<Int>> = emptyMap()) :
        this(board, temporaryEliminations, null)

    /** The digit each cell contributes to candidate elimination, or 0. */
    private val trustedValues: IntArray = IntArray(81) { index ->
        if (board.isTrusted(index)) board.values[index] else 0
    }

    private val rowDigits: Array<Set<Int>> = Array(9) { row ->
        buildSet {
            for (col in 0 until 9) {
                val value = trustedValues[row * 9 + col]
                if (value != 0) add(value)
            }
        }
    }

    private val columnDigits: Array<Set<Int>> = Array(9) { column ->
        buildSet {
            for (row in 0 until 9) {
                val value = trustedValues[row * 9 + column]
                if (value != 0) add(value)
            }
        }
    }

    private val boxDigits: Array<Set<Int>> = Array(9) { box ->
        buildSet {
            for (index in HintUnit(HintUnitType.BOX, box).cells) {
                val value = trustedValues[index]
                if (value != 0) add(value)
            }
        }
    }

    /**
     * Candidate sets for every empty cell, built once per analyzer instance.
     *
     * Filled cells are deliberately absent: they can never be elimination or
     * placement targets.
     */
    internal val logical = workingSet ?: LogicalCandidates(trustedValues).apply {
        for (cell in board.emptyIndices) {
            for (digit in eliminatedCandidates(cell)) if (digit in 1..9) remove(cell, digit)
        }
    }

    private val candidateMap: Map<Int, Set<Int>> by lazy {
        board.emptyIndices.associateWith { computeCandidates(it) }
    }

    /** All mathematically valid candidates for an empty cell. */
    fun candidates(index: Int): Set<Int> = candidateMap[index].orEmpty()

    private fun computeCandidates(index: Int): Set<Int> = logical.digits(index)

    /**
     * Temporarily eliminated digits for [index].
     *
     * The verified solution digit is always removed from this set, so even a
     * corrupted temporary state cannot hide the true answer from candidate
     * analysis.
     */
    private fun eliminatedCandidates(index: Int): Set<Int> {
        val eliminated = temporaryEliminations[index].orEmpty()
        if (eliminated.isEmpty()) return emptySet()
        val solutionDigit = board.solution[index]
        return if (solutionDigit in eliminated) eliminated - solutionDigit else eliminated
    }

    /**
     * Cached candidate sets for all empty cells. The map is built once and
     * shared by every technique in a single hint-analysis request.
     */
    fun candidatesMap(): Map<Int, Set<Int>> = candidateMap

    /** Empty cells belonging to [unit], in row-major order. */
    fun unitEmptyCells(unit: HintUnit): List<Int> =
        unit.cells.filter { !board.isFilled(it) }

    /** Empty cells in [unit] where [digit] is still a valid candidate. */
    private val positions = arrayOfNulls<List<Int>>(27 * 9)

    fun positions(unit: HintUnit, digit: Int): List<Int> {
        require(digit in 1..9) { "A candidate digit must be between 1 and 9." }
        val key = (unit.type.ordinal * 9 + unit.index) * 9 + digit - 1
        return positions[key] ?: unit.cells.filter { digit in candidates(it) }.also { positions[key] = it }
    }

    /** Trusted digits already present in a row (a wrong entry is not included). */
    fun rowValues(row: Int): Set<Int> = rowDigits[row]

    fun columnValues(column: Int): Set<Int> = columnDigits[column]

    fun boxValues(box: Int): Set<Int> = boxDigits[box]

    fun unitValues(unit: HintUnit): Set<Int> = when (unit.type) {
        HintUnitType.ROW -> rowDigits[unit.index]
        HintUnitType.COLUMN -> columnDigits[unit.index]
        HintUnitType.BOX -> boxDigits[unit.index]
    }

    /**
     * Why [digit] cannot be placed in [index], expressed as a unit that already
     * contains it. Returns null when the digit is not actually excluded.
     */
    fun exclusionReason(index: Int, digit: Int): HintUnit? {
        if (digit in rowDigits[index / 9]) return HintUnit(HintUnitType.ROW, index / 9)
        if (digit in columnDigits[index % 9]) return HintUnit(HintUnitType.COLUMN, index % 9)
        if (digit in boxDigits[HintUnit.boxOf(index)]) {
            return HintUnit(HintUnitType.BOX, HintUnit.boxOf(index))
        }
        return null
    }
}
