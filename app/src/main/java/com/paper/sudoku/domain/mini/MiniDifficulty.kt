package com.paper.sudoku.domain.mini

import com.paper.sudoku.domain.hints.HintTechnique
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.model.Difficulty

/** Solve from the givens with no selection or notes. The engine exhausts
 * simpler placements before considering each stronger deduction. */
object MiniDifficulty {
    fun evaluate(puzzle: MiniPuzzle): Difficulty {
        var position = MiniPosition(puzzle.clues)
        var hardest = Difficulty.EASY
        while (0 in position.grid) {
            val step = checkNotNull(MiniHints.deduce(position))
            val level = when (step.technique) {
                HintTechnique.LAST_REMAINING_CELL, HintTechnique.NAKED_SINGLE -> Difficulty.EASY
                HintTechnique.HIDDEN_SINGLE -> Difficulty.MEDIUM
                HintTechnique.MINI_BAND_TRANSFER, HintTechnique.POINTING_PAIR,
                HintTechnique.NAKED_PAIR -> Difficulty.HARD
                HintTechnique.MINI_CONTRADICTION -> Difficulty.DIABOLICAL
                else -> error("Unrated Mini technique: ${step.technique}")
            }
            hardest = maxOf(hardest, level)
            position = when (step) {
                is SudokuHint.Placement -> {
                    check(step.answer == puzzle.solution[step.targetIndex])
                    position.copy(grid = position.grid.toMutableList().apply { this[step.targetIndex] = step.answer })
                }
                is SudokuHint.Elimination -> {
                    val removed = position.removed.toMutableMap()
                    for ((i, digits) in step.eliminations) {
                        check(puzzle.solution[i] !in digits)
                        removed[i] = removed[i].orEmpty() + digits
                    }
                    position.copy(removed = removed)
                }
            }
        }
        return hardest
    }
}
