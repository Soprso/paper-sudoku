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
