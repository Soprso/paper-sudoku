package com.paper.sudoku.domain.mini

import com.paper.sudoku.domain.hints.CellElimination
import com.paper.sudoku.domain.hints.HintPosition
import com.paper.sudoku.domain.hints.HintPresentation
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.HintUnavailableReason
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.candidateLabel
import com.paper.sudoku.domain.model.BoardGeometry.MINI

data class MiniPosition(
    val grid: List<Int>,
    val removed: Map<Int, Set<Int>> = emptyMap(),
    val preferred: Int? = null
) : HintPosition

object MiniHints {
    private fun name(i: Int) = "Row ${MINI.row(i) + 1}, Column ${MINI.col(i) + 1}"
    private fun title(unit: Int) = listOf("Row", "Column", "Box")[unit / MINI.size] +
        " ${unit % MINI.size + 1}"

    fun find(position: MiniPosition, solution: List<Int>): HintResult {
        val grid = position.grid
        if (!MiniRules.complete(solution) || grid.size != solution.size ||
            MiniRules.conflicts(grid).isNotEmpty() || position.removed.any { (i, digits) ->
                i !in MINI.indices || solution[i] in digits || digits.any { it !in MINI.digits }
            }) return HintResult.Unavailable(HintUnavailableReason.CONFLICTING_ENTRIES,
            "Check for repeats in each row, column and 2×3 box before continuing.")
        grid.indices.firstOrNull { grid[it] != 0 && grid[it] != solution[it] }?.let {
            return HintResult.Unavailable(HintUnavailableReason.INCORRECT_ENTRY,
                "Check ${name(it)}. Erase the incorrect entry before asking again.")
        }
        if (grid == solution) return HintResult.Unavailable(HintUnavailableReason.BOARD_COMPLETED,
            "This page is complete.")
        val hint = deduce(position)
        val verified = when (hint) {
            is SudokuHint.Placement -> hint.answer == solution[hint.targetIndex]
            is SudokuHint.Elimination -> hint.eliminations.all { solution[it.index] !in it.digits }
            null -> false
        }
        return if (verified && hint != null) HintResult.HintAvailable(hint)
        else HintResult.Unavailable(HintUnavailableReason.NO_DEDUCTION, "I can't verify a logical step.")
    }

