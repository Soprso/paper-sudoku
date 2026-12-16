package com.paper.sudoku.domain.model

data class GeneratedPuzzle(
    val initial: SudokuBoard,
    val solution: SudokuBoard,
    val difficulty: Difficulty,
    val classifiedDifficulty: Difficulty?
)
