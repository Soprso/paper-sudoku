package paper.server

import com.paper.sudoku.championship.*
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import java.time.Instant
import java.time.LocalDate
import java.time.DayOfWeek.SATURDAY

internal fun week(id: String): ChampionshipWeek {
    val day = runCatching { LocalDate.parse(id) }.getOrNull()
    ensure(id.length == 10 && day?.dayOfWeek == SATURDAY && day.toString() == id, 400, "INVALID_EVENT")
    return ChampionshipWeek(checkNotNull(day))
}

internal fun event(id: String) = "championships/${week(id).id}"
internal fun championshipTombstone(eventId: String, uid: String) =
    "deleted_${tokenDigest("championship:$eventId:$uid")}"
internal fun user(uid: String): String {
    ensure(uid.matches(Regex("[A-Za-z0-9_-]{1,128}")), 401, "INVALID_IDENTITY")
    return "users/$uid"
}
internal fun member(uid: String) = "${user(uid)}/global/member"
internal fun Fields.instant(key: String): Instant = Instant.ofEpochMilli(number(key))
internal fun Fields.roster() = (getValue("roster") as List<*>).map { it as String }
internal fun Fields.eventInstant(key: String, fallback: Instant) =
    (get(key) as? Long)?.let(Instant::ofEpochMilli) ?: fallback
internal const val LEGACY_CHAMPIONSHIP_PARTICIPANT_LIMIT = 100
internal fun Fields.participantCapacity() =
    (get("capacity") as? Long ?: LEGACY_CHAMPIONSHIP_PARTICIPANT_LIMIT.toLong()).toInt()

internal fun Paper.recordPaper() = record(
    "version" to version, "engine" to 1L,
    "grids" to archiveGrids().mapKeys { it.key.name },
    "deadlines" to archiveDeadlines().mapValues { it.value.toEpochMilli() }
)

internal fun Fields.paper(id: String): Paper {
    check(versioned().number("engine") == 1L)
    val grids = Round.entries.associateWith { fields("grids").text(it.name) }
    val deadlines = fields("deadlines").mapValues { Instant.ofEpochMilli(it.value as Long) }
    return Paper.verify(week(id), grids, deadlines = deadlines).also { check(it.version == text("version")) }
}

internal fun Enrollment.recordEnrollment() = record(
    "uid" to uid, "binding" to publicationId, "name" to publicName, "zone" to zone,
    "registered" to registeredAt.toEpochMilli(), "version" to acceptedVersion,
    "closes" to closes.toEpochMilli(), "withdrawn" to false
)

internal fun Fields.enrollment() = Enrollment(versioned().text("uid"), text("binding"), text("zone"),
    instant("registered"), text("version"), instant("closes"), text("name"))

internal fun SubmissionResult.recordReceipt(): Fields = mapOf(
    "round" to round.name, "correct" to correct, "submitted" to submittedAt.toEpochMilli(),
    "remainingSeconds" to remainingSeconds, "baseCents" to score.baseCents.toLong(),
    "bonusCents" to score.bonusCents.toLong(), "totalCents" to cents.toLong()
)

internal fun Attempt.recordAttempt() = record(
    "event" to eventId, "version" to version, "owner" to enrollment.recordEnrollment(),
    "closes" to closes.toEpochMilli(),
    "rounds" to rounds.entries.associate { (slot, timer) ->
        slot.name to buildMap<String, Any> {
            put("start", timer.startedAt.toEpochMilli())
            put("deadline", timer.deadline.toEpochMilli())
            timer.solve?.let {
                put("grid", it.grid)
                put("request", it.requestId)
                put("receipt", checkNotNull(timer.receipt).recordReceipt())
            }
        }
    }
)

internal fun Fields.attempt(): Attempt {
    val rounds = versioned().fields("rounds").keys.associate { key ->
        val slot = Round.valueOf(key)
        val row = fields("rounds").fields(key)
        val receipt = if ("receipt" in row) row.fields("receipt").let {
            SubmissionResult(slot, it.getValue("correct") as Boolean, it.instant("submitted"),
                it.number("remainingSeconds"), Score(it.int("baseCents"), it.int("bonusCents")))
                .also { result -> check(result.recordReceipt() == it) }
        } else null
        val solve = receipt?.let { Solve(row.text("grid"), it.submittedAt, row.text("request"), it.correct) }
        check((solve != null) == ("grid" in row) && (solve != null) == ("request" in row))
        slot to Timer(row.instant("start"), row.instant("deadline"), solve, receipt)
    }
    return Attempt(text("event"), text("version"), fields("owner").enrollment(), instant("closes"), rounds)
}
