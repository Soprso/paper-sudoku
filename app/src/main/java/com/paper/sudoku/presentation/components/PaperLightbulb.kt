package com.paper.sudoku.presentation.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.paper.sudoku.presentation.theme.LocalSudokuColors

/**
 * A crisp, density-independent paper lightbulb drawn as a vector on a Canvas.
 *
 * The silhouette, filament and screw base are drawn with a single consistent
 * stroke width and round caps, so the bulb stays sharp at any display size.
 * Unlike a scaled icon layer, a Canvas is re-rasterized on every frame, which
 * avoids the soft edges produced by scaling a pre-rendered glyph.
 *
 * [illumination] is read inside the draw scope. Callers can pass an animatable
 * value without recomposing the surrounding card on every frame: only the
 * canvas redraws.
 *
 * @param illumination 0 = calm/unlit, 1 = fully lit. Values are clamped.
 */
@Composable
fun PaperLightbulb(
    modifier: Modifier = Modifier,
    illumination: () -> Float = { 1f }
) {
    val colors = LocalSudokuColors.current
    val outline = colors.ink
    val warm = colors.hint
    val warmCore = Color(0xFFFFF4CC)

    Canvas(modifier = modifier) {
        val level = illumination().coerceIn(0f, 1f)
        val s = size.minDimension
        if (s <= 0f) return@Canvas

        val centerX = size.width / 2f
        val centerY = size.height * 0.36f
        val radius = s * 0.23f
        val stroke = (s * 0.078f).coerceAtLeast(1f)

        // Soft warm glow — illumination only, never a blur filter. It fades to
        // transparent well before the cell/card edge and keeps the outline
        // crisp because the silhouette is stroked after the glow.
        if (level > 0.01f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        warm.copy(alpha = 0.20f * level),
                        warm.copy(alpha = 0.07f * level),
                        Color.Transparent
                    ),
                    center = Offset(centerX, centerY),
                    radius = radius * 1.75f
                ),
                radius = radius * 1.75f,
                center = Offset(centerX, centerY)
            )
            // Light inside the glass.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        warmCore.copy(alpha = 0.95f * level),
                        warm.copy(alpha = 0.55f * level),
                        warm.copy(alpha = 0.16f * level),
                        Color.Transparent
                    ),
                    center = Offset(centerX, centerY - radius * 0.08f),
                    radius = radius * 0.92f
                ),
                radius = radius * 0.92f,
                center = Offset(centerX, centerY)
            )
        }

        // Glass: an open-bottomed arc, leaving room for the neck so the
        // silhouette reads as a bulb rather than a plain circle.
        drawArc(
            color = outline,
            startAngle = 150f,
            sweepAngle = 240f,
            useCenter = false,
            topLeft = Offset(centerX - radius, centerY - radius),
            size = Size(radius * 2f, radius * 2f),
            style = Stroke(width = stroke, cap = StrokeCap.Round)
        )

        // Filament: a clean zig-zag that warms toward gold as light develops.
        val filamentColor = lerp(outline, warm, level * 0.85f)
        val filament = Path().apply {
            moveTo(centerX - radius * 0.48f, centerY + radius * 0.18f)
            lineTo(centerX - radius * 0.24f, centerY - radius * 0.36f)
            lineTo(centerX, centerY + radius * 0.08f)
            lineTo(centerX + radius * 0.24f, centerY - radius * 0.36f)
            lineTo(centerX + radius * 0.48f, centerY + radius * 0.18f)
        }
        drawPath(
            path = filament,
            color = filamentColor,
            style = Stroke(width = stroke * 0.78f, cap = StrokeCap.Round)
        )

        // Neck: two tapering sides joining the glass to the socket.
        val glassNeckX = radius * 0.866f
        val neckTopY = centerY + radius * 0.5f
        val neckBottomY = centerY + radius * 1.18f
        val neckBottomX = radius * 0.42f
        drawLine(
            color = outline,
            start = Offset(centerX - glassNeckX, neckTopY),
            end = Offset(centerX - neckBottomX, neckBottomY),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = outline,
            start = Offset(centerX + glassNeckX, neckTopY),
            end = Offset(centerX + neckBottomX, neckBottomY),
            strokeWidth = stroke,
            cap = StrokeCap.Round
        )

        // Socket threads: three short, centred lines that narrow downward.
        val socketTopY = centerY + radius * 1.28f
        val socketGap = radius * 0.32f
        val halfWidths = listOf(0.44f, 0.35f, 0.26f)
        halfWidths.forEachIndexed { index, half ->
            val y = socketTopY + socketGap * index
            drawLine(
                color = outline,
                start = Offset(centerX - radius * half, y),
                end = Offset(centerX + radius * half, y),
                strokeWidth = stroke * 0.9f,
                cap = StrokeCap.Round
            )
        }
    }
}
