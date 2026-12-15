package com.paper.sudoku.domain.mini

import com.paper.sudoku.domain.model.BoardGeometry.MINI
import kotlin.random.Random

object MiniRules {
    fun conflicts(grid: List<Int>) = MINI.indices.filterTo(mutableSetOf()) { i ->
        grid[i] != 0 && MINI.peers[i].any { grid[it] == grid[i] }
    }

    fun complete(grid: List<Int>) = grid.size == MINI.indices.count() &&
        grid.all { it in MINI.digits } && conflicts(grid).isEmpty()

    fun candidates(grid: List<Int>, i: Int): Set<Int> =
        if (grid[i] != 0) emptySet() else MINI.digits.toSet() - MINI.peers[i].map { grid[it] }.toSet()

    fun countSolutions(grid: List<Int>): Int = search(grid, null).first

    internal fun solution(random: Random) = search(List(MINI.indices.count()) { 0 }, random).second!!

    // Minimum remaining values, reversible row/column/box masks. Randomized
    // construction stops at one leaf; verification stops at the second.
    private fun search(grid: List<Int>, random: Random?): Pair<Int, List<Int>?> {
        if (grid.size != MINI.indices.count() || grid.any { it !in 0..MINI.size } ||
            conflicts(grid).isNotEmpty()) return 0 to null
        val values = grid.toIntArray()
        val rows = IntArray(MINI.size)
        val cols = IntArray(MINI.size)
        val boxes = IntArray(MINI.size)
        fun toggle(i: Int, bit: Int) {
            val r = MINI.row(i)
            val c = MINI.col(i)
            val b = MINI.box(i)
            rows[r] = rows[r] xor bit
            cols[c] = cols[c] xor bit
            boxes[b] = boxes[b] xor bit
        }
        for (i in values.indices) if (values[i] != 0) toggle(i, 1 shl values[i])
        var count = 0
        var first: List<Int>? = null
        val all = (1 shl (MINI.size + 1)) - 2
        fun visit() {
            var cell = -1
            var choices = all
            for (i in values.indices) {
                if (values[i] != 0) continue
                val used = rows[MINI.row(i)] or cols[MINI.col(i)] or boxes[MINI.box(i)]
                val mask = all and used.inv()
                if (mask == 0) return
                if (cell < 0 || mask.countOneBits() < choices.countOneBits()) {
                    choices = mask
                    cell = i
                }
            }
            if (cell < 0) {
                count++
                if (random != null) first = values.toList()
                return
            }
            for (digit in random?.let { MINI.digits.shuffled(it) } ?: MINI.digits) {
                val bit = 1 shl digit
                if (choices and bit == 0) continue
                values[cell] = digit
                toggle(cell, bit)
                visit()
                toggle(cell, bit)
                values[cell] = 0
                if (count >= 2 || (random != null && count > 0)) return
            }
        }
        visit()
        return count to first
    }
}

data class MiniPuzzle(val clues: List<Int>, val solution: List<Int>) {
    init {
        require(MiniRules.complete(solution))
        require(clues.size == solution.size && clues.any { it == 0 })
        require(clues.indices.all { clues[it] == 0 || clues[it] == solution[it] })
        require(MiniRules.countSolutions(clues) == 1)
    }

    val key = clues.joinToString("")
}

class MiniGenerator(private val random: Random = Random.Default) {
    fun generate(history: Set<String>): MiniPuzzle {
        // Random clue stripping overwhelmingly produces singles on six symbols.
        // Mix in symmetry variants of verified elimination/forcing positions so
        // those milestones are reachable. Each variant is validated and rated
        // independently, never assigned its source's difficulty.
        if (random.nextInt(4) == 0) {
            repeat(8) {
                val variant = advancedVariant()
                if (variant.key !in history) return variant
            }
        }
        val challenge = random.nextInt(3)
        var best: MiniPuzzle? = null
        var bestCost = -1
        repeat(32) {
            val solution = MiniRules.solution(random)
            val grid = solution.toMutableList()
            val target = when (challenge) {
                0 -> random.nextInt(17, 21)
                1 -> random.nextInt(12, 17)
                else -> 7 // attempt a minimal puzzle
            }
            for (i in grid.indices.shuffled(random)) {
                if (grid.count { it != 0 } <= target) break
                grid[i] = 0
                if (MiniRules.countSolutions(grid) != 1) grid[i] = solution[i]
            }
            if (grid.joinToString("") in history) return@repeat
            val puzzle = MiniPuzzle(grid.toList(), solution)
            val cost = logicalCost(puzzle)
            if (challenge == 0 && cost == 0 || challenge == 1 && cost in 1..3 ||
                challenge == 2 && cost >= 4) return puzzle
            if (best == null || (challenge == 0 && cost < bestCost) ||
                (challenge != 0 && cost > bestCost)) {
                best = puzzle
                bestCost = cost
            }
        }
        return checkNotNull(best) { "Could not find a fresh Mini puzzle. Please retry." }
    }

    private fun advancedVariant(): MiniPuzzle {
        val (clues, solution) = listOf(
            "000506000040050003002100014600060000" to "143526526341451263632154214635365412",
            "000045540300010400400002000600160000" to "631245542361213456456132325614164523",
            "010002002050000500003040000000204030" to "315462642351426513153246531624264135",
            "600300043010000020004005060040002000" to "621354543612156423234165365241412536",
            "004065030100003000610000000006000040" to "124365536124453612612453241536365241",
            "000030060000000300040005100060200410" to "425631361254512346643125134562256413"
        ).random(random)
        fun order(group: Int) = MINI.rows.indices.chunked(group).shuffled(random).flatMap { it.shuffled(random) }
        val rows = order(MINI.boxHeight)
        val cols = order(MINI.boxWidth)
        val digits = listOf(0) + MINI.digits.shuffled(random)
        fun transform(grid: String) = MINI.indices.map {
            digits[grid[rows[MINI.row(it)] * MINI.size + cols[MINI.col(it)]].digitToInt()]
        }
        return MiniPuzzle(transform(clues), transform(solution))
    }

    // Exhaust naked singles before counting hidden singles. A stall means
    // the player needs an elimination or stronger reasoning.
    internal fun logicalCost(puzzle: MiniPuzzle): Int {
        val grid = puzzle.clues.toMutableList()
        var cost = 0
        while (0 in grid) {
            val options = grid.indices.map { MiniRules.candidates(grid, it) }
            val singles = grid.indices.filter { options[it].size == 1 }
            if (singles.isNotEmpty()) {
                singles.forEach { grid[it] = options[it].single() }
                continue
            }
            val forced = MINI.units.firstNotNullOfOrNull { unit ->
                MINI.digits.firstNotNullOfOrNull { d ->
                    unit.singleOrNull { d in options[it] }?.let { it to d }
                }
            } ?: return cost + 10
            grid[forced.first] = forced.second
            cost++
        }
        return cost
    }
}
