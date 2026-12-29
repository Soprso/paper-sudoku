package paper.server

import com.paper.sudoku.championship.*
import com.paper.sudoku.domain.championship.MedalRecord
import com.paper.sudoku.domain.championship.displayedLifetime
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal fun creditsPath(uid: String) = "${user(uid)}/championship/credits"
internal fun summaryPath(uid: String) = "${user(uid)}/championshipSummary/current"

/** A bounded roster permits a final atomic eligibility recheck, including withdrawals
 * made directly through Phase 2. No external side effects inside transaction retries. */
internal class Publication(
    private val db: Database, private val membership: Membership,
    private val paper: Paper, private val now: Instant
) : SettlementStore {
    private val id = paper.eventId
    private val path = event(id)
    private val sealed = "$path/private/settlement"
    private val validation = "$path/private/validation"

    private class Snapshot(val rows: List<OfficialResult>, val docs: Map<String, Document>) {
        fun memberId(uid: String) = docs.getValue(member(uid)).data.text("id")
        fun records() = rows.map { row ->
            val entry = row.entry
            val player = docs.getValue(member(entry.uid)).data
            mapOf("uid" to entry.uid, "binding" to entry.publicationId, "name" to player.text("name"),
                "position" to row.position.toLong(), "cents" to entry.cents.toLong(),
                "activeMillis" to entry.activeMillis, "submitted" to entry.submittedAt.toEpochMilli(),
                "reward" to (row.reward?.points ?: 0).toLong())
        }
    }

    private fun snapshot(tx: Transaction, meta: Fields): Snapshot {
        val roster = meta.roster()
        check(roster.size <= meta.participantCapacity() && roster.distinct().size == roster.size)
        val docs = tx.read(roster.flatMap {
            listOf(member(it), "$path/registrations/$it", "$path/attempts/$it", "accountClosures/$it")
        })
        val entries = roster.mapNotNull { uid ->
            val facts = docs["$path/registrations/$uid"].required()
            val current = facts.enrollment()
            check(current.uid == uid)
            val verified = membership.verified(id, uid, docs[member(uid)])
            if (facts["withdrawn"] != false || "accountClosures/$uid" in docs ||
                verified?.binding != current.publicationId) return@mapNotNull null
            check(current.publicName == verified.publicName)
            val attempt = docs["$path/attempts/$uid"]?.data?.attempt() ?: return@mapNotNull null
            // Corrupted evidence fails closed, leaving publication pending for investigation.
            paper.validate(attempt, current, now)
        }.sortedWith(ValidatedEntry.order)
        return Snapshot(officialResults(paper, entries.asSequence(), now).toList(), docs)
    }

    fun validate() {
        check(now >= paper.validationAt)
        db.atomic { tx ->
            val meta = tx.get(path).required()
            meta.checkEvent(paper)
            if (meta["pending"] == false || meta["validated"] == true) return@atomic
            val results = snapshot(tx, meta)
            tx.create(validation, record("version" to paper.version, "rows" to results.records(),
                "validatedAt" to now.toEpochMilli()))
            tx.update(path, mapOf("validated" to true))
            tx.create("$path/audit/validated", record("at" to now.toEpochMilli(), "eligible" to results.rows.size.toLong()))
        }
    }

    fun publish() = MondaySettlement(this, Clock.fixed(now, ZoneOffset.UTC)).settle(paper)

    override fun settleOnce(eventId: String, calculate: (List<OfficialResult>) -> Settlement): Settlement {
        check(eventId == id && id == paper.week.id && now >= paper.week.resultsAt)
        return db.atomic { tx ->
            val inputs = tx.read(listOf(path, validation, sealed))
            val meta = inputs[path].required()
            meta.checkEvent(paper)
            if (meta["pending"] == false) return@atomic existing(inputs[sealed].required())
            check(sealed !in inputs && meta["validated"] == true)
            val sunday = inputs[validation].required()
            check(sunday.text("version") == paper.version && sunday.instant("validatedAt") >= paper.validationAt)
            // Rebuild under the same transaction as Monday's marker: an eligible player
            // may since have withdrawn, changing every position below them.
            val final = snapshot(tx, meta)
            val podium = final.rows.take(3)
            val awards = calculate(podium)
            check(awards.medalsByUid.size == podium.size)
            val balances = tx.read(awards.credits.flatMap {
                listOf(creditsPath(it.uid), summaryPath(it.uid), "${user(it.uid)}/meta/statistics", "globalPlayers/${final.memberId(it.uid)}")
            })
            for (reward in awards.credits) {
                val uid = reward.uid
                val publicId = final.memberId(uid)
                val ledger = creditsPath(uid)
                val prior = balances[ledger]?.data?.versioned()?.number("total") ?: 0L
                val total = Math.addExact(prior, reward.points.toLong())
                val battle = balances[summaryPath(uid)]?.data?.get("battle") as? Long ?: 0L
                val combined = Math.addExact(total, battle)
                val publicPath = "globalPlayers/$publicId"
                check(publicPath in balances && reward.eventId == id)
                // Legacy rules allowed arbitrary numbers in owner-written statistics.
                // A malformed private snapshot must not block settlement for everybody.
                val raw = balances["${user(uid)}/meta/statistics"]?.data?.get("totalScore")
                val baseline = (raw as? Long)?.takeIf { it in 0..Int.MAX_VALUE.toLong() }
                    ?: (balances.getValue(publicPath).data.number("score") - prior - battle).coerceAtLeast(0)
                tx.create("$ledger/events/$id", record("points" to reward.points.toLong(),
                    "position" to reward.position.toLong(), "publishedAt" to now.toEpochMilli()))
                tx.set(ledger, record("total" to total))
                tx.set(summaryPath(uid), record("total" to combined, "battle" to battle,
                    "battlePlayed" to (balances[summaryPath(uid)]?.data?.get("battlePlayed") ?: 0L)))
                tx.update(publicPath, mapOf("score" to displayedLifetime(baseline, combined).toLong()))
                val medal = awards.medalsByUid.getValue(uid).publicFields()
                tx.create("${user(uid)}/championshipMedals/$id", medal)
                tx.set("globalMedals/$publicId", record("reserved" to true))
                tx.create("globalMedals/$publicId/events/$id", medal)
            }
            tx.create(sealed, record("version" to paper.version, "publishedAt" to now.toEpochMilli(),
                "rows" to final.records()))
            tx.create("$path/audit/published", record("at" to now.toEpochMilli(), "paid" to podium.size.toLong()))
            tx.update(path, mapOf("pending" to false, "publishedAt" to now.toEpochMilli()))
            awards
        }
    }

    private fun existing(marker: Fields): Settlement {
        check(marker.text("version") == paper.version)
        val credits = marker.rows().take(3).map { Reward(id, it.text("uid"), it.int("position"), it.int("reward")) }
        val medals = credits.associate { it.uid to checkNotNull(MedalRecord.decode(id,
            mapOf("place" to it.position.toLong(), "awardedAt" to marker.number("publishedAt")))) }
        return Settlement(credits, medals)
    }
}

