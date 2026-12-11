package com.paper.sudoku

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.domain.model.SudokuPuzzle

object TestPuzzles {

    const val SOLVED =
        "534678912672195348198342567859761423426853791713924856961537284287419635345286179"

    const val EASY_PUZZLE =
        "530070000600195000098000060800060003400803001700020006060000280000419005000080079"

    val solvedBoard: SudokuBoard get() = SudokuBoard.fromGridString(SOLVED)

    val easyInitial: SudokuBoard get() = SudokuBoard.fromGridString(EASY_PUZZLE)

    val easyPuzzle: SudokuPuzzle
        get() = SudokuPuzzle(
            sourceId = 1,
            initial = easyInitial,
            solution = solvedBoard,
            difficulty = Difficulty.EASY,
            level = 1
        )

    fun emptyRowConflict(): SudokuBoard {
        val values = MutableList(81) { 0 }
        values[0] = 1
        values[1] = 1
        return SudokuBoard.fromValues(values)
    }

    fun emptyColumnConflict(): SudokuBoard {
        val values = MutableList(81) { 0 }
        values[0] = 2
        values[9] = 2
        return SudokuBoard.fromValues(values)
    }

    fun emptyBoxConflict(): SudokuBoard {
        val values = MutableList(81) { 0 }
        values[0] = 3
        values[10] = 3
        return SudokuBoard.fromValues(values)
    }

    /**
     * A structurally legal partial board with no solution:
     * row 0 contains 2..9, so (0,0) may only be 1, but 1 already sits in the same box.
     */
    fun unsolvableBoard(): SudokuBoard {
        val values = MutableList(81) { 0 }
        for (col in 1..8) values[col] = col + 1
        values[10] = 1 // (1,1), inside the top-left box
        return SudokuBoard.fromValues(values)
    }

    fun firstEmptyIndex(board: SudokuBoard): Int =
        (0 until 81).first { board[it] == 0 }
}
