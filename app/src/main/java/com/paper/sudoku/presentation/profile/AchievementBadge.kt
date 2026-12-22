package com.paper.sudoku.presentation.profile

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.paper.sudoku.domain.achievements.AchievementDefinition
import com.paper.sudoku.domain.achievements.AchievementIcon
import com.paper.sudoku.domain.achievements.AchievementMetric
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import kotlin.math.cos
import kotlin.math.sin

/**
 * One custom, locally drawn badge family for every achievement.
 *
 * All badges share the same construction: a soft drop shadow, a brushed metal
 * rim lit from the upper left, a warm ivory face, a gradient symbol and tier
 * pips. Locked badges reuse the exact same geometry with a desaturated palette,
 * so they stay recognisable rather than disappearing.
 *
 * No raster assets, network calls or third-party artwork are involved.
 */
@Composable
fun AchievementBadge(
    icon: AchievementIcon,
    tint: Color,
    unlocked: Boolean,
    modifier: Modifier = Modifier,
    tier: Int = 1
) {
    val colors = LocalSudokuColors.current
    Canvas(modifier) {
        drawBadge(icon, tint, unlocked, tier.coerceIn(1, 7),
            faceColor = if (colors.isDark) colors.surfaceRaised else null)
    }
}

/**
 * Visual step inside a category (1–7). It adds matching pips to the badge face
 * so every milestone in a category is visually distinct while the symbol and
 * category colour stay part of one family.
 */
fun achievementTier(definition: AchievementDefinition): Int = when (definition.metric) {
    AchievementMetric.LIFETIME_SCORE -> when {
        definition.target <= 1_000 -> 1
        definition.target <= 10_000 -> 2
        definition.target <= 50_000 -> 3
        definition.target <= 100_000 -> 4
        definition.target <= 250_000 -> 5
        definition.target <= 500_000 -> 6
        else -> 7
    }
    AchievementMetric.DISTINCT_PUZZLES -> when {
        definition.target <= 1 -> 1
        definition.target <= 10 -> 2
        definition.target <= 50 -> 3
        definition.target <= 100 -> 4
        definition.target <= 250 -> 5
        else -> 6
    }
    AchievementMetric.STREAK -> when {
        definition.target <= 3 -> 1
        definition.target <= 7 -> 2
        definition.target <= 14 -> 3
        definition.target <= 30 -> 4
        definition.target <= 60 -> 5
        else -> 6
    }
    AchievementMetric.BEST_TIME -> when {
        (definition.thresholdMillis ?: Long.MAX_VALUE) <= 3 * 60 * 1000L -> 3
        (definition.thresholdMillis ?: Long.MAX_VALUE) <= 5 * 60 * 1000L -> 2
        else -> 1
    }
    AchievementMetric.FLAWLESS -> 1
    AchievementMetric.NO_HINTS -> 2
    AchievementMetric.PERFECT -> 3
    AchievementMetric.CONSISTENT_PERFECT -> 4
    AchievementMetric.DIFFICULTY -> when (definition.difficulty) {
        Difficulty.EASY -> 1
        Difficulty.MEDIUM -> 2
        Difficulty.HARD -> 3
        Difficulty.DIABOLICAL -> 4
        null -> 1
    }
}

