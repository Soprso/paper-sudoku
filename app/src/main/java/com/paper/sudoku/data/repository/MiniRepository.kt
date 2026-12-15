package com.paper.sudoku.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.domain.mini.MiniDifficulty
import com.paper.sudoku.domain.mini.MiniGenerator
import com.paper.sudoku.domain.mini.MiniPuzzle
import com.paper.sudoku.domain.mini.MiniSnapshot
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.Difficulty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import java.time.LocalDate

private val Context.miniGames by preferencesDataStore("mini_sudoku")

data class MiniAttempt(
    val owner: String,
    val id: String,
    val snapshot: MiniSnapshot,
    val elapsed: Long,
    val previousBest: Long?,
    val difficulty: Difficulty,
    val replay: Boolean = false
)

data class MiniCard(val difficulty: Difficulty, val status: GameStatus?)

/** Classic Room rows accept 81 cells only. Mini uses the same owner and sync
 * lifecycle, with its existing DataStore as the atomic local store. */
class MiniRepository internal constructor(
    private val store: DataStore<Preferences>,
    private val partitions: PartitionState
) {
    constructor(context: Context, partitions: PartitionState) : this(context.applicationContext.miniGames, partitions)
    val active get() = partitions.active
    // Serialize opens with already queued moves, including writes still running
    // after the previous game screen has left the navigation stack.
    private val access = Mutex()

    private class Archive(val root: JSONObject) {
        val records = mutableMapOf<String, MiniDocument>()
        init {
            val all = root.optJSONObject("records") ?: JSONObject()
            for (key in all.keys()) {
                val entry = all.getJSONObject(key)
                records[key] = MiniDocument(key, entry.getLong("updatedAt"), entry.getString("payload"))
            }
        }

        fun put(doc: MiniDocument) {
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

    private fun document(snapshot: MiniSnapshot, difficulty: Difficulty, elapsed: Long, previous: Long,
                         updatedAt: Long = System.currentTimeMillis()): MiniDocument {
        val payload = JSONObject().put("game", encode(snapshot)).put("difficulty", difficulty.name)
            .put("elapsed", elapsed).put("previous", previous)
        if (snapshot.status == GameStatus.COMPLETED) payload.put("day", LocalDate.now().toString())
        return MiniDocument(snapshot.puzzle.key, updatedAt, payload.toString())
    }

    // v1 stored only totals, a best time, recent clue strings and one game.
    // Freeze those totals once; never invent dates, mistakes or difficulty.
    private fun migrate(archive: Archive) = with(archive) {
        if (root.optInt("version") == 2) return@with
        if (root.has("completed") || root.has("history")) {
            val old = JSONObject().put("completed", root.optInt("completed")).put("points", root.optInt("points"))
                .put("best", root.optLong("best")).put("history", root.optString("history", ""))
            put(MiniDocument("legacy:${UUID.randomUUID()}", 0, old.toString()))
        }
        root.optJSONObject("game")?.let {
            val saved = decode(it)
            put(document(saved, MiniDifficulty.evaluate(saved.puzzle), root.optLong("elapsed"), 0))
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
                if (encoded != prefs[key]) prefs[key] = encoded
            }
            checkNotNull(result).getOrThrow()
        }
    }

    private fun Archive.prepared(): MiniDocument {
        root.optString("prepared", "").takeIf { it.isNotEmpty() }?.let { payload ->
            val key = JSONObject(payload).getJSONObject("game").getString("clues")
            if (key !in records) return MiniDocument(key, 0, payload)
        }
        val history = records.keys.toMutableSet()
        records.values.filter { it.legacy }.forEach { history += it.data.optString("history").split(',') }
        val puzzle = MiniGenerator().generate(history)
        val doc = document(MiniSnapshot(puzzle), MiniDifficulty.evaluate(puzzle), 0, 0, 0)
        root.put("prepared", doc.payload)
        return doc
    }

    suspend fun prepare(): MiniCard {
        partitions.awaitReady()
        return update(partitions.current) {
            val live = live()
            MiniCard((live ?: prepared()).difficulty, live?.status)
        }
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val changes = partitions.active.onStart { partitions.awaitReady() }.flatMapLatest { owner ->
        store.data.map { it[stringPreferencesKey(owner)] }.distinctUntilChanged().map { owner }
    }

    val home = changes.map { prepare() as MiniCard? }
        .catch { error ->
            // An unreadable Mini save must not prevent opening Classic from Home.
            if (error is IOException || error is org.json.JSONException) emit(null) else throw error
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

    val resumable = changes.map { owner -> update(owner) { live() != null } }.distinctUntilChanged()

    val boardHistory = changes.map { owner ->
        update(owner) {
            val stats = records.values.statistics()
            fun entry(doc: MiniDocument, number: Int, started: Boolean): MiniBoardEntry {
                val clues = doc.game.getString("clues")
                val grid = doc.game.getString("grid")
                val solution = doc.game.getString("solution")
                val empty = clues.indices.count { clues[it] == '0' }
                val filled = clues.indices.count { clues[it] == '0' && grid[it] == solution[it] }
                return MiniBoardEntry(doc.key, number, doc.difficulty, if (started) doc.status else null,
                    filled * 100 / maxOf(1, empty), if (started) doc.game.getInt("score") else null)
            }
            val boards = records.values.filterNot { it.legacy }
                .sortedWith(compareBy({ it.boardOrder }, { it.key }))
                .mapIndexed { index, doc -> entry(doc, stats.legacyCompleted + index + 1, true) }
            val next = entry(prepared(), stats.legacyCompleted + boards.size + 1, false)
            MiniBoardHistory(owner, boards, next,
                live()?.let { doc -> boards.first { it.key == doc.key } } ?: next,
                stats.completed, stats.legacyCompleted, !root.optBoolean("miniAnnouncementSeen"))
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    suspend fun acknowledgeAnnouncement(owner: String) = update(owner) {
        root.put("miniAnnouncementSeen", true)
        Unit
    }

    internal suspend fun documents(owner: String) = update(owner) { records.toMap() }

    internal suspend fun clearFinished(owner: String) = update(owner) {
        val all = root.optJSONObject("records")
        records.values.filter { it.status != GameStatus.IN_PROGRESS }.forEach { all?.remove(it.key) }
    }

    suspend fun statistics(owner: String, today: LocalDate = LocalDate.now()) =
        withContext(Dispatchers.Default) { documents(owner).values.statistics(today) }

    internal suspend fun merge(owner: String, incoming: Collection<MiniDocument>) = update(owner) {
        var changed = 0
        for (doc in incoming) {
            val current = records[doc.key]
            val winner = current?.merge(doc) ?: doc
            if (current != winner) {
                if (!winner.legacy) require(decode(winner.game).hasEarnedScore())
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
        restart: MiniAttempt? = null,
        boardKey: String? = null,
        next: Boolean = false,
        expectedOwner: String? = null
    ): MiniAttempt {
        partitions.awaitReady()
        val owner = partitions.current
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
            val snapshot = if (restart == null && !replay) saved else MiniSnapshot(saved.puzzle)
            val elapsed = if (restart == null && !replay) doc.elapsed else 0L
            val previous = doc.previous + if (restart == null) 0L else doc.elapsed
            val id = UUID.randomUUID().toString()
            if (!replay) {
                root.put("id", id)
                if (doc.updatedAt == 0L) root.remove("prepared")
                var started = document(snapshot, doc.difficulty, elapsed, previous,
                    maxOf(System.currentTimeMillis(), doc.updatedAt + 1))
                if (doc.updatedAt == 0L) {
                    val order = maxOf(started.updatedAt,
                        (records.values.filterNot { it.legacy }.maxOfOrNull { it.boardOrder } ?: 0) + 1)
                    started = started.copy(payload = JSONObject(started.payload).put("boardOrder", order).toString())
                }
                put(started)
            }
            MiniAttempt(owner, id, snapshot, elapsed, records.values.statistics().best, doc.difficulty, replay)
        }
    }

    suspend fun save(attempt: MiniAttempt, snapshot: MiniSnapshot, elapsed: Long): Boolean = update(attempt.owner) {
        if (attempt.replay) return@update false
        require(attempt.snapshot.puzzle == snapshot.puzzle)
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
                grid.indices.any { grid[it].digitToInt() == snapshot.puzzle.solution[it] && !snapshot.correct(it) }
            ) return@update false
        }
        put(document(snapshot, current.difficulty, elapsed, current.previous,
            maxOf(System.currentTimeMillis(), current.updatedAt + 1)))
        if (snapshot.status == GameStatus.COMPLETED) root.remove("id")
        true
    }

    private fun encode(s: MiniSnapshot): JSONObject {
        fun marks(map: Map<Int, Set<Int>>) = JSONObject().apply {
            map.forEach { (i, digits) -> put(i.toString(), digits.joinToString("")) }
        }
        return JSONObject().put("clues", s.puzzle.key).put("solution", s.puzzle.solution.joinToString(""))
            .put("grid", s.grid.joinToString("")).put("notes", marks(s.notes)).put("removed", marks(s.removed))
            .put("hinted", s.hinted.joinToString(",")).put("mistakes", s.mistakes)
            .put("hints", s.hintsUsed).put("score", s.score).put("status", s.status.name)
    }

    private fun decode(json: JSONObject): MiniSnapshot {
        fun grid(key: String) = json.getString(key).map { it.digitToInt() }
        fun marks(key: String): Map<Int, Set<Int>> {
            val obj = json.getJSONObject(key)
            return obj.keys().asSequence().associate { i ->
                i.toInt() to obj.getString(i).map { it.digitToInt() }.toSet()
            }
        }
        return MiniSnapshot(
            puzzle = MiniPuzzle(grid("clues"), grid("solution")), grid = grid("grid"),
            notes = marks("notes"), removed = marks("removed"),
            hinted = json.getString("hinted").split(',').filter { it.isNotEmpty() }.map { it.toInt() }.toSet(),
            mistakes = json.getInt("mistakes"), hintsUsed = json.getInt("hints"),
            score = json.getInt("score"), status = GameStatus.valueOf(json.getString("status"))
        )
    }
}
