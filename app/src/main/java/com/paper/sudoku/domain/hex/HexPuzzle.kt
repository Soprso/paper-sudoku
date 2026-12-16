package com.paper.sudoku.domain.hex

import com.paper.sudoku.domain.board.BoardPuzzle
import com.paper.sudoku.domain.model.BoardGeometry.HEX
import kotlin.random.Random

/** Values 1..16 occupy bits 0..15. Zero is only the empty-cell sentinel. */
object HexRules {
    internal const val ALL = 0xffff
    internal fun bit(value: Int) = 1 shl (value - 1)
    internal fun symbols(mask: Int) = HEX.digits.filterTo(linkedSetOf()) { mask and bit(it) != 0 }
    internal val units = HEX.units.map { it.toIntArray() }
    internal val peers = HEX.peers.map { it.toIntArray() }

    fun conflicts(grid: List<Int>) = HEX.indices.filterTo(mutableSetOf()) { i ->
        grid[i] != 0 && peers[i].any { grid[it] == grid[i] }
    }

    fun complete(grid: List<Int>) = grid.size == 256 && grid.all { it in HEX.digits } &&
        conflicts(grid).isEmpty()

    fun candidates(grid: List<Int>, cell: Int): Set<Int> {
        require(grid.size == 256 && grid.all { it in 0..16 } && cell in HEX.indices)
        if (grid[cell] != 0) return emptySet()
        var mask = ALL
        for (i in peers[cell]) if (grid[i] != 0) mask = mask and bit(grid[i]).inv()
        return symbols(mask)
    }

    internal fun masks(grid: List<Int>): IntArray {
        val used = IntArray(48)
        for (i in HEX.indices) if (grid[i] != 0) {
            val bit = bit(grid[i])
            val r = HEX.row(i)
            val c = 16 + HEX.col(i)
            val b = 32 + HEX.box(i)
            used[r] = used[r] or bit
            used[c] = used[c] or bit
            used[b] = used[b] or bit
        }
        return IntArray(256) { i ->
            if (grid[i] != 0) 0 else ALL xor
                (used[HEX.row(i)] or used[16 + HEX.col(i)] or used[32 + HEX.box(i)])
        }
    }

    /** A bounded search never claims uniqueness on exhaustion. */
    internal class SearchLimit : IllegalStateException("16×16 verification budget exceeded")

    fun countSolutions(grid: List<Int>) = search(grid, null)

    fun solveUnique(grid: List<Int>): List<Int>? {
        var solution: List<Int>? = null
        val count = search(grid) { solution = it }
        return solution.takeIf { count == 1 }
    }

    private fun search(grid: List<Int>, onSolution: ((List<Int>) -> Unit)?): Int {
        if (grid.size != 256 || grid.any { it !in 0..16 } || conflicts(grid).isNotEmpty()) return 0
        val values = grid.toMutableList()
        var remaining = 250_000
        fun search(): Int {
            if (--remaining < 0) throw SearchLimit()
            val options = masks(values)
            var cell = -1
            var count = 17
            for (i in HEX.indices) if (values[i] == 0) {
                val n = options[i].countOneBits()
                if (n == 0) return 0
                if (n < count) {
                    count = n
                    cell = i
                }
            }
            if (cell < 0) {
                onSolution?.invoke(values.toList())
                return 1
            }
            // Propagate unit singles before branching on the tightest cell.
            if (count > 1) for (unit in units) {
                var seen = 0
                var twice = 0
                var placed = 0
                for (i in unit) {
                    if (values[i] != 0) placed = placed or bit(values[i])
                    twice = twice or (seen and options[i])
                    seen = seen or options[i]
                }
                if (placed or seen != ALL) return 0
                val forced = (seen xor twice).takeLowestOneBit()
                if (forced != 0) {
                    cell = unit.first { options[it] and forced != 0 }
                    options[cell] = forced
                    break
                }
            }
            var choices = options[cell]
            var found = 0
            while (choices != 0 && found < 2) {
                values[cell] = choices.countTrailingZeroBits() + 1
                found += search()
                values[cell] = 0
                choices = choices and (choices - 1)
            }
            return minOf(found, 2)
        }
        return search()
    }
}

class HexGenerator(private val random: Random = Random.Default) {
    private fun solution(): List<Int> {
        fun order() = (0..15).chunked(4).shuffled(random).flatMap { it.shuffled(random) }
        val rows = order()
        val columns = order()
        val alphabet = HEX.digits.shuffled(random)
        val transpose = random.nextBoolean()
        return HEX.indices.map {
            val r = rows[if (transpose) HEX.col(it) else HEX.row(it)]
            val c = columns[if (transpose) HEX.row(it) else HEX.col(it)]
            alphabet[(4 * r + r / 4 + c) % 16]
        }
    }

    fun generate(history: Set<String> = emptySet()): BoardPuzzle {
        repeat(8) {
            val solution = solution()
            val grid = solution.toMutableList()
            val order = HEX.indices.shuffled(random)
            // A complete deduction path proves uniqueness. Check batches first;
            // on a stall restore the batch and try individual removals.
            val target = listOf(102, 138, 166, 178).random(random)
            var holes = 0
            for (batch in order.chunked(12)) {
                val cells = batch.take(target - holes)
                for (i in cells) grid[i] = 0
                if (HexHints.rate(grid) != null) holes += cells.size
                else {
                    for (i in cells) grid[i] = solution[i]
                    for (i in cells) {
                        grid[i] = 0
                        if (HexHints.rate(grid) != null) holes++ else grid[i] = solution[i]
                    }
                }
                if (holes == target) break
            }
            if (HEX.encode(grid) !in history) {
                try {
                    return BoardPuzzle(grid.toList(), solution, HEX)
                } catch (_: HexRules.SearchLimit) {
                    // Discard this candidate rather than trust an unfinished proof.
                }
            }
        }
        error("Could not prepare a fresh 16×16 puzzle.")
    }
}