private fun DrawScope.drawBadge(
    icon: AchievementIcon,
    tint: Color,
    unlocked: Boolean,
    tier: Int,
    faceColor: Color? = null
) {
    val s = minOf(size.width, size.height)
    val center = Offset(size.width / 2f, size.height / 2f)
    val face = faceColor ?: if (unlocked) Color(0xFFFFF7E8) else Color(0xFFEDEAE2)
    val rim = if (unlocked) tint else lerp(tint, Color(0xFF9AA0A6), 0.78f)
    val symbol = if (unlocked) tint else lerp(tint, Color(0xFF7D838A), 0.62f)
    val line = s * 0.016f

    drawCircle(
        color = Color.Black.copy(alpha = if (unlocked) 0.17f else 0.10f),
        radius = s * 0.445f,
        center = center + Offset(s * 0.012f, s * 0.035f)
    )
    drawCircle(
        brush = Brush.linearGradient(
            colors = listOf(
                lerp(rim, Color.White, 0.45f),
                rim,
                lerp(rim, Color.Black, 0.28f)
            ),
            start = Offset(center.x - s * 0.40f, center.y - s * 0.46f),
            end = Offset(center.x + s * 0.42f, center.y + s * 0.44f)
        ),
        radius = s * 0.44f,
        center = center
    )
    drawCircle(
        color = lerp(rim, Color.Black, 0.22f).copy(alpha = 0.55f),
        radius = s * 0.395f,
        center = center,
        style = Stroke(width = line)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(
                lerp(face, if (faceColor != null) rim else Color.White, if (faceColor != null) 0.12f else 0.55f),
                face,
                lerp(face, rim, 0.14f)
            ),
            center = Offset(center.x - s * 0.12f, center.y - s * 0.16f),
            radius = s * 0.46f
        ),
        radius = s * 0.372f,
        center = center
    )
    drawCircle(
        color = rim.copy(alpha = if (unlocked) 0.55f else 0.32f),
        radius = s * 0.372f,
        center = center,
        style = Stroke(width = line * 0.9f)
    )
    if (unlocked) {
        drawArc(
            color = Color.White.copy(alpha = 0.38f),
            startAngle = 198f,
            sweepAngle = 88f,
            useCenter = false,
            topLeft = Offset(center.x - s * 0.40f, center.y - s * 0.40f),
            size = Size(s * 0.80f, s * 0.80f),
            style = Stroke(width = s * 0.014f, cap = StrokeCap.Round)
        )
    }

    val iconCenter = Offset(center.x, center.y - s * 0.025f)
    val r = s * 0.185f
    drawSymbol(icon, iconCenter, r, symbol, unlocked)
    drawTierPips(
        center = Offset(center.x, center.y + s * 0.29f),
        color = symbol.copy(alpha = if (unlocked) 0.85f else 0.55f),
        tier = tier,
        radius = s * 0.021f
    )
}

private fun DrawScope.drawTierPips(
    center: Offset,
    color: Color,
    tier: Int,
    radius: Float
) {
    val spacing = radius * 3.0f
    val startX = center.x - spacing * (tier - 1) / 2f
    repeat(tier) { index ->
        val c = Offset(startX + spacing * index, center.y)
        drawPath(starPath(c, radius, radius * 0.42f), color)
    }
}

private fun DrawScope.drawSymbol(
    icon: AchievementIcon,
    center: Offset,
    r: Float,
    color: Color,
    unlocked: Boolean
) {
    val brush = symbolBrush(color, center, r)
    val outline = lerp(color, Color.Black, 0.34f)
    when (icon) {
        AchievementIcon.STAR -> drawStar(center, r, brush, outline)
        AchievementIcon.COIN -> drawCoin(center, r, brush, outline)
        AchievementIcon.TROPHY -> drawTrophy(center, r, brush, color, outline)
        AchievementIcon.GRID -> drawGrid(center, r, brush, outline)
        AchievementIcon.FLAME -> drawFlame(center, r, brush, outline, unlocked)
        AchievementIcon.STOPWATCH -> drawStopwatch(center, r, brush, outline)
        AchievementIcon.LIGHTNING -> drawLightning(center, r, brush, outline)
        AchievementIcon.SHIELD -> drawShield(center, r, brush, outline)
        AchievementIcon.CROWN -> drawCrown(center, r, brush, outline)
    }
}

private fun DrawScope.symbolBrush(color: Color, center: Offset, r: Float): Brush =
    Brush.linearGradient(
        colors = listOf(
            lerp(color, Color.White, 0.40f),
            color,
            lerp(color, Color.Black, 0.18f)
        ),
        start = Offset(center.x - r, center.y - r),
        end = Offset(center.x + r, center.y + r)
    )

