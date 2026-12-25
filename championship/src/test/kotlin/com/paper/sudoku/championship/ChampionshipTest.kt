package com.paper.sudoku.championship

import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.ChampionshipStatus
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.MedalRecord
import com.paper.sudoku.domain.championship.medalGallery
import com.paper.sudoku.domain.engine.SudokuDifficultyClassifier
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard
import org.junit.Assert.*
import org.junit.Test
import java.time.*
import kotlin.random.Random

private val week = ChampionshipWeek(LocalDate.parse("2026-12-19"))
private fun clock(now: Instant) = Clock.fixed(now, ZoneOffset.UTC)
private class Archive : PaperArchive {
    var stored: Paper? = null
    override fun read(eventId: String) = stored?.takeIf { it.week.id == eventId }
    override fun createBeforeOpening(paper: Paper): Paper {
        check(stored == null)
        stored = paper
        return paper
    }
}
private val paper by lazy {
    PaperGenerator(Archive(), clock(week.opens.minusSeconds(86400)), seed = Random(617)::nextLong).prepare(week)
}
private fun player(uid: String) = paper.enroll(uid, "public-$uid", "America/Los_Angeles",
    week.opens.minusSeconds(1), paper.version, "Fox")
private fun answer(round: Round) =
    SudokuSolver.solve(SudokuBoard.fromGridString(paper.clues(round)))!!.toGridString()

private class Store : AttemptStore {
    val registrations = mutableMapOf("a" to player("a"), "b" to player("b"))
    val attempts = mutableMapOf<Pair<String, String>, Attempt>()
    @Synchronized override fun <T> transact(
        eventId: String, verifiedUid: String, change: (Enrollment?, Attempt?) -> Pair<Attempt, T>
    ): T {
        val key = eventId to verifiedUid
        val (attempt, response) = change(registrations[verifiedUid], attempts[key])
        attempts[key] = attempt
        return response
    }
}

class ChampionshipTest {
    private val easy = Round.EASY_1

    @Test fun permanentReceiptUsesTrustedArrivalAndRejectsReplacements() {
        val store = Store()
        fun at(t: Instant) = ChampionshipService(store, clock(t))
        val first = at(week.opens)
        val grid = answer(easy)
        assertThrows(IllegalArgumentException::class.java) { first.submit("a", paper, easy, grid, "k") }
        first.start("a", paper, easy)
        for (invalid in listOf(grid.drop(1), grid + "1", "x" + grid.drop(1), "0" + grid.drop(1))) {
            assertThrows(IllegalArgumentException::class.java) { first.submit("a", paper, easy, invalid, "k") }
        }
        val arrival = week.opens.plusSeconds(528)
        val accepted = at(arrival).submit("a", paper, easy, grid, "k")
        assertEquals(arrival, accepted.submittedAt)
        assertEquals(72L, accepted.remainingSeconds)
        assertEquals(Score(1500, 180), accepted.score)
        val later = at(week.resultsAt)
        assertEquals(accepted, later.recover("a", paper, easy))
        assertEquals(accepted, later.submit("a", paper, easy, grid, "k"))
        assertThrows(IllegalArgumentException::class.java) { later.submit("a", paper, easy, grid, "new") }
        assertThrows(IllegalArgumentException::class.java) { later.recover("b", paper, easy) }
    }

    @Test fun medalProjectionIsDatedEarnedOnlyAndRetainsRepeatWins() {
        assertTrue(medalGallery(emptyList(), true).isEmpty())
        assertEquals(3, medalGallery(emptyList(), false).size)
        val gold = ChampionshipMedal.GOLD
        val wins = (0L..1L).map {
            val event = ChampionshipWeek(week.saturday.plusWeeks(it))
            val record = MedalRecord(event, gold, event.resultsAt)
            val fields = record.publicFields()
            assertEquals(setOf("place", "awardedAt"), fields.keys)
            assertNull(MedalRecord.decode("test-${event.id}", fields))
            assertNull(MedalRecord.decode(event.id, fields + ("uid" to "private")))
            assertNull(MedalRecord.decode(event.id, fields + ("awardedAt" to event.opens.toEpochMilli())))
            assertEquals(record, MedalRecord.decode(event.id, fields))
            record
        }
        assertEquals(mapOf(gold to wins.reversed()), medalGallery(wins + wins.first(), true))
    }

