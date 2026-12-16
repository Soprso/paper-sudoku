package com.paper.sudoku.domain.hex

import com.paper.sudoku.domain.board.BoardPosition
import com.paper.sudoku.domain.board.BoardPuzzle
import com.paper.sudoku.domain.hex.HexRules.bit
import com.paper.sudoku.domain.hex.HexRules.symbols
import com.paper.sudoku.domain.hex.HexRules.units
import com.paper.sudoku.domain.hints.*
import com.paper.sudoku.domain.model.BoardGeometry.HEX
import com.paper.sudoku.domain.model.Difficulty

/** Both rating and live hints operate on the same candidate masks. No solution
 * is available to the deductions; it is only a final safety check for hints. */
object HexHints {
    private fun cell(i: Int) = cellDisplayName(i, HEX.size)
    private fun name(u: Int) = listOf("Row", "Column", "Box")[u / 16] + " ${u % 16 + 1}"
    private fun label(mask: Int) = symbols(mask).joinToString(", ", transform = HEX::symbol)

    private data class Step(
        val method: HintTechnique,
        val unit: Int,
        val pattern: List<Int>,
        val mask: Int,
        val removals: Map<Int, Int> = emptyMap(),
        val other: Int? = null
    ) {
        val level get() = when (method) {
            HintTechnique.NAKED_SINGLE -> Difficulty.EASY
            HintTechnique.HIDDEN_SINGLE -> Difficulty.MEDIUM
            HintTechnique.HIDDEN_TRIPLE, HintTechnique.NAKED_TRIPLE,
            HintTechnique.HIDDEN_PAIR -> Difficulty.DIABOLICAL
            else -> Difficulty.HARD
        }

        fun hint(options: IntArray): SudokuHint {
            val focus = units[unit].toMutableSet()
            other?.let { focus.addAll(units[it].asList()) }
            val where = pattern.joinToString(", ", transform = ::cell)
            val what = label(mask)
            val clue = "Look at ${name(unit)}."
            if (removals.isEmpty()) {
                val i = pattern.single()
                val naked = method == HintTechnique.NAKED_SINGLE
                if (naked) focus.addAll(HEX.peers[i])
                return SudokuHint.Placement(method, i, mask.countTrailingZeroBits() + 1,
                    symbols(options[i]), emptyList(), focus, presentation = HintPresentation(
                        clue, if (naked) "Find a cell with one option." else "Find a symbol with only one home.",
                        if (naked) "After checking the row, column, 4×4 box and earlier eliminations, $where has only $what left."
                        else "In ${name(unit)}, only $where still allows $what. All other spaces exclude it.",
                        "Placed $what in $where."
                    ), boardSize = 16)
            }
            val why = when {
                other != null -> "In ${name(unit)}, $what is confined to $where. These cells all lie in ${name(other)}, so remove $what elsewhere in ${name(other)}."
                method == HintTechnique.HIDDEN_PAIR || method == HintTechnique.HIDDEN_TRIPLE ->
                    "In ${name(unit)}, only $where can contain $what. Those symbols need all of these cells, so remove their other candidates."
                else -> "$where can hold only $what. These cells reserve those symbols, so remove them elsewhere in ${name(unit)}."
            }
            return SudokuHint.Elimination(method,
                removals.map { (i, bits) -> CellElimination(i, symbols(bits), 16) },
                (pattern + removals.keys).associateWith { symbols(options[it]) },
                emptyList(), focus, pattern.toSet(),
                HintPresentation(clue, "${method.displayName}: compare $what in the marked cells.", why,
                    removals.entries.joinToString("; ") { (i, bits) -> "Remove ${label(bits)} from ${cell(i)}" }),
                targetLabel = where, patternDigits = symbols(mask), boardSize = 16)
        }
    }

    private fun next(options: IntArray, preferred: Int? = null): Step? {
        val i = preferred?.takeIf { options[it].countOneBits() == 1 }
            ?: options.indices.firstOrNull { options[it].countOneBits() == 1 }
        if (i != null) return Step(HintTechnique.NAKED_SINGLE, HEX.row(i), listOf(i), options[i])
        val order = if (preferred == null) units.indices.toList() else units.indices.sortedBy { preferred !in units[it] }
        for (u in order) {
            var seen = 0
            var twice = 0
            for (j in units[u]) {
                twice = twice or (seen and options[j])
                seen = seen or options[j]
            }
            val single = (seen xor twice).takeLowestOneBit()
            if (single != 0) return Step(HintTechnique.HIDDEN_SINGLE, u,
                listOf(units[u].first { options[it] and single != 0 }), single)
        }
        return locked(options, order) ?: subsets(options, order, 2, false)
            ?: subsets(options, order, 2, true) ?: subsets(options, order, 3, false)
            ?: subsets(options, order, 3, true)
    }

