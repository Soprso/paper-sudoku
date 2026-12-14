package com.paper.sudoku.domain.hints

/** Single-board working set. The classifier advances it; hint requests only read it. */
internal class LogicalCandidates(values: IntArray) {
    private val masks = IntArray(81) { 0x3fe }
    private val filled = BooleanArray(81)
    var contradiction = false
        private set

    init {
        for (cell in values.indices) if (values[cell] != 0) place(cell, values[cell])
    }

    fun place(cell: Int, digit: Int) {
        if (digit !in 1..9 || masks[cell] and (1 shl digit) == 0) {
            contradiction = true
            return
        }
        filled[cell] = true
        masks[cell] = 0
        for (peer in peers[cell]) remove(peer, digit)
    }

    fun remove(cell: Int, digit: Int) {
        if (filled[cell]) return
        masks[cell] = masks[cell] and (1 shl digit).inv()
        if (masks[cell] == 0) contradiction = true
    }

    fun digits(cell: Int): Set<Int> = buildSet {
        for (digit in 1..9) if (masks[cell] and (1 shl digit) != 0) add(digit)
    }

    fun naked(cell: Int): Int? = masks[cell].takeIf { Integer.bitCount(it) == 1 }
        ?.let { Integer.numberOfTrailingZeros(it) }

    fun hidden(unit: HintUnit, digit: Int): Int? {
        val bit = 1 shl digit
        var target: Int? = null
        for (cell in unit.cells) {
            if (masks[cell] and bit == 0) continue
            if (target != null) return null
            target = cell
        }
        return target
    }

    companion object {
        private val peers = Array(81) { cell ->
            HintUnit.all().filter { cell in it.cells }.flatMap { it.cells }
                .distinct().filterNot { it == cell }.toIntArray()
        }
    }
}
