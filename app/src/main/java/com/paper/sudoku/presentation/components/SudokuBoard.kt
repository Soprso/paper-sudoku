package com.paper.sudoku.presentation.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import com.paper.sudoku.domain.model.SudokuCell
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.presentation.game.LockBubbleEvent
import com.paper.sudoku.presentation.game.HintBulbEvent
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.game.studio.LocalBoardPalette
import com.paper.sudoku.presentation.game.studio.LocalBoardShape
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.opticalSp
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SudokuBoard(
    cells: List<SudokuCell>,
    selectedIndex: Int?,
    highlightedNumber: Int,
    highlightMatchingNumbers: Boolean,
    highlightMistakes: Boolean,
    showConflictWarnings: Boolean,
    errorIndices: Set<Int>,
    conflictIndices: Set<Int>,
    /**
     * Temporary cells highlighted by the current hint: the relevant row,
     * column or box, and (from the reasoning level onward) the target cell.
     * Purely presentational; never affects game state.
     */
    hintFocusIndices: Set<Int> = emptySet(),
    hintTargetIndex: Int? = null,
    /**
     * Pair/pattern cells for elimination hints. Rendered as a sage/blue wash
     * with an accent outline, purely for the lifetime of the hint card.
     */
    hintPatternIndices: Set<Int> = emptySet(),
    /** Cells from which the current hint removes at least one candidate. */
    hintEliminationIndices: Set<Int> = emptySet(),
    /**
     * Temporary candidate digits to draw inside hint cells. This never reads or
     * writes [SudokuCell.notes]; it is a presentation overlay only.
     */
    hintCandidateOverlay: Map<Int, Set<Int>> = emptyMap(),
    /** Candidates struck out in the overlay as the hint's logical elimination. */
    hintEliminatedCandidates: Map<Int, Set<Int>> = emptyMap(),
    lineGlow: Map<Int, Float> = emptyMap(),
    lineScale: Map<Int, Float> = emptyMap(),
    scorePopups: List<ScoreEvent> = emptyList(),
    onScorePopupFinished: (String) -> Unit = {},
    onCellClick: (Int) -> Unit,
    /**
     * Identifier of the board load that produced [cells]. Each non-zero
     * value the board has not yet presented replays the one-time loading
     * presentation: every visible number - original clues, restored player
     * entries and hint fills - reveals progressively centre-outward, and
     * [onRevealStart] fires once. 0 (the default) disables the
     * presentation: the board is shown complete immediately.
     */
    boardLoadId: Int = 0,
    /** Event requesting the "locked cell" speech bubble; null = no bubble. */
    lockBubble: LockBubbleEvent? = null,
    /** Called when the bubble animation finishes so the caller can clear its state. */
    onLockBubbleFinished: () -> Unit = {},
    /**
     * Event requesting the contextual hint bulb, rendered inside the
     * currently selected cell; null = none.
     */
    hintBulb: HintBulbEvent? = null,
    /** Called when the bulb animation finishes so the caller can clear its state. */
    onHintBulbFinished: () -> Unit = {},
    /**
     * Fired exactly once per board load, on the same frame the first
     * number begins its reveal animation. Callers use it to start the
     * one-time loading sound so audio and animation start together. Never
     * called when [boardLoadId] is 0 or when the load has already been
     * presented (recomposition, modal return, mid-session review entry).
     */
    onRevealStart: () -> Unit = {},
    geometry: BoardGeometry = BoardGeometry.CLASSIC,
    championship: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    val styled = LocalBoardPalette.current?.classic == false
    val outline = if (championship) RoundedCornerShape(0.dp) else LocalBoardShape.current
    val n = geometry.size
    val selectedRow = selectedIndex?.let(geometry::row)
    val selectedCol = selectedIndex?.let(geometry::col)
    val selectedBox = selectedIndex?.let(geometry::box)
    val selectedValue = selectedIndex?.let { cells.getOrNull(it)?.value } ?: 0
    // The hint bulb anchors to the selected cell while its reminder is on
    // screen; that cell's content is briefly de-emphasised behind it.
    val hintIndex = hintBulb?.index
    val effectiveNumber = when {
        selectedValue in geometry.digits -> selectedValue
        highlightedNumber in geometry.digits -> highlightedNumber
        else -> 0
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .shadow(8.dp, outline)
            .clip(outline)
            .background(colors.paperElevated)
            .border(2.dp, colors.outerLine.copy(alpha = 0.7f), outline)
    ) {
        // The board fills the width its caller allows (call sites cap it on large
        // screens), so the drawn grid and the computed font sizes stay in sync.
        val cellWidth = maxWidth / n
        val density = LocalDensity.current
        val cellPx = with(density) { cellWidth.toPx() }
        val numberSize = with(density) {
            if (geometry == BoardGeometry.HEX) (cellPx * 0.68f).toSp()
            else (cellPx * 0.65f / density.fontScale).coerceAtLeast(9f).toSp()
        }
        val givenNumberSize = with(density) {
            if (geometry == BoardGeometry.HEX) (cellPx * 0.73f).toSp()
            else (cellPx * 0.70f / density.fontScale).coerceAtLeast(9f).toSp()
        }
        val noteSize = with(density) {
            if (geometry == BoardGeometry.HEX) (cellPx * 0.19f).toSp()
            else (cellPx * 0.22f / density.fontScale).coerceAtLeast(6f).toSp()
        }
        // Slightly larger than player pencil notes so hint candidates stay
        // readable without changing the normal board rendering.
        val hintCandidateSize = with(density) {
            if (geometry == BoardGeometry.HEX) (cellPx * 0.2f).toSp()
            else (cellPx * 0.24f / density.fontScale).coerceAtLeast(7f).toSp()
        }

        // Spotlight region for the current hint step. A placement spotlights
        // its unit until the target cell is revealed, then the cell itself; an
        // elimination spotlights the shared unit until its pattern/affected
        // cells are explained. This is derived only from the hint presentation
        // data supplied by the existing highlight model.
        val spotlightIndices = when {
            hintPatternIndices.isNotEmpty() || hintEliminationIndices.isNotEmpty() ->
                hintPatternIndices + hintEliminationIndices
            hintTargetIndex != null && hintTargetIndex in geometry.indices ->
                setOf(hintTargetIndex)
            else -> hintFocusIndices
        }
        var previousSpotlight by remember { mutableStateOf<Set<Int>>(emptySet()) }
        var currentSpotlight by remember { mutableStateOf<Set<Int>>(emptySet()) }
        val spotlightFade = remember { Animatable(1f) }
        LaunchedEffect(spotlightIndices) {
            if (spotlightIndices == currentSpotlight) return@LaunchedEffect
            previousSpotlight = currentSpotlight
            currentSpotlight = spotlightIndices
            spotlightFade.snapTo(0f)
            spotlightFade.animateTo(
                targetValue = 1f,
                animationSpec = tween(240, easing = FastOutSlowInEasing)
            )
        }

        // Centre-outward reveal order, snapshotted once per board load from
        // every visible number - original clues, restored player entries and
        // hint fills - so the loading presentation shows the board's full
        // saved state. Keyed to [boardLoadId] (not [cells]) so in-game moves
        // never retrigger the sequence; a fresh composition of an already
        // loaded board re-snapshots from the current cells but presents it
        // as complete (see [revealed] below), so nothing replays.
        val revealOrder = remember(boardLoadId) {
            val center = (n - 1) / 2f
            geometry.indices
                .filter { cells[it].value != 0 }
                .sortedBy { index ->
                    val row = geometry.row(index) - center
                    val col = geometry.col(index) - center
                    row * row + col * col
                }
        }

        // Once the loading animation completes, every cell that was in the
        // initial reveal set is marked as "loaded" and will appear immediately
        // in subsequent recompositions. Cells populated by gameplay after load
        // (hints, manual entries) are always visible immediately.
        var revealed by remember(boardLoadId, revealOrder) {
            mutableStateOf(if (boardLoadId == 0) revealOrder.toSet() else emptySet())
        }

        // Track whether the loading animation has finished for this board load.
        // Once true, all cells that started with a value are visible (either
        // via progressive reveal or because boardLoadId is 0 for non-loaded boards).
        val loadingComplete = remember(boardLoadId) {
            mutableStateOf(boardLoadId == 0 || revealed.size == revealOrder.size)
        }

        LaunchedEffect(boardLoadId, revealOrder) {
            if (boardLoadId == 0 || revealed.containsAll(revealOrder)) {
                loadingComplete.value = true
                return@LaunchedEffect
            }
            // Hold one frame with nothing revealed so the hidden state is drawn,
            // then stagger the centre-outward reveal.
            delay(80)
            // Fire the audio hook on the same frame the first number begins
            // its reveal, so the one-time loading sound and the animation
            // start together. The effect is keyed to the board-load
            // sequence, so this fires exactly once per genuine load and
            // never on resume, return, recomposition, or mid-session review
            // entry.
            onRevealStart()
            for (batch in revealOrder.chunked(if (geometry == BoardGeometry.HEX) 6 else 1)) {
                revealed = revealed + batch
                delay(25)
            }
            loadingComplete.value = true
        }

        val selection = remember { Animatable(1f) }
        LaunchedEffect(selectedIndex) {
            if (geometry != BoardGeometry.CLASSIC && selectedIndex != null) {
                selection.snapTo(0f)
                selection.animateTo(1f, tween(160, easing = FastOutSlowInEasing))
            }
        }
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val cell = size.width / n
            // Base wash.
            drawRect(colors.gridBackground)

            for (index in geometry.indices) {
                val row = geometry.row(index)
                val col = geometry.col(index)
                val cellValue = cells[index].value
                val isSelected = index == selectedIndex
                val isRelated = selectedIndex != null &&
                    (row == selectedRow || col == selectedCol ||
                        geometry.box(index) == selectedBox)
                val isMatching = highlightMatchingNumbers && effectiveNumber != 0 &&
                    cellValue == effectiveNumber

                var fill: Color? = null
                if (isRelated && !isMatching) fill = colors.relatedCell
                if (isMatching) fill = if (styled && isSelected) colors.matchingCell else colors.matchingNumberCell
                // Matching selection keeps its sage interior; the pink outline
                // below remains the strongest selection cue.
                if (isSelected && !isMatching) fill = colors.pinkAccentSoft
                if (highlightMistakes && index in errorIndices) {
                    fill = if (styled) colors.errorWash else blend(fill ?: colors.gridBackground, colors.error, 0.28f)
                }
                if (cells[index].hinted) {
                    fill = if (styled) colors.hintWash else blend(fill ?: colors.gridBackground, colors.hint, 0.10f)
                }
                // Hint highlighting: the relevant unit gets a faint sage wash,
                // the deduced cell (later levels) a stronger blue wash.
                if (index in hintFocusIndices) {
                    fill = blend(fill ?: colors.gridBackground, colors.sageAccent, 0.16f)
                }
                if (index in hintEliminationIndices && index !in hintPatternIndices) {
                    fill = blend(fill ?: colors.gridBackground, colors.error, 0.10f)
                }
                if (index in hintPatternIndices) {
                    fill = blend(fill ?: colors.gridBackground, colors.accent, 0.18f)
                }
                if (index == hintTargetIndex) {
                    fill = blend(fill ?: colors.gridBackground, colors.accent, 0.22f)
                }
                if (fill != null) {
                    drawRect(
                        color = fill,
                        topLeft = Offset(col * cell, row * cell),
                        size = Size(cell + 0.7f, cell + 0.7f)
                    )
                }
            }

            // Completion wave: a soft sage-green wash travels cell by cell. Drawn
            // under the grid lines so the paper grid stays crisp.
            if (lineGlow.isNotEmpty()) {
                for ((index, rawIntensity) in lineGlow) {
                    val intensity = rawIntensity.coerceIn(0f, 1f)
                    if (intensity <= 0f || index !in geometry.indices) continue
                    val row = geometry.row(index)
                    val col = geometry.col(index)
                    drawRect(
                        color = colors.completionHighlight.copy(alpha = 0.75f * intensity),
                        topLeft = Offset(col * cell, row * cell),
                        size = Size(cell + 0.7f, cell + 0.7f)
                    )
                }
            }

            // Thin and thick grid lines - subgrid boundaries are stronger visually
            val thin = 0.6.dp.toPx().coerceAtLeast(0.8f)
            val thick = 2.2.dp.toPx().coerceAtLeast(1.8f)
            val outerStroke = 2.5.dp.toPx().coerceAtLeast(2.0f)
            for (i in 0..n) {
                val isOuter = i == 0 || i == n
                fun stroke(isThick: Boolean) = when {
                    isOuter -> outerStroke
                    isThick -> thick
                    else -> thin
                }
                fun lineColor(isThick: Boolean) = when {
                    isOuter -> colors.outerLine
                    isThick -> colors.lineThick
                    else -> colors.lineThin.copy(alpha = 0.7f)
                }
                val pos = i * cell
                val vertical = i % geometry.boxWidth == 0
                val horizontal = i % geometry.boxHeight == 0
                drawLine(
                    color = lineColor(vertical),
                    start = Offset(pos, 0f),
                    end = Offset(pos, size.height),
                    strokeWidth = stroke(vertical)
                )
                drawLine(
                    color = lineColor(horizontal),
                    start = Offset(0f, pos),
                    end = Offset(size.width, pos),
                    strokeWidth = stroke(horizontal)
                )
            }

            // Selected outline with pink accent, drawn over the grid so it stays crisp.
            if (selectedIndex != null) {
                val row = geometry.row(selectedIndex)
                val col = geometry.col(selectedIndex)
                val inset = 1.5.dp.toPx() + (1f - selection.value) * cell * 0.08f
                drawRect(
                    color = colors.pinkAccent,
                    topLeft = Offset(col * cell + inset, row * cell + inset),
                    size = Size(cell - inset * 2, cell - inset * 2),
                    style = Stroke(width = 2.dp.toPx())
                )
                // Subtle inner glow
                val innerInset = 3.5.dp.toPx()
                drawRect(
                    color = colors.pinkAccentSoft,
                    topLeft = Offset(col * cell + innerInset, row * cell + innerInset),
                    size = Size(cell - innerInset * 2, cell - innerInset * 2),
                    style = Stroke(width = 1.dp.toPx())
                )
            }

            // Hint target outline: a crisp blue frame on the deduced cell once
            // the reasoning level (or the revealed answer) is on screen.
            if (hintTargetIndex != null && hintTargetIndex in geometry.indices) {
                val row = geometry.row(hintTargetIndex)
                val col = geometry.col(hintTargetIndex)
                val inset = 1.5.dp.toPx()
                drawRect(
                    color = colors.accent,
                    topLeft = Offset(col * cell + inset, row * cell + inset),
                    size = Size(cell - inset * 2, cell - inset * 2),
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            // Elimination-hint overlays: a solid blue frame marks the pattern
            // cells, and a softer red frame marks cells whose candidates are
            // removed. Cells that are both keep the stronger pattern frame.
            for (index in hintPatternIndices) {
                if (index !in geometry.indices) continue
                val row = geometry.row(index)
                val col = geometry.col(index)
                val inset = 1.5.dp.toPx()
                drawRect(
                    color = colors.accent,
                    topLeft = Offset(col * cell + inset, row * cell + inset),
                    size = Size(cell - inset * 2, cell - inset * 2),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
            for (index in hintEliminationIndices) {
                if (index !in geometry.indices || index in hintPatternIndices) continue
                val row = geometry.row(index)
                val col = geometry.col(index)
                val inset = 2.dp.toPx()
                drawRect(
                    color = colors.error.copy(alpha = 0.65f),
                    topLeft = Offset(col * cell + inset, row * cell + inset),
                    size = Size(cell - inset * 2, cell - inset * 2),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }

            // Conflict indicator: a small red tick in the lower-right corner.
            if (showConflictWarnings) {
                for (index in conflictIndices) {
                    if (index !in geometry.indices) continue
                    val row = geometry.row(index)
                    val col = geometry.col(index)
                    val center = Offset(
                        x = (col + 1) * cell - cell * 0.18f,
                        y = (row + 1) * cell - cell * 0.18f
                    )
                    drawCircle(
                        color = colors.error,
                        radius = (cell * 0.065f).coerceAtLeast(1.4f),
                        center = center
                    )
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            for (row in 0 until n) {
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    for (col in 0 until n) {
                        val index = row * n + col
                        val cell = cells[index]
                        val isSelected = index == selectedIndex
                        val interactionSource = remember { MutableInteractionSource() }
                        val description = buildString {
                            append("Row ${row + 1}, column ${col + 1}")
                            when {
                                cell.value != 0 -> {
                                    append(", ${geometry.symbol(cell.value)}")
                                    if (cell.given) append(", given")
                                    if (cell.hinted) append(", hint")
                                }

                                cell.notes.isNotEmpty() -> {
                                    append(", notes ${cell.notes.sorted().joinToString(" ", transform = geometry::symbol)}")
                                }

                                else -> append(", empty")
                            }
                            if (index in errorIndices) append(", incorrect")
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .testTag("sudoku_cell_$index")
                                .semantics {
                                    contentDescription = description
                                    selected = isSelected
                                }
                                .clickable(
                                    interactionSource = interactionSource,
                                    indication = null
                                ) { onCellClick(index) },
                            contentAlignment = Alignment.Center
                        ) {
                            CellContent(
                                geometry = geometry,
                                cell = cell,
                                index = index,
                                revealed = revealed,
                                numberSize = numberSize,
                                givenNumberSize = givenNumberSize,
                                noteSize = noteSize,
                                numberScale = lineScale[index] ?: 1f,
                                isError = highlightMistakes && index in errorIndices,
                                isConflict = showConflictWarnings && index in conflictIndices,
                                dimmed = index == hintIndex,
                                candidateOverlay = hintCandidateOverlay[index],
                                eliminatedCandidates = hintEliminatedCandidates[index].orEmpty(),
                                emphasizedCandidates = index in hintPatternIndices,
                                candidateSize = hintCandidateSize
                            )
                        }
                    }
                }
            }
        }

        // Hint spotlight: wash the non-relevant cells with the paper colour so
        // the active row/column/box, target cell or pair pattern stays bright.
        // The layer is purely visual and has no pointer input, so taps pass
        // straight through to the cell grid below.
        if (currentSpotlight.isNotEmpty() || previousSpotlight.isNotEmpty()) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                val cell = size.width / n
                val fade = spotlightFade.value.coerceIn(0f, 1f)
                val baseAlpha = 0.62f
                val current = currentSpotlight
                val previous = previousSpotlight
                val entering = previous.isEmpty() && current.isNotEmpty()
                val exiting = current.isEmpty() && previous.isNotEmpty()

                for (index in geometry.indices) {
                    val inCurrent = index in current
                    val inPrevious = index in previous
                    val alpha = when {
                        exiting -> baseAlpha * (1f - fade)
                        entering -> if (inCurrent) 0f else baseAlpha * fade
                        inCurrent && inPrevious -> 0f
                        inCurrent -> baseAlpha * (1f - fade)
                        inPrevious -> baseAlpha * fade
                        else -> baseAlpha
                    }
                    if (alpha <= 0.001f) continue
                    val row = geometry.row(index)
                    val col = geometry.col(index)
                    drawRect(
                        color = colors.paperElevated.copy(alpha = alpha),
                        topLeft = Offset(col * cell, row * cell),
                        size = Size(cell + 0.7f, cell + 0.7f)
                    )
                }
            }
        }

        // Board-local overlay uses the live board dimensions, so popup anchors
        // track responsive resizing without changing any cell layout.
        scorePopups.forEach { popup ->
            val (rowFraction, columnFraction) = scorePopupAnchor(popup, geometry)
            val centerY = (maxHeight * rowFraction)
                .coerceIn(75.dp, (maxHeight - 40.dp).coerceAtLeast(75.dp))
            val centerX = (maxWidth * columnFraction)
                .coerceIn(35.dp, (maxWidth - 35.dp).coerceAtLeast(35.dp))
            Box(
                Modifier
                    .offset(
                        x = centerX - 30.dp,
                        y = centerY - 14.dp
                    )
                    .wrapContentSize()
            ) {
                FloatingScorePopup(popup, onScorePopupFinished)
            }
        }

        // Locked-cell speech bubble overlay
        lockBubble?.let { event ->
            LockCellBubble(
                geometry = geometry,
                event = event,
                boardSize = minOf(maxWidth, maxHeight),
                onFinished = onLockBubbleFinished
            )
        }

        // Contextual hint bulb overlay: a small glowing bulb centered inside
        // the selected cell, clipped to it. It refreshes (never stacks) on
        // each new event and dismisses itself when its animation finishes.
        hintBulb?.let { event ->
            HintBulb(
                geometry = geometry,
                event = event,
                boardSize = minOf(maxWidth, maxHeight),
                onFinished = onHintBulbFinished
            )
        }
    }
}

private fun scorePopupAnchor(event: ScoreEvent, geometry: BoardGeometry): Pair<Float, Float> {
    val n = geometry.size
    val index = event.sourceCell
    if (index != null && index in geometry.indices) {
        return ((geometry.row(index) + 0.5f) / n) to ((geometry.col(index) + 0.5f) / n)
    }
    val unit = event.structureIndex ?: n / 2
    return when (event.type) {
        ScoreEventType.ROW_COMPLETION -> ((unit + 0.5f) / n) to 0.5f
        ScoreEventType.COLUMN_COMPLETION -> 0.5f to ((unit + 0.5f) / n)
        ScoreEventType.SUBGRID_COMPLETION -> {
            val row = geometry.boxTop(unit) + geometry.boxHeight / 2f
            val col = geometry.boxLeft(unit) + geometry.boxWidth / 2f
            (row / n) to (col / n)
        }
        else -> 0.5f to 0.5f
    }
}

@Composable
fun FloatingScorePopup(
    event: ScoreEvent,
    onFinished: (String) -> Unit
) {
    val colors = LocalSudokuColors.current
    val progress = remember(event.id) { Animatable(0f) }
    LaunchedEffect(event.id) {
        progress.animateTo(
            1f,
            animationSpec = tween(
                durationMillis = 1000,
                easing = FastOutSlowInEasing
            )
        )
        onFinished(event.id)
    }
    Box(
        modifier = Modifier
            .graphicsLayer {
                val p = progress.value
                alpha = if (p < 0.45f) 1f else (1f - (p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                scaleX = when {
                    p < 0.25f -> 0.75f + (1.05f - 0.75f) * (p / 0.25f)
                    else -> 1.05f - 0.05f * ((p - 0.25f) / 0.75f).coerceIn(0f, 1f)
                }
                scaleY = scaleX
                translationY = -40.dp.toPx() * p
            }
            .clip(RoundedCornerShape(8.dp))
            .background(colors.sageAccentSoft)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (event.type == ScoreEventType.PUZZLE_COMPLETION) {
            // The +200 completion reward keeps its original ink styling.
            Text(
                text = "+${event.amount}",
                color = colors.ink,
                fontFamily = HandwrittenFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = opticalSp(28f, OpticalTier.Display),
                lineHeight = opticalSp(30f, OpticalTier.Display),
                maxLines = 1
            )
        } else {
            // +10 / +50 pop-ups: the theme's blue accent as a single filled text.
            Text(
                text = "+${event.amount}",
                color = colors.accent,
                fontFamily = HandwrittenFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = opticalSp(22f, OpticalTier.Display),
                lineHeight = opticalSp(24f, OpticalTier.Display),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun CellContent(
    geometry: BoardGeometry,
    cell: SudokuCell,
    index: Int,
    revealed: Set<Int>,
    numberSize: androidx.compose.ui.unit.TextUnit,
    givenNumberSize: androidx.compose.ui.unit.TextUnit,
    noteSize: androidx.compose.ui.unit.TextUnit,
    candidateSize: androidx.compose.ui.unit.TextUnit,
    numberScale: Float,
    isError: Boolean,
    isConflict: Boolean,
    candidateOverlay: Set<Int>? = null,
    eliminatedCandidates: Set<Int> = emptySet(),
    emphasizedCandidates: Boolean = false,
    dimmed: Boolean = false
) {
    val colors = LocalSudokuColors.current
    var flashCorrect by remember { mutableStateOf(false) }
    // While the hint bulb floats over this cell, its number/notes are briefly
    // de-emphasised so the bulb reads clearly; the content fades back when
    // the bulb is dismissed (or the cell changes).
    val dimAlpha by animateFloatAsState(
        targetValue = if (dimmed) 0.15f else 1f,
        animationSpec = tween(
            durationMillis = if (dimmed) 160 else 220,
            easing = FastOutSlowInEasing
        ),
        label = "cell-dim-$index"
    )
    LaunchedEffect(cell.value) {
        if (!cell.given && !cell.hinted && cell.value != 0 && !isError && !cell.isError) {
            flashCorrect = true
            delay(360)
            flashCorrect = false
        } else {
            flashCorrect = false
        }
    }

    AnimatedContent(
        targetState = cell.value,
        transitionSpec = {
            (fadeIn(tween(150)) + scaleIn(tween(180), initialScale = 0.72f)) togetherWith
                fadeOut(tween(90))
        },
        label = "cell-value"
    ) { value ->
        if (value != 0) {
            // Cells that appear during board loading (given clues, restored player
            // entries, restored hints) participate in the progressive reveal. Cells
            // populated by *current* gameplay operations (new hints, manual entries)
            // must appear immediately and bypass the reveal animation.
            val isRevealTarget = (cell.given || cell.hinted || index in revealed)
            val isGameplayValue = cell.hinted && index !in revealed
            // Must be composed unconditionally so the animation node exists from the
            // first frame; it simply animates 0→1 when the index enters `revealed`.
            val revealProgress by animateFloatAsState(
                targetValue = if (isRevealTarget && !isGameplayValue) (if (revealed.contains(index)) 1f else 0f) else 1f,
                animationSpec = tween(
                    durationMillis = 250,
                    easing = FastOutSlowInEasing
                ),
                label = "cell-reveal-$index"
            )
            // Cells in the reveal set appear progressively; gameplay-introduced
            // values and non-given cells that weren't in the initial set are
            // visible immediately.
            val revealedYet = isGameplayValue || !isRevealTarget || revealed.contains(index)
            if (revealedYet) {
                val color = when {
                    cell.hinted -> colors.hint
                    isError -> colors.error
                    cell.given -> colors.fixedClue
                    flashCorrect -> colors.sageAccent
                    else -> colors.userNumber
                }
                val baseScale = if (isRevealTarget && !isGameplayValue) 0.8f + 0.2f * revealProgress else 1f
                Text(
                    text = geometry.symbol(value),
                    fontFamily = if (geometry != BoardGeometry.CLASSIC) HandwrittenFamily else null,
                    modifier = Modifier
                        .graphicsLayer {
                            alpha = dimAlpha * (if (isRevealTarget && !isGameplayValue) revealProgress else 1f)
                            scaleX = baseScale * numberScale
                            scaleY = baseScale * numberScale
                        },
                    fontSize = if (cell.given) givenNumberSize else numberSize,
                    lineHeight = numberSize,
                    fontWeight = if (cell.given) FontWeight.Medium else FontWeight.Normal,
                    color = color,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        } else if (!candidateOverlay.isNullOrEmpty()) {
            // Temporary hint candidates: a presentation-only stand-in for this
            // cell's contents. The player's real notes are never read or edited.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = dimAlpha }
            ) {
                CandidateHintGrid(
                    geometry = geometry,
                    digits = candidateOverlay,
                    eliminated = eliminatedCandidates,
                    emphasized = emphasizedCandidates,
                    fontSize = candidateSize
                )
            }
        } else if (cell.notes.isNotEmpty()) {
            // Same dimming as the number above: notes behind the bulb fade
            // out and smoothly return with it.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = dimAlpha }
            ) {
                NoteGrid(geometry, notes = cell.notes, fontSize = noteSize)
            }
        }
    }
}

@Composable
private fun NoteGrid(
    geometry: BoardGeometry,
    notes: Set<Int>,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(1.5.dp)
    ) {
        for (row in 0 until geometry.boxHeight) {
            Row(Modifier.weight(1f)) {
                for (col in 0 until geometry.boxWidth) {
                    val digit = row * geometry.boxWidth + col + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (digit in notes) {
                            Text(
                                text = geometry.symbol(digit),
                                fontSize = fontSize,
                                lineHeight = fontSize,
                                color = colors.pencil,
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CandidateHintGrid(
    geometry: BoardGeometry,
    digits: Set<Int>,
    eliminated: Set<Int>,
    emphasized: Boolean,
    fontSize: androidx.compose.ui.unit.TextUnit
) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(1.5.dp)
    ) {
        for (row in 0 until geometry.boxHeight) {
            Row(Modifier.weight(1f)) {
                for (col in 0 until geometry.boxWidth) {
                    val digit = row * geometry.boxWidth + col + 1
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (digit in digits) {
                            val removed = digit in eliminated
                            Text(
                                text = geometry.symbol(digit),
                                fontSize = fontSize,
                                lineHeight = fontSize,
                                color = when {
                                    removed -> colors.error.copy(alpha = 0.85f)
                                    emphasized -> colors.accent
                                    else -> colors.pencil
                                },
                                textDecoration = if (removed) {
                                    TextDecoration.LineThrough
                                } else {
                                    null
                                },
                                fontWeight = if (emphasized && !removed) {
                                    FontWeight.Medium
                                } else {
                                    FontWeight.Normal
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun blend(base: Color, overlay: Color, amount: Float): Color {
    val a = amount.coerceIn(0f, 1f)
    return Color(
        red = base.red * (1 - a) + overlay.red * a,
        green = base.green * (1 - a) + overlay.green * a,
        blue = base.blue * (1 - a) + overlay.blue * a,
        alpha = 1f
    )
}

/**
 * A compact speech-bubble overlay for locked cells. It is anchored directly
 * above the attempted cell (flipping below when there is not enough room
 * above) with a tail pointing at the cell. It fades in with a slight rise,
 * stays for a short while, then fades out and reports [onFinished] so the
 * caller can clear the event.
 */
@Composable
fun LockCellBubble(
    event: LockBubbleEvent,
    boardSize: Dp,
    geometry: BoardGeometry = BoardGeometry.CLASSIC,
    onFinished: () -> Unit
) {
    val index = event.index
    if (index !in geometry.indices) return

    val colors = LocalSudokuColors.current
    val density = LocalDensity.current

    // All board geometry stays in Dp; no pixel round-tripping, so the bubble
    // tracks responsive resizing without density-dependent drift.
    val cell = boardSize / geometry.size
    val row = geometry.row(index)
    val col = geometry.col(index)
    val cellCenterX = ((col + 0.5f) * cell.value).dp
    val cellTopY = (row * cell.value).dp
    val cellBottomY = ((row + 1f) * cell.value).dp

    // Bubble geometry
    val bubbleWidth = 170.dp
    val bubbleHeight = 56.dp
    val cornerRadius = 14.dp
    val tailHeight = 8.dp
    val tailWidth = 10.dp
    val gap = 6.dp

    // Prefer the slot above the cell; flip below when the top rows leave
    // no room for the bubble + tail.
    val placeAbove = cellTopY >= bubbleHeight + tailHeight + gap
    val bubbleTopY = if (placeAbove) {
        cellTopY - bubbleHeight - tailHeight - gap
    } else {
        cellBottomY + tailHeight + gap
    }

    // Keep the bubble fully inside the board horizontally.
    val clampedX = (cellCenterX - bubbleWidth / 2)
        .coerceIn(8.dp, (boardSize - bubbleWidth - 8.dp).coerceAtLeast(8.dp))

    // Fade-in + slight upward movement, hold, then fade out. Keyed on the
    // event id, so a repeat attempt restarts the same bubble (refresh, never
    // stack).
    val progress = remember(event.id) { Animatable(0f) }
    LaunchedEffect(event.id) {
        progress.animateTo(
            1f,
            animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
        )
        delay(1200)
        progress.animateTo(
            0f,
            animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing)
        )
        onFinished()
    }
    val risePx = with(density) { 8.dp.toPx() }

    Box(
        modifier = Modifier
            .graphicsLayer {
                alpha = progress.value
                translationY = risePx * (1f - progress.value)
            }
            .offset(x = clampedX, y = bubbleTopY)
    ) {
        // Speech bubble body
        Box(
            modifier = Modifier
                .width(bubbleWidth)
                .height(bubbleHeight)
                .shadow(3.dp, RoundedCornerShape(cornerRadius))
                .background(colors.paper, RoundedCornerShape(cornerRadius))
                .border(
                    width = 1.dp,
                    color = colors.sageAccent.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(cornerRadius)
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "This number is correct! Let's keep it safe. 😊",
                color = colors.ink,
                fontFamily = HandwrittenFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = opticalSp(13f, OpticalTier.Label),
                lineHeight = opticalSp(20f, OpticalTier.Label),
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }

        // Tail: a small triangle aimed at the cell, filled like the bubble body
        // with the same sage edge. Coordinates are local to the outer box,
        // which is already offset to (clampedX, bubbleTopY).
        val strokeW = with(density) { 1.dp.toPx() }
        Canvas(
            modifier = Modifier
                .size(width = tailWidth, height = tailHeight)
                .offset(
                    x = (cellCenterX - clampedX - tailWidth / 2)
                        .coerceIn(0.dp, bubbleWidth - tailWidth),
                    y = if (placeAbove) bubbleHeight else (0.dp - tailHeight)
                )
        ) {
            val cx = size.width / 2f
            val path = Path().apply {
                if (placeAbove) {
                    moveTo(0f, 0f)
                    lineTo(size.width, 0f)
                    lineTo(cx, size.height)
                } else {
                    moveTo(0f, size.height)
                    lineTo(size.width, size.height)
                    lineTo(cx, 0f)
                }
                close()
            }
            drawPath(path = path, color = colors.paper)
            drawPath(
                path = path,
                color = colors.sageAccent.copy(alpha = 0.5f),
                style = Stroke(width = strokeW)
            )
        }
    }
}

/**
 * Contextual hint bulb. When the idle reminder fires, a small glowing
 * lightbulb appears *inside* the currently selected cell, centered, and
 * never overflows into neighbouring cells: it is a board-coordinate overlay
 * clipped to the selected cell, layered above the cell content with a high
 * z-index, and it intercepts no input.
 *
 * The animation is crisp and calm: a quick fade-in while the bulb's interior
 * warms from unlit to golden, a brief controlled glow that settles, then a quick
 * fade-out — roughly 1 s total. There is no scaling or shake, so the vector
 * silhouette stays sharp on every frame.
 *
 * It is purely presentational: it never triggers or consumes a hint, and
 * plays no sound. While it is on screen, the selected cell's own number or
 * notes are de-emphasised (driven separately in [CellContent]) and restored
 * when the bulb disappears. Keyed on the event id, so a fresh reminder
 * refreshes the bulb (never stacks) and the composable dismisses itself
 * when its animation finishes.
 */
@Composable
fun HintBulb(
    event: HintBulbEvent,
    boardSize: Dp,
    geometry: BoardGeometry = BoardGeometry.CLASSIC,
    onFinished: () -> Unit
) {
    val index = event.index
    if (index !in geometry.indices) return

    // All geometry stays in Dp, so the bulb tracks responsive resizing
    // without density-dependent drift.
    val cell = boardSize / geometry.size
    val row = geometry.row(index)
    val col = geometry.col(index)
    val cellLeft = cell * col.toFloat()
    val cellTop = cell * row.toFloat()

    // The glow canvas fills the whole cell: its radial gradient reaches the
    // cell edge midpoints and fades out (corners stay clear), so it reads as
    // a circle of light around the bulb without ever bleeding into a
    // neighbour. The bulb icon scales with the cell but clamps to a range
    // that stays crisp on normal phone screens.
    val bulbSize = (cell * 0.42f).coerceIn(13.dp, 20.dp)

    // Bright golden-yellow glow, visible in both light and dark themes.
    val palette = LocalBoardPalette.current?.takeUnless { it.classic }
    val glowCore = palette?.colors?.hintWash ?: Color(0xFFFFF0B0)
    val glowMid = palette?.colors?.hint ?: Color(0xFFFFD84A)

    // Animation channels, reset together when a new reminder event arrives.
    val alphaAnim = remember(event.id) { Animatable(0f) }
    val glowAnim = remember(event.id) { Animatable(0f) }

    LaunchedEffect(event.id) {
        coroutineScope {
            // Quick, smooth fade-in.
            launch {
                alphaAnim.animateTo(1f, tween(170, easing = FastOutSlowInEasing))
            }
            // Calm illumination: warm up, then settle. No scale or shake, so the
            // crisp vector silhouette never blurs or jumps.
            launch {
                glowAnim.animateTo(1f, tween(420, easing = FastOutSlowInEasing))
                glowAnim.animateTo(0.72f, tween(200, easing = FastOutSlowInEasing))
            }
        }
        // Rest briefly at the settled state, then fade out.
        delay(160)
        alphaAnim.animateTo(0f, tween(180, easing = FastOutSlowInEasing))
        onFinished()
    }

    // Read the glow value in the composition body so the canvas below
    // re-renders as the animation progresses.
    val glowLevel = glowAnim.value

    // Outer container: exactly the selected cell, hard-clipped to it so the
    // bulb can never bleed into neighbouring cells. It intercepts no input
    // (no pointer modifier), so cell selection and gameplay are unaffected.
    Box(
        modifier = Modifier
            .zIndex(2f)
            .offset(x = cellLeft, y = cellTop)
            .size(cell)
            .clip(RoundedCornerShape(0.dp)),
        contentAlignment = Alignment.Center
    ) {
        // Inner layer carries the alpha fade; the glow canvas and the crisp
        // vector bulb sit centered inside the cell.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // Alpha only: no scale/translation layer, so the vector is
                    // re-drawn sharply instead of being resampled.
                    alpha = alphaAnim.value
                },
            contentAlignment = Alignment.Center
        ) {
            // Bright, clearly visible golden-yellow glow.
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowCore.copy(alpha = 0.75f * glowLevel),
                            glowMid.copy(alpha = 0.42f * glowLevel),
                            glowMid.copy(alpha = 0.14f * glowLevel),
                            Color.Transparent
                        ),
                        center = Offset(r, r),
                        radius = r
                    ),
                    radius = r
                )
            }
            // The bulb itself, drawn as a crisp vector at its real size.
            PaperLightbulb(
                modifier = Modifier.size(bulbSize),
                illumination = { glowAnim.value }
            )
        }
    }
}