    // No access to the stored solution here or in the trial search.
    internal fun deduce(position: MiniPosition): SudokuHint? {
        val grid = position.grid
        val preferred = position.preferred
        val options = grid.indices.map { MiniRules.candidates(grid, it) - position.removed[it].orEmpty() }
        val empty = grid.indices.filter { grid[it] == 0 }.sortedBy { it != preferred }
        val units = MINI.units.indices.sortedBy { preferred !in MINI.units[it] }
        fun place(method: HintTechnique, i: Int, d: Int, unit: Int, why: String) =
            SudokuHint.Placement(
                method, i, d, options[i], emptyList(), MINI.units[unit].toSet(),
                presentation = HintPresentation(
                    "Take a closer look at ${title(unit)}.",
                    "${method.displayName}: " + when (method) {
                        HintTechnique.LAST_REMAINING_CELL -> "Find the one missing digit."
                        HintTechnique.NAKED_SINGLE -> "Look for a cell with only one option."
                        else -> "Look for a digit with only one possible home."
                    },
                    why, "I've placed $d in ${name(i)}."
                ), boardSize = MINI.size
            )
        for (u in units) {
            val unit = MINI.units[u]
            val i = unit.singleOrNull { grid[it] == 0 } ?: continue
            val d = options[i].singleOrNull() ?: continue
            val used = unit.map { grid[it] }.filter { it > 0 }.sorted()
            return place(HintTechnique.LAST_REMAINING_CELL, i, d, u,
                "${title(u)} contains ${used.joinToString()}. Which of 1–6 is missing?")
        }
        for (i in empty) {
            val d = options[i].singleOrNull() ?: continue
            val blocked = MINI.peers[i].map { grid[it] }.filter { it > 0 }.distinct().sorted()
            val prior = position.removed[i].orEmpty() - blocked.toSet()
            return place(HintTechnique.NAKED_SINGLE, i, d, MINI.row(i),
                "The row, column and 2×3 box rule out ${blocked.joinToString()}. " +
                    (if (prior.isEmpty()) "" else "Earlier steps removed ${prior.joinToString()}. ") +
                    "Only one option remains.")
        }
        for (u in units) for (d in MINI.digits) {
            val unit = MINI.units[u]
            val i = unit.singleOrNull { d in options[it] } ?: continue
            val reasons = unit.filter { grid[it] == 0 && it != i }.map { other ->
                MINI.peers[other].firstOrNull { grid[it] == d }?.let { name(it) } ?: "earlier eliminations"
            }.distinct()
            return place(HintTechnique.HIDDEN_SINGLE, i, d, u,
                "Only ${name(i)} can hold $d in ${title(u)}. The other spaces are blocked by " +
                    reasons.joinToString(" and ") + ".")
        }
        fun eliminate(
            method: HintTechnique, focus: List<Int>, pattern: Set<Int>, digits: Set<Int>,
            targets: List<Int>, clue: String, why: String
        ): SudokuHint.Elimination? {
            val removals = targets.mapNotNull { i ->
                (options[i] intersect digits).takeIf { it.isNotEmpty() }?.let { CellElimination(i, it) }
            }
            if (removals.isEmpty()) return null
            val answer = removals.joinToString("; ") { "Remove ${candidateLabel(it.digits)} from ${name(it.index)}" }
            return SudokuHint.Elimination(
                method, removals, (pattern + removals.map { it.index }).associateWith { options[it] },
                emptyList(), focus.toSet(), pattern,
                HintPresentation(clue, "${method.displayName}: examine ${candidateLabel(digits)} in the highlighted cells.",
                    why, "$answer."),
                targetLabel = pattern.joinToString(" · ") { name(it) }, patternDigits = digits,
                boardSize = MINI.size
            )
        }
        for ((b, box) in MINI.boxes.withIndex()) for (d in MINI.digits) {
            val pattern = box.filter { d in options[it] }.toSet()
            if (pattern.size < 2) continue
            val r = MINI.row(pattern.first())
            val c = MINI.col(pattern.first())
            if (pattern.all { MINI.row(it) == r }) {
                eliminate(HintTechnique.MINI_BAND_TRANSFER, box + MINI.rows[r], pattern, setOf(d),
                    MINI.rows[r] - box.toSet(), "Compare the two boxes in this band.",
                    "In Box ${b + 1}, $d can only go in Row ${r + 1}. Each row needs one $d, " +
                        "so the other box must put its $d in the opposite row.")?.let { return it }
            }
            if (pattern.all { MINI.col(it) == c }) {
                eliminate(HintTechnique.POINTING_PAIR, box + MINI.columns[c], pattern, setOf(d),
                    MINI.columns[c] - box.toSet(), "Look down the highlighted column.",
                    "Both places for $d in Box ${b + 1} are in Column ${c + 1}. " +
                        "That column cannot contain another $d outside the box.")?.let { return it }
            }
        }
        for (u in units) {
            val unit = MINI.units[u]
            for (i in unit) {
                val pair = options[i]
                if (pair.size != 2) continue
                val pattern = unit.filter { options[it] == pair }.toSet()
                if (pattern.size != 2) continue
                eliminate(HintTechnique.NAKED_PAIR, unit, pattern, pair, unit - pattern,
                    "Compare the two-option cells in ${title(u)}.",
                    "These two cells can only hold ${pair.joinToString(" or ")}. They reserve both " +
                        "numbers, so no other cell in ${title(u)} can use either.")?.let { return it }
            }
        }
        for (i in empty.sortedBy { options[it].size }) for (d in options[i]) {
            val proof = contradiction(grid, i, d)
            if (proof != null) {
                return eliminate(HintTechnique.MINI_CONTRADICTION, MINI.rows[MINI.row(i)], setOf(i),
                    setOf(d), listOf(i), "Try following an option through the highlighted row.",
                    proof)
            }
        }
        return null
    }

    internal fun contradiction(grid: List<Int>, i: Int, d: Int): String? {
        if (d !in MiniRules.candidates(grid, i)) return null
        val trial = grid.toMutableList().apply { this[i] = d }
        if (MiniRules.countSolutions(trial) != 0) return null
        val trace = StringBuilder("Suppose ${name(i)} contains $d. ")
        while (true) {
            val options = grid.indices.filter { trial[it] == 0 }.associateWith { MiniRules.candidates(trial, it) }
            val next = options.minByOrNull { it.value.size } ?: return null
            if (next.value.isEmpty()) return "$trace${name(next.key)} has no legal digit. So $d is impossible here."
            if (next.value.size > 1) {
                return "$trace${name(next.key)} must be one of ${next.value.joinToString()}. " +
                    "Every continuation of each option leaves a cell without a legal digit. " +
                    "The original $d cannot work."
            }
            trial[next.key] = next.value.single()
            trace.append("${name(next.key)} must be ${next.value.single()}. ")
        }
    }
}