    private fun locked(options: IntArray, order: List<Int>): Step? {
        for (u in order) for (d in HEX.digits) {
            val mask = bit(d)
            val pattern = units[u].filter { options[it] and mask != 0 }
            if (pattern.size < 2) continue
            val first = pattern.first()
            val other = when {
                u < 32 && pattern.all { HEX.box(it) == HEX.box(first) } -> 32 + HEX.box(first)
                u >= 32 && pattern.all { HEX.row(it) == HEX.row(first) } -> HEX.row(first)
                u >= 32 && pattern.all { HEX.col(it) == HEX.col(first) } -> 16 + HEX.col(first)
                else -> continue
            }
            val removals = units[other].filter { it !in pattern && options[it] and mask != 0 }
                .associateWith { mask }
            if (removals.isNotEmpty()) return Step(HintTechnique.BOX_LINE_REDUCTION, u, pattern, mask, removals, other)
        }
        return null
    }

    // Naked: choose n cells whose union has n symbols. Hidden: transpose
    // the relation and choose n symbols whose union has n positions.
    private fun subsets(options: IntArray, order: List<Int>, n: Int, hidden: Boolean): Step? {
        for (u in order) {
            val cells = units[u]
            val sets = IntArray(16)
            for (p in cells.indices) {
                val mask = options[cells[p]]
                if (!hidden) sets[p] = mask
                else for (d in 0..15) if (mask and (1 shl d) != 0) sets[d] = sets[d] or (1 shl p)
            }
            fun choose(start: Int, left: Int, chosen: Int, union: Int): Step? {
                if (left > 0) {
                    for (k in start..16 - left) {
                        val combined = union or sets[k]
                        if (sets[k].countOneBits() < 2 || combined.countOneBits() > n) continue
                        choose(k + 1, left - 1, chosen or (1 shl k), combined)?.let { return it }
                    }
                    return null
                }
                if (union.countOneBits() != n) return null
                val digits = if (hidden) chosen else union
                val positions = if (hidden) union else chosen
                val pattern = cells.indices.filter { positions and (1 shl it) != 0 }.map { cells[it] }
                val removals = mutableMapOf<Int, Int>()
                for (i in cells) if ((i in pattern) == hidden) {
                    val removed = options[i] and (if (hidden) digits.inv() else digits)
                    if (removed != 0) removals[i] = removed
                }
                if (removals.isEmpty()) return null
                val technique = when {
                    hidden && n == 2 -> HintTechnique.HIDDEN_PAIR
                    hidden -> HintTechnique.HIDDEN_TRIPLE
                    n == 2 -> HintTechnique.NAKED_PAIR
                    else -> HintTechnique.NAKED_TRIPLE
                }
                return Step(technique, u, pattern, digits, removals)
            }
            choose(0, n, 0, 0)?.let { return it }
        }
        return null
    }

    /** Null means unsolved; never label a stall as a high difficulty. */
    internal fun rate(grid: List<Int>): Difficulty? {
        val options = HexRules.masks(grid)
        var left = grid.count { it == 0 }
        var hardest = Difficulty.EASY
        while (left > 0) {
            val step = next(options) ?: return null
            hardest = maxOf(hardest, step.level)
            if (step.removals.isEmpty()) {
                val i = step.pattern.single()
                options[i] = 0
                left--
                for (peer in HexRules.peers[i]) options[peer] = options[peer] and step.mask.inv()
            } else for ((i, mask) in step.removals) options[i] = options[i] and mask.inv()
        }
        return hardest
    }

    fun evaluate(puzzle: BoardPuzzle): Difficulty {
        require(puzzle.geometry == HEX)
        return checkNotNull(rate(puzzle.clues))
    }

    fun find(position: BoardPosition, solution: List<Int>): HintResult {
        val grid = position.grid
        if (!HexRules.complete(solution) || grid.size != 256 || HexRules.conflicts(grid).isNotEmpty() ||
            position.removed.any { (i, ds) -> i !in HEX.indices || solution[i] in ds || ds.any { it !in HEX.digits } }
        ) return HintResult.Unavailable(HintUnavailableReason.CONFLICTING_ENTRIES,
            "Check for repeats in each row, column and 4×4 box.")
        grid.indices.firstOrNull { grid[it] != 0 && grid[it] != solution[it] }?.let {
            return HintResult.Unavailable(HintUnavailableReason.INCORRECT_ENTRY, "Erase the incorrect entry at ${cell(it)}.")
        }
        if (grid == solution) return HintResult.Unavailable(HintUnavailableReason.BOARD_COMPLETED, "This page is complete.")
        val options = HexRules.masks(grid)
        for ((i, ds) in position.removed) for (d in ds) options[i] = options[i] and bit(d).inv()
        val hint = next(options, position.preferred?.takeIf { it in HEX.indices })?.hint(options)
        val verified = when (hint) {
            is SudokuHint.Placement -> solution[hint.targetIndex] == hint.answer
            is SudokuHint.Elimination -> hint.eliminations.all { solution[it.index] !in it.digits }
            null -> false
        }
        return if (verified && hint != null) HintResult.HintAvailable(hint)
        else HintResult.Unavailable(HintUnavailableReason.NO_DEDUCTION, "No verified step is available.")
    }
}
