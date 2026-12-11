package com.paper.sudoku.domain.engine

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard

/**
 * Classifies a puzzle by the hardest logical technique required to solve it.
 *
 * The classifier deliberately returns null when its implemented technique set is
 * not sufficient. A puzzle is never labelled easier than the logic it demands.
 */
class SudokuDifficultyClassifier {

    enum class Technique(val rank: Int) {
        NAKED_SINGLE(0),
        HIDDEN_SINGLE(0),
        NAKED_PAIR(1),
        HIDDEN_PAIR(1),
        NAKED_TRIPLE(2),
        POINTING_PAIR(2),
        BOX_LINE_REDUCTION(2),
        X_WING(3),
        SWORDFISH(3)
    }

    fun classify(board: SudokuBoard): Difficulty? {
        val state = LogicalState(board) ?: return null
        var highestRank = 0
        var steps = 0
        while (true) {
            if (++steps > 3_000) return null
            if (state.contradiction) return null
            if (state.isSolved()) return difficultyForRank(highestRank)

            val technique = state.applySingles()
                ?: state.applyNakedPair()
                ?: state.applyHiddenPair()
                ?: state.applyNakedTriple()
                ?: state.applyPointingPair()
                ?: state.applyBoxLineReduction()
                ?: state.applyXWing()
                ?: state.applySwordfish()

            if (technique == null) return null
            highestRank = maxOf(highestRank, technique.rank)
        }
    }

    private fun difficultyForRank(rank: Int): Difficulty = when {
        rank <= 0 -> Difficulty.EASY
        rank == 1 -> Difficulty.MEDIUM
        rank == 2 -> Difficulty.HARD
        else -> Difficulty.DIABOLICAL
    }

    private class LogicalState(board: SudokuBoard) {
        private val values = IntArray(81) { board[it] }
        private val candidates = IntArray(81)
        var contradiction = false
            private set

        private val rowMasks = IntArray(9)
        private val colMasks = IntArray(9)
        private val boxMasks = IntArray(9)
        private val units: List<IntArray> = buildList {
            for (row in 0..8) add(IntArray(9) { row * 9 + it })
            for (col in 0..8) add(IntArray(9) { it * 9 + col })
            for (box in 0..8) {
                val startRow = (box / 3) * 3
                val startCol = (box % 3) * 3
                add(IntArray(9) {
                    val r = startRow + it / 3
                    val c = startCol + it % 3
                    r * 9 + c
                })
            }
        }

        init {
            var valid = true
            for (index in 0 until 81) {
                val value = values[index]
                if (value != 0) {
                    val bit = 1 shl value
                    val row = index / 9
                    val col = index % 9
                    val box = boxOf(index)
                    if (rowMasks[row] and bit != 0 ||
                        colMasks[col] and bit != 0 ||
                        boxMasks[box] and bit != 0
                    ) {
                        valid = false
                        break
                    }
                    rowMasks[row] = rowMasks[row] or bit
                    colMasks[col] = colMasks[col] or bit
                    boxMasks[box] = boxMasks[box] or bit
                }
            }
            if (!valid) {
                contradiction = true
            } else {
                for (index in 0 until 81) {
                    if (values[index] != 0) continue
                    val row = index / 9
                    val col = index % 9
                    val box = boxOf(index)
                    val mask = ALL and (rowMasks[row] or colMasks[col] or boxMasks[box]).inv()
                    if (mask == 0) {
                        contradiction = true
                        break
                    }
                    candidates[index] = mask
                }
            }
        }

        fun isSolved(): Boolean = values.none { it == 0 }

        fun applySingles(): Technique? {
            var applied = false
            while (!contradiction) {
                val naked = (0 until 81).firstOrNull {
                    values[it] == 0 && Integer.bitCount(candidates[it]) == 1
                }
                if (naked != null) {
                    place(naked, candidates[naked])
                    applied = true
                    continue
                }
                val hidden = findHiddenSingle()
                if (hidden != null) {
                    place(hidden.first, hidden.second)
                    applied = true
                    continue
                }
                break
            }
            return if (applied) Technique.NAKED_SINGLE else null
        }

        private fun findHiddenSingle(): Pair<Int, Int>? {
            for (unit in units) {
                for (digit in 1..9) {
                    val bit = 1 shl digit
                    var position = -1
                    var count = 0
                    for (index in unit) {
                        if (values[index] == 0 && candidates[index] and bit != 0) {
                            position = index
                            count++
                            if (count > 1) break
                        }
                    }
                    if (count == 1) return position to bit
                }
            }
            return null
        }

        fun applyNakedPair(): Technique? {
            for (unit in units) {
                val pairs = HashMap<Int, MutableList<Int>>()
                for (index in unit) {
                    if (values[index] != 0) continue
                    val mask = candidates[index]
                    if (Integer.bitCount(mask) == 2) {
                        pairs.getOrPut(mask) { mutableListOf() }.add(index)
                    }
                }
                for ((mask, cells) in pairs) {
                    if (cells.size != 2) continue
                    var changed = false
                    for (index in unit) {
                        if (values[index] != 0 || index in cells) continue
                        changed = eliminate(index, mask) || changed
                    }
                    if (changed) return Technique.NAKED_PAIR
                }
            }
            return null
        }

