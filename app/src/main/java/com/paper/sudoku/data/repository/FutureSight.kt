package com.paper.sudoku.data.repository

import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.board.BoardSession
import com.paper.sudoku.domain.game.PlaySession
import com.paper.sudoku.domain.game.SudokuGameSession
import java.util.UUID

/** A server snapshot for display. No Play SKU or client-side allowance. */
data class SightBalance(val uid: String, val count: Int?, val revision: Long)

interface SightInventory {
    val balances: kotlinx.coroutines.flow.StateFlow<SightBalance?>
    suspend fun refresh(uid: String)
    suspend fun consume(uid: String, attempt: String, operation: UUID): Boolean
    fun assisted(uid: String, attempt: String): Boolean
    fun eraseAccount(uid: String)
}

internal fun supportsSight(mode: GameMode) = mode == GameMode.LEVEL || mode == GameMode.REPLAY

internal fun PlaySession.prepareReveal(spend: suspend (UUID) -> Boolean): SightReveal? = when (this) {
    is BoardSession -> snapshot().puzzle.let { SightReveal(it.geometry, it.solution, spend) }
    is SudokuGameSession -> if (puzzle.dailyDate == null)
        SightReveal(BoardGeometry.CLASSIC, puzzle.solution.values, spend) else null
    else -> null
}

/** One ephemeral presentation. A new UI cannot resume a spent operation. */
internal class SightReveal(
    val geometry: BoardGeometry,
    val digits: List<Int>,
    private val spend: suspend (UUID) -> Boolean
) {
    init {
        require(digits.size == geometry.size * geometry.size && digits.all { it in geometry.digits })
    }

    private val id = UUID.randomUUID()
    private var attempted = false
    private var deadline: Long? = null
    fun finish() { finished = true; deadline = null }

    private var finished = false
    private var authorized = false

    suspend fun authorize(): Boolean {
        if (attempted || finished) return false
        attempted = true
        authorized = spend(id) && !finished
        return authorized
    }

    // Only the first protected, drawable frame starts the three-second clock.
    fun remaining(clock: () -> Long): Long {
        if (finished || !authorized) return 0L
        if (deadline == null) deadline = clock() + 3_000L
        val end = deadline ?: return 0L
        return (end - clock()).coerceAtLeast(0L)
    }
}
