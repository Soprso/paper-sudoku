package com.paper.sudoku.domain.board

import com.paper.sudoku.domain.hex.HexRules
import com.paper.sudoku.domain.mini.MiniRules
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.BoardGeometry.MINI

/** Immutable, independently verified puzzle for the numbered-board modes. */
data class BoardPuzzle(val clues: List<Int>, val solution: List<Int>, val geometry: BoardGeometry = MINI) {
    init {
        require(geometry == MINI || geometry == BoardGeometry.HEX)
        require(if (geometry == MINI) MiniRules.complete(solution) else HexRules.complete(solution))
        require(clues.size == solution.size && clues.any { it == 0 })
        require(clues.indices.all { clues[it] == 0 || clues[it] == solution[it] })
        require((if (geometry == MINI) MiniRules.countSolutions(clues) else HexRules.countSolutions(clues)) == 1)
    }

    val key = geometry.encode(clues)
}
