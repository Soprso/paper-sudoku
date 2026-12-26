package com.paper.sudoku.presentation.game

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.withFrameNanos
import android.util.Log
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.model.BoardGeometry

private const val WAVE_LOG_TAG = "SudokuWave"

/**
 * A validated unit completion emitted by the game state machine: a row, a
 * column, a 3x3 subgrid, or any combination of the three finished by the same
 * entry.
 *
 * [puzzleKey] plus the unit index forms the stable identity of a unit, so the
 * presentation layer can guarantee that each unit animates only once for the
 * lifetime of a puzzle.
 */
data class LineCompletionEvent(
    val puzzleKey: String,
    val row: Int? = null,
    val column: Int? = null,
    val subgrid: Int? = null,
    val scoreEvents: List<ScoreEvent> = emptyList(),
    val geometry: BoardGeometry = BoardGeometry.CLASSIC,
    val celebrateBoard: Boolean = false,
    val sourceCell: Int? = null
) {
    fun rowCells(): List<Int> =
        row?.let { geometry.rows.getOrNull(it) }.orEmpty()

    fun columnCells(): List<Int> =
        column?.let { geometry.columns.getOrNull(it) }.orEmpty()

    /**
     * The nine cells of the completed subgrid in the exact spiral order:
     * centre → middle-left → top-left → top-middle → top-right →
     * middle-right → bottom-right → bottom-middle → bottom-left.
     */
    fun subgridCells(): List<Int> {
        if (geometry == BoardGeometry.CLASSIC) return subgridSpiralCells(subgrid)
        val cells = subgrid?.let { geometry.boxes.getOrNull(it) } ?: return emptyList()
        if (geometry == BoardGeometry.HEX) {
            return listOf(9, 5, 6, 10, 14, 13, 12, 8, 4, 0, 1, 2, 3, 7, 11, 15).map { cells[it] }
        }
        // Start at the lower middle and curl clockwise around the 2×3 box.
        return listOf(4, 3, 0, 1, 2, 5).map { cells[it] }
    }

    /**
     * Returns a copy containing only the units that have not been animated yet
     * for this puzzle, and records the accepted units in [seen].
     */
    fun takeUnseen(seen: MutableSet<String>): LineCompletionEvent? {
        val newRow = row?.takeIf { it in geometry.rows.indices && seen.add("$puzzleKey:row:$it") }
        val newColumn = column?.takeIf { it in geometry.columns.indices && seen.add("$puzzleKey:col:$it") }
        val newSubgrid = subgrid?.takeIf { it in geometry.boxes.indices && seen.add("$puzzleKey:box:$it") }
        return if (newRow == null && newColumn == null && newSubgrid == null) {
            null
        } else {
            copy(row = newRow, column = newColumn, subgrid = newSubgrid)
        }
    }
}

/**
 * Returns the exact 9-step spiral cell sequence for a 3x3 subgrid.
 * Visual order (number = animation position):
 * ┌──────────┬──────────┬──────────┐
 * │    3     │    4     │    5     │
 * ├──────────┼──────────┼──────────┤
 * │    2     │    1     │    6     │
 * ├──────────┼──────────┼──────────┤
 * │    9     │    8     │    7     │
 * └──────────┴──────────┴──────────┘
 */
internal fun subgridSpiralCells(subgrid: Int?): List<Int> {
    if (subgrid == null || subgrid !in 0..8) return emptyList()
    val startRow = (subgrid / 3) * 3
    val startCol = (subgrid % 3) * 3
    return SUBGRID_SPIRAL_RELATIVE_CELLS.map { (relativeRow, relativeColumn) ->
        val absoluteRow = startRow + relativeRow
        val absoluteColumn = startCol + relativeColumn
        absoluteRow * 9 + absoluteColumn
    }
}

internal val SUBGRID_SPIRAL_RELATIVE_CELLS = listOf(
    1 to 1, // 1: Centre
    1 to 0, // 2: Middle-left
    0 to 0, // 3: Top-left
    0 to 1, // 4: Top-middle
    0 to 2, // 5: Top-right
    1 to 2, // 6: Middle-right
    2 to 2, // 7: Bottom-right
    2 to 1, // 8: Bottom-middle
    2 to 0  // 9: Bottom-left
)

/** A single animated frame for one cell: highlight strength and number scale. */
internal data class CellWaveFrame(
    val highlight: Float,
    val scale: Float
)

/** Delay between the starts of neighbouring cells. */
internal const val CELL_DELAY_MS = 80

/**
 * A short beat so the freshly entered number finishes its own fade/scale-in
 * before the unit starts celebrating. Applied once, before the first phase.
 */
internal const val WAVE_START_DELAY_MS = 190
internal const val SCALE_UP_MS = 125f
internal const val SCALE_DOWN_MS = 155f
internal const val GLOW_IN_MS = 100f

