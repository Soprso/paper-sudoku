package com.paper.sudoku.data.repository

import androidx.room.*
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.domain.game.PlaySnapshot
import com.paper.sudoku.domain.game.missingCandidates
import com.paper.sudoku.domain.model.BoardGeometry
import java.security.MessageDigest
import java.util.UUID

/** The server retains history. This local outbox permits only one unsettled use per account. */
@Entity(tableName = "pencil_outbox")
data class PencilOperation(
    @PrimaryKey val uid: String,
    val id: String,
    val attempt: String,
    val board: String,
    val input: String,
    val result: String,
    val phase: String = "PREPARED"
) {
    val geometry get() = BoardGeometry.entries.single { it.indices.count() * 5 == result.length }

    fun matchesResult(snapshot: PlaySnapshot) = result == encode(geometry, snapshot, emptyMap())

    fun verifyReceipt() {
        check(attempt.matches(Regex("[0-9a-f]{64}")) && digest(input) == board)
        check(result != input && geometry.pencilResult(input) == result)
    }

    /** A self-contained read-only result, usable even after switching or abandoning puzzles. */
    fun rows(): List<String> {
        val g = geometry
        val count = g.indices.count()
        val grid = g.decode(result.take(count))
        val notes = result.drop(count).chunked(4).map { it.toInt(16) }
        return g.rows.mapIndexed { row, cells ->
            val marks = cells.filter { grid[it] == 0 }.joinToString("   ") { i ->
                val digits = g.digits.filter { notes[i] and (1 shl (it - 1)) != 0 }
                "C${g.col(i) + 1}: ${g.encode(digits).ifEmpty { "–" }}"
            }
            "Row ${row + 1} · ${g.encode(cells.map { grid[it] })}\n$marks"
        }
    }

    companion object {
        private fun digest(value: String) = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

        internal fun classicIdentity(row: GameSessionEntity) =
            "${row.ownerUid}:${row.sessionKey}:${row.initialGrid}:${row.startedAt}"

        private fun encode(geometry: BoardGeometry, snapshot: PlaySnapshot, extra: Map<Int, Set<Int>>) =
            geometry.encode(snapshot.grid) + geometry.indices.joinToString("") { i ->
                (snapshot.cell(i).notes + extra[i].orEmpty()).fold(0) { mask, digit ->
                    mask or (1 shl (digit - 1))
                }.toString(16).uppercase().padStart(4, '0')
            }

        fun plan(uid: String, identity: String, geometry: BoardGeometry, snapshot: PlaySnapshot): PencilOperation? {
            val additions = snapshot.missingCandidates(geometry)
            if (additions.isEmpty()) return null
            val input = encode(geometry, snapshot, emptyMap())
            return PencilOperation(uid, UUID.randomUUID().toString(), digest(identity),
                digest(input), input, encode(geometry, snapshot, additions))
        }
    }
}

@Dao
interface PencilDao {
    @Insert suspend fun insert(op: PencilOperation)
    @Query("SELECT * FROM pencil_outbox WHERE uid = :uid")
    suspend fun pending(uid: String): PencilOperation?
    @Query("UPDATE pencil_outbox SET phase = :next WHERE uid = :uid AND id = :id AND phase = :expected")
    suspend fun transition(uid: String, id: String, expected: String, next: String): Int
    @Query("DELETE FROM pencil_outbox WHERE uid = :uid AND id = :id AND phase = :phase")
    suspend fun remove(uid: String, id: String, phase: String): Int
}
