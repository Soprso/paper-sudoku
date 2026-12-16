package com.paper.sudoku.domain.championship

import com.paper.sudoku.domain.model.SudokuCell
import java.time.Duration
import java.time.Instant

/** Untrusted edits only. No solution, PlaySession, auto-candidates or ordinary rewards. */
class ContestDraft(val clues: String, val grid: String = clues) {
    init {
        require(clues.matches(Regex("[0-9]{81}")) && grid.matches(Regex("[0-9]{81}")))
        require(clues.indices.all { clues[it] == '0' || clues[it] == grid[it] })
    }

    fun edit(index: Int, digit: Int): ContestDraft {
        require(index in grid.indices && clues[index] == '0' && digit in 0..9)
        return ContestDraft(clues, grid.replaceRange(index, index + 1, digit.toString()))
    }

    fun cells(): List<SudokuCell> = grid.mapIndexed { index, value ->
        SudokuCell(index / 9, index % 9, value.digitToInt(), given = clues[index] != '0')
    }
}

/** Presentation only. Anchor at request dispatch to avoid adding network delay.
 * Never persist the anchor across reboot; fetch a new server sample on recovery. */
class ContestCountdown(serverNow: Instant, deadline: Instant, private val sentAtElapsedMs: Long) {
    private val budget = Duration.between(serverNow, deadline).toMillis().coerceAtLeast(0)
    fun remainingMs(elapsedRealtimeMs: Long): Long {
        if (elapsedRealtimeMs < sentAtElapsedMs) return 0
        return (budget - (elapsedRealtimeMs - sentAtElapsedMs)).coerceAtLeast(0)
    }
}
