package com.paper.sudoku.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.board.BoardPuzzle
import com.paper.sudoku.domain.board.BoardSnapshot
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameStatus
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class BoardAttempt(
    val owner: String,
    val id: String,
    val snapshot: BoardSnapshot,
    val elapsed: Long,
    val previousBest: Long?,
    val difficulty: Difficulty,
    val replay: Boolean = false,
    val persistentId: String = id
)

data class BoardCard(val difficulty: Difficulty, val status: GameStatus?)

/** Separate files and leases, shared atomic archive, replay and merge policy. */
abstract class BoardRepository internal constructor(
    private val store: DataStore<Preferences>,
    private val partitions: PartitionState,
    val geometry: BoardGeometry
) {
    private val announcementKey = if (geometry == BoardGeometry.HEX) "hexAnnouncementSeen" else "miniAnnouncementSeen"
    private val hex get() = geometry == BoardGeometry.HEX
    protected abstract fun generate(history: Set<String>): BoardPuzzle
    protected abstract fun evaluate(puzzle: BoardPuzzle): Difficulty
    val active get() = partitions.active
    // Serialize opens with already queued moves, including writes still running
    // after the previous game screen has left the navigation stack.
    private val access = Mutex()

    internal suspend fun eraseAccount(uid: String) = access.withLock {
        require(partitions.retired(uid))
        store.edit { it.remove(stringPreferencesKey(uid)) }
        Unit
    }

    private class Archive(val root: JSONObject) {
        val records = mutableMapOf<String, BoardDocument>()
        init {
            val all = root.optJSONObject("records") ?: JSONObject()
            for (key in all.keys()) {
                val entry = all.getJSONObject(key)
                records[key] = BoardDocument(key, entry.getLong("updatedAt"), entry.getString("payload"))
            }
        }

        fun put(doc: BoardDocument) {
            val saved = if (doc.legacy) doc else {
                val order = records[doc.key]?.let { minOf(it.boardOrder, doc.boardOrder) } ?: doc.boardOrder
                doc.copy(payload = JSONObject(doc.payload).put("boardOrder", order).toString())
            }
            records[doc.key] = saved
            val all = root.optJSONObject("records") ?: JSONObject().also { root.put("records", it) }
            all.put(doc.key, JSONObject().put("updatedAt", saved.updatedAt).put("payload", saved.payload))
        }

        fun live() = records.values.filter { it.status != GameStatus.COMPLETED }
            .maxWithOrNull(compareBy({ it.status == GameStatus.IN_PROGRESS }, { it.updatedAt }, { it.key }))
    }

    private fun document(snapshot: BoardSnapshot, difficulty: Difficulty, elapsed: Long, previous: Long,
                         updatedAt: Long = System.currentTimeMillis()): BoardDocument {
        val payload = JSONObject().put("game", encode(snapshot)).put("difficulty", difficulty.name)
            .put("elapsed", elapsed).put("previous", previous)
        if (snapshot.status == GameStatus.COMPLETED) payload.put("day", LocalDate.now().toString())
        return BoardDocument(snapshot.puzzle.key, updatedAt, payload.toString())
    }

    // v1 stored only totals, a best time, recent clue strings and one game.
    // Freeze those totals once; never invent dates, mistakes or difficulty.
    private fun migrate(archive: Archive) = with(archive) {
        if (hex || root.optInt("version") == 2) return@with
        if (root.has("completed") || root.has("history")) {
            val old = JSONObject().put("completed", root.optInt("completed")).put("points", root.optInt("points"))
                .put("best", root.optLong("best")).put("history", root.optString("history", ""))
            put(BoardDocument("legacy:${UUID.randomUUID()}", 0, old.toString()))
        }
        root.optJSONObject("game")?.let {
            val saved = decode(it)
            put(document(saved, evaluate(saved.puzzle), root.optLong("elapsed"), 0))
        }
        for (key in listOf("game", "elapsed", "completed", "points", "history", "best", "id")) root.remove(key)
        root.put("version", 2)
    }

    private suspend fun <T> update(owner: String, block: Archive.() -> T): T = access.withLock {
        withContext(Dispatchers.Default) {
            val key = stringPreferencesKey(owner)
            var result: Result<T>? = null
            store.edit { prefs ->
                val root = prefs[key]?.let(::JSONObject) ?: JSONObject()
                val archive = Archive(root)
                migrate(archive)
                // Add navigation metadata only. No grids, results or scores change.
                archive.records.values.filter { !it.legacy && !it.data.has("boardOrder") }
                    .toList().forEach(archive::put)
                result = Result.success(archive.block())
                val encoded = root.toString()
                if (!partitions.retired(owner) && encoded != prefs[key]) prefs[key] = encoded
            }
            checkNotNull(result).getOrThrow()
        }
    }

    private fun Archive.prepared(): BoardDocument {
        root.optString("prepared", "").takeIf { it.isNotEmpty() }?.let { payload ->
            val key = JSONObject(payload).getJSONObject("game").getString("clues")
            if (key !in records) return BoardDocument(key, 0, payload)
        }
        val history = records.keys.toMutableSet()
        records.values.filter { it.legacy }.forEach { history += it.data.optString("history").split(',') }
        val puzzle = generate(history)
        val doc = document(BoardSnapshot(puzzle), evaluate(puzzle), 0, 0, 0)
        root.put("prepared", doc.payload)
        return doc
    }

    suspend fun prepare(): BoardCard {
        partitions.awaitReady()
        return update(partitions.current) {
            val live = live()
            BoardCard((live ?: prepared()).difficulty, live?.status)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val changes = partitions.active.onStart { partitions.awaitReady() }.flatMapLatest { owner ->
        store.data.map { it[stringPreferencesKey(owner)] }.distinctUntilChanged().map { owner }
    }

    val home = changes.map { prepare() as BoardCard? }
        .catch { error ->
            // An unreadable Mini save must not prevent opening Classic from Home.
            if (error is IOException || error is org.json.JSONException) emit(null) else throw error
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

    val resumable = changes.map { owner -> update(owner) { live() != null } }.distinctUntilChanged()

    val boardHistory = changes.map { owner ->
        update(owner) {
            val stats = records.values.statistics()
            fun entry(doc: BoardDocument, number: Int, started: Boolean): BoardEntry {
                val clues = doc.game.getString("clues")
                val grid = doc.game.getString("grid")
                val solution = doc.game.getString("solution")
                val empty = clues.indices.count { clues[it] == '0' }
                val filled = clues.indices.count { clues[it] == '0' && grid[it] == solution[it] }
                return BoardEntry(doc.key, number, doc.difficulty, if (started) doc.status else null,
                    filled * 100 / maxOf(1, empty), if (started) doc.game.getInt("score") else null)
            }
            val boards = records.values.filterNot { it.legacy }
                .sortedWith(compareBy({ it.boardOrder }, { it.key }))
                .mapIndexed { index, doc -> entry(doc, stats.legacyCompleted + index + 1, true) }
            val next = entry(prepared(), stats.legacyCompleted + boards.size + 1, false)
            BoardHistory(owner, boards, next,
                live()?.let { doc -> boards.first { it.key == doc.key } } ?: next,
                stats.completed, stats.legacyCompleted, !root.optBoolean(announcementKey))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun acknowledgeAnnouncement(owner: String) = update(owner) {
        root.put(announcementKey, true)
        Unit
    }

    internal suspend fun documents(owner: String) = update(owner) { records.toMap() }

    internal suspend fun clearFinished(owner: String) = update(owner) {
        val all = root.optJSONObject("records")
        records.values.filter { it.status != GameStatus.IN_PROGRESS }.forEach { all?.remove(it.key) }
    }

    suspend fun statistics(owner: String, today: LocalDate = LocalDate.now()) =
        withContext(Dispatchers.Default) { documents(owner).values.statistics(today) }

    internal suspend fun merge(owner: String, incoming: Collection<BoardDocument>) = update(owner) {
        var changed = 0
        for (doc in incoming) {
            if (doc.legacy) require(!hex)
            else require(doc.key == doc.game.getString("clues") && doc.key.length == geometry.indices.count())
            val current = records[doc.key]
            val winner = current?.merge(doc) ?: doc
            if (current != winner) {
                if (!winner.legacy) {
                    val snapshot = decode(winner.game)
                    require(snapshot.hasEarnedScore())
                    if (hex) require(winner.difficulty == evaluate(snapshot.puzzle))
                    if (current != null && (winner.noteGeneration > current.noteGeneration ||
                            winner.game.toString() != current.game.toString()) &&
                        root.optString("openKey") == doc.key) root.remove("id")
                }
                put(winner)
                changed++
            }
        }
        changed
    }

    internal suspend fun hasGuestProgress() = documents(PartitionIds.GUEST).values.any {
        !it.legacy || it.data.optInt("completed") > 0
    }

    internal suspend fun importGuest(uid: String) = merge(uid, documents(PartitionIds.GUEST).values)

    suspend fun open(
        restart: BoardAttempt? = null,
        boardKey: String? = null,
        next: Boolean = false,
        expectedOwner: String? = null,
        continueGuest: Boolean = false
    ): BoardAttempt {
        partitions.awaitReady()
        val owner = if (continueGuest) PartitionIds.GUEST else partitions.current
        check(expectedOwner == null || owner == expectedOwner) { "This board belongs to a different account. Return Home." }
        return update(owner) {
            val doc = if (restart == null) {
                when {
                    boardKey != null -> records[boardKey]
                        ?: prepared().takeIf { it.key == boardKey }
                        ?: error("This board is no longer available. Return Home.")
                    next -> prepared()
                    else -> live() ?: prepared()
                }
            } else {
                check(owner == restart.owner && (restart.replay || root.getString("id") == restart.id))
                records.getValue(restart.snapshot.puzzle.key).also {
                    check(restart.replay || it.status == GameStatus.FAILED)
                }
            }
            val saved = decode(doc.game)
            val replay = doc.status == GameStatus.COMPLETED || restart?.replay == true
            val snapshot = if (restart == null && !replay) saved else BoardSnapshot(saved.puzzle)
            val elapsed = if (restart == null && !replay) doc.elapsed else 0L
            val previous = doc.previous + if (restart == null) 0L else doc.elapsed
            val id = UUID.randomUUID().toString()
            val attempts = root.optJSONObject("attempts") ?: JSONObject().also { root.put("attempts", it) }
            val persistentId = if (restart != null) id else attempts.optString(doc.key, id)
            if (!replay) {
                attempts.put(doc.key, persistentId)
                root.put("openKey", doc.key)
                root.put("id", id)
                if (doc.updatedAt == 0L) root.remove("prepared")
                var started = document(snapshot, doc.difficulty, elapsed, previous,
                    maxOf(System.currentTimeMillis(), doc.updatedAt + 1))
                started = started.withGeneration(doc.noteGeneration +
                    if (restart != null && doc.noteGeneration > 0) 1 else 0)
                if (doc.updatedAt == 0L) {
                    val order = maxOf(started.updatedAt,
                        (records.values.filterNot { it.legacy }.maxOfOrNull { it.boardOrder } ?: 0) + 1)
                    started = started.copy(payload = JSONObject(started.payload).put("boardOrder", order).toString())
                }
                put(started)
            }
            BoardAttempt(owner, id, snapshot, elapsed, records.values.statistics().best, doc.difficulty, replay, persistentId)
        }
    }

    private fun BoardDocument.withGeneration(value: Long) = if (value == 0L) this else
        copy(payload = JSONObject(payload).put("noteGeneration", value).toString())

    internal suspend fun applied(op: PencilOperation): Boolean = withContext(Dispatchers.Default) {
        val prefs = store.data.first()
        listOf(op.uid, PartitionIds.GUEST).any { owner ->
            prefs[stringPreferencesKey(owner)]?.let(::JSONObject)?.optJSONObject("delivered")
                ?.optString(op.uid) == op.id
        }
    }

    suspend fun save(attempt: BoardAttempt, snapshot: BoardSnapshot, elapsed: Long,
                     pencil: PencilOperation? = null, futureSight: Boolean = false): Boolean = update(attempt.owner) {
        if (attempt.replay) return@update false
        require(snapshot.puzzle.geometry == geometry && attempt.snapshot.puzzle == snapshot.puzzle)
        require(elapsed >= 0 && snapshot.hasEarnedScore())
        val current = records[snapshot.puzzle.key] ?: return@update false
        if (root.optString("id") != attempt.id || current.status == GameStatus.COMPLETED) return@update false
        // An offline device can restore a later position while this screen is
        // still open. A delayed autosave must not remove irreversible moves.
        if (snapshot.status != GameStatus.COMPLETED) {
            val stored = current.game
            val grid = stored.getString("grid")
            if (elapsed < current.elapsed || snapshot.hintsUsed < stored.getInt("hints") ||
                (current.status == GameStatus.FAILED && snapshot.status != GameStatus.FAILED) ||
                grid.indices.any { grid[it].toString() == geometry.symbol(snapshot.puzzle.solution[it]) && !snapshot.correct(it) }
            ) return@update false
        }
        if (pencil != null) {
            check(pencil.phase == "CONFIRMED" && pencil.matchesResult(snapshot))
            val delivered = root.optJSONObject("delivered") ?: JSONObject().also { root.put("delivered", it) }
            check(delivered.optString(pencil.uid) != pencil.id)
            val plan = PencilOperation.plan(pencil.uid, attempt.persistentId, geometry, decode(current.game))
            check(plan?.copy(id = pencil.id, phase = pencil.phase) == pencil)
            delivered.put(pencil.uid, pencil.id)
        }
        val changed = current.noteGeneration > 0 && snapshot.notes != decode(current.game).notes
        val next = document(snapshot, current.difficulty, elapsed, current.previous,
            maxOf(System.currentTimeMillis(), current.updatedAt + 1))
            .withGeneration(current.noteGeneration + if (pencil != null || changed) 1 else 0)
        put(if (futureSight) next.copy(payload = next.data.put("futureSight", true).toString()) else next)
        if (snapshot.status == GameStatus.COMPLETED) root.remove("id")
        true
    }

    private fun encode(s: BoardSnapshot): JSONObject {
        fun marks(map: Map<Int, Set<Int>>) = JSONObject().apply {
            map.forEach { (i, digits) -> put(i.toString(), geometry.encode(digits)) }
        }
        return JSONObject().put("clues", s.puzzle.key).put("solution", geometry.encode(s.puzzle.solution))
            .put("grid", geometry.encode(s.grid)).put("notes", marks(s.notes)).put("removed", marks(s.removed))
            .put("hinted", s.hinted.joinToString(",")).put("mistakes", s.mistakes)
            .put("hints", s.hintsUsed).put("score", s.score).put("status", s.status.name)
    }

    private fun decode(json: JSONObject): BoardSnapshot {
        fun grid(key: String) = geometry.decode(json.getString(key))
        fun marks(key: String): Map<Int, Set<Int>> {
            val obj = json.getJSONObject(key)
            return obj.keys().asSequence().associate { i ->
                i.toInt() to geometry.decode(obj.getString(i)).toSet()
            }
        }
        return BoardSnapshot(
            puzzle = BoardPuzzle(grid("clues"), grid("solution"), geometry), grid = grid("grid"),
            notes = marks("notes"), removed = marks("removed"),
            hinted = json.getString("hinted").split(',').filter { it.isNotEmpty() }.map { it.toInt() }.toSet(),
            mistakes = json.getInt("mistakes"), hintsUsed = json.getInt("hints"),
            score = json.getInt("score"), status = GameStatus.valueOf(json.getString("status"))
        )
    }
}
