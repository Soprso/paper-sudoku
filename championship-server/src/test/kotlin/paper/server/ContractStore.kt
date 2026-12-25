package paper.server

import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import java.time.*
import kotlin.random.Random

/** Firestore contract double: atomic visibility, create preconditions, no reads after
 * writes, and an injectable discarded transaction followed by a fresh callback. */
internal class ContractStore : Database {
    val docs = mutableMapOf<String, Document>()
    var conflict: (() -> Unit)? = null
    var denyCreate: String? = null
    private var generation = 0
    @Synchronized override fun expiredCosmeticSessions(before: Long, limit: Int) =
        docs.filter { (path, doc) ->
            path.substringBeforeLast('/') == "cosmeticRewardSessions" && doc.data.number("expires") < before
        }.keys.take(limit).map { it.substringAfterLast('/') }
    override fun read(path: String) = docs[path]
    override fun closurePage(scan: ClosureScan, after: String?, limit: Int) =
        docs.filter { (path, doc) ->
            path.substringBeforeLast('/') == scan.collection &&
                (scan != ClosureScan.PENDING || doc.data["pending"] == true)
        }.keys.map { it.substringAfterLast('/') }.filter { after == null || it > after }.sorted().take(limit)
    override fun matching(collection: String, field: String, value: String) =
        docs.filter { (path, row) -> path.substringBeforeLast('/') == collection && row.data[field] == value }
            .keys.map { it.substringAfterLast('/') }
    override fun eraseTree(path: String) {
        docs.keys.removeIf { it == path || it.startsWith("$path/") }
    }

    override fun list(collection: String, after: String?, pending: Boolean?, limit: Int): List<String> {
        val ids = docs.filter { (path, doc) ->
            path.substringBeforeLast('/') == collection && (pending == null || doc.data["pending"] == pending)
        }.keys.map { it.substringAfterLast('/') }
        return (if (pending == true) ids.sorted() else ids.sortedDescending())
            .filter { after == null || it < after }.take(limit)
    }

    @Synchronized override fun <T> atomic(operation: (Transaction) -> T): T {
        val writes = mutableMapOf<String, Document>()
        val deletes = mutableSetOf<String>()
        val result = operation(object : Transaction {
            override fun delete(path: String) { deletes += path }
            override fun read(paths: List<String>): Map<String, Document> {
                check(writes.isEmpty() && deletes.isEmpty()) { "Read after write" }
                return paths.mapNotNull { path -> docs[path]?.let { path to it } }.toMap()
            }
            override fun create(path: String, fields: Fields) {
                check(path !in docs && path !in writes && path != denyCreate)
                set(path, fields)
            }
            override fun set(path: String, fields: Fields) {
                check(path.split('/').size % 2 == 0)
                writes[path] = Document(fields, docs[path]?.generation ?: (++generation).toString())
            }
            override fun update(path: String, fields: Fields) = set(path, docs.getValue(path).data + fields)
        })
        conflict?.let {
            conflict = null
            it()
            return atomic(operation)
        }
        docs.putAll(writes)
        docs.keys.removeAll(deletes)
        return result
    }

    fun join(uid: String, name: String = "Fox") {
        val publicId = (uid + "x".repeat(20)).take(20)
        atomic { tx ->
            tx.create(member(uid), mapOf("id" to publicId, "name" to name))
            tx.create("globalPlayers/$publicId", mapOf("score" to 1234L, "name" to name))
            tx.set("${user(uid)}/meta/statistics", mapOf("totalScore" to 1234L))
        }
    }
}

internal class TestClock(var time: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC
    override fun instant() = time
    override fun withZone(zone: ZoneId): Clock = fixed(time, zone)
}

internal class Fixture {
    val week = ChampionshipWeek(LocalDate.parse("2026-12-19"))
    val id = week.id
    val clock = TestClock(week.registrationOpens.minusSeconds(7200))
    val db = ContractStore()
    private val bindings = Membership(ByteArray(32) { it.toByte() })
    fun restart() = Events(db, bindings, clock, Random(617)::nextLong)
    val events = restart()
    init {
        db.join("alice")
        db.join("bob")
        events.reconcile()
    }
    val paper = checkNotNull(events.read(id))
    fun player(uid: String = "alice") = events.participation(id, uid, clock.instant())
    fun register(uid: String = "alice"): Fields {
        if (clock.time < week.registrationOpens) clock.time = week.registrationOpens
        return player(uid).register("Asia/Kolkata", paper.version)
    }
    fun answer(round: Round): String = SudokuSolver.solve(
        SudokuBoard.fromGridString(paper.archiveGrids().getValue(round))
    )!!.toGridString()
    fun finish(uid: String) {
        register(uid)
        Round.entries.forEach {
            player(uid).start(it)
            player(uid).submit(it, answer(it), KEY)
        }
    }
}

internal const val KEY = "original-attempt-1234"
