package com.paper.sudoku.presentation.global

import com.paper.sudoku.championship.*
import com.paper.sudoku.domain.championship.ChampionshipStatus
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

private const val TEST_UID = "sandbox-player"

/** One isolated event per instance. No context, account, persistence or network dependency. */
internal class ChampionshipSandbox(
    week: ChampionshipWeek,
    private val elapsed: () -> Long,
    seed: () -> Long = java.security.SecureRandom()::nextLong
) {
    private val id = "test-${UUID.randomUUID()}"
    private var anchor = week.registrationOpens.minusSeconds(3600)
    private var origin = elapsed()
    private var multiplier = 0
    val now: Instant get() = anchor.plusMillis((elapsed() - origin) * multiplier)
    private val clock = object : Clock() {
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = fixed(instant(), zone)
    }
    private val archive = object : PaperArchive {
        var stored: Paper? = null
        override fun read(eventId: String) = stored?.takeIf { it.eventId == eventId }
        override fun createBeforeOpening(paper: Paper): Paper {
            check(stored == null && paper.eventId == id && now < paper.week.registrationOpens)
            stored = paper
            return paper
        }
    }
    val paper = PaperGenerator(archive, clock, seed = seed).prepare(week, id)
    var registration: Enrollment? = null
        private set
    var attempt: Attempt? = null
        private set
    private var validated: List<OfficialResult>? = null
    val validationDone get() = validated != null
    var published: PublishedWeek? = null
        private set
    private var receipts: Settlement? = null
    val status get() = paper.week.status(
        now, paper.week.registrationOpens, paper.validationAt, true, published != null
    )
    val total get() = attempt?.rounds?.entries?.sumOf { (round, timer) -> round.score(timer).cents } ?: 0

    private val memory = object : RegistrationStore, AttemptStore, SettlementStore {
        override fun registerOnce(eventId: String, uid: String,
                                  create: (GlobalMember?, Boolean) -> Enrollment): Enrollment {
            check(eventId == id && uid == TEST_UID)
            return create(GlobalMember(uid, id, "Test Solver"), registration != null || attempt != null)
                .also { registration = it }
        }

        override fun <T> transact(eventId: String, verifiedUid: String,
                                  change: (Enrollment?, Attempt?) -> Pair<Attempt, T>): T {
            check(eventId == id && verifiedUid == TEST_UID)
            val (updated, response) = change(registration, attempt)
            attempt = updated
            return response
        }

        override fun settleOnce(eventId: String, calculate: (List<OfficialResult>) -> Settlement): Settlement {
            check(eventId == id)
            receipts?.let { return it }
            val results = checkNotNull(validated)
            val rewards = calculate(results.take(3))
            check(rewards.medalsByUid.isEmpty() && rewards.credits.all { it.eventId == id && it.uid == TEST_UID })
            published = PublishedWeek(id, now, results)
            receipts = rewards
            return rewards
        }
    }
    private val service = ChampionshipService(memory, clock)

    private fun advance(to: Instant, speed: Int) {
        require(to >= anchor)
        anchor = to
        origin = elapsed()
        multiplier = speed
    }

    fun register(zone: String): Enrollment {
        check(now >= paper.week.registrationOpens && now < paper.week.closes)
        return RegistrationService(memory, clock).register(paper, TEST_UID, zone, paper.version)
    }

    fun beginRegistration() {
        check(status == ChampionshipStatus.UPCOMING)
        advance(paper.week.registrationOpens, 1)
    }

    fun open() {
        check(status == ChampionshipStatus.REGISTRATION)
        advance(paper.week.opens, 1)
    }

    fun start(round: Round, realSeconds: Int): Playing {
        require(realSeconds in listOf(0, 30, 60))
        val playing = service.start(TEST_UID, paper, round)
        advance(now, if (realSeconds == 0) 1 else round.seconds / realSeconds)
        return playing
    }

    fun submit(round: Round, grid: String, key: String = UUID.randomUUID().toString()) =
        service.submit(TEST_UID, paper, round, grid, key)

    fun recover(round: Round) = ChampionshipService(memory, clock).recover(TEST_UID, paper, round)

    fun expire(round: Round) {
        val timer = checkNotNull(attempt?.rounds?.get(round))
        check(timer.solve == null)
        advance(maxOf(now, timer.deadline), 1)
    }

    fun close() {
        check(status == ChampionshipStatus.PLAYING)
        advance(paper.validationAt, 0)
    }

    fun validate() {
        check(status == ChampionshipStatus.VALIDATION && !validationDone)
        val entry = attempt?.let { paper.validate(it, registration, now) }
        validated = officialResults(paper, listOfNotNull(entry).asSequence(), now).toList()
    }

    fun publish(): PublishedWeek {
        check(validationDone)
        advance(maxOf(now, paper.week.resultsAt), 0)
        MondaySettlement(memory, clock).settle(paper)
        return checkNotNull(published)
    }
}
