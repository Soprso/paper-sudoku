package com.paper.sudoku.presentation.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.opticalSp
import kotlin.random.Random

/** A single handwritten digit placement inside the miniature grid. */
internal data class SketchCell(val digit: Int, val row: Int, val col: Int)

/** The hand-drawn sketch layout for one difficulty: which digits appear, and which
 *  cell is subtly highlighted with the difficulty accent color. */
internal data class SketchSpec(
    val cells: List<SketchCell>,
    val highlightRow: Int,
    val highlightCol: Int
)

/** Deterministic, distinct sketches so each difficulty shows a different little page. */
internal val miniSketchSpecs: Map<Difficulty, SketchSpec> = mapOf(
    Difficulty.EASY to SketchSpec(
        cells = listOf(SketchCell(5, 0, 0), SketchCell(9, 0, 2), SketchCell(3, 1, 2), SketchCell(7, 2, 1)),
        highlightRow = 1,
        highlightCol = 1
    ),
    Difficulty.MEDIUM to SketchSpec(
        cells = listOf(SketchCell(4, 0, 1), SketchCell(2, 1, 1), SketchCell(8, 2, 0)),
        highlightRow = 0,
        highlightCol = 2
    ),
    Difficulty.HARD to SketchSpec(
        cells = listOf(SketchCell(1, 0, 0), SketchCell(6, 1, 0), SketchCell(9, 0, 2), SketchCell(4, 2, 2)),
        highlightRow = 2,
        highlightCol = 1
    ),
    Difficulty.DIABOLICAL to SketchSpec(
        cells = listOf(SketchCell(3, 0, 1), SketchCell(8, 1, 1), SketchCell(7, 2, 2)),
        highlightRow = 1,
        highlightCol = 0
    )
)

/**
 * Draws a hand-drawn style line by splitting it into wobbly cubic segments.
 * Seeded so the wobble is stable across redraws of the same difficulty.
 *
 * [reveal] (0..1) trims the visible portion of the line, which produces the
 * "pencil drawing the grid" entrance effect.
 */
private fun DrawScope.wobblyLine(
    x0: Float,
    y0: Float,
    x1: Float,
    y1: Float,
    color: Color,
    width: Float,
    random: Random,
    reveal: Float = 1f
) {
    if (reveal <= 0f) return
    val segments = 4
    val wobble = 1.1f
    val stepX = (x1 - x0) / segments
    val stepY = (y1 - y0) / segments
    val path = Path()
    path.moveTo(x0, y0)
    var cx = x0
    var cy = y0
    for (s in 0 until segments) {
        val midX = cx + stepX * 0.5f + (random.nextFloat() * 2f - 1f) * wobble
        val midY = cy + stepY * 0.5f + (random.nextFloat() * 2f - 1f) * wobble
        val endX = cx + stepX
        val endY = cy + stepY
        // Compose's Path has no quadratic curves, so convert: a quadratic
        // P0 -> Q -> P1 becomes a cubic with controls at the 1/3 and 2/3
        // blend points.
        val c1x = cx + (2f / 3f) * (midX - cx)
        val c1y = cy + (2f / 3f) * (midY - cy)
        val c2x = endX + (2f / 3f) * (midX - endX)
        val c2y = endY + (2f / 3f) * (midY - endY)
        path.cubicTo(c1x, c1y, c2x, c2y, endX, endY)
        cx = endX
        cy = endY
    }
    if (reveal >= 1f) {
        drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round))
    } else {
        val measure = PathMeasure()
        measure.setPath(path, false)
        val length = measure.length
        drawPath(
            path,
            color,
            style = Stroke(
                width = width,
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(reveal * length, length))
            )
        )
    }
}

/**
 * Hand-drawn style miniature Sudoku grid: slightly wobbly grid lines, a few
 * handwritten digits, and one subtly highlighted cell tinted with the difficulty
 * accent.
 *
 * When [animate] is true the sketch plays a one-shot entrance (the pencil "draws"
 * the grid lines, the digits fade and scale in, and the highlighted cell pulses
 * gently). When false it renders a static sketch for card thumbnails.
 */
