package com.paper.sudoku.championship

import com.paper.sudoku.domain.championship.ContestCountdown
import com.paper.sudoku.domain.championship.ContestDraft
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ContestDraftTest {
    @Test fun immutableCluesAndManualEditsNeverRevealCorrectness() {
        val original = ContestDraft("1" + "0".repeat(80))
        assertThrows(IllegalArgumentException::class.java) { original.edit(0, 0) }
        assertThrows(IllegalArgumentException::class.java) { ContestDraft(original.clues, "0".repeat(81)) }
        val changed = original.edit(1, 1)
        assertEquals('0', original.grid[1])
        assertEquals('1', changed.grid[1])
        assertTrue(changed.cells().none { it.hinted || it.locked || it.isError || it.notes.isNotEmpty() })
        assertEquals(original.grid, changed.edit(1, 0).grid)
    }

    @Test fun backgroundElapsedTimeAndFreshServerSampleAfterRestart() {
        val start = Instant.parse("2026-12-19T02:30:00Z")
        val deadline = start.plusSeconds(600)
        val countdown = ContestCountdown(start, deadline, 80000)
        assertEquals(600000, countdown.remainingMs(80000))
        assertEquals(72000, countdown.remainingMs(608000))
        assertEquals(0, countdown.remainingMs(1))
        val recovered = ContestCountdown(start.plusSeconds(560), deadline, 200)
        assertEquals(40000, recovered.remainingMs(200))
        assertEquals(0, recovered.remainingMs(40200))
    }
}
