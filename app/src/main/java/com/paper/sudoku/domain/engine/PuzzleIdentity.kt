package com.paper.sudoku.domain.engine

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.SudokuBoard
import java.nio.ByteBuffer
import java.security.MessageDigest

/** Versioned, domain-separated inputs. No arithmetic relationship between levels and retries. */
internal object PuzzleSeeds {
    fun level(difficulty: Difficulty, level: Int) = derive("level", difficulty, level.toLong())
    fun daily(difficulty: Difficulty, epochDay: Long) = derive("daily", difficulty, epochDay)

    fun candidate(difficulty: Difficulty, request: Long, retry: Int) =
        if (retry == 0) request else derive("candidate", difficulty, request, retry)

    fun attempt(difficulty: Difficulty, candidate: Long, attempt: Int) =
        derive("attempt", difficulty, candidate, attempt)

    private fun derive(namespace: String, difficulty: Difficulty, key: Long, index: Int = 0): Long {
        val input = "paper-sudoku:v2:$namespace:${difficulty.name}:$key:$index"
        return ByteBuffer.wrap(sha256(input)).long
    }
}

private fun sha256(value: String): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.US_ASCII))

/** Hash givens only, in the same row-major, zero-for-empty format used by Room. */
internal fun puzzleFingerprint(grid: String): ByteArray = requireNotNull(storedFingerprint(grid))

/** An unreadable legacy row must not block creation of unrelated boards. */
internal fun storedFingerprint(grid: String): ByteArray? {
    val normalized = grid.replace('.', '0').filter { it in '0'..'9' }
    if (normalized.length != SudokuBoard.CELL_COUNT) return null
    return sha256(normalized)
}