/** The number has settled by now, so the blue wash starts to recede. */
internal const val GLOW_FADE_OUT_START_MS = SCALE_UP_MS + SCALE_DOWN_MS
internal const val GLOW_FADE_OUT_MS = 180f
internal const val CELL_TOTAL_MS = GLOW_FADE_OUT_START_MS + GLOW_FADE_OUT_MS

/** Peak number scale for every animated cell; graphics-layer only, no layout shift. */
internal const val WAVE_PEAK_SCALE = 1.45f

private const val NANOS_PER_MS = 1_000_000f

private fun ease(progress: Float): Float =
    FastOutSlowInEasing.transform(progress.coerceIn(0f, 1f))

/**
 * Pure timing curve for one cell, exposed for tests. The highlight fades in
 * while the number rises to its peak, holds, then both settle gently.
 */
internal fun waveFrameAt(elapsedMs: Float, peakScale: Float = WAVE_PEAK_SCALE): CellWaveFrame {
    val t = elapsedMs.coerceAtLeast(0f)
    val scale = when {
        t < SCALE_UP_MS -> 1f + (peakScale - 1f) * ease(t / SCALE_UP_MS)
        t < GLOW_FADE_OUT_START_MS ->
            peakScale - (peakScale - 1f) * ease((t - SCALE_UP_MS) / SCALE_DOWN_MS)
        else -> 1f
    }
    val highlight = when {
        t < GLOW_IN_MS -> ease(t / GLOW_IN_MS)
        t < GLOW_FADE_OUT_START_MS -> 1f
        t < CELL_TOTAL_MS ->
            1f - ease((t - GLOW_FADE_OUT_START_MS) / GLOW_FADE_OUT_MS)
        else -> 0f
    }
    return CellWaveFrame(highlight = highlight, scale = scale)
}

/**
 * The centralized coordinator's pure core: splits one [LineCompletionEvent]
 * into strictly ordered, strictly disjoint animation phases.
 *
 * Priority (later phases only ever animate what earlier phases skipped):
 * 1. row wave (left → right)
 * 2. column wave (top → bottom)
 * 3. subgrid spiral (centre out)
 *
 * Because every cell is dropped from a later phase once an earlier phase took
 * it, no cell ever runs two animations of the same property at the same time,
 * and each cell animates exactly once per event.
 */
internal fun buildCompletionPhases(event: LineCompletionEvent): List<List<Int>> {
    val animated = LinkedHashSet<Int>()
    val phases = mutableListOf<List<Int>>()
    for (cells in listOf(event.rowCells(), event.columnCells(), event.subgridCells())) {
        val fresh = cells.filter { animated.add(it) }
        if (fresh.isNotEmpty()) phases += fresh
    }
    return phases
}

/**
 * Starts each cell in input order, waiting between starts (not waiting for
 * each animation to finish). This is shared by the production coordinator and
 * tests so the order assertion exercises the real scheduling path.
 */
internal suspend fun scheduleCellStarts(
    cells: List<Int>,
    staggerMs: Long = CELL_DELAY_MS.toLong(),
    onStart: suspend (cell: Int, position: Int) -> Unit
) {
    cells.forEachIndexed { index, cell ->
        onStart(cell, index)
        if (index != cells.lastIndex) delay(staggerMs)
    }
}

/**
 * Plays the completed units in priority order: the row wave first, then the
 * column wave, then the subgrid spiral. Each phase suspends until every one
 * of its cells has fully settled before the next phase may begin, so the box
 * spiral never runs concurrently with row or column waves.
 */
internal suspend fun playCompletionWave(
    event: LineCompletionEvent,
    glow: SnapshotStateMap<Int, Float>,
    scale: SnapshotStateMap<Int, Float>
) = playCompletionWave(
    event = event,
    glow = glow,
    scale = scale,
    onScorePopup = {},
    onCellStart = {}
)

