package paper.server

import com.paper.sudoku.championship.Paper
import com.paper.sudoku.championship.PaperArchive
import com.paper.sudoku.championship.PaperGenerator
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.DayOfWeek.SATURDAY
import java.time.temporal.TemporalAdjusters.nextOrSame
import java.util.concurrent.ConcurrentHashMap

internal class Events(
    val db: Database, val membership: Membership, val clock: Clock,
    private val seed: () -> Long = java.security.SecureRandom()::nextLong,
    private val participantLimit: Int = Settings.DEFAULT_CHAMPIONSHIP_PARTICIPANT_LIMIT
) : PaperArchive {
    init {
        require(participantLimit in Settings.MIN_CHAMPIONSHIP_PARTICIPANT_LIMIT..Settings.MAX_CHAMPIONSHIP_PARTICIPANT_LIMIT)
    }
    val history = History(db, membership)
    private val cache = ConcurrentHashMap<String, Paper>()
    private val generator = PaperGenerator(this, clock, seed = seed)

    override fun read(eventId: String): Paper? {
        val path = event(eventId)
        return cache[eventId] ?: synchronized(cache) {
            cache[eventId] ?: db.read("$path/private/paper")?.data?.paper(eventId)?.also {
                if (cache.size >= 3) cache.clear()
                cache[eventId] = it
            }
        }
    }

    override fun createBeforeOpening(paper: Paper): Paper {
        val id = paper.week.id
        check(paper.eventId == id)
        val root = event(id)
        val archive = paper.recordPaper()
        db.atomic { tx ->
            if (tx.get(root) == null) {
                val at = clock.millis()
                check(at < paper.week.opens.toEpochMilli())
                tx.create("$root/private/paper", archive)
                tx.create(root, record("pending" to true, "void" to false, "version" to paper.version,
                    "validated" to false, "roster" to emptyList<String>(), "opens" to paper.week.opens.toEpochMilli(),
                    "registrationOpens" to paper.week.registrationOpens.toEpochMilli(),
                    "closes" to paper.week.closes.toEpochMilli(),
                    "validationAt" to paper.validationAt.toEpochMilli(), "resultsAt" to paper.week.resultsAt.toEpochMilli(),
                    "capacity" to participantLimit.toLong()))
                tx.create("$root/audit/prepared", record("at" to at, "version" to paper.version))
            }
        }
        // A concurrent preparer may have won; always read back the committed paper.
        return checkNotNull(read(id))
    }

    fun status(id: String, now: Instant): Fields {
        val week = week(id)
        val meta = db.read(event(id))?.data?.versioned()
        val capacity = meta?.participantCapacity() ?: participantLimit
        val reserved = meta?.roster()?.size ?: 0
        val legacySchedule = meta != null && "registrationOpens" !in meta
        val registrationOpens = meta?.eventInstant(
            "registrationOpens", if (legacySchedule) week.opens else week.registrationOpens
        ) ?: week.registrationOpens
        val opens = meta?.eventInstant("opens", week.opens) ?: week.opens
        val closes = meta?.eventInstant("closes", meta?.eventInstant("validationAt", week.closes)
            ?: week.closes) ?: week.closes
        val validationAt = meta?.eventInstant("validationAt", closes) ?: closes
        val resultsAt = meta?.eventInstant("resultsAt", week.resultsAt) ?: week.resultsAt
        check(capacity in Settings.MIN_CHAMPIONSHIP_PARTICIPANT_LIMIT..Settings.MAX_CHAMPIONSHIP_PARTICIPANT_LIMIT)
        check(reserved <= capacity)
        val phase = when {
            meta?.get("void") == true -> "VOID"
            meta == null && now >= opens -> "UNAVAILABLE"
            else -> when {
                meta == null -> "UPCOMING"
                legacySchedule -> week.status(
                    now, validationAt, true, meta["pending"] == false &&
                        meta["publishedAt"] is Long && meta.instant("publishedAt") <= now
                ).name
                now < registrationOpens -> "UPCOMING"
                now < opens -> "REGISTRATION"
                now < validationAt -> "PLAYING"
                now < resultsAt || meta["pending"] != false -> "VALIDATION"
                else -> "PUBLISHED"
            }
        }
        return buildMap {
            put("eventId", id)
            put("status", phase)
            put("registrationOpens", registrationOpens.toEpochMilli())
            put("opens", opens.toEpochMilli())
            put("closes", closes.toEpochMilli())
            put("resultsAt", resultsAt.toEpochMilli())
            put("capacity", capacity.toLong())
            put("reservedSeats", reserved.toLong())
            put("remainingSeats", (capacity - reserved).toLong())
            put("soldOut", reserved >= capacity)
            if (meta != null) put("version", meta.text("version"))
            put("rounds", Round.entries.map { mapOf("round" to it.name, "seconds" to it.seconds, "base" to it.base) })
        }
    }

    fun participation(id: String, uid: String, at: Instant): Participation =
        Participation(db, membership, read(id) ?: throw Rejected(404, "NOT_PREPARED"), uid, at)

    /** Operator-only CLI operation. The missing pending field excludes void events
     * from both pending and published queries. Never delete attempts or the archive. */
    fun voidUnpublished(id: String, incident: String) {
        require(incident.matches(Regex("[A-Za-z0-9_-]{4,64}")))
        val root = event(id)
        db.atomic { tx ->
            val meta = tx.get(root).required()
            if (meta["void"] == true) return@atomic
            check(meta["pending"] == true && tx.get("$root/private/settlement") == null)
            tx.set(root, (meta - "pending") + ("void" to true))
            tx.create("$root/audit/void", record("incident" to incident, "at" to clock.millis()))
        }
    }

    /** One pass, callable after a restart or missed schedule. No in-memory work queue
     * is authoritative. Return the next useful wake-up time while the host is awake. */
    fun reconcile(): Instant {
        val now = clock.instant()
        var next = now.plusSeconds(3600)
        val saturday = now.atZone(ZoneId.of("Asia/Kolkata")).toLocalDate().with(nextOrSame(SATURDAY))
        val candidate = ChampionshipWeek(saturday)
        val upcoming = if (now < candidate.opens) candidate else ChampionshipWeek(saturday.plusWeeks(1))
        var failed = false
        fun job(stage: String, block: () -> Unit) {
            try { block() } catch (e: Exception) {
                failed = true
                log("job_failed", stage, e.javaClass.simpleName)
            }
        }
        // Recover older events first; a corrupt event must not prevent the next preparation.
        val pending = db.list("championships", pending = true)
        for (id in pending) job("reconcile") {
            val meta = db.read(event(id)).required()
            if (meta["void"] == true) return@job
            val validation = meta.instant("validationAt")
            val publication = week(id).resultsAt
            when {
                now < validation -> next = minOf(next, validation)
                now < publication && meta["validated"] == true -> next = minOf(next, publication)
                else -> {
                    val action = Publication(db, membership, checkNotNull(read(id)), now)
                    if (meta["validated"] != true) action.validate()
                    if (now >= publication) action.publish() else next = minOf(next, publication)
                }
            }
        }
        job("prepare") { generator.prepare(upcoming) }
        return if (failed || pending.size == 10) now.plusSeconds(300) else next
    }
}