    @Test fun explicitLateRegistrationFreezesIdentityAndRejectsReentry() {
        val attempts = Store().apply { registrations.clear() }
        val store = object : RegistrationStore {
            val consumed = mutableSetOf<Pair<String, String>>()
            override fun registerOnce(eventId: String, uid: String,
                                      create: (GlobalMember?, Boolean) -> Enrollment): Enrollment {
                val key = eventId to uid
                val member = if (uid == "guest") null else GlobalMember(uid, "binding", "Paper Fox")
                return create(member, key in consumed || key in attempts.attempts).also {
                    consumed.add(key)
                    attempts.registrations[uid] = it
                }
            }
        }
        val zone = "Asia/Kolkata"
        val close = week.closeIn(ZoneId.of(zone))
        val late = clock(close.minusSeconds(15))
        val service = ChampionshipService(attempts, late)
        val registration = RegistrationService(store, late)
        assertThrows(IllegalArgumentException::class.java) { service.start("a", paper, easy) }
        assertThrows(IllegalArgumentException::class.java) { registration.register(paper, "guest", zone, paper.version) }
        val entry = registration.register(paper, "a", zone, paper.version)
        assertEquals("Paper Fox", entry.publicName)
        assertEquals(close, entry.closes)
        assertThrows(IllegalArgumentException::class.java) {
            registration.register(paper, "a", "America/Los_Angeles", paper.version)
        }
        assertEquals(zone, attempts.registrations.getValue("a").zone)
        assertEquals(close, service.start("a", paper, easy).deadline)
        attempts.registrations.clear()
        assertThrows(IllegalArgumentException::class.java) { registration.register(paper, "a", zone, paper.version) }
        assertThrows(IllegalArgumentException::class.java) { service.start("a", paper, easy) }
        assertThrows(IllegalArgumentException::class.java) {
            RegistrationService(store, clock(close)).register(paper, "b", zone, paper.version)
        }
    }

    @Test fun delayedReleaseAndHistoryRequireCommittedMondayMarker() {
        fun phase(now: Instant, prepared: Boolean = true, published: Boolean = false) =
            week.status(now, paper.validationAt, prepared, published)
        assertEquals(ChampionshipStatus.UPCOMING, phase(week.opens.minusSeconds(1), false))
        assertEquals(ChampionshipStatus.REGISTRATION, phase(week.opens.minusSeconds(1)))
        assertEquals(ChampionshipStatus.PLAYING, phase(week.opens))
        assertEquals(ChampionshipStatus.VALIDATION, phase(paper.validationAt))
        assertEquals(ChampionshipStatus.VALIDATION, phase(week.resultsAt))
        assertEquals(ChampionshipStatus.PUBLISHED, phase(week.resultsAt, published = true))
        val attempt = completed()
        assertThrows(IllegalArgumentException::class.java) { paper.validate(attempt, player("a"), week.opens) }
        val valid = paper.validate(attempt, player("a"), paper.validationAt)!!
        val archive = object : ResultArchive {
            val events = mutableMapOf<String, PublishedWeek>()
            override fun committed(eventId: String) = events[eventId]
        }
        assertNull(archive.history(paper, week.resultsAt))
        archive.events[week.id] = PublishedWeek(week.id, week.resultsAt,
            officialResults(paper, sequenceOf(valid), paper.validationAt).toList())
        assertNull(archive.history(paper, week.resultsAt.minusMillis(1)))
        archive.events["later"] = PublishedWeek("later", week.resultsAt.plusSeconds(604800), emptyList())
        assertEquals(1, archive.history(paper, week.resultsAt.plusSeconds(604800))!!.results.single().position)
    }

