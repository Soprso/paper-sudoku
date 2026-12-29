package paper.server

import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.championship.displayedLifetime
import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class PersistenceTest {
    private val easy = Round.EASY_1
    private fun reject(code: String, block: () -> Unit) {
        assertEquals(code, assertThrows(Rejected::class.java) { block() }.code)
    }

    @Test fun capacityIsAtomicAndExistingParticipantKeepsAccessAfterSellout() = with(Fixture()) {
        db.docs[event(id)] = db.docs.getValue(event(id)).let {
            it.copy(data = it.data + ("capacity" to 1L))
        }
        clock.time = week.opens

        register("alice")
        assertEquals(1L, events.status(id, clock.time)["reservedSeats"])
        assertEquals(0L, events.status(id, clock.time)["remainingSeats"])
        assertEquals(true, events.status(id, clock.time)["soldOut"])
        assertEquals("ALREADY_ENTERED", player("alice").eligibility("Asia/Kolkata")["reason"])
        assertNotNull(player("alice").me())
        reject("FULL") { register("bob") }
        assertEquals(1, db.read(event(id))!!.data.roster().size)
    }

    @Test fun concurrentRegistrationStopsAtCapacityAndDuplicateKeepsOneSeat() = with(Fixture()) {
        db.docs[event(id)] = db.docs.getValue(event(id)).let {
            it.copy(data = it.data + ("capacity" to 2L))
        }
        (0 until 8).forEach { db.join("entrant$it") }
        clock.time = week.opens
        val executor = Executors.newFixedThreadPool(8)
        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
        val results = try {
            executor.invokeAll((0 until 8).map { index -> Callable {
                runCatching {
                    player("entrant$index").register("Asia/Kolkata", paper.version)
                    true
                }.onFailure {
                    errors += it.stackTrace.take(5).joinToString(" <- ") {
                        "${it.className.substringAfterLast('.')}:${it.lineNumber}"
                    }
                }.getOrDefault(false)
            } }).map { it.get() }
        } finally {
            executor.shutdownNow()
        }
        assertEquals("errors=$errors", 2, results.count { it })
        assertEquals(2, db.read(event(id))!!.data.roster().size)
        assertEquals(true, events.status(id, clock.time)["soldOut"])
        val winner = db.read(event(id))!!.data.roster().first()
        reject("ALREADY_ENTERED") {
            player(winner).register("Asia/Kolkata", paper.version)
        }
        assertNotNull(player(winner).me())
    }

    @Test fun voidSurvivesReconciliationAndCannotBeUsedToUndoPublication() = with(Fixture()) {
        clock.time = week.opens
        finish("alice")
        events.voidUnpublished(id, "outage-001")
        restart().voidUnpublished(id, "outage-001")
        clock.time = week.resultsAt
        restart().reconcile()
        assertEquals("VOID", events.status(id, clock.time)["status"])
        assertTrue(db.list("championships", pending = false).isEmpty())
        assertNull(db.read(creditsPath("alice")))
        assertNotNull(db.read("${event(id)}/attempts/alice"))
        reject("EVENT_VOID") { player().me() }
    }

    @Test fun frozenEntryAndRecreatedMembershipCannotStartOrReenter() = with(Fixture()) {
        clock.time = week.opens.plusSeconds(3600)
        val entry = register()
        assertEquals(week.closeIn(ZoneId.of("Asia/Kolkata")), entry.instant("closes"))
        reject("ALREADY_ENTERED") { player().register("America/New_York", paper.version) }
        assertEquals("Asia/Kolkata", restart().participation(id, "alice", clock.time).me().text("zone"))
        db.docs[member("alice")] = db.docs.getValue(member("alice")).copy(generation = "new")
        reject("ENTRY_INACTIVE") { player().start(easy) }
        reject("ALREADY_ENTERED") { register() }
        register("bob")
        player("bob").withdraw()
        reject("ENTRY_INACTIVE") { player("bob").start(easy) }
        reject("ALREADY_ENTERED") { register("bob") }
    }

    @Test fun draftAndTimerSurviveRestartExpiryAndContestClosure() = with(Fixture()) {
        val close = week.closeIn(ZoneId.of("Asia/Kolkata"))
        clock.time = close.minusSeconds(20)
        register()
        val start = player().start(easy)
        assertEquals(close, start.instant("deadline"))
        player().save(easy, start.text("clues"), 0, "0".repeat(729))
        reject("STALE_DRAFT") { player().save(easy, start.text("clues"), 0, "0".repeat(729)) }
        clock.time = close.minusSeconds(10)
        val restored = restart().participation(id, "alice", clock.time)
        assertEquals(start, restored.start(easy))
        assertTrue(restored.me().toString().contains("revision=1"))
        clock.time = close
        reject("CLOSED") { register("bob") }
        reject("ATTEMPT_REJECTED") { player().submit(easy, answer(easy), KEY) }
        reject("NOT_PLAYING") { player().save(easy, start.text("clues"), 1, "0".repeat(729)) }
    }

    @Test fun retryAcrossExpiryUsesTheOriginalArrivalAndReplaysExactlyOnce() = with(Fixture()) {
        register()
        clock.time = week.opens
        player().start(easy)
        val grid = answer(easy)
        clock.time = week.opens.plusSeconds(528)
        db.conflict = { clock.time = week.opens.plusSeconds(601) }
        val receipt = player().submit(easy, grid, KEY)
        assertEquals(1680L, receipt["totalCents"])
        assertEquals(72L, receipt["remainingSeconds"])
        val afterLoss = restart().participation(id, "alice", clock.time)
        assertEquals(receipt, afterLoss.receipt(easy))
        assertEquals(receipt, afterLoss.submit(easy, grid, KEY))
        reject("ATTEMPT_REJECTED") { afterLoss.submit(easy, grid, KEY + "x") }
        reject("ATTEMPT_REJECTED") { afterLoss.start(easy) }
        reject("NOT_FOUND") { player("bob").receipt(easy) }
    }

    @Test fun malformedSubmissionsDoNotLockButIncorrectFullGridIsFinal() = with(Fixture()) {
        register()
        clock.time = week.opens
        val clues = player().start(easy).text("clues")
        val answer = answer(easy)
        fun change(i: Int) = answer.replaceRange(i, i + 1, if (answer[i] == '1') "2" else "1")
        reject("INVALID_GRID") { player().submit(easy, clues, KEY) }
        reject("ATTEMPT_REJECTED") { player().submit(easy, change(clues.indexOfFirst { it != '0' }), KEY) }
        val wrong = player().submit(easy, change(clues.indexOf('0')), KEY)
        assertEquals(0L, wrong["totalCents"])
        assertEquals(false, wrong["correct"])
        assertEquals(wrong, restart().participation(id, "alice", clock.time).receipt(easy))
        reject("ATTEMPT_REJECTED") { player().submit(easy, answer, KEY) }
        reject("ATTEMPT_REJECTED") { player().start(easy) }
        player().start(Round.MEDIUM)
        clock.time = week.resultsAt
        restart().reconcile()
        assertNull(db.read(creditsPath("alice")))
        assertEquals(0L, events.history.results(id, "alice", clock.time, true, 0)["count"])
    }

    @Test fun concurrentRequestsCommitOneTerminalReceipt() = with(Fixture()) {
        register()
        clock.time = week.opens
        player().start(easy)
        val grid = answer(easy)
        val executor = Executors.newFixedThreadPool(4)
        try {
            val results = executor.invokeAll((1..8).map { n -> Callable {
                try { player().submit(easy, grid, KEY + n); true } catch (_: Rejected) { false }
            } })
            assertEquals(1, results.count { it.get() })
        } finally { executor.shutdownNow() }
    }

    @Test fun sealedTiesPayOnlyThreeAndDuplicateSettlementReturnsOriginalCredits() = with(Fixture()) {
        db.join("carol")
        db.join("dave")
        clock.time = week.opens
        val participants = listOf("alice", "bob", "carol", "dave")
        participants.forEach { finish(it) }
        val expected = participants.sortedBy {
            db.read("${event(id)}/registrations/$it").required().text("binding")
        }
        clock.time = week.resultsAt
        restart().reconcile()
        val before = db.docs.toMap()
        val repeated = Publication(db, events.membership, paper, clock.time.plusSeconds(3600)).publish()
        assertEquals(before, db.docs)
        assertEquals(expected.take(3), repeated.map { it.uid })
        assertEquals(listOf(10000, 5000, 2500), repeated.map { it.points })
        expected.forEachIndexed { index, uid ->
            val medal = db.read("users/$uid/championshipMedals/$id")
            if (index < 3) {
                assertEquals(index + 1, medal!!.data.int("place"))
                assertEquals(repeated[index].points, db.read(creditsPath(uid)).required().int("total"))
            } else {
                assertNull(medal)
                assertNull(db.read(creditsPath(uid)))
            }
        }
    }

    @Test fun stagingRemainsPrivateAndMondayRechecksWithdrawalAndCommitsAtomically() = with(Fixture()) {
        clock.time = week.opens
        finish("alice")
        finish("bob")
        clock.time = paper.validationAt
        restart().reconcile()
        assertTrue(db.read("${event(id)}/private/validation") != null)
        reject("NOT_PUBLISHED") { events.history.results(id, "alice", clock.time, false, 0) }
        assertNull(db.read(creditsPath("alice")))
        player("alice").withdraw()
        clock.time = week.resultsAt.plusSeconds(1800)
        db.denyCreate = "users/bob/championshipMedals/$id"
        restart().reconcile()
        assertNull(db.read(creditsPath("bob")))
        assertNull(db.read("${event(id)}/private/settlement"))
        db.denyCreate = null
        db.atomic { it.set(summaryPath("bob"), record("battle" to 450L, "total" to 450L)) }
        db.conflict = {}
        restart().reconcile()
        restart().reconcile()
        assertNull(db.read(creditsPath("alice")))
        assertEquals(10000L, db.read(creditsPath("bob")).required()["total"])
        assertThrows(IllegalStateException::class.java) { events.voidUnpublished(id, "too-late") }
        assertEquals(10450L, db.read(summaryPath("bob")).required()["total"])
        assertEquals(450L, db.read(summaryPath("bob")).required()["battle"])
        assertEquals(1234L, db.read("users/bob/meta/statistics")!!.data["totalScore"])
        val publicId = db.read(member("bob"))!!.data.text("id")
        assertEquals(11684L, db.read("globalPlayers/$publicId")!!.data["score"])
        assertEquals(1L, db.read("globalMedals/$publicId/events/$id")!!.data["place"])
        assertEquals(1, (events.history.awards("bob", null, true)["items"] as List<*>).size)
        assertEquals(1L, events.history.results(id, "bob", clock.time, false, 0)["count"])
        db.docs.remove(member("bob"))
        assertTrue(events.history.results(id, "alice", clock.time, false, 0).toString().contains("Withdrawn"))
    }

    @Test fun repeatedVictoriesHaveSeparateReceiptsAndNoMedalPoints() = with(Fixture()) {
        clock.time = week.opens
        finish("alice")
        clock.time = week.resultsAt
        restart().reconcile()
        val next = week.saturday.plusWeeks(1).toString()
        val nextPaper = checkNotNull(events.read(next))
        clock.time = nextPaper.week.opens
        val nextPlayer = events.participation(next, "alice", clock.time)
        nextPlayer.register("Asia/Kolkata", nextPaper.version)
        Round.entries.forEach {
            val clues = nextPlayer.start(it).text("clues")
            val grid = com.paper.sudoku.domain.model.SudokuBoard.fromGridString(clues)
            nextPlayer.submit(it, com.paper.sudoku.domain.engine.SudokuSolver.solve(grid)!!.toGridString(), KEY)
        }
        clock.time = nextPaper.week.resultsAt
        restart().reconcile()
        assertEquals(20000L, events.history.awards("alice", null, false)["total"])
        assertEquals(2, (events.history.awards("alice", null, true)["items"] as List<*>).size)
        assertEquals(listOf(next, id), db.list("championships", pending = false))
        assertEquals(21234, displayedLifetime(1234, 20000))
        assertEquals(Int.MAX_VALUE, displayedLifetime(Int.MAX_VALUE.toLong(), 10000))
    }
}
