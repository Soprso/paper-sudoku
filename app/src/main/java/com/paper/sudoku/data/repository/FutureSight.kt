package com.paper.sudoku.data.repository

import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.board.BoardSession
import com.paper.sudoku.domain.game.PlaySession
import com.paper.sudoku.domain.game.SudokuGameSession
import java.util.UUID

/** Separate from the Pencil catalogue. No Play SKU or grant is enabled in main. */
interface SightInventory {
    fun balance(uid: String): Int
    fun consume(uid: String, attempt: String, operation: UUID): Boolean
    fun assisted(uid: String, attempt: String): Boolean
    fun eraseAccount(uid: String)
}

internal fun supportsSight(mode: GameMode) = mode == GameMode.LEVEL || mode == GameMode.REPLAY

internal fun PlaySession.prepareReveal(spend: (UUID) -> Boolean): SightReveal? = when (this) {
    is BoardSession -> snapshot().puzzle.let { SightReveal(it.geometry, it.solution, spend) }
    is SudokuGameSession -> if (puzzle.dailyDate == null)
        SightReveal(BoardGeometry.CLASSIC, puzzle.solution.values, spend) else null
    else -> null
}

/** One ephemeral presentation. A new UI cannot resume a spent operation. */
internal class SightReveal(
    val geometry: BoardGeometry,
    val digits: List<Int>,
    private val spend: (UUID) -> Boolean
) {
    init {
        require(digits.size == geometry.size * geometry.size && digits.all { it in geometry.digits })
    }

    private val id = UUID.randomUUID()
    private var attempted = false
    private var deadline: Long? = null
    fun finish() { attempted = true; deadline = null }

    // Called only on the UI thread, at the first drawable frame, never on confirmation.
    fun remaining(clock: () -> Long): Long {
        if (!attempted) {
            attempted = true
            if (spend(id)) deadline = clock() + 3_000L
        }
        val end = deadline ?: return 0L
        return (end - clock()).coerceAtLeast(0L)
    }
}
