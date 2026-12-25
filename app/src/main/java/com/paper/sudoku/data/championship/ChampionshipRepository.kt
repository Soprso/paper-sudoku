package com.paper.sudoku.data.championship

import com.paper.sudoku.domain.championship.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate

internal sealed interface Recovery {
    class Accepted(val receipt: Receipt) : Recovery
    data object RetryAvailable : Recovery
    data object Expired : Recovery
}

internal class ChampionshipRepository(private val api: ChampionshipApiClient, private val journal: SubmissionJournal) {
    private fun week(id: String) = "/weeks/${eventId(id)}"
    private fun slot(id: String, round: Round) = "${week(id)}/rounds/${round.name}"

    suspend fun event(id: String? = null): Event {
        val reply = api.request(if (id == null) "/weeks/current" else week(id))
        val json = reply.json
        return decode {
            val event = eventId(json.text("eventId"))
            check(id == null || event == id)
            val phase = Phase.valueOf(json.text("status"))
            val allocations = json.items("rounds")
            check(allocations.size == Round.entries.size)
            for (round in Round.entries) {
                val facts = allocations.single { it.text("round") == round.name }
                check(facts.intValue("seconds") == round.seconds && facts.intValue("base") == round.base)
            }
            val capacity = json.optInt("capacity", 50)
            val reserved = json.optInt("reservedSeats", 0)
            val remaining = json.optInt("remainingSeats", (capacity - reserved).coerceAtLeast(0))
            check(capacity > 0 && reserved in 0..capacity && remaining == capacity - reserved)
            check(json.optBoolean("soldOut", remaining == 0) == (remaining == 0))
            val opens = Instant.ofEpochMilli(json.number("opens"))
            val resultsAt = Instant.ofEpochMilli(json.number("resultsAt"))
            val registrationOpens = Instant.ofEpochMilli(
                json.optLong("registrationOpens", ChampionshipWeek(LocalDate.parse(event)).registrationOpens.toEpochMilli())
            )
            val closes = Instant.ofEpochMilli(
                json.optLong("closes", ChampionshipWeek(LocalDate.parse(event)).closes.toEpochMilli())
            )
            Event(event, phase, Instant.ofEpochMilli(reply.serverNow), registrationOpens, opens, closes, resultsAt,
                if (json.has("version")) json.text("version") else null,
                capacity, reserved, remaining, json.optBoolean("soldOut", remaining == 0))
        }
    }

    suspend fun eligibility(uid: String, id: String, zone: String): Eligibility {
        val json = api.request("${week(id)}/eligibility?zone=${URLEncoder.encode(zone, "UTF-8")}", uid).json
        return decode {
            val reason = json.text("reason")
            check(json.flag("eligible") == (reason == "AVAILABLE"))
            Eligibility(reason, Instant.ofEpochMilli(json.number("closes")))
        }
    }

    suspend fun register(uid: String, event: Event, zone: String): Registration {
        val body = JSONObject().put("version", requireNotNull(event.version)).put("zone", zone)
        val json = api.request("${week(event.id)}/register", uid, "POST", body).json
        return decode { json.registration().also { check(it.version == event.version && it.zone.id == zone) } }
    }

    suspend fun registration(uid: String, id: String): Registration {
        val json = api.request("${week(id)}/registration", uid).json
        return decode { json.registration() }
    }

    suspend fun withdraw(uid: String, id: String) {
        val json = api.request("${week(id)}/withdraw", uid, "POST", JSONObject()).json
        decode { check(json.flag("withdrawn")) }
    }

    suspend fun entry(uid: String, id: String) = api.request("${week(id)}/me", uid).entry()

    suspend fun start(uid: String, id: String, round: Round): Slot {
        val response = api.request("${slot(id, round)}/start", uid, "POST", JSONObject())
        return decode {
            check(response.json.text("round") == round.name)
            Slot(round, RoundState.IN_PROGRESS, response.timer(response.json.number("deadline")),
                Checkpoint(ContestDraft(response.json.text("clues"))), null)
        }
    }

    suspend fun save(uid: String, id: String, round: Round, board: Checkpoint): Long {
        val reply = api.request("${slot(id, round)}/draft", uid, "PUT", board.payload())
        return decode { reply.json.number("revision").also { check(it == board.revision + 1) } }
    }