    @Test fun openingAndLocalSaturdayInBothHemispheres() {
        assertEquals("2026-12-19", week.id)
        assertEquals(Instant.parse("2026-12-19T02:30:00Z"), week.opens)
        for ((id, local) in mapOf("Asia/Kolkata" to "19 08:00", "Asia/Dubai" to "19 06:30",
            "Europe/London" to "19 02:30", "Asia/Singapore" to "19 10:30", "Asia/Tokyo" to "19 11:30",
            "Australia/Sydney" to "19 13:30", "America/New_York" to "18 21:30",
            "America/Los_Angeles" to "18 18:30")) {
            val zone = ZoneId.of(id)
            assertEquals(local, week.opens.atZone(zone).format(java.time.format.DateTimeFormatter.ofPattern("dd HH:mm")))
            assertEquals(week.saturday.atTime(22, 0), week.closeIn(zone).atZone(zone).toLocalDateTime())
        }
        assertEquals(Instant.parse("2026-12-20T06:00:00Z"), week.closeIn(ZoneId.of("America/Los_Angeles")))
        assertTrue(week.resultsAt > paper.validationAt)
        assertEquals(week, ChampionshipWeek.preview(week.resultsAt.minusSeconds(1)))
        assertEquals(week.saturday.plusWeeks(1), ChampionshipWeek.preview(week.resultsAt).saturday)
    }

    @Test fun daylightSavingTransitionsUseZoneRules() {
        val ny = ZoneId.of("America/New_York")
        fun closes(date: String) = ChampionshipWeek(LocalDate.parse(date)).closeIn(ny).atZone(ZoneOffset.UTC).hour
        assertEquals(3, closes("2026-03-07"))
        assertEquals(2, closes("2026-03-14"))
        assertEquals(2, closes("2026-10-31"))
        assertEquals(3, closes("2026-11-07"))
    }

    @Test fun verifiedPaperAndCreateOnlyRetry() {
        assertEquals(listOf(Difficulty.EASY, Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD),
            Round.entries.map { it.difficulty })
        assertEquals(60, Round.entries.sumOf { it.minutes })
        val grids = Round.entries.associateWith(paper::clues)
        assertEquals(4, grids.values.distinct().size)
        for ((round, grid) in grids) {
            val board = SudokuBoard.fromGridString(grid)
            assertEquals(1, SudokuSolver.countSolutions(board))
            assertEquals(round.difficulty, SudokuDifficultyClassifier().classify(board))
        }
        assertEquals(paper.version, Paper.verify(week, grids).version)
        val archive = Archive().apply { stored = paper }
        assertSame(paper, PaperGenerator(archive, clock(week.resultsAt), seed = { error("regenerated") }).prepare(week))
        assertThrows(IllegalStateException::class.java) { PaperGenerator(Archive(), clock(week.opens)).prepare(week) }
        assertThrows(IllegalArgumentException::class.java) { Paper.verify(week, grids - easy) }
        assertThrows(IllegalArgumentException::class.java) { Paper.verify(week, grids + (easy to paper.clues(Round.HARD))) }
        assertThrows(IllegalArgumentException::class.java) { Paper.verify(week, grids + (easy to "0".repeat(81))) }
        assertThrows(IllegalArgumentException::class.java) {
            Paper.verify(week, grids + (easy to paper.clues(Round.HARD)) + (Round.HARD to paper.clues(easy)))
        }
    }

