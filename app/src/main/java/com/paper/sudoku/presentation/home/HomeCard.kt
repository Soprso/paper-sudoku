package com.paper.sudoku.presentation.home

import com.paper.sudoku.presentation.components.paperEntrance
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import com.paper.sudoku.R
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.theme.LocalSudokuColors

/** Home-only palettes: decorations never tint shared application surfaces. */
internal enum class HomeTone(val wash: Color, val ink: Color, val nightInk: Color) {
    Sage(Color(0xFFDCE9D8), Color(0xFF346F59), Color(0xFF86B99F)),
    Peach(Color(0xFFF5DFC6), Color(0xFF885C27), Color(0xFFE8B77C)),
    Rose(Color(0xFFF0DCD8), Color(0xFF9B4B50), Color(0xFFDE9292)),
    Stone(Color(0xFFDDD7F0), Color(0xFF493366), Color(0xFFCAB7FA)),
    Blue(Color(0xFFD8E5F0), Color(0xFF476982), Color(0xFF83AEEA)),
    Violet(Color(0xFFE3D9EF), Color(0xFF705589), Color(0xFFB8A4DE)),
    Gold(Color(0xFFF3E1BA), Color(0xFF805C23), Color(0xFFD6B875))
}

internal fun homeTone(difficulty: Difficulty) = when (difficulty) {
    Difficulty.EASY -> HomeTone.Sage
    Difficulty.MEDIUM -> HomeTone.Peach
    Difficulty.HARD -> HomeTone.Rose
    Difficulty.DIABOLICAL -> HomeTone.Stone
}

@Composable
internal fun HomeTone.foreground(): Color =
    if (LocalSudokuColors.current.paper.luminance() < 0.5f) nightInk else ink

@Composable
internal fun homeSupportingInk(): Color =
    lerp(LocalSudokuColors.current.ink, LocalSudokuColors.current.paperElevated, 0.17f)

/**
 * Opaque paper, two feathered pools of pigment and a broad curved ribbon.
 * All brushes/paths are size-cached; no blur, bitmap or animated layer needed.
 * The left reading column stays quiet while pigment collects at the right edge.
 */
@Composable
internal fun HomeCard(
    tone: HomeTone,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val colors = LocalSudokuColors.current
    val dark = colors.paper.luminance() < 0.5f
    val base = lerp(colors.paperElevated, tone.foreground(), if (dark) .095f else .024f)
    val pigment = if (dark) lerp(base, tone.nightInk, 0.22f) else tone.wash
    Surface(
        modifier = modifier.paperEntrance(if (LocalDebut.current) 65 + tone.ordinal * 54 else 0, if (LocalDebut.current) 13f else 3f),
        shape = RoundedCornerShape(16.dp),
        color = base,
        contentColor = colors.ink,
        border = BorderStroke(1.dp, Brush.linearGradient(listOf(lerp(base, Color.White, .5f), tone.foreground().copy(.39f), tone.foreground().copy(.2f)))),
        shadowElevation = 4.dp
    ) {
        Box(Modifier.drawWithCache {
            val w = size.width
            val h = size.height
            val radius = maxOf(w, h) * 0.88f
            val upperPool = Brush.radialGradient(
                listOf(pigment, pigment.copy(alpha = 0.48f), pigment.copy(alpha = 0f)),
                center = Offset(w * 1.02f, h * 0.03f), radius = radius
            )
            val lowerPool = Brush.radialGradient(
                listOf(pigment.copy(alpha = 0.65f), pigment.copy(alpha = 0f)),
                center = Offset(w * 0.94f, h * 1.12f), radius = radius * 0.75f
            )
            val ribbon = Path().apply {
                moveTo(w * 0.48f, -h * 0.1f)
                cubicTo(w * 0.19f, h * 0.30f, w * 1.14f, h * 0.34f, w * 0.70f, h * 1.1f)
                lineTo(w * 1.2f, h * 1.1f)
                lineTo(w * 1.2f, -h * 0.1f)
                close()
            }
            val ribbonWash = Brush.linearGradient(
                listOf(pigment.copy(alpha = 0f), pigment.copy(alpha = 0.38f), pigment.copy(alpha = 0f)),
                start = Offset(w * 0.3f, 0f), end = Offset(w, h)
            )
            onDrawBehind {
                drawRect(upperPool)
                drawRect(lowerPool)
                drawPath(ribbon, ribbonWash)
            }
        }) {
            Box(Modifier.padding(contentPadding), content = content)
        }
    }
}

internal val LocalDebut = staticCompositionLocalOf { false }

@Composable
internal fun BoardArt(tone: HomeTone, modifier: Modifier) {
    val art = when (tone) {
        HomeTone.Sage -> R.drawable.board_sage
        HomeTone.Peach -> R.drawable.board_peach
        HomeTone.Rose -> R.drawable.board_rose
        HomeTone.Stone -> R.drawable.board_stone
        HomeTone.Blue -> R.drawable.board_blue
        HomeTone.Violet -> R.drawable.board_violet
        HomeTone.Gold -> error("Daily Challenge uses a calendar")
    }
    Image(painterResource(art), null, modifier)
}

internal fun Modifier.enamel(tint: Color): Modifier {
    val shape = RoundedCornerShape(10.dp)
    return background(Brush.verticalGradient(listOf(lerp(tint, Color.White, .08f), tint,
        lerp(tint, Color.Black, .13f))), shape).border(1.dp, Color.White.copy(.22f), shape)
}
