package com.paper.sudoku.championship

import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.MedalRecord
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.Locale

/** Single ascending index. A cursor is (last sortKey, number already shown).
 * Only the trusted service sees the encoded timestamps. */
fun ValidatedEntry.sortKey(): String {
    require(cents in 0..20000 && activeMillis in 0..3600000 && submittedAt.toEpochMilli() >= 0)
    return String.format(Locale.ROOT, "%05d:%07d:%019d:%s", 20000 - cents, activeMillis,
        submittedAt.toEpochMilli(), publicationId)
}

data class PublicStanding(
    val position: Long, val name: String, val grade: String, val cents: Int,
    val completed: Int, val mine: Boolean
)

/** Alias and grade are from Global, never the Google account document. */
fun ValidatedEntry.redact(position: Long, name: String, grade: String, viewerUid: String): PublicStanding {
    require(position > 0 && grade in setOf("E", "D", "C", "B", "A", "S"))
    return PublicStanding(position, name, grade, cents, completed, viewerUid == uid)
}

/** Private result; public queries must use the redacted projection only. */
data class ValidatedEntry internal constructor(
    val eventId: String,
    val uid: String,
    val publicationId: String,
    val cents: Int,
    val completed: Int,
    val activeMillis: Long,
    val submittedAt: Instant
) {
    val eligible get() = completed == 4

    companion object {
        val order = compareByDescending<ValidatedEntry> { it.cents }
            .thenBy { it.activeMillis }
            .thenBy { it.submittedAt }
            .thenBy { it.publicationId }
    }
}

/** Rebuild private standings only after the last worldwide deadline. */
fun Paper.validate(attempt: Attempt, current: Enrollment?, now: Instant): ValidatedEntry? {
    require(now >= validationAt)
    if (current == null || current != attempt.enrollment) return null
    checkRegistration(current, now)
    require(attempt.version == version && attempt.eventId == eventId)
    require(attempt.closes == current.closes && current.closes <= validationAt)
    var cents = 0
    var active = 0L
    var count = 0
    var last = Instant.MIN
    for ((round, timer) in attempt.rounds) {
        require(timer.startedAt >= week.opens && timer.startedAt < attempt.closes && timer.startedAt <= now)
        require(timer.startedAt >= current.registeredAt)
        require(timer.deadline == minOf(attempt.closes, timer.startedAt.plusSeconds(round.seconds.toLong())))
        val solve = timer.solve ?: continue
        require(solve.submittedAt >= timer.startedAt && solve.submittedAt < timer.deadline && solve.submittedAt <= now)
        checkGrid(round, solve.grid)
        require(solve.requestId.isNotBlank() && solve.correct == matches(round, solve.grid))
        require(timer.receipt == round.receipt(timer))
        if (!solve.correct) continue
        cents += round.score(timer).cents
        active += Duration.between(timer.startedAt, solve.submittedAt).toMillis()
        last = maxOf(last, solve.submittedAt)
        count++
    }
    if (count == 0) return null
    return ValidatedEntry(eventId, current.uid, current.publicationId, cents, count, active, last)
}

data class Reward(val eventId: String, val uid: String, val position: Int, val points: Int)
data class OfficialResult(val entry: ValidatedEntry, val position: Int, val reward: Reward?)

/** Read from a committed settlement snapshot, never from Sunday's staging area. */
data class PublishedWeek(val eventId: String, val releasedAt: Instant, val results: List<OfficialResult>)

interface ResultArchive {
    fun committed(eventId: String): PublishedWeek?
}

fun ResultArchive.history(paper: Paper, now: Instant): PublishedWeek? {
    if (now < paper.week.resultsAt) return null
    return committed(paper.eventId)?.takeIf {
        it.eventId == paper.eventId && it.releasedAt >= paper.week.resultsAt && it.releasedAt <= now &&
            it.results.all { row -> row.entry.eventId == paper.eventId }
    }
}

/** Streaming reducer over a server-sorted, immutable validated snapshot, not client rows. */
fun officialResults(paper: Paper, sorted: Sequence<ValidatedEntry>, now: Instant): Sequence<OfficialResult> {
    require(now >= paper.validationAt)
    return sequence {
        var previous: ValidatedEntry? = null
        var position = 0
        val winners = mutableSetOf<String>()
        for (entry in sorted) {
            require(entry.eventId == paper.eventId)
            previous?.let { require(ValidatedEntry.order.compare(it, entry) < 0) }
            previous = entry
            if (!entry.eligible) continue
            position++
            val points = when (position) {
                1 -> 10_000
                2 -> 5_000
                3 -> 2_500
                else -> 0
            }
            val credit = if (points > 0) {
                require(winners.add(entry.uid))
                Reward(entry.eventId, entry.uid, position, points)
            } else null
            yield(OfficialResult(entry, position, credit))
        }
    }
}

data class Settlement(val credits: List<Reward>, val medalsByUid: Map<String, MedalRecord>)

interface SettlementStore {
    /** Inside one transaction require sealed, validated results and recheck eligibility.
     * Return existing settlement on retry. Commit publication, credits, separate
     * create-only (uid,eventId) medals and sanitized public projections atomically. */
    fun settleOnce(eventId: String, calculate: (List<OfficialResult>) -> Settlement): Settlement
}

class MondaySettlement(private val store: SettlementStore, private val clock: Clock) {
    fun settle(paper: Paper): List<Reward> {
        val now = clock.instant()
        require(now >= paper.week.resultsAt && now >= paper.validationAt)
        return store.settleOnce(paper.eventId) { podium ->
            require(podium.size <= 3)
            val verified = officialResults(paper, podium.asSequence().map { it.entry }, now).toList()
            require(verified == podium)
            val credits = verified.map { requireNotNull(it.reward) }
            // A sandbox or non-calendar event can never mint real medal records.
            val medals = if (paper.eventId != paper.week.id) emptyMap() else credits.associate { reward ->
                reward.uid to MedalRecord(paper.week, ChampionshipMedal.entries.single {
                    it.place == reward.position
                }, now)
            }
            Settlement(credits, medals)
        }.credits
    }
}
