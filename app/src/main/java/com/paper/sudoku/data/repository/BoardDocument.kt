package com.paper.sudoku.data.repository

import com.paper.sudoku.domain.board.BoardResult
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameStatus
import java.time.LocalDate
import org.json.JSONObject

/** Same unit of reconciliation for local storage, guest claims and Firestore.
 * The lease for a particular open screen is local and never transferred. */
data class BoardDocument(val key: String, val updatedAt: Long, val payload: String) {
    val legacy = key.startsWith("legacy:")
    val data by lazy { JSONObject(payload) }
    val game get() = data.getJSONObject("game")
    val status get() = if (legacy) GameStatus.COMPLETED else GameStatus.valueOf(game.getString("status"))
    val difficulty get() = Difficulty.valueOf(data.getString("difficulty"))
    val elapsed get() = data.getLong("elapsed")
    val previous get() = data.optLong("previous")
    // Never use the mutable last-save timestamp to reorder an existing board.
    val boardOrder get() = data.optLong("boardOrder", updatedAt)
    val noteGeneration get() = data.optLong("noteGeneration").coerceIn(0L, Int.MAX_VALUE.toLong())

    fun result() = BoardResult(
        difficulty, elapsed, previous,
        if (status == GameStatus.COMPLETED) LocalDate.parse(data.getString("day")) else null,
        game.getInt("score"), game.getInt("mistakes"), game.getInt("hints"), data.optBoolean("futureSight")
    )

    fun toMap() = mapOf("key" to key, "updatedAt" to updatedAt, "payload" to payload, "schemaVersion" to 1)

    /** A completion is terminal. Concurrent solves retain one original result;
     * unfinished saves prefer newer revisions, not cumulative point totals. */
    fun merge(other: BoardDocument): BoardDocument {
        require(key == other.key)
        if (this == other) return this
        val done = status == GameStatus.COMPLETED
        val otherDone = other.status == GameStatus.COMPLETED
        // Navigation metadata must never decide which original solve wins.
        val ordering = compareBy<BoardDocument>({ it.updatedAt }, {
            JSONObject(it.payload).apply { remove("boardOrder") }.toString()
        })
        val winner = when {
            done != otherDone -> if (done) this else other
            done -> minOf(this, other, ordering)
            // Concurrent edits can share a counter. Preserve each store's copy
            // until a later edit resolves the fork, even on a skewed clock.
            noteGeneration > 0 && noteGeneration == other.noteGeneration &&
                game.optJSONObject("notes").toString() != other.game.optJSONObject("notes").toString() -> this
            else -> maxOf(this, other, compareBy<BoardDocument> { it.noteGeneration }.then(ordering))
        }
        if (legacy || (!data.has("boardOrder") && !other.data.has("boardOrder"))) return winner
        return winner.copy(payload = JSONObject(winner.payload)
            .put("boardOrder", minOf(boardOrder, other.boardOrder)).toString())
    }

    companion object {
        fun fromMap(map: Map<String, *>, geometry: BoardGeometry = BoardGeometry.MINI): BoardDocument {
            require((map["schemaVersion"] as Number).toInt() == 1)
            val doc = BoardDocument(map["key"] as String, (map["updatedAt"] as Number).toLong(), map["payload"] as String)
            require(doc.updatedAt >= 0)
            if (doc.legacy) {
                require(geometry == BoardGeometry.MINI)
                require(doc.data.getInt("completed") >= 0 && doc.data.getInt("points") >= 0)
            } else {
                val pattern = if (geometry == BoardGeometry.HEX) "[0-9A-G]{256}" else "[0-6]{36}"
                require(doc.key == doc.game.getString("clues") && doc.key.matches(Regex(pattern)))
                val result = doc.result()
                require(result.elapsed >= 0 && result.previousMillis >= 0 && result.score >= 0)
                if (doc.data.has("boardOrder")) require(doc.data.getLong("boardOrder") >= 0)
            }
            return doc
        }
    }
}

internal fun Collection<BoardDocument>.statistics(today: LocalDate = LocalDate.now()): BoardStatistics {
    val old = filter { it.legacy }
    return BoardStatistics(
        filterNot { it.legacy }.sortedWith(compareBy({ it.updatedAt }, { it.key })).map { it.result() },
        old.sumOf { it.data.getInt("completed") },
        old.sumOf { it.data.getInt("points") },
        old.mapNotNull { it.data.optLong("best").takeIf { time -> time > 0 } }.minOrNull(),
        today
    )
}