    @Test fun independentTimersResumeAcrossServiceInstancesAndExpireAtBoundary() {
        val store = Store()
        fun at(seconds: Long) = ChampionshipService(store, clock(week.opens.plusSeconds(seconds)))
        assertThrows(IllegalArgumentException::class.java) { at(-1).start("a", paper, easy) }
        val first = at(0).start("a", paper, Round.HARD)
        assertEquals(first.deadline, at(400).start("a", paper, Round.HARD).deadline)
        assertEquals(week.opens.plusSeconds(1000), at(400).start("a", paper, easy).deadline)
        assertThrows(IllegalArgumentException::class.java) { at(1000).submit("a", paper, easy, answer(easy)) }
        assertThrows(IllegalArgumentException::class.java) { at(1001).start("a", paper, easy) }
        assertEquals(4800, at(1200).submit("a", paper, Round.HARD, answer(Round.HARD)).cents)
        val attempt = store.attempts.values.single()
        assertEquals(PuzzleStatus.EXPIRED, attempt.status(easy, week.opens.plusSeconds(1200)))
        assertEquals(PuzzleStatus.NOT_STARTED, attempt.status(Round.MEDIUM, week.opens.plusSeconds(1200)))
        assertEquals(week.opens.plusSeconds(2200), at(1300).start("a", paper, Round.MEDIUM).deadline)
    }

    @Test fun eventDeadlineTruncatesLateStartsAndCannotMove() {
        assertThrows(IllegalArgumentException::class.java) {
            paper.enroll("a", "id", "Pacific/Honolulu", week.closeIn(ZoneId.of("Pacific/Honolulu")), paper.version, "Fox")
        }
        assertThrows(IllegalArgumentException::class.java) {
            paper.enroll("a", "id", "-12:00", week.opens.minusSeconds(1), paper.version, "Fox")
        }
        val store = Store()
        // Paper defaults every participant deadline to the event's authoritative
        // Saturday close. A per-zone deadline is only used when explicitly
        // supplied to Paper.verify; this test must use the paper under test.
        val end = paper.deadline("America/Los_Angeles")
        val service = ChampionshipService(store, clock(end.minusSeconds(30)))
        assertEquals(end, service.start("a", paper, easy).deadline)
        store.registrations["a"] = paper.enroll("a", "public-a", "Pacific/Honolulu",
            week.opens.minusSeconds(1), paper.version, "Fox")
        assertThrows(IllegalArgumentException::class.java) { service.start("a", paper, easy) }
        store.registrations["a"] = player("a")
        val late = ChampionshipService(store, clock(end))
        assertThrows(IllegalArgumentException::class.java) { late.start("a", paper, Round.HARD) }
        assertThrows(IllegalArgumentException::class.java) { late.submit("a", paper, easy, answer(easy)) }
    }

    @Test fun unauthorizedInvalidAndDuplicateSubmissionsAreRejected() {
        val store = Store()
        val service = ChampionshipService(store, clock(week.opens))
        assertThrows(IllegalArgumentException::class.java) { service.start("guest", paper, easy) }
        store.registrations["b"] = player("b").copy(acceptedVersion = "")
        assertThrows(IllegalArgumentException::class.java) { service.start("b", paper, easy) }
        store.registrations["b"] = player("b")
        service.start("a", paper, easy)
        assertThrows(IllegalArgumentException::class.java) { service.submit("b", paper, easy, answer(easy)) }
        assertThrows(IllegalArgumentException::class.java) { service.submit("a", paper, easy, paper.clues(easy)) }
        assertEquals(3000, service.submit("a", paper, easy, answer(easy)).cents)
        assertThrows(IllegalArgumentException::class.java) { service.submit("a", paper, easy, answer(easy)) }
        assertThrows(IllegalArgumentException::class.java) { service.start("a", paper, easy) }
        store.registrations.remove("a")
        assertThrows(IllegalArgumentException::class.java) { service.start("a", paper, Round.MEDIUM) }
        store.registrations["a"] = player("a").copy(publicationId = "new")
        assertThrows(IllegalArgumentException::class.java) { service.start("a", paper, Round.MEDIUM) }
        assertEquals(1, store.attempts.size)
    }