    suspend fun submissions(owner: String) = withContext(Dispatchers.IO) {
        api.checkOwner(owner)
        journal.list(owner)
    }

    suspend fun acknowledge(id: SubmissionId, receipt: Receipt) = withContext(Dispatchers.IO) {
        api.checkOwner(id.owner)
        journal.acknowledge(id, receipt)
    }

    suspend fun submit(id: SubmissionId, grid: String): Receipt = withContext(Dispatchers.IO) {
        api.checkOwner(id.owner)
        val record = journal.reserve(id, grid)
        record.receipt ?: send(record)
    }

    private suspend fun send(saved: Submission): Receipt {
        val id = saved.id
        val reply = api.request("${slot(id.event, id.round)}/submit", id.owner, "POST",
            JSONObject().put("grid", checkNotNull(saved.grid)), saved.key)
        return journal.accept(saved, reply.json.receipt(id.round))
    }

    /** Never dispatch on automatic reconciliation. A user retry first checks
     * both authoritative views again and reuses the original bytes and key. */
    suspend fun recover(id: SubmissionId, retry: Boolean = false): Recovery = withContext(Dispatchers.IO) {
        api.checkOwner(id.owner)
        val request = journal.load(id)
        request.receipt?.let { return@withContext Recovery.Accepted(it) }
        suspend fun status(): Slot {
            val me = entry(id.owner, id.event)
            if (me.registration.inactive) throw ContestError("ENTRY_INACTIVE")
            if (me.registration.version != id.version) throw ContestError("STALE_VERSION")
            return me.slots.getValue(id.round)
        }
        val current = status()
        val receipt = current.receipt ?: try {
            api.request("${slot(id.event, id.round)}/receipt", id.owner).json.receipt(id.round)
        } catch (e: ContestError) {
            if (e.status != 404 || e.code != "NO_RECEIPT") throw e
            null
        }
        when {
            receipt != null -> Recovery.Accepted(journal.accept(request, receipt))
            current.state == RoundState.EXPIRED -> {
                val latest = status()
                when {
                    latest.receipt != null -> Recovery.Accepted(journal.accept(request, latest.receipt))
                    latest.state == RoundState.EXPIRED -> journal.expire(request)?.let(Recovery::Accepted) ?: Recovery.Expired
                    else -> throw ContestError("PENDING")
                }
            }
            request.expired || current.state != RoundState.IN_PROGRESS -> throw ContestError("PENDING")
            retry -> Recovery.Accepted(send(request))
            else -> Recovery.RetryAvailable
        }
    }

    private fun cursor(after: String?) = after?.let { "?after=${eventId(it)}" }.orEmpty()
    suspend fun history(uid: String, after: String? = null): List<String> {
        val json = api.request("/history${cursor(after)}", uid).json
        return decode { json.getJSONArray("events").let { rows -> List(rows.length()) { eventId(rows.getString(it)) } } }
    }

    suspend fun results(uid: String, id: String, mine: Boolean, offset: Int = 0): Results {
        val suffix = if (mine) "/me" else "?offset=$offset"
        val reply = api.request("${week(id)}/results$suffix", uid)
        return decode {
            val json = reply.json
            check(json.text("eventId") == id && json.number("publishedAt") <= reply.serverNow)
            Results(id, json.intValue("count"), json.items("results").map {
                Position(it.text("name"), it.intValue("position"), it.intValue("totalCents"),
                    it.intValue("reward"), it.flag("mine")).also { row -> check(!mine || row.mine) }
            })
        }
    }

    suspend fun credits(uid: String, after: String? = null): Credits {
        val json = api.request("/me/credits${cursor(after)}", uid).json
        return decode {
            Credits(json.number("total"), json.items("items").map {
                Credit(eventId(it.text("eventId")), it.intValue("points"), it.intValue("position"))
            })
        }
    }

    suspend fun medals(uid: String, after: String? = null): List<MedalRecord> {
        val json = api.request("/me/medals${cursor(after)}", uid).json
        return decode {
            json.items("items").map {
                checkNotNull(MedalRecord.decode(it.text("eventId"),
                    mapOf("place" to it.number("place"), "awardedAt" to it.number("awardedAt"))))
            }
        }
    }
}
