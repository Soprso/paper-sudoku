package paper.server

import com.paper.sudoku.championship.*
import com.paper.sudoku.domain.championship.Round
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.HexFormat
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal class Membership(private val key: ByteArray) {
    init { require(key.size >= 32) }

    fun verified(id: String, uid: String, doc: Document?): GlobalMember? {
        if (doc == null) return null
        val publicId = doc.data.text("id")
        check(publicId.matches(Regex("[A-Za-z0-9]{20}")))
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        val tag = mac.doFinal("$id:$uid:$publicId:${doc.generation}".toByteArray())
        return GlobalMember(uid, HexFormat.of().formatHex(tag), doc.data.text("name"))
    }
}

internal fun Fields.checkEvent(paper: Paper) {
    check(paper.eventId == paper.week.id && versioned().text("version") == paper.version)
    check(instant("validationAt") == paper.validationAt)
    ensure(this["void"] == false, 409, "EVENT_VOID")
}

/** Per-request adapter. Neither the UID nor the arrival time comes from a payload.
 * Firestore may invoke any transaction body more than once. */
internal class Participation(
    private val db: Database, private val membership: Membership,
    val paper: Paper, private val uid: String, private val now: Instant
) : RegistrationStore, AttemptStore {
    private val root = event(paper.eventId)
    private val memberPath = member(uid)
    private val registration = "$root/registrations/$uid"
    private val attemptPath = "$root/attempts/$uid"
    private val drafts = "$root/drafts/$uid"
    private val clock = Clock.fixed(now, ZoneOffset.UTC)
    private val engine = ChampionshipService(this, clock)

    private fun capacity(meta: Fields) = meta.participantCapacity()
    private fun registrationOpens(meta: Fields) =
        meta.eventInstant("registrationOpens", Instant.MIN)
    private fun eventCloses(meta: Fields, zone: String) =
        (meta["closes"] as? Long)?.let(Instant::ofEpochMilli) ?: close(zone)

    private fun Transaction.state(withDrafts: Boolean = false): Map<String, Document> {
        val paths = listOf(root, memberPath, registration, attemptPath)
        return read(if (withDrafts) paths + drafts else paths).also {
            it[root].required().checkEvent(paper)
            ensure("accountClosures/$uid" !in it, 409, "ACCOUNT_CLOSED")
        }
    }

    private fun active(docs: Map<String, Document>): Enrollment {
        val facts = docs[registration].required()
        val player = facts.enrollment()
        val current = membership.verified(paper.eventId, uid, docs[memberPath])
        ensure(player.uid == uid && current?.binding == player.publicationId && facts["withdrawn"] == false,
            403, "ENTRY_INACTIVE")
        check(player.acceptedVersion == paper.version && player.closes == paper.deadline(player.zone))
        return player
    }

    private fun checkedAttempt(docs: Map<String, Document>, player: Enrollment): Attempt? =
        docs[attemptPath]?.data?.attempt()?.also {
            check(it.eventId == paper.eventId && it.version == paper.version &&
                it.enrollment == player && it.closes == player.closes)
        }

    fun eligibility(zone: String): Fields {
        val docs = db.atomic { it.state() }
        val existing = docs[registration]?.data
        val meta = docs[root].required()
        val closing = eventCloses(meta, zone)
        val reason = when {
            existing != null || attemptPath in docs -> "ALREADY_ENTERED"
            memberPath !in docs -> "GLOBAL_REQUIRED"
            now < registrationOpens(meta) -> "NOT_OPEN"
            now >= closing || meta["pending"] != true -> "CLOSED"
            meta.roster().size >= capacity(meta) -> "FULL"
            else -> "AVAILABLE"
        }
        return mapOf("eligible" to (reason == "AVAILABLE"), "reason" to reason,
            "closes" to (existing?.number("closes") ?: closing.toEpochMilli()))
    }

    private fun close(zone: String): Instant = try { paper.deadline(zone) }
        catch (_: IllegalArgumentException) { throw Rejected(400, "INVALID_ZONE") }

    fun register(zone: String, version: String): Fields {
        ensure(version == paper.version, 409, "STALE_VERSION")
        close(zone) // Validate the presentation timezone without using it as the event deadline.
        return RegistrationService(this, clock).register(paper, uid, zone, version).publicRegistration()
    }

    private fun Enrollment.publicRegistration(): Fields = mapOf("zone" to zone, "name" to publicName,
        "registered" to registeredAt.toEpochMilli(), "closes" to closes.toEpochMilli(), "version" to acceptedVersion)

    override fun registerOnce(eventId: String, uid: String,
                              create: (GlobalMember?, Boolean) -> Enrollment): Enrollment = db.atomic { tx ->
        check(eventId == paper.eventId && uid == this.uid)
        val docs = tx.state()
        val meta = docs[root].required()
        val roster = meta.roster()
        ensure(meta["pending"] == true, 409, "CLOSED")
        ensure(now >= registrationOpens(meta), 409, "REGISTRATION_NOT_OPEN")
        ensure(registration !in docs && attemptPath !in docs && uid !in roster, 409, "ALREADY_ENTERED")
        ensure(roster.size < capacity(meta), 409, "FULL")
        val current = membership.verified(eventId, uid, docs[memberPath]) ?: throw Rejected(403, "GLOBAL_REQUIRED")
        val player = try {
            create(current, false)
        } catch (failure: IllegalArgumentException) {
            if (now >= meta.eventInstant("closes", Instant.MAX)) {
                throw Rejected(409, "CLOSED")
            }
            throw failure
        }
        ensure(now < eventCloses(meta, player.zone), 409, "CLOSED")
        tx.create(registration, player.recordEnrollment())
        tx.update(root, mapOf("roster" to roster + uid))
        player
    }

    fun withdraw(): Fields = db.atomic { tx ->
        val docs = tx.state()
        val facts = docs[registration].required()
        if (facts["withdrawn"] != true) {
            ensure(docs[root].required()["pending"] == true, 409, "PUBLISHED")
            active(docs)
            tx.update(registration, mapOf("withdrawn" to true, "withdrawnAt" to now.toEpochMilli()))
        }
        mapOf("withdrawn" to true)
    }

    override fun <T> transact(eventId: String, verifiedUid: String,
                              change: (Enrollment?, Attempt?) -> Pair<Attempt, T>): T = db.atomic { tx ->
        check(eventId == paper.eventId && verifiedUid == uid)
        val docs = tx.state()
        val player = active(docs)
        val original = checkedAttempt(docs, player)
        val (updated, response) = try { change(player, original) }
        catch (_: IllegalArgumentException) { throw Rejected(409, "ATTEMPT_REJECTED") }
        if (updated != original) {
            ensure(docs[root].required()["pending"] == true, 409, "CLOSED")
            tx.set(attemptPath, updated.recordAttempt())
        }
        response
    }

    fun start(slot: Round): Fields {
        val playing = engine.start(uid, paper, slot)
        return mapOf("round" to slot.name, "clues" to playing.clues, "deadline" to playing.deadline.toEpochMilli())
    }

    fun submit(slot: Round, grid: String, key: String): Fields {
        ensure(key.matches(Regex("[a-zA-Z0-9_-]{16,128}")), 400, "INVALID_KEY")
        ensure(grid.matches(Regex("[1-9]{81}")), 400, "INVALID_GRID")
        return engine.submit(uid, paper, slot, grid, key).recordReceipt()
    }

    fun receipt(slot: Round): Fields = engine.recover(uid, paper, slot)?.recordReceipt()
        ?: throw Rejected(404, "NO_RECEIPT")

    fun save(slot: Round, grid: String, revision: Long, notes: String): Fields {
        val clues = paper.archiveGrids().getValue(slot)
        ensure(grid.matches(Regex("[0-9]{81}")) && clues.indices.all { clues[it] == '0' || grid[it] == clues[it] },
            400, "INVALID_GRID")
        // Nine manual pencil bits per cell. No candidates are computed by the server.
        ensure(notes.matches(Regex("[01]{729}")) && grid.indices.all { i ->
            grid[i] == '0' || '1' !in notes.substring(i * 9, i * 9 + 9)
        }, 400, "INVALID_NOTES")
        return db.atomic { tx ->
            val docs = tx.state(true)
            val attempt = checkedAttempt(docs, active(docs))
            val timer = attempt?.rounds?.get(slot)
            ensure(timer != null && timer.solve == null && now >= timer.startedAt && now < timer.deadline &&
                now < attempt.closes && docs[root].required()["pending"] == true, 409, "NOT_PLAYING")
            val old = docs[drafts]?.data?.versioned() ?: record()
            val current = if (slot.name in old) old.fields(slot.name).number("revision") else 0L
            ensure(current == revision, 409, "STALE_DRAFT")
            val next = mapOf("revision" to current + 1, "grid" to grid, "notes" to notes)
            tx.set(drafts, old + (slot.name to next))
            mapOf("revision" to current + 1)
        }
    }

    fun me(registrationOnly: Boolean = false): Fields {
        val docs = db.atomic { it.state(!registrationOnly) }
        val facts = docs[registration].required()
        val entry = facts.enrollment()
        val inactive = facts["withdrawn"] == true ||
            membership.verified(paper.eventId, uid, docs[memberPath])?.binding != entry.publicationId
        val info = entry.publicRegistration() + ("inactive" to inactive)
        if (registrationOnly || inactive) return info
        val attempt = checkedAttempt(docs, active(docs))
        val saved = docs[drafts]?.data?.versioned()
        return info + ("rounds" to Round.entries.map { slot ->
            val timer = attempt?.rounds?.get(slot)
            val status = attempt?.status(slot, now) ?: PuzzleStatus.NOT_STARTED
            buildMap<String, Any> {
                put("round", slot.name)
                put("status", if (now >= entry.closes && timer == null) "EXPIRED" else status.name)
                timer?.let { put("deadline", it.deadline.toEpochMilli()) }
                timer?.receipt?.let { put("receipt", it.recordReceipt()) }
                if (status == PuzzleStatus.IN_PROGRESS) {
                    put("clues", paper.archiveGrids().getValue(slot))
                    if (saved != null && slot.name in saved) {
                        val draft = saved.fields(slot.name)
                        put("draft", mapOf("grid" to draft.text("grid"), "notes" to draft.text("notes"),
                            "revision" to draft.number("revision")))
                    }
                }
            }
        })
    }
}
