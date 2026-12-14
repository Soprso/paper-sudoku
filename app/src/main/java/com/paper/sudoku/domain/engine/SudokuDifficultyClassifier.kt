package com.paper.sudoku.domain.engine

import com.paper.sudoku.domain.hints.EliminationDeduction
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintTechniqueRegistry
import com.paper.sudoku.domain.hints.HintUnit
import com.paper.sudoku.domain.hints.LogicalCandidates
import com.paper.sudoku.domain.hints.SudokuCandidateAnalyzer
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard

/** Rate only completed logical solves. No search or stored solution is needed. */
class SudokuDifficultyClassifier {
    private val strategies = HintTechniqueRegistry.standard()

    fun classify(board: SudokuBoard): Difficulty? {
        val values = board.values.toIntArray()
        val candidates = LogicalCandidates(values)
        var hardest = Difficulty.EASY
        // Each pass fills a cell or removes at least one candidate. No retry cap needed.
        while (!candidates.contradiction) {
            if (values.none { it == 0 }) return hardest
            val single = nextSingle(candidates)
            if (single != null) {
                val (cell, digit) = single
                candidates.place(cell, digit)
                values[cell] = digit
                continue
            }
            // The current values are trusted; empty cells have no answer oracle.
            // Only materialize detector evidence when the inexpensive singles stall.
            val snapshot = values.toList()
            val position = HintBoard(snapshot, snapshot)
            val analyzer = SudokuCandidateAnalyzer(position, emptyMap(), candidates)
            val step = strategies.findHint(position, analyzer, null) as? EliminationDeduction
                ?: return null
            hardest = maxOf(hardest, step.technique.difficulty)
            for (removal in step.eliminations) {
                for (digit in removal.digits) candidates.remove(removal.index, digit)
            }
        }
        return null
    }

    private fun nextSingle(candidates: LogicalCandidates): Pair<Int, Int>? {
        for (cell in 0..80) candidates.naked(cell)?.let { return cell to it }
        for (unit in HintUnit.all()) for (digit in 1..9) {
            candidates.hidden(unit, digit)?.let { return it to digit }
        }
        return null
    }
}
