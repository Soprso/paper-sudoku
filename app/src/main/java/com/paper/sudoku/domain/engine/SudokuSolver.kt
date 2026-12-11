package com.paper.sudoku.domain.engine

import com.paper.sudoku.domain.model.SudokuBoard

/**
 * Bitmask-backed Sudoku solver with an MRV (minimum remaining values) heuristic.
 *
 * The solution counter stops as soon as [limit] solutions have been found, which
 * keeps uniqueness checks fast.
 */
object SudokuSolver {

    private const val ALL_DIGITS = 0x3FE // bits 1..9

    fun solve(board: SudokuBoard): SudokuBoard? {
        val state = State(board)
        if (!state.initialized) return null
        val solution = IntArray(SudokuBoard.CELL_COUNT)
        val found = state.search(wantCount = 1, limit = 1, capture = solution)
        return if (found == 1) SudokuBoard.fromValues(solution.toList()) else null
    }

    /**
     * Counts solutions up to [limit]. The result is never greater than the limit.
     */
    fun countSolutions(board: SudokuBoard, limit: Int = 2): Int {
        require(limit >= 1)
        val state = State(board)
        if (!state.initialized) return 0
        return state.search(wantCount = limit, limit = limit, capture = null)
    }

    fun hasUniqueSolution(board: SudokuBoard): Boolean =
        countSolutions(board, limit = 2) == 1

    fun isSolvable(board: SudokuBoard): Boolean =
        countSolutions(board, limit = 1) == 1

    private class State(board: SudokuBoard) {
        val values = IntArray(SudokuBoard.CELL_COUNT)
        private val rowMasks = IntArray(9)
        private val colMasks = IntArray(9)
        private val boxMasks = IntArray(9)
        var initialized = true
            private set

        init {
            for (index in 0 until SudokuBoard.CELL_COUNT) {
                val value = board[index]
                values[index] = value
                if (value != 0) {
                    val bit = 1 shl value
                    val row = index / 9
                    val col = index % 9
                    val box = SudokuBoard.boxOf(index)
                    if (rowMasks[row] and bit != 0 ||
                        colMasks[col] and bit != 0 ||
                        boxMasks[box] and bit != 0
                    ) {
                        initialized = false
                        break
                    }
                    rowMasks[row] = rowMasks[row] or bit
                    colMasks[col] = colMasks[col] or bit
                    boxMasks[box] = boxMasks[box] or bit
                }
            }
        }

        fun search(wantCount: Int, limit: Int, capture: IntArray?): Int {
            var bestIndex = -1
            var bestMask = 0
            var bestCount = 10
            for (index in 0 until SudokuBoard.CELL_COUNT) {
                if (values[index] != 0) continue
                val row = index / 9
                val col = index % 9
                val box = SudokuBoard.boxOf(index)
                val mask = ALL_DIGITS and
                    (rowMasks[row] or colMasks[col] or boxMasks[box]).inv()
                val count = Integer.bitCount(mask)
                if (count == 0) return 0
                if (count < bestCount) {
                    bestCount = count
                    bestIndex = index
                    bestMask = mask
                    if (count == 1) break
                }
            }

            if (bestIndex == -1) {
                capture?.let { values.copyInto(it) }
                return 1
            }

            var total = 0
            var mask = bestMask
            val row = bestIndex / 9
            val col = bestIndex % 9
            val box = SudokuBoard.boxOf(bestIndex)
            while (mask != 0) {
                val bit = mask and -mask
                mask = mask xor bit
                val value = Integer.numberOfTrailingZeros(bit)
                place(bestIndex, row, col, box, value, bit)
                total += search(wantCount, limit - total, capture)
                remove(bestIndex, row, col, box, bit)
                if (total >= limit) return total
            }
            return total
        }

        private fun place(index: Int, row: Int, col: Int, box: Int, value: Int, bit: Int) {
            values[index] = value
            rowMasks[row] = rowMasks[row] or bit
            colMasks[col] = colMasks[col] or bit
            boxMasks[box] = boxMasks[box] or bit
        }

        private fun remove(index: Int, row: Int, col: Int, box: Int, bit: Int) {
            values[index] = 0
            rowMasks[row] = rowMasks[row] and bit.inv()
            colMasks[col] = colMasks[col] and bit.inv()
            boxMasks[box] = boxMasks[box] and bit.inv()
        }
    }
}
