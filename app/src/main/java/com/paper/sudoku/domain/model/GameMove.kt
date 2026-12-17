package com.paper.sudoku.domain.model

/** Reversible player actions. Hints are intentionally not undoable. */
sealed interface GameMove {
    val index: Int?

    /** A single undo step, even when no cell was selected. */
    data class CandidatesAdded(
        override val index: Int?,
        val additions: Map<Int, Set<Int>>
    ) : GameMove

    data class ValuePlaced(
        override val index: Int,
        val value: Int,
        val previousValue: Int,
        val previousNotes: Set<Int>,
        val peerNotesBefore: Map<Int, Set<Int>>,
        val mistakesBefore: Int,
        val scoreBefore: Int,
        val scoreBreakdownBefore: ScoreBreakdown
    ) : GameMove

    data class NotesChanged(
        override val index: Int,
        val previousNotes: Set<Int>
    ) : GameMove

    data class Erased(
        override val index: Int,
        val previousValue: Int,
        val previousNotes: Set<Int>,
        val mistakesBefore: Int,
        val scoreBefore: Int,
        val scoreBreakdownBefore: ScoreBreakdown
    ) : GameMove
}
