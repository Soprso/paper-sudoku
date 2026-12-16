package com.paper.sudoku.championship

import com.paper.sudoku.domain.championship.Round
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Read from verified auth and private server records, never from the request body. */
data class Enrollment(
    val uid: String,
    /** Service-issued binding to Global member id AND Firestore document createTime.
     * A deleted then recreated membership (even with the same id) is a new binding. */
    val publicationId: String,
    val zone: String,
    val registeredAt: Instant,
    val acceptedVersion: String,
    val closes: Instant,
    val publicName: String
)

data class GlobalMember(val uid: String, val binding: String, val publicName: String)

interface RegistrationStore {
    /** In one transaction check for an existing registration (including withdrawn)
     * or attempt, read current verified membership and create the enrollment once. */
    fun registerOnce(eventId: String, uid: String,
                     create: (GlobalMember?, Boolean) -> Enrollment): Enrollment
}

class RegistrationService(private val store: RegistrationStore, private val clock: Clock) {
    fun register(paper: Paper, verifiedUid: String, zone: String, acceptedVersion: String): Enrollment =
        store.registerOnce(paper.eventId, verifiedUid) { member, alreadyEntered ->
            require(!alreadyEntered && member != null && member.uid == verifiedUid)
            paper.enroll(verifiedUid, member.binding, zone, clock.instant(), acceptedVersion, member.publicName)
        }
}

internal fun Paper.checkRegistration(player: Enrollment, now: Instant) {
    require(player.uid.isNotBlank() && player.publicationId.isNotBlank() && player.publicName.isNotBlank())
    require(player.acceptedVersion == version && player.zone in ZoneId.getAvailableZoneIds())
    require(player.registeredAt <= now && player.registeredAt < player.closes)
    require(player.closes > week.opens && player.closes <= validationAt)
    require(player.closes == deadline(player.zone))
}

/** Private evidence and a separate, answer-free response. */
data class Solve(val grid: String, val submittedAt: Instant, val requestId: String = "", val correct: Boolean = true)
data class SubmissionResult(
    val round: Round, val correct: Boolean, val submittedAt: Instant, val remainingSeconds: Long,
    val score: Score
) {
    val cents get() = score.cents
}
data class Timer(val startedAt: Instant, val deadline: Instant, val solve: Solve? = null,
                 val receipt: SubmissionResult? = null)
data class Attempt(
    val eventId: String,
    val version: String,
    val enrollment: Enrollment,
    val closes: Instant,
    val rounds: Map<Round, Timer> = emptyMap()
) {
    fun status(round: Round, now: Instant): PuzzleStatus {
        val timer = rounds[round] ?: return PuzzleStatus.NOT_STARTED
        return when {
            timer.solve != null -> if (timer.solve.correct) PuzzleStatus.COMPLETED else PuzzleStatus.INCORRECT
            now >= timer.deadline -> PuzzleStatus.EXPIRED
            else -> PuzzleStatus.IN_PROGRESS
        }
    }
}

enum class PuzzleStatus { NOT_STARTED, IN_PROGRESS, COMPLETED, INCORRECT, EXPIRED }
data class Score(val baseCents: Int, val bonusCents: Int) {
    val cents get() = baseCents + bonusCents
}

/** Half up once per puzzle. Exact submission time, not display digits, breaks ties. */
fun Round.score(timer: Timer): Score {
    val at = timer.solve?.takeIf { it.correct }?.submittedAt ?: return Score(0, 0)
    require(at >= timer.startedAt)
    if (at >= timer.deadline) return Score(0, 0)
    val left = Duration.between(at, timer.deadline).seconds.coerceIn(0, seconds.toLong())
    val bonus = (base * 100L * left + seconds / 2) / seconds
    return Score(base * 100, bonus.toInt())
}

internal fun Paper.checkGrid(round: Round, grid: String) {
    require(grid.length == 81 && grid.all { it in '1'..'9' })
    val givens = clues(round)
    require(grid.indices.all { givens[it] == '0' || givens[it] == grid[it] })
}

internal fun Round.receipt(timer: Timer): SubmissionResult {
    val solve = requireNotNull(timer.solve)
    return SubmissionResult(this, solve.correct, solve.submittedAt,
        Duration.between(solve.submittedAt, timer.deadline).seconds.coerceIn(0, seconds.toLong()), score(timer))
}

/** The only payload sent on a successful start/resume. */
data class Playing(val round: Round, val clues: String, val deadline: Instant, val serverNow: Instant)

interface AttemptStore {
    /**
     * Serialize on (eventId, verifiedUid). Read current membership and frozen
     * enrollment inside the transaction. Pass null on withdrawal/binding change.
     * Persist only the private attempt, or nothing on exception.
     */
    fun <T> transact(
        eventId: String, verifiedUid: String,
        change: (Enrollment?, Attempt?) -> Pair<Attempt, T>
    ): T
}

class ChampionshipService(private val store: AttemptStore, private val clock: Clock) {
    private fun <T> change(
        uid: String, paper: Paper, operation: (Attempt, Instant) -> Pair<Attempt, T>
    ): T {
        require(uid.isNotBlank())
        return store.transact(paper.eventId, uid) { current, existing ->
            val now = clock.instant()
            val player = requireNotNull(current)
            require(player.uid == uid)
            paper.checkRegistration(player, now)
            val attempt = existing ?: Attempt(paper.eventId, paper.version, player, player.closes)
            require(attempt.enrollment == player && attempt.eventId == paper.eventId && attempt.version == paper.version)
            require(attempt.closes == player.closes)
            require(now >= paper.week.opens)
            operation(attempt, now)
        }
    }

    fun start(uid: String, paper: Paper, round: Round): Playing = change(uid, paper) { attempt, now ->
        require(now < attempt.closes)
        val timer = attempt.rounds[round] ?: Timer(now, minOf(
            now.plusSeconds(round.seconds.toLong()), attempt.closes
        ))
        require(timer.solve == null && now >= timer.startedAt && now < timer.deadline)
        val updated = attempt.copy(rounds = attempt.rounds + (round to timer))
        updated to Playing(round, paper.clues(round), timer.deadline, now)
    }

    fun submit(uid: String, paper: Paper, round: Round, grid: String,
               requestId: String = java.util.UUID.randomUUID().toString()): SubmissionResult =
        change(uid, paper) { attempt, now ->
            require(requestId.isNotBlank() && requestId.length <= 128)
            val timer = requireNotNull(attempt.rounds[round])
            timer.solve?.let { saved ->
                // A retry is a read, even after expiry. Never rescore or replace the first grid.
                require(saved.requestId == requestId && saved.grid == grid)
                return@change attempt to requireNotNull(timer.receipt)
            }
            require(timer.startedAt >= maxOf(paper.week.opens, attempt.enrollment.registeredAt))
            require(timer.deadline == minOf(attempt.closes, timer.startedAt.plusSeconds(round.seconds.toLong())))
            require(now >= timer.startedAt && now < timer.deadline && now < attempt.closes)
            paper.checkGrid(round, grid)
            val submitted = timer.copy(solve = Solve(grid, now, requestId, paper.matches(round, grid)))
            val receipt = round.receipt(submitted)
            attempt.copy(rounds = attempt.rounds + (round to submitted.copy(receipt = receipt))) to receipt
        }

    fun recover(uid: String, paper: Paper, round: Round): SubmissionResult? =
        change(uid, paper) { attempt, _ ->
            val timer = requireNotNull(attempt.rounds[round])
            attempt to timer.receipt
        }
}