    @Test fun integerSecondsRoundingAndTimeout() {
        fun points(round: Round, leftMs: Long): Int {
            val end = week.opens.plusSeconds(round.seconds.toLong())
            return round.score(Timer(week.opens, end, Solve("", end.minusMillis(leftMs)))).cents
        }
        assertEquals(1680, points(easy, 72000))
        assertEquals(3600, points(Round.MEDIUM, 180000))
        assertEquals(4800, points(Round.HARD, 300000))
        assertEquals(1503, points(easy, 1000))
        assertEquals(1500, points(easy, 999))
        assertEquals(0, points(easy, 0))
        assertEquals(0, points(easy, -1))
        assertEquals(0, easy.score(Timer(week.opens, week.opens.plusSeconds(600))).cents)
        assertEquals(20000, Round.entries.sumOf { points(it, it.seconds * 1000L) })
    }

    private fun completed(): Attempt {
        val store = Store()
        val service = ChampionshipService(store, clock(week.opens))
        for (round in Round.entries.reversed()) {
            service.start("a", paper, round)
            service.submit("a", paper, round, answer(round))
        }
        return store.attempts.values.single()
    }

    @Test fun validationDetectsTamperedTimerAndWithdrawals() {
        val attempt = completed()
        val timer = attempt.rounds.getValue(easy)
        assertNull(paper.validate(attempt, null, paper.validationAt))
        for (forged in listOf(timer.copy(deadline = week.resultsAt),
            timer.copy(solve = Solve("1".repeat(81), week.opens)),
            timer.copy(solve = Solve(answer(easy), week.opens.minusMillis(1))))) {
            assertThrows(IllegalArgumentException::class.java) {
                paper.validate(attempt.copy(rounds = attempt.rounds + (easy to forged)), player("a"), paper.validationAt)
            }
        }
    }

    @Test fun privateValidationAndFinalRankingAndSealedMondayReceipts() {
        val attempt = completed()
        val best = paper.validate(attempt, player("a"), paper.validationAt)!!
        assertEquals(20000, best.cents)
        val partial = paper.validate(attempt.copy(rounds = attempt.rounds - easy), player("a"), paper.validationAt)!!
            .copy(uid = "partial", publicationId = "p")
        val second = best.copy(uid = "b", publicationId = "b", cents = 12000, activeMillis = 7000)
        val third = second.copy(uid = "c", publicationId = "c", submittedAt = week.opens.plusSeconds(30))
        val fourth = second.copy(uid = "d", publicationId = "d", activeMillis = 8000)
        val rows = listOf(third, fourth, partial, second, best).sortedWith(ValidatedEntry.order)
        assertEquals(listOf("a", "partial", "b", "c", "d"), rows.map { it.uid })
        assertEquals(rows, rows.sortedBy { it.sortKey() }.chunked(2).flatten())
        assertEquals(PublicStanding(2, "Fox", "D", 17000, 3, false), partial.redact(2, "Fox", "D", "a"))
        assertThrows(IllegalArgumentException::class.java) {
            officialResults(paper, rows.asSequence(), paper.validationAt.minusSeconds(1))
        }
        val official = officialResults(paper, rows.asSequence(), paper.validationAt).toList()
        assertEquals(listOf("a", "b", "c", "d"), official.map { it.entry.uid })
        assertNull(official.last().reward)
        val store = object : SettlementStore {
            val sealed = mutableMapOf<String, Settlement>()
            var commits = 0
            override fun settleOnce(eventId: String, calculate: (List<OfficialResult>) -> Settlement) =
                sealed.getOrPut(eventId) { calculate(official.take(3)).also { commits++ } }
        }
        assertThrows(IllegalArgumentException::class.java) {
            MondaySettlement(store, clock(week.resultsAt.minusMillis(1))).settle(paper)
        }
        repeat(2) {
            val paid = MondaySettlement(store, clock(week.resultsAt)).settle(paper)
            assertEquals(listOf(10000, 5000, 2500), paid.map { it.points })
        }
        assertEquals(1, store.commits)
        val medals = store.sealed.getValue(week.id).medalsByUid
        assertEquals(mapOf("a" to 1, "b" to 2, "c" to 3), medals.mapValues { it.value.medal.place })
        assertTrue(medals.values.all { it.awardedAt == week.resultsAt })
    }
}