@Suppress("UNCHECKED_CAST")
private fun Fields.rows() = getValue("rows") as List<Fields>

internal class History(private val db: Database, private val membership: Membership) {
    fun results(id: String, uid: String, now: Instant, mine: Boolean, offset: Int): Fields {
        ensure(now >= week(id).resultsAt, 404, "NOT_PUBLISHED")
        val marker = db.read("${event(id)}/private/settlement")?.data?.versioned()
            ?: throw Rejected(404, "NOT_PUBLISHED")
        val published = marker.instant("publishedAt")
        check(published >= week(id).resultsAt && published <= now)
        val rows = marker.rows()
        val page = if (mine) rows.filter { it["uid"] == uid } else rows.drop(offset).take(25)
        val members = db.atomic { tx -> tx.read(page.map { member(it.text("uid")) } + member(uid)) }
        ensure(mine || member(uid) in members, 403, "GLOBAL_REQUIRED")
        return mapOf("eventId" to id, "publishedAt" to published.toEpochMilli(), "count" to rows.size.toLong(),
            "results" to page.map {
                val owner = it.text("uid")
                val active = membership.verified(id, owner, members[member(owner)])?.binding == it["binding"]
                mapOf("position" to it.number("position"), "name" to if (active) it.text("name") else "Withdrawn",
                    "mine" to (owner == uid), "totalCents" to it.number("cents"),
                    "activeMillis" to it.number("activeMillis"), "reward" to it.number("reward"))
            })
    }

    fun awards(uid: String, after: String?, medals: Boolean): Fields {
        val path = if (medals) "${user(uid)}/championshipMedals" else "${creditsPath(uid)}/events"
        val ids = db.list(path, after)
        val docs = db.atomic { it.read(ids.map { id -> "$path/$id" }) }
        val items = ids.map { id ->
            val data = docs.getValue("$path/$id").data
            val fields = if (medals) checkNotNull(MedalRecord.decode(id, data)).publicFields()
            else mapOf("points" to data.versioned().number("points"), "position" to data.number("position"),
                "publishedAt" to data.number("publishedAt"))
            fields + ("eventId" to id)
        }
        return buildMap {
            put("items", items)
            if (!medals) put("total", db.read(creditsPath(uid))?.data?.versioned()?.number("total") ?: 0L)
        }
    }
}