private fun DrawScope.drawStar(c: Offset, r: Float, brush: Brush, outline: Color) {
    val path = starPath(c, r, r * 0.43f)
    drawPath(path, brush)
    drawPath(path, outline, style = Stroke(width = r * 0.06f))
    drawCircle(Color.White.copy(alpha = 0.35f), radius = r * 0.10f, center = c + Offset(-r * 0.16f, -r * 0.24f))
}

private fun starPath(c: Offset, outer: Float, inner: Float): Path = Path().apply {
    for (index in 0 until 10) {
        val radius = if (index % 2 == 0) outer else inner
        val angle = Math.toRadians(-90.0 + index * 36.0)
        val x = c.x + (cos(angle) * radius).toFloat()
        val y = c.y + (sin(angle) * radius).toFloat()
        if (index == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

private fun DrawScope.drawCoin(c: Offset, r: Float, brush: Brush, outline: Color) {
    drawCircle(brush = brush, radius = r * 0.84f, center = c)
    drawCircle(outline, radius = r * 0.84f, center = c, style = Stroke(width = r * 0.06f))
    drawCircle(
        color = outline.copy(alpha = 0.55f),
        radius = r * 0.63f,
        center = c,
        style = Stroke(width = r * 0.05f)
    )
    val star = starPath(c, r * 0.36f, r * 0.16f)
    drawPath(star, Color.White.copy(alpha = 0.42f))
    drawPath(star, outline.copy(alpha = 0.55f), style = Stroke(width = r * 0.035f))
}

private fun DrawScope.drawTrophy(
    c: Offset,
    r: Float,
    brush: Brush,
    color: Color,
    outline: Color
) {
    val bowl = Path().apply {
        moveTo(c.x - r * 0.70f, c.y - r * 0.66f)
        lineTo(c.x + r * 0.70f, c.y - r * 0.66f)
        quadraticBezierTo(c.x + r * 0.57f, c.y + r * 0.30f, c.x, c.y + r * 0.44f)
        quadraticBezierTo(c.x - r * 0.57f, c.y + r * 0.30f, c.x - r * 0.70f, c.y - r * 0.66f)
        close()
    }
    drawPath(bowl, brush)
    drawPath(bowl, outline, style = Stroke(width = r * 0.06f))
    drawArc(
        color = color,
        startAngle = 90f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(c.x - r * 1.04f, c.y - r * 0.62f),
        size = Size(r * 0.64f, r * 0.80f),
        style = Stroke(width = r * 0.13f)
    )
    drawArc(
        color = color,
        startAngle = 270f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset(c.x + r * 0.40f, c.y - r * 0.62f),
        size = Size(r * 0.64f, r * 0.80f),
        style = Stroke(width = r * 0.13f)
    )
    drawLine(outline, c + Offset(0f, r * 0.44f), c + Offset(0f, r * 0.82f), r * 0.10f)
    drawRoundRect(
        brush = brush,
        topLeft = Offset(c.x - r * 0.46f, c.y + r * 0.80f),
        size = Size(r * 0.92f, r * 0.16f),
        cornerRadius = CornerRadius(r * 0.07f)
    )
    drawPath(
        starPath(c + Offset(0f, -r * 0.10f), r * 0.20f, r * 0.09f),
        Color.White.copy(alpha = 0.40f)
    )
}

private fun DrawScope.drawGrid(c: Offset, r: Float, brush: Brush, outline: Color) {
    val half = r * 0.76f
    drawRoundRect(
        brush = brush,
        topLeft = Offset(c.x - half, c.y - half),
        size = Size(half * 2f, half * 2f),
        cornerRadius = CornerRadius(r * 0.16f)
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(c.x - half, c.y - half),
        size = Size(half * 2f, half * 2f),
        cornerRadius = CornerRadius(r * 0.16f),
        style = Stroke(width = r * 0.055f)
    )
    val step = half * 2f / 3f
    for (index in 1..2) {
        val offset = step * index
        drawLine(
            color = outline.copy(alpha = 0.55f),
            start = Offset(c.x - half + offset, c.y - half),
            end = Offset(c.x - half + offset, c.y + half),
            strokeWidth = r * 0.035f
        )
        drawLine(
            color = outline.copy(alpha = 0.55f),
            start = Offset(c.x - half, c.y - half + offset),
            end = Offset(c.x + half, c.y - half + offset),
            strokeWidth = r * 0.035f
        )
    }
    listOf(
        Offset(c.x - half + step * 0.5f, c.y - half + step * 0.5f),
        Offset(c.x + half - step * 0.5f, c.y - half + step * 0.5f),
        Offset(c.x - half + step * 0.5f, c.y + half - step * 0.5f)
    ).forEach { cell ->
        drawCircle(Color.White.copy(alpha = 0.55f), radius = r * 0.075f, center = cell)
    }
}

private fun DrawScope.drawFlame(
    c: Offset,
    r: Float,
    brush: Brush,
    outline: Color,
    unlocked: Boolean
) {
    val outer = Path().apply {
        moveTo(c.x, c.y - r * 1.10f)
        cubicTo(
            c.x + r * 0.90f,
            c.y - r * 0.30f,
            c.x + r * 0.74f,
            c.y + r * 0.80f,
            c.x,
            c.y + r * 1.04f
        )
        cubicTo(
            c.x - r * 0.74f,
            c.y + r * 0.80f,
            c.x - r * 0.90f,
            c.y - r * 0.30f,
            c.x,
            c.y - r * 1.10f
        )
        close()
    }
    drawPath(outer, brush)
    drawPath(outer, outline, style = Stroke(width = r * 0.06f))
    val inner = Path().apply {
        moveTo(c.x, c.y - r * 0.28f)
        cubicTo(
            c.x + r * 0.36f,
            c.y + r * 0.06f,
            c.x + r * 0.28f,
            c.y + r * 0.54f,
            c.x,
            c.y + r * 0.70f
        )
        cubicTo(
            c.x - r * 0.28f,
            c.y + r * 0.54f,
            c.x - r * 0.36f,
            c.y + r * 0.06f,
            c.x,
            c.y - r * 0.28f
        )
        close()
    }
    drawPath(inner, Color.White.copy(alpha = if (unlocked) 0.48f else 0.22f))
}

private fun DrawScope.drawStopwatch(c: Offset, r: Float, brush: Brush, outline: Color) {
    drawCircle(brush = brush, radius = r * 0.76f, center = Offset(c.x, c.y + r * 0.12f))
    drawCircle(
        color = outline,
        radius = r * 0.76f,
        center = Offset(c.x, c.y + r * 0.12f),
        style = Stroke(width = r * 0.06f)
    )
    drawRoundRect(
        brush = brush,
        topLeft = Offset(c.x - r * 0.21f, c.y - r * 0.94f),
        size = Size(r * 0.42f, r * 0.18f),
        cornerRadius = CornerRadius(r * 0.07f)
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(c.x - r * 0.21f, c.y - r * 0.94f),
        size = Size(r * 0.42f, r * 0.18f),
        cornerRadius = CornerRadius(r * 0.07f),
        style = Stroke(width = r * 0.04f)
    )
    drawLine(
        color = outline,
        start = Offset(c.x, c.y - r * 0.78f),
        end = Offset(c.x, c.y - r * 0.90f),
        strokeWidth = r * 0.08f,
        cap = StrokeCap.Round
    )
    drawCircle(Color.White.copy(alpha = 0.38f), radius = r * 0.48f, center = Offset(c.x, c.y + r * 0.12f))
    drawLine(
        color = outline,
        start = Offset(c.x, c.y + r * 0.12f),
        end = Offset(c.x, c.y + r * 0.58f),
        strokeWidth = r * 0.075f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = outline,
        start = Offset(c.x, c.y + r * 0.12f),
        end = Offset(c.x + r * 0.38f, c.y + r * 0.12f),
        strokeWidth = r * 0.075f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawLightning(c: Offset, r: Float, brush: Brush, outline: Color) {
    val bolt = Path().apply {
        moveTo(c.x + r * 0.24f, c.y - r * 1.04f)
        lineTo(c.x - r * 0.66f, c.y + r * 0.10f)
        lineTo(c.x - r * 0.06f, c.y + r * 0.10f)
        lineTo(c.x - r * 0.24f, c.y + r * 1.04f)
        lineTo(c.x + r * 0.66f, c.y - r * 0.10f)
        lineTo(c.x + r * 0.06f, c.y - r * 0.10f)
        close()
    }
    drawPath(bolt, brush)
    drawPath(bolt, outline, style = Stroke(width = r * 0.055f))
    drawCircle(Color.White.copy(alpha = 0.35f), radius = r * 0.10f, center = c + Offset(r * 0.10f, -r * 0.44f))
}

private fun DrawScope.drawShield(c: Offset, r: Float, brush: Brush, outline: Color) {
    val shield = Path().apply {
        moveTo(c.x, c.y - r * 0.94f)
        lineTo(c.x + r * 0.74f, c.y - r * 0.58f)
        lineTo(c.x + r * 0.62f, c.y + r * 0.24f)
        quadraticBezierTo(c.x + r * 0.36f, c.y + r * 0.74f, c.x, c.y + r * 0.96f)
        quadraticBezierTo(c.x - r * 0.36f, c.y + r * 0.74f, c.x - r * 0.62f, c.y + r * 0.24f)
        lineTo(c.x - r * 0.74f, c.y - r * 0.58f)
        close()
    }
    drawPath(shield, brush)
    drawPath(shield, outline, style = Stroke(width = r * 0.06f))
    drawLine(
        color = Color.White.copy(alpha = 0.70f),
        start = Offset(c.x - r * 0.30f, c.y + r * 0.02f),
        end = Offset(c.x - r * 0.06f, c.y + r * 0.28f),
        strokeWidth = r * 0.11f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = Color.White.copy(alpha = 0.70f),
        start = Offset(c.x - r * 0.06f, c.y + r * 0.28f),
        end = Offset(c.x + r * 0.40f, c.y - r * 0.26f),
        strokeWidth = r * 0.11f,
        cap = StrokeCap.Round
    )
}

private fun DrawScope.drawCrown(c: Offset, r: Float, brush: Brush, outline: Color) {
    val crown = Path().apply {
        moveTo(c.x - r * 0.90f, c.y + r * 0.46f)
        lineTo(c.x - r * 0.96f, c.y - r * 0.58f)
        lineTo(c.x - r * 0.36f, c.y - r * 0.02f)
        lineTo(c.x, c.y - r * 0.80f)
        lineTo(c.x + r * 0.36f, c.y - r * 0.02f)
        lineTo(c.x + r * 0.96f, c.y - r * 0.58f)
        lineTo(c.x + r * 0.90f, c.y + r * 0.46f)
        close()
    }
    drawPath(crown, brush)
    drawPath(crown, outline, style = Stroke(width = r * 0.06f))
    drawRoundRect(
        color = outline.copy(alpha = 0.55f),
        topLeft = Offset(c.x - r * 0.80f, c.y + r * 0.54f),
        size = Size(r * 1.60f, r * 0.16f),
        cornerRadius = CornerRadius(r * 0.08f)
    )
    listOf(
        Offset(c.x - r * 0.96f, c.y - r * 0.58f),
        Offset(c.x, c.y - r * 0.80f),
        Offset(c.x + r * 0.96f, c.y - r * 0.58f)
    ).forEach { tip ->
        drawCircle(Color.White.copy(alpha = 0.52f), radius = r * 0.09f, center = tip)
        drawCircle(outline.copy(alpha = 0.45f), radius = r * 0.09f, center = tip, style = Stroke(width = r * 0.025f))
    }
}