        fun applyHiddenPair(): Technique? {
            for (unit in units) {
                val positionsByDigit = HashMap<Int, List<Int>>()
                for (digit in 1..9) {
                    positionsByDigit[digit] = positionsInUnit(unit, digit)
                }
                for (d1 in 1..8) {
                    val p1 = positionsByDigit.getValue(d1)
                    if (p1.size != 2) continue
                    for (d2 in d1 + 1..9) {
                        val p2 = positionsByDigit.getValue(d2)
                        if (p2.size != 2 || p1.toSet() != p2.toSet()) continue
                        val mask = (1 shl d1) or (1 shl d2)
                        var changed = false
                        for (index in p1) {
                            val removed = candidates[index] and mask.inv()
                            if (removed != 0) {
                                changed = eliminate(index, removed) || changed
                            }
                        }
                        if (changed) return Technique.HIDDEN_PAIR
                    }
                }
            }
            return null
        }

        fun applyNakedTriple(): Technique? {
            for (unit in units) {
                val cells = unit.filter { values[it] == 0 }
                if (cells.size < 3) continue
                for (a in 0 until cells.size - 2) {
                    for (b in a + 1 until cells.size - 1) {
                        for (c in b + 1 until cells.size) {
                            val i1 = cells[a]
                            val i2 = cells[b]
                            val i3 = cells[c]
                            val union = candidates[i1] or candidates[i2] or candidates[i3]
                            if (Integer.bitCount(union) != 3) continue
                            if (Integer.bitCount(candidates[i1]) > 3 ||
                                Integer.bitCount(candidates[i2]) > 3 ||
                                Integer.bitCount(candidates[i3]) > 3
                            ) continue
                            val triple = setOf(i1, i2, i3)
                            var changed = false
                            for (index in unit) {
                                if (values[index] != 0 || index in triple) continue
                                changed = eliminate(index, union) || changed
                            }
                            if (changed) return Technique.NAKED_TRIPLE
                        }
                    }
                }
            }
            return null
        }

        fun applyPointingPair(): Technique? {
            for (box in 0..8) {
                val boxUnit = unitAt(18 + box)
                for (digit in 1..9) {
                    val positions = positionsInUnit(boxUnit, digit)
                    if (positions.size < 2) continue
                    val rows = positions.map { it / 9 }.toSet()
                    val cols = positions.map { it % 9 }.toSet()
                    if (rows.size == 1) {
                        val row = rows.first()
                        var changed = false
                        for (col in 0..8) {
                            val index = row * 9 + col
                            if (boxOf(index) == box || values[index] != 0) continue
                            changed = eliminate(index, 1 shl digit) || changed
                        }
                        if (changed) return Technique.POINTING_PAIR
                    }
                    if (cols.size == 1) {
                        val col = cols.first()
                        var changed = false
                        for (row in 0..8) {
                            val index = row * 9 + col
                            if (boxOf(index) == box || values[index] != 0) continue
                            changed = eliminate(index, 1 shl digit) || changed
                        }
                        if (changed) return Technique.POINTING_PAIR
                    }
                }
            }
            return null
        }

        fun applyBoxLineReduction(): Technique? {
            for (unitIndex in 0..17) {
                val unit = unitAt(unitIndex)
                for (digit in 1..9) {
                    val positions = positionsInUnit(unit, digit)
                    if (positions.size < 2) continue
                    val boxes = positions.map { boxOf(it) }.toSet()
                    if (boxes.size != 1) continue
                    val box = boxes.first()
                    var changed = false
                    for (index in SudokuBoard.boxIndices(box)) {
                        if (index in positions || values[index] != 0) continue
                        if (unitIndex < 9 && index / 9 != unitIndex) {
                            changed = eliminate(index, 1 shl digit) || changed
                        } else if (unitIndex in 9..17 && index % 9 != unitIndex - 9) {
                            changed = eliminate(index, 1 shl digit) || changed
                        }
                    }
                    if (changed) return Technique.BOX_LINE_REDUCTION
                }
            }
            return null
        }

