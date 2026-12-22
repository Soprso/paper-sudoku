package com.paper.sudoku.presentation.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.paper.sudoku.domain.model.Difficulty

@Immutable
data class SudokuColors(
    val paper: Color,
    val paperSecondary: Color,
    val paperElevated: Color,
    val gridBackground: Color,
    val ink: Color,
    val inkSecondary: Color,
    val inkFaint: Color,
    val fixedClue: Color,
    val userNumber: Color,
    val selectedCell: Color,
    val relatedCell: Color,
    val matchingCell: Color,
    val matchingNumberCell: Color,
    val correct: Color,
    val error: Color,
    val errorWash: Color,
    val hint: Color,
    val hintWash: Color,
    val pencil: Color,
    val lineThin: Color,
    val lineThick: Color,
    val outerLine: Color,
    val border: Color,
    val shadow: Color,
    val accent: Color,
    val accentSoft: Color,
    /** Soft pastel pink for subtle highlights and selected cell accents. */
    val pinkAccent: Color,
    val pinkAccentSoft: Color,
    /** Light sage green for correct feedback and subtle highlights. */
    val sageAccent: Color,
    val sageAccentSoft: Color,
    /** Soft sage green background for completion animation highlights. */
    val completionHighlight: Color
) {
    val isDark: Boolean get() = paper.luminance() < 0.5f
    /** Bright Midnight accents need dark ink, not white labels. */
    val onAccent: Color get() = if (isDark) paper else Color(0xFFFDFBF6)
    val surfaceRaised: Color get() = if (isDark) Color(0xFF293347) else paperElevated
}

val LightPaperColors = SudokuColors(
    paper = Color(0xFFFAF7EF),
    paperSecondary = Color(0xFFF1EBDD),
    paperElevated = Color(0xFFFFFDF8),
    gridBackground = Color(0xFFFFFDF8),
    ink = Color(0xFF303D50),
    inkSecondary = Color(0xFF87909B),
    inkFaint = Color(0xFFB4B7B6),
    fixedClue = Color(0xFF28384B),
    userNumber = Color(0xFF3879C9),
    selectedCell = Color(0xFFFDF6FF),
    relatedCell = Color(0xFFF0F4F8),
    matchingCell = Color(0xFFD8EAFE),
    matchingNumberCell = Color(0xFFC9DEC9),
    correct = Color(0xFF359D76),
    error = Color(0xFFE66A6A),
    errorWash = Color(0xFFF9E4E1),
    hint = Color(0xFFE8A642),
    hintWash = Color(0xFFFBEFD8),
    pencil = Color(0xFF8293AA),
    lineThin = Color(0xFFD9D3C6),
    lineThick = Color(0xFF9AA6B2),
    outerLine = Color(0xFF6F7A87),
    border = Color(0xFFE6DFD0),
    shadow = Color(0x14303D50),
    accent = Color(0xFF3879C9),
    accentSoft = Color(0xFFEAF2FC),
    pinkAccent = Color(0xFFE8A5C8),
    pinkAccentSoft = Color(0xFFFDF0F8),
    sageAccent = Color(0xFFA8D5A8),
    sageAccentSoft = Color(0xFFF0F8F0),
    completionHighlight = Color(0xFFDFF0D9)
)

val DarkPaperColors = SudokuColors(
    paper = Color(0xFF151923),
    paperSecondary = Color(0xFF1B2130),
    paperElevated = Color(0xFF222A3A),
    gridBackground = Color(0xFF202838),
    ink = Color(0xFFF1F0EA),
    inkSecondary = Color(0xFFB2BAC8),
    inkFaint = Color(0xFF9CA6B7),
    fixedClue = Color(0xFFAFC4E5),
    userNumber = Color(0xFFF2F0E8),
    selectedCell = Color(0xFF354C70),
    relatedCell = Color(0xFF2D3A50),
    matchingCell = Color(0xFF3B4666),
    matchingNumberCell = Color(0xFF3B4666),
    correct = Color(0xFF86B99F),
    error = Color(0xFFE58B8B),
    errorWash = Color(0xFF442F3A),
    hint = Color(0xFFD6B875),
    hintWash = Color(0xFF393529),
    pencil = Color(0xFFB8C2D3),
    lineThin = Color(0xFF465268),
    lineThick = Color(0xFF75839A),
    outerLine = Color(0xFF8996AA),
    border = Color(0xFF343E50),
    shadow = Color(0x33000000),
    accent = Color(0xFF83AEEA),
    accentSoft = Color(0xFF293C59),
    pinkAccent = Color(0xFFB8A4DE),
    pinkAccentSoft = Color(0xFF354C70),
    sageAccent = Color(0xFF86B99F),
    sageAccentSoft = Color(0xFF273B35),
    completionHighlight = Color(0xFF334E43)
)

val LocalSudokuColors = staticCompositionLocalOf { LightPaperColors }

/**
 * Subtle accent colors for difficulty labels and level indicators.
 *
 * The light values are the exact brand colors; the dark values keep the same
 * hues but brighten them so labels stay readable on dark paper.
 */
val LightDifficultyColors: Map<Difficulty, Color> = mapOf(
    Difficulty.EASY to Color(0xFF359D76),
    Difficulty.MEDIUM to Color(0xFFD99532),
    Difficulty.HARD to Color(0xFFDC5B5B),
    Difficulty.DIABOLICAL to Color(0xFF30343B)
)

val DarkDifficultyColors: Map<Difficulty, Color> = mapOf(
    Difficulty.EASY to Color(0xFF86B99F),
    Difficulty.MEDIUM to Color(0xFFE8B77C),
    Difficulty.HARD to Color(0xFFDE9292),
    Difficulty.DIABOLICAL to Color(0xFFF1F0EA)
)

val LocalDifficultyColors =
    staticCompositionLocalOf<Map<Difficulty, Color>> { LightDifficultyColors }

/**
 * Coordinated, muted palette for the statistics charts: soft green, warm
 * amber, muted coral, muted blue, and warm neutral ivory. The light values
 * are the calm brand tones; the dark values brighten the same hues so bars
 * stay readable on dark paper.
 */
val LightStatsPalette: List<Color> = listOf(
    Color(0xFF359D76),
    Color(0xFFD99532),
    Color(0xFFDC5B5B),
    Color(0xFF4A82C5),
    Color(0xFFF1EBDD)
)

val DarkStatsPalette: List<Color> = listOf(
    Color(0xFF6BC7A0),
    Color(0xFFE8B25E),
    Color(0xFFE98B8B),
    Color(0xFF82B7F2),
    Color(0xFF39414B)
)

val LocalStatsPalette = staticCompositionLocalOf<List<Color>> { LightStatsPalette }

/** The statistics chart palette for the active paper appearance. */
@Composable
fun statsPalette(): List<Color> = LocalStatsPalette.current

/** The label color for [difficulty] in the active paper appearance. */
@Composable
fun difficultyColor(difficulty: Difficulty): Color =
    LocalDifficultyColors.current[difficulty] ?: LocalSudokuColors.current.ink
