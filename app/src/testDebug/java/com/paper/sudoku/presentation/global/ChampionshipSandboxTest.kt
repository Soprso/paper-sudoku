package com.paper.sudoku.presentation.global

import com.paper.sudoku.championship.PuzzleStatus
import com.paper.sudoku.domain.championship.ChampionshipStatus
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.ContestDraft
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class ChampionshipSandboxTest {
    private var elapsed = 0L
    private val week = ChampionshipWeek(LocalDate.parse("2026-12-19"))
    private fun create() = ChampionshipSandbox(week, { elapsed }, Random(617)::nextLong)

    @Test fun disposableSubmissionChecksExerciseRealValidation() {
        runSubmissionScenarios(week)
    }

    @Test fun lostReplyAndUndeliveredRequestRecoverAcrossClientRecreation() {
        val event = create()
        event.beginRegistration()
        event.register("Asia/Kolkata")
        event.open()
        for ((slot, mode) in listOf(Round.EASY_1 to Delivery.AFTER, Round.EASY_2 to Delivery.BEFORE)) {
            val clues = event.start(slot, 0).clues
            val model = ChampionshipPanelModel()
            model.event = event
            model.round = slot
            model.drafts[slot] = ContestDraft(clues)
            model.confirm(slot)
            assertNull(model.pending)
            assertEquals(slot, model.round)
            val answer = SudokuSolver.solve(SudokuBoard.fromGridString(clues))!!.toGridString()
            val blank = clues.indexOf('0')
            val full = ContestDraft(clues, answer)
            val correct = mode == Delivery.AFTER
            model.drafts[slot] = if (correct) full else full.edit(blank, answer[blank].digitToInt() % 9 + 1)
            model.delivery = mode
            model.confirm(slot)
            val request = model.pending!!
            model.confirm(slot)
            model.input(slot, blank, 0, false)
            assertEquals(request.grid, model.drafts.getValue(slot).grid)
            assertEquals(correct, event.recover(slot) != null)
            elapsed += 1000
            val reopened = ChampionshipPanelModel()
            reopened.reopen(event, slot, request)
            reopened.reconcile()
            assertEquals(correct, reopened.result!!.correct)
            assertEquals(request.id, event.attempt!!.rounds.getValue(slot).solve!!.requestId)
            val again = ChampionshipPanelModel()
            again.reopen(event, slot)
            assertEquals(reopened.result, again.result)
            assertThrows(IllegalArgumentException::class.java) { event.start(slot, 0) }
        }
        assertEquals(3000, event.total)
        event.start(Round.HARD, 0)
        event.close()
        event.validate()
        assertTrue(event.publish().results.isEmpty())
    }

    @Test fun sharedKeypadUsesOnlyManualContestEditsAndRoundLocalUndo() {
        val model = ChampionshipPanelModel()
        val round = Round.EASY_1
        val original = ContestDraft("1".repeat(8) + "0".repeat(73))
        model.drafts[round] = original
        model.drafts[Round.HARD] = original
        model.input(round, null, 2, false)
        model.input(round, 0, 2, false)
        assertFalse(model.keypadState(round, 0, false).canUndo)
        model.input(round, 8, 3, true)
        assertEquals(setOf(3), model.keypadState(round, 8, true).cells[8].notes)
        model.input(round, 8, 1, false)
        val state = model.keypadState(round, 8, false)
        assertEquals(1, state.highlightedNumber)
        assertEquals(setOf(1), state.completedNumbers)
        assertTrue(state.cells[8].notes.isEmpty())
        assertTrue(state.cells.none { it.hinted || it.isError || it.locked })
        model.input(round, 8, 0, true)
        assertEquals(original.grid, model.drafts.getValue(round).grid)
        assertNull(model.undoInput(Round.HARD))
        assertEquals(8, model.undoInput(round))
        assertEquals('1', model.drafts.getValue(round).grid[8])
        model.undoInput(round)
        assertEquals(setOf(3), model.keypadState(round, 8, true).cells[8].notes)
        model.reset()
        assertNull(model.undoInput(round))
    }

    @Test fun acceleratedExpiryUsesRealDeadlinesAndNeverRewardsIncompleteGrids() {
        val sandbox = create()
        sandbox.beginRegistration()
        sandbox.open()
        assertThrows(IllegalArgumentException::class.java) { sandbox.start(Round.HARD, 30) }
        sandbox.register("Asia/Kolkata")
        val playing = sandbox.start(Round.HARD, 30)
        assertEquals(week.opens.plusSeconds(1500), playing.deadline)
        elapsed = 29999
        assertEquals(PuzzleStatus.IN_PROGRESS, sandbox.attempt!!.status(Round.HARD, sandbox.now))
        elapsed++
        assertEquals(PuzzleStatus.EXPIRED, sandbox.attempt!!.status(Round.HARD, sandbox.now))
        assertThrows(IllegalArgumentException::class.java) { sandbox.start(Round.HARD, 60) }
        sandbox.start(Round.MEDIUM, 60)
        sandbox.expire(Round.MEDIUM)
        assertEquals(PuzzleStatus.EXPIRED, sandbox.attempt!!.status(Round.MEDIUM, sandbox.now))
        sandbox.close()
        assertThrows(IllegalStateException::class.java) { sandbox.publish() }
        sandbox.validate()
        assertNull(sandbox.published)
        assertTrue(sandbox.publish().results.isEmpty())
    }

    @Test fun settlementAndResetAreConfinedToOneSandbox() {
        val event = create()
        val other = create()
        assertNotEquals(event.paper.eventId, other.paper.eventId)
        assertTrue(event.paper.eventId.startsWith("test-"))
        assertNotEquals(week.id, event.paper.eventId)
        event.beginRegistration()
        event.register("Europe/London")
        event.open()
        for (slot in Round.entries) {
            val clues = event.start(slot, 0).clues
            assertThrows(IllegalArgumentException::class.java) { event.submit(slot, clues) }
            event.submit(slot, SudokuSolver.solve(SudokuBoard.fromGridString(clues))!!.toGridString())
        }
        assertEquals(20000, event.total)
        assertNull(event.published)
        event.close()
        event.validate()
        val result = event.publish()
        assertEquals(ChampionshipStatus.PUBLISHED, event.status)
        assertEquals(result, event.publish())
        val credit = result.results.single().reward!!
        assertEquals("sandbox-player", credit.uid)
        assertEquals(event.paper.eventId, credit.eventId)
        assertEquals(10000, credit.points)
        val model = ChampionshipPanelModel()
        model.event = event
        model.history[result.eventId] = "test"
        model.drafts[Round.EASY_1] = ContestDraft("0".repeat(81))
        other.beginRegistration()
        other.register("Europe/London")
        model.reset()
        assertNull(model.event)
        assertTrue(model.history.isEmpty() && model.drafts.isEmpty())
        assertNotNull(other.registration)
        assertNull(other.published)
    }
}
