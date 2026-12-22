package com.paper.sudoku.presentation.shop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.opticalSp

/**
 * The one paper treatment the app currently uses.
 *
 * The palette mirrors the real global colours in `Theme.kt`; there are no
 * preview-only themes here, so the gallery never suggests a choice the board
 * cannot honour.
 */
private data class ShopTheme(
    val name: String,
    val description: String,
    val paper: Color,
    val board: Color,
    val thinLine: Color,
    val thickLine: Color,
    val ink: Color,
    val accent: Color,
    val margin: Color
)

private val PaperClassic = ShopTheme(
    name = "Paper Classic",
    description = "Cream paper, green rules and a soft pink margin.",
    paper = Color(0xFFFAF7EF),
    board = Color(0xFFFFFDF8),
    thinLine = Color(0xFFD9D3C6),
    thickLine = Color(0xFF9AA6B2),
    ink = Color(0xFF303D50),
    accent = Color(0xFF3879C9),
    margin = Color(0xFFE8A5C8)
)

/** Preview the active appearance without introducing a separate theme selector. */
@Composable
internal fun ThemeGallery(
    state: LazyListState,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    LazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = PaddingValues(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Themes",
                    style = PaperTypography.headlineMedium,
                    color = colors.ink
                )
                Text(
                    text = "Give your Sudoku board a little personality.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
        }

        item {
            SectionLabel("Current theme")
        }

        item {
            ThemeCard(
                theme = if (colors.isDark) PaperClassic.copy(
                    name = "Midnight Paper",
                    description = "Layered navy paper, soft blue ink and quiet lavender accents.",
                    paper = colors.paper,
                    board = colors.gridBackground,
                    thinLine = colors.lineThin,
                    thickLine = colors.lineThick,
                    ink = colors.fixedClue,
                    accent = colors.accent,
                    margin = colors.pinkAccent
                ) else PaperClassic,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ThemeCard(
    theme: ShopTheme,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp),
        containerColor = colors.paperElevated,
        borderColor = colors.accent.copy(alpha = 0.45f),
        cornerRadius = 20.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ThemeBoardPreview(
                theme = theme,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(148.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, colors.border, RoundedCornerShape(12.dp))
            )
            Text(
                text = theme.name,
                style = PaperTypography.titleLarge,
                color = colors.ink
            )
            Text(
                text = theme.description,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
            Row(
                modifier = Modifier.height(18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = "Active now",
                    style = PaperTypography.labelSmall.copy(
                        fontSize = opticalSp(10f, OpticalTier.Label)
                    ),
                    color = colors.accent,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * A sparse, valid miniature board shown in the theme's own paper, ink and rule
 * colours.
 */
@Composable
private fun ThemeBoardPreview(
    theme: ShopTheme,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val fontFamily = HandwrittenFamily

    Canvas(
        modifier = modifier.background(theme.paper)
    ) {
        val marginInset = 8.dp.toPx()
        val boardInset = 10.dp.toPx()

        // A soft pink margin, echoing the ruled paper behind the app.
        drawLine(
            color = theme.margin.copy(alpha = 0.55f),
            start = Offset(marginInset, 0f),
            end = Offset(marginInset, size.height),
            strokeWidth = 1.3.dp.toPx()
        )

        val availableWidth = (size.width - marginInset - boardInset).coerceAtLeast(1f)
        val availableHeight = (size.height - boardInset * 2f).coerceAtLeast(1f)
        val boardSize = minOf(availableWidth, availableHeight)
        val left = marginInset + (availableWidth - boardSize) / 2f
        val top = (size.height - boardSize) / 2f
        val cell = boardSize / 9f

        drawRect(
            color = theme.board,
            topLeft = Offset(left, top),
            size = Size(boardSize, boardSize)
        )

        // A single highlighted cell, like the active cell on a real board.
        drawRect(
            color = theme.accent.copy(alpha = 0.14f),
            topLeft = Offset(left + 4 * cell, top + 4 * cell),
            size = Size(cell, cell)
        )

        for (i in 0..9) {
            val isThick = i % 3 == 0
            val lineColor = if (isThick) theme.thickLine else theme.thinLine
            val strokeWidth = if (isThick) 1.2.dp.toPx() else 0.7.dp.toPx()
            drawLine(
                color = lineColor,
                start = Offset(left + i * cell, top),
                end = Offset(left + i * cell, top + boardSize),
                strokeWidth = strokeWidth
            )
            drawLine(
                color = lineColor,
                start = Offset(left, top + i * cell),
                end = Offset(left + boardSize, top + i * cell),
                strokeWidth = strokeWidth
            )
        }

        val digitStyle = TextStyle(
            fontFamily = fontFamily,
            fontSize = (cell * 0.62f).toSp(),
            color = theme.ink
        )
        for (index in 0 until 81) {
            if (index % 4 != 0) continue
            val digit = ThemePreviewGrid[index] - '0'
            val textLayout = textMeasurer.measure(digit.toString(), digitStyle)
            val row = index / 9
            val col = index % 9
            drawText(
                textLayoutResult = textLayout,
                color = theme.ink,
                topLeft = Offset(
                    left + (col + 0.5f) * cell - textLayout.size.width / 2f,
                    top + (row + 0.5f) * cell - textLayout.size.height / 2f
                )
            )
        }

        drawRect(
            color = theme.thickLine,
            topLeft = Offset(left, top),
            size = Size(boardSize, boardSize),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

/** Decorative, valid solved board used only by the theme preview. */
private const val ThemePreviewGrid =
    "534678912672195348198342567859761423426853791713924856961537284287419635345286179"
