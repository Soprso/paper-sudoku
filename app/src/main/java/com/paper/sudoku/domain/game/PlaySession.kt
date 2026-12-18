package com.paper.sudoku.domain.game

import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuCell

/** Only the operations shared by the gameplay controls. Storage stays mode-specific. */
interface PlaySession {
    var mistakeLimit: Int
    var autoRemoveConflictingNotes: Boolean
    val selectedIndex: Int?
    val canUndo: Boolean
    val currentStatus: GameStatus
    val currentScore: Int
    fun selectCell(index: Int?)
    fun togglePencilNote(digit: Int): MoveOutcome
    fun enterValue(digit: Int): MoveOutcome
    fun eraseSelected(): MoveOutcome
    fun fastPencil(): MoveOutcome
    fun undo(): MoveOutcome
    fun useHint(hint: SudokuHint.Placement): MoveOutcome
    fun conflictIndices(): Set<Int>
    fun incorrectIndices(): Set<Int>
    fun isNumberComplete(digit: Int): Boolean
    fun snapshot(): PlaySnapshot
}

interface PlaySnapshot {
    val grid: List<Int>
    val mistakes: Int
    val hintsUsed: Int
    val status: GameStatus
    fun cell(index: Int): SudokuCell
}

/** Legal marks come from visible peers, including mistakes, never the solution or Hint eliminations. */
internal fun PlaySnapshot.missingCandidates(geometry: com.paper.sudoku.domain.model.BoardGeometry) = buildMap {
    if (status != GameStatus.IN_PROGRESS) return@buildMap
    for (i in geometry.indices) {
        if (grid[i] != 0) continue
        val cell = cell(i)
        if (!cell.isEditable) continue
        val additions = geometry.missingMarks(grid, i, cell.notes)
        if (additions.isNotEmpty()) put(i, additions)
    }
}
