package com.paper.sudoku.data.championship

import com.paper.sudoku.domain.championship.*
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal inline fun <T> decode(block: () -> T): T = try { block() }
catch (e: ContestError) { throw e }
catch (e: kotlinx.coroutines.CancellationException) { throw e }
catch (_: Exception) { throw ContestError("INVALID_RESPONSE") }

internal fun JSONObject.text(key: String) = (get(key) as String).also { check(it.isNotBlank()) }
internal fun JSONObject.number(key: String) = when (val value = get(key)) {
    is Int -> value.toLong()
    is Long -> value
    else -> error("Integer required")
}.also { check(it >= 0) }
internal fun JSONObject.intValue(key: String) = Math.toIntExact(number(key))
internal fun JSONObject.flag(key: String) = get(key) as Boolean
internal fun JSONObject.items(key: String) = getJSONArray(key).let { rows -> List(rows.length()) { rows.getJSONObject(it) } }
internal fun eventId(value: String) = ChampionshipWeek(LocalDate.parse(value)).id.also { require(it == value && it.length == 10) }

internal enum class Phase(val title: String) {
    UPCOMING("Upcoming"), REGISTRATION("Registration open"), PLAYING("Competition in progress"),
    VALIDATION("Results under validation"), PUBLISHED("Official results published"),
    UNAVAILABLE("Event unavailable"), VOID("Championship cancelled")
}
internal class Event(
    val id: String,
    val phase: Phase,
    val serverNow: Instant,
    val registrationOpens: Instant,
    val opens: Instant,
    val closes: Instant,
    val publishedAt: Instant,
    val version: String?,
    val capacity: Int,
    val reservedSeats: Int,
    val remainingSeats: Int,
    val soldOut: Boolean
)
internal class Eligibility(val reason: String, val closes: Instant)
internal class Registration(val name: String, val zone: ZoneId, val closes: Instant, val version: String, val inactive: Boolean)
internal enum class RoundState { NOT_STARTED, IN_PROGRESS, EXPIRED, COMPLETED, INCORRECT }
internal class Checkpoint(val draft: ContestDraft, val notes: String = "0".repeat(729), val revision: Long = 0) {
    init {
        require(notes.matches(Regex("[01]{729}")) && revision >= 0)
        require(draft.grid.indices.all { draft.grid[it] == '0' || '1' !in notes.substring(it * 9, it * 9 + 9) })
    }
    fun payload() = JSONObject().put("grid", draft.grid).put("notes", notes).put("revision", revision)
}
internal data class Receipt(val round: Round, val correct: Boolean, val submitted: Long, val remaining: Long,
                            val base: Int, val bonus: Int, val total: Int) {
    fun payload(): JSONObject = JSONObject().put("round", round.name).put("correct", correct)
        .put("submitted", submitted).put("remainingSeconds", remaining).put("baseCents", base)
        .put("bonusCents", bonus).put("totalCents", total)
}
internal class Slot(val round: Round, val state: RoundState, val timer: ContestCountdown?,
                    val board: Checkpoint?, val receipt: Receipt?)
internal class Entry(val registration: Registration, val slots: Map<Round, Slot>, val closing: ContestCountdown)
internal class Position(val name: String, val rank: Int, val total: Int, val reward: Int, val mine: Boolean)
internal class Results(val id: String, val count: Int, val rows: List<Position>)
internal class Credit(val event: String, val points: Int, val position: Int)
internal class Credits(val total: Long, val rows: List<Credit>)

internal fun JSONObject.receipt(expected: Round) = decode {
    check(text("round") == expected.name)
    Receipt(expected, flag("correct"), number("submitted"), number("remainingSeconds"),
        intValue("baseCents"), intValue("bonusCents"), intValue("totalCents")).also {
        check(it.remaining <= expected.seconds && it.total <= 20000 &&
            it.base.toLong() + it.bonus == it.total.toLong() &&
            if (it.correct) it.base > 0 && it.bonus <= it.base else it.total == 0)
    }
}

internal fun JSONObject.registration() = Registration(text("name"), ZoneId.of(text("zone")),
    Instant.ofEpochMilli(number("closes")), text("version"), has("inactive") && flag("inactive"))

internal fun Reply.timer(deadline: Long) =
    ContestCountdown(Instant.ofEpochMilli(serverNow), Instant.ofEpochMilli(deadline), sentAt)

internal fun Reply.entry(): Entry = decode {
    val registration = json.registration()
    val slots = if (registration.inactive) emptyList() else json.items("rounds").map { row ->
        val round = Round.valueOf(row.text("round"))
        val status = RoundState.valueOf(row.text("status"))
        val timer = if (row.has("deadline")) timer(row.number("deadline")) else null
        val board = if (status == RoundState.IN_PROGRESS) {
            checkNotNull(timer)
            val clues = row.text("clues")
            if (row.has("draft")) row.getJSONObject("draft").let {
                Checkpoint(ContestDraft(clues, it.text("grid")), it.text("notes"), it.number("revision"))
            } else Checkpoint(ContestDraft(clues))
        } else null
        val receipt = if (status == RoundState.COMPLETED || status == RoundState.INCORRECT)
            row.getJSONObject("receipt").receipt(round).also { check(it.correct == (status == RoundState.COMPLETED)) }
        else null
        Slot(round, status, timer, board, receipt)
    }
    if (!registration.inactive) check(slots.size == 4 && slots.map { it.round }.toSet() == Round.entries.toSet())
    Entry(registration, slots.associateBy { it.round }, timer(registration.closes.toEpochMilli()))
}