@Composable
fun MiniSudokuIllustration(
    difficulty: Difficulty,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val colors = LocalSudokuColors.current
    val difficultyTint = difficultyColor(difficulty)
    val spec = miniSketchSpecs.getValue(difficulty)
    val seed = difficulty.ordinal.toLong() + 7L
    val textMeasurer = rememberTextMeasurer()
    val fontFamily = HandwrittenFamily
    // Measured and drawn with the same optically scaled size so the digit stays
    // centred in its cell for every font.
    val digitSize = opticalSp(9f, OpticalTier.Display)

    // One-shot reveal progress for the entrance: 0 -> 1 over about 700 ms.
    val reveal = remember { mutableFloatStateOf(if (animate) 0f else 1f) }
    val anim = remember { Animatable(0f) }
    LaunchedEffect(animate) {
        if (animate) {
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
            )
            reveal.floatValue = 1f
        }
    }

    // Gentle continuous pulse for the highlighted cell. Only observed while
    // animating, so static thumbnails stay free of per-frame work.
    val pulse: Float = if (animate) {
        val infiniteTransition = rememberInfiniteTransition(label = "mini-cell-pulse")
        animateFloatAsState(
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "mini-cell-pulse-value"
        ).value
    } else {
        0.5f
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .border(1.dp, colors.inkFaint, RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = size.minDimension / 3f
            // A fresh seeded random each draw keeps the wobble stable and identical.
            val random = Random(seed)

            // Grid lines: thick at the border and block edges (i = 0, 2, 3),
            // thin between cells (i = 1). Staggered so the pencil sweeps across.
            var lineIndex = 0
            for (i in 0..3) {
                val isThin = i == 1
                val lineColor = if (isThin) colors.lineThin else colors.lineThick
                val lineWidth = if (isThin) 1.0f else 1.4f
                val pos = i * cell
                wobblyLine(
                    pos, 0f, pos, cell * 3f,
                    lineColor, lineWidth, random,
                    reveal = lineReveal(reveal.floatValue, lineIndex++)
                )
                wobblyLine(
                    0f, pos, cell * 3f, pos,
                    lineColor, lineWidth, random,
                    reveal = lineReveal(reveal.floatValue, lineIndex++)
                )
            }

            // Subtly highlighted cell, in the difficulty accent color. It fades
            // in with the lines, then pulses softly.
            val inset = 2.dp.toPx()
            val pulseAlpha = 0.10f + 0.08f * pulse
            val highlightAlpha = if (animate) pulseAlpha * reveal.floatValue.coerceIn(0f, 1f) else pulseAlpha
            drawRect(
                color = difficultyTint.copy(alpha = highlightAlpha),
                topLeft = Offset(spec.highlightCol * cell + inset, spec.highlightRow * cell + inset),
                size = Size(cell - inset * 2f, cell - inset * 2f)
            )

            // A few handwritten digits, each with a small hand-drawn rotation.
            // They fade in and settle from a slight scale-up after the lines land.
            spec.cells.forEachIndexed { index, sketchCell ->
                val pop = digitPop(reveal.floatValue, index)
                if (pop <= 0f) return@forEachIndexed
                val cx = sketchCell.col * cell + cell * 0.5f
                val cy = sketchCell.row * cell + cell * 0.5f
                val degrees = when (index) {
                    0 -> -4f
                    1 -> 3f
                    2 -> -2f
                    else -> 4f
                }
                val layout = textMeasurer.measure(
                    text = sketchCell.digit.toString(),
                    style = androidx.compose.ui.text.TextStyle(
                        fontFamily = fontFamily,
                        fontSize = digitSize,
                        color = colors.ink
                    )
                )
                val w = layout.multiParagraph.width
                val h = layout.multiParagraph.height
                val scale = 0.72f + 0.28f * pop
                // Move the origin to the digit center, scale about it, then
                // rotate about it and draw the digit centered on the origin.
                translate(cx, cy) {
                    scale(scale, scale) {
                        rotate(degrees = degrees, pivot = Offset(0f, 0f)) {
                            translate(-w / 2f, -h / 2f) {
                                layout.multiParagraph.paint(
                                    canvas = drawContext.canvas,
                                    color = colors.ink.copy(alpha = pop)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Staggered 0..1 progress for the [lineIndex]-th grid line out of eight. */
private fun lineReveal(reveal: Float, lineIndex: Int): Float =
    ((reveal - lineIndex * 0.05f) / 0.42f).coerceIn(0f, 1f)

/** Smoothstep-eased pop-in progress for the [index]-th digit. */
private fun digitPop(reveal: Float, index: Int): Float {
    val raw = ((reveal - (0.45f + index * 0.08f)) / 0.30f).coerceIn(0f, 1f)
    return raw * raw * (3f - 2f * raw)
}