        fun applyXWing(): Technique? {
            // Row-based X-Wing.
            for (digit in 1..9) {
                val bit = 1 shl digit
                val rowPositions = Array(9) { row ->
                    (0..8).filter { col ->
                        val index = row * 9 + col
                        values[index] == 0 && candidates[index] and bit != 0
                    }
                }
                for (r1 in 0..8) {
                    val cols1 = rowPositions[r1]
                    if (cols1.size != 2) continue
                    for (r2 in r1 + 1..8) {
                        if (rowPositions[r2] != cols1) continue
                        var changed = false
                        for (row in 0..8) {
                            if (row == r1 || row == r2) continue
                            for (col in cols1) {
                                val index = row * 9 + col
                                if (values[index] != 0) continue
                                changed = eliminate(index, bit) || changed
                            }
                        }
                        if (changed) return Technique.X_WING
                    }
                }
            }

            // Column-based X-Wing.
            for (digit in 1..9) {
                val bit = 1 shl digit
                val colPositions = Array(9) { col ->
                    (0..8).filter { row ->
                        val index = row * 9 + col
                        values[index] == 0 && candidates[index] and bit != 0
                    }
                }
                for (c1 in 0..8) {
                    val rows1 = colPositions[c1]
                    if (rows1.size != 2) continue
                    for (c2 in c1 + 1..8) {
                        if (colPositions[c2] != rows1) continue
                        var changed = false
                        for (col in 0..8) {
                            if (col == c1 || col == c2) continue
                            for (row in rows1) {
                                val index = row * 9 + col
                                if (values[index] != 0) continue
                                changed = eliminate(index, bit) || changed
                            }
                        }
                        if (changed) return Technique.X_WING
                    }
                }
            }
            return null
        }

        fun applySwordfish(): Technique? {
            // Row-based Swordfish.
            for (digit in 1..9) {
                val bit = 1 shl digit
                val rowPositions = Array(9) { row ->
                    (0..8).filter { col ->
                        val index = row * 9 + col
                        values[index] == 0 && candidates[index] and bit != 0
                    }
                }
                val eligibleRows = (0..8).filter {
                    rowPositions[it].size in 2..3
                }
                for (a in 0 until eligibleRows.size - 2) {
                    for (b in a + 1 until eligibleRows.size - 1) {
                        for (c in b + 1 until eligibleRows.size) {
                            val rows = intArrayOf(eligibleRows[a], eligibleRows[b], eligibleRows[c])
                            val cols = rows.flatMap { rowPositions[it] }.toSet()
                            if (cols.size != 3) continue
                            var changed = false
                            for (row in 0..8) {
                                if (row in rows) continue
                                for (col in cols) {
                                    val index = row * 9 + col
                                    if (values[index] != 0) continue
                                    changed = eliminate(index, bit) || changed
                                }
                            }
                            if (changed) return Technique.SWORDFISH
                        }
                    }
                }
            }

            // Column-based Swordfish.
            for (digit in 1..9) {
                val bit = 1 shl digit
                val colPositions = Array(9) { col ->
                    (0..8).filter { row ->
                        val index = row * 9 + col
                        values[index] == 0 && candidates[index] and bit != 0
                    }
                }
                val eligibleCols = (0..8).filter {
                    colPositions[it].size in 2..3
                }
                for (a in 0 until eligibleCols.size - 2) {
                    for (b in a + 1 until eligibleCols.size - 1) {
                        for (c in b + 1 until eligibleCols.size) {
                            val cols = intArrayOf(eligibleCols[a], eligibleCols[b], eligibleCols[c])
                            val rows = cols.flatMap { colPositions[it] }.toSet()
                            if (rows.size != 3) continue
                            var changed = false
                            for (col in 0..8) {
                                if (col in cols) continue
                                for (row in rows) {
                                    val index = row * 9 + col
                                    if (values[index] != 0) continue
                                    changed = eliminate(index, bit) || changed
                                }
                            }
                            if (changed) return Technique.SWORDFISH
                        }
                    }
                }
            }
            return null
        }

        private fun place(index: Int, mask: Int) {
            val digit = Integer.numberOfTrailingZeros(mask)
            if (digit !in 1..9) {
                contradiction = true
                return
            }
            values[index] = digit
            candidates[index] = 0
            val bit = 1 shl digit
            val row = index / 9
            val col = index % 9
            val box = boxOf(index)
            rowMasks[row] = rowMasks[row] or bit
            colMasks[col] = colMasks[col] or bit
            boxMasks[box] = boxMasks[box] or bit
            for (peer in SudokuBoard.peers(index)) {
                if (values[peer] == 0 && candidates[peer] and bit != 0) {
                    candidates[peer] = candidates[peer] and bit.inv()
                    if (candidates[peer] == 0) contradiction = true
                }
            }
        }

        private fun eliminate(index: Int, mask: Int): Boolean {
            if (values[index] != 0) return false
            val updated = candidates[index] and mask.inv()
            if (updated == candidates[index]) return false
            candidates[index] = updated
            if (updated == 0) contradiction = true
            return true
        }

        private fun positionsInUnit(unit: IntArray, digit: Int): List<Int> {
            val bit = 1 shl digit
            return unit.filter { values[it] == 0 && candidates[it] and bit != 0 }
        }

        private fun unitAt(index: Int): IntArray = units[index]

        private fun boxOf(index: Int): Int = (index / 27) * 3 + (index % 9) / 3

        companion object {
            private const val ALL = 0x3FE
        }
    }
}