internal suspend fun playCompletionWave(
    event: LineCompletionEvent,
    glow: SnapshotStateMap<Int, Float>,
    scale: SnapshotStateMap<Int, Float>,
    onScorePopup: suspend (ScoreEvent) -> Unit,
    onCellStart: (cell: Int) -> Unit = {}
) {
    val phases = buildCompletionPhases(event)
    if (phases.isEmpty()) return
    val phaseTypes = buildList {
        if (event.rowCells().isNotEmpty()) add(ScoreEventType.ROW_COMPLETION)
        if (event.columnCells().isNotEmpty()) add(ScoreEventType.COLUMN_COMPLETION)
        if (event.subgridCells().isNotEmpty()) add(ScoreEventType.SUBGRID_COMPLETION)
    }
    try {
        for ((phaseIndex, phase) in phases.withIndex()) {
            val completedType = phaseTypes[phaseIndex]
            playPhase(
                cells = phase,
                phaseName = when (completedType) {
                    ScoreEventType.ROW_COMPLETION -> "ROW"
                    ScoreEventType.COLUMN_COMPLETION -> "COLUMN"
                    else -> "BOX_SPIRAL"
                },
                event = event,
                glow = glow,
                scale = scale,
                onCellStart = onCellStart
            )
            event.scoreEvents.filter { it.type == completedType }.forEach { onScorePopup(it) }
        }
        if (event.celebrateBoard) {
            event.scoreEvents.filter { it.type == ScoreEventType.PUZZLE_COMPLETION }.forEach { onScorePopup(it) }
            // Share the frame clock and timing curve across a whole diagonal.
            // A Hex victory previously woke up to 256 coroutines on every frame.
            val g = event.geometry
            val start = withFrameNanos { it }
            val last = 2 * (g.size - 1)
            var elapsed = 0f
            do {
                val previous = elapsed
                elapsed = (withFrameNanos { it } - start) / NANOS_PER_MS
                for (diagonal in 0..last) {
                    val offset = diagonal * 45f
                    if (elapsed < offset || previous >= offset + CELL_TOTAL_MS) continue
                    val frame = waveFrameAt(elapsed - offset)
                    for (row in maxOf(0, diagonal - g.size + 1)..minOf(diagonal, g.size - 1)) {
                        val i = row * g.size + diagonal - row
                        glow[i] = frame.highlight
                        scale[i] = frame.scale
                    }
                }
            } while (elapsed < last * 45f + CELL_TOTAL_MS)
            delay(300)
        }
    } finally {
        LinkedHashSet<Int>().apply {
            if (event.celebrateBoard) addAll(event.geometry.indices)
            addAll(event.rowCells())
            addAll(event.columnCells())
            addAll(event.subgridCells())
        }.forEach {
            glow.remove(it)
            scale.remove(it)
        }
    }
}

/**
 * Animates one phase: cell i starts [CELL_DELAY_MS] after cell i-1, and the
 * call suspends until the phase's last cell has finished.
 */
private suspend fun playPhase(
    cells: List<Int>,
    phaseName: String,
    event: LineCompletionEvent,
    glow: SnapshotStateMap<Int, Float>,
    scale: SnapshotStateMap<Int, Float>,
    onCellStart: (cell: Int) -> Unit
) {
    val startBase = withFrameNanos { it } + WAVE_START_DELAY_MS * 1_000_000L
    coroutineScope {
        // Keep the longer 16-cell phases inside the existing completion window.
        val stagger = if (event.geometry == BoardGeometry.HEX) 38L else CELL_DELAY_MS.toLong()
        scheduleCellStarts(cells, stagger) { cell, index ->
            launch {
                animateCell(
                    cell = cell,
                    startAt = startBase + index * stagger * 1_000_000L,
                    glow = glow,
                    scale = scale,
                    pulse = cell != event.sourceCell,
                    onStarted = if (phaseName == "BOX_SPIRAL") {
                        {
                            onCellStart(cell)
                            val box = event.subgrid ?: -1
                            val boxRow = event.geometry.boxTop(box)
                            val boxCol = event.geometry.boxLeft(box)
                            val absoluteRow = event.geometry.row(cell)
                            val absoluteCol = event.geometry.col(cell)
                            if (Log.isLoggable(WAVE_LOG_TAG, Log.DEBUG)) {
                                Log.d(
                                    WAVE_LOG_TAG,
                                    "BOX_SPIRAL_START puzzle=${event.puzzleKey} box=$box " +
                                        "relative=(${absoluteRow - boxRow},${absoluteCol - boxCol}) " +
                                        "absolute=($absoluteRow,$absoluteCol) index=$cell " +
                                        "position=${index + 1} phase=$phaseName"
                                )
                            }
                        }
                    } else {
                        { onCellStart(cell) }
                    }
                )
            }
        }
    }
}

private suspend fun animateCell(
    cell: Int,
    startAt: Long,
    glow: SnapshotStateMap<Int, Float>,
    scale: SnapshotStateMap<Int, Float>,
    pulse: Boolean = true,
    onStarted: (() -> Unit)? = null
) {
    var now = withFrameNanos { it }
    while (now < startAt) {
        now = withFrameNanos { it }
    }
    onStarted?.invoke()
    while (true) {
        val elapsedMs = (now - startAt) / NANOS_PER_MS
        val frame = waveFrameAt(elapsedMs)
        glow[cell] = frame.highlight
        if (pulse) scale[cell] = frame.scale
        if (elapsedMs >= CELL_TOTAL_MS) break
        now = withFrameNanos { it }
    }
}
