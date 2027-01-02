package com.paper.sudoku.presentation.game.studio

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.theme.*

@Immutable
internal data class BoardSkin(
    val id: BoardSkinId,
    val name: String,
    val light: BoardPalette,
    val dark: BoardPalette
) {
    fun resolve(isDark: Boolean) = if (isDark) dark else light
}

/** SudokuColors already describes cells, ink, stats, tools, highlights and feedback.
 * Only the additional gameplay-specific surfaces need separate roles. */
@Immutable
internal class BoardPalette(
    val colors: SudokuColors,
    val classic: Boolean = false,
    val regions: RegionInks? = null
) {
    // Full-screen paper and its texture always follow the original app theme.
    val originalPaper = if (colors.isDark) DarkPaperColors else LightPaperColors
    val key = if (classic) {
        if (colors.isDark) colors.paperElevated else colors.paper
    } else lerp(colors.gridBackground, colors.selectedCell, .22f)
    val keyBorder = if (classic) colors.sageAccent.copy(alpha = .55f) else colors.lineThick
    val toolPressed = colors.relatedCell
    val toolActive = if (classic) colors.correct.copy(alpha = .13f) else colors.selectedCell
    val hintBadge = if (classic) colors.paperElevated else colors.hintWash
    val pencilBadge = if (classic) colors.paperElevated else colors.accentSoft
    val difficulty = when {
        classic -> if (colors.isDark) DarkDifficultyColors else LightDifficultyColors
        else -> mapOf(
            Difficulty.EASY to colors.correct, Difficulty.MEDIUM to colors.hint,
            Difficulty.HARD to colors.error, Difficulty.DIABOLICAL to colors.ink
        )
    }
}

// Null outside the gameplay destination (including tutorial boards).
internal val LocalBoardPalette = staticCompositionLocalOf<BoardPalette?> { null }

internal object BoardSkinRegistry {
    private val originals = listOf(
        BoardSkin(BoardSkinId.CLASSIC, "Classic Paper",
            BoardPalette(LightPaperColors, classic = true), BoardPalette(DarkPaperColors, classic = true)),
        BoardSkin(BoardSkinId.SAKURA, "Sakura Blossom",
            palette(0xFCEBF1, 0xFFF8FB, 0x783B59, 0xCBA3B8, 0xF4B6CF, 0xF9DDE9, 0xB64D80, 0xB98639, 0x604CC5),
            palette(0x251B2B, 0x332337, 0xF2C4DA, 0x936580, 0x70405D, 0x483047, 0xF2A2C8, 0xEBC17B, 0xBDBAFF)),
        BoardSkin(BoardSkinId.OCEAN, "Ocean Breeze",
            palette(0xE4F4F8, 0xF4FCFF, 0x234C68, 0x8CB8C9, 0xA7DCEB, 0xD7EFF5, 0x16859D, 0xB37B29, 0x007A74),
            palette(0x0D2233, 0x132F43, 0xB9E5F4, 0x527F97, 0x205E7A, 0x1B4057, 0x5AD6E5, 0xF0CA76, 0x51F4CE)),
        BoardSkin(BoardSkinId.FOREST, "Emerald Forest",
            palette(0xE9F0DF, 0xF8FBF3, 0x34553D, 0x9BAF94, 0xB9D9A7, 0xE0ECD6, 0x38834D, 0xA87C36, 0x007278),
            palette(0x14271F, 0x20382B, 0xC4E3B8, 0x688D72, 0x365E42, 0x2A4935, 0x91D99B, 0xDCC37E, 0x63ECE4)),
        BoardSkin(BoardSkinId.AMETHYST, "Royal Amethyst",
            palette(0xEEE8FA, 0xFBF8FF, 0x503C78, 0xB3A0D1, 0xD5C0F4, 0xE9DFF8, 0x8053BE, 0xAD8136, 0x9C328F),
            palette(0x21182F, 0x302440, 0xDCCAF9, 0x82709F, 0x584078, 0x403254, 0xC4A0FF, 0xE8C46F, 0xFFA6E8)),
        BoardSkin(BoardSkinId.GOLD, "Golden Royal",
            palette(0xF3E9D3, 0xFFFCF2, 0x53432B, 0xB6A17A, 0xEBD299, 0xF4E8C9, 0x95701E, 0xB58B31, 0x99501E),
            palette(0x181818, 0x252525, 0xF1DFB0, 0x827454, 0x57492D, 0x383329, 0xEAC66B, 0xFFDC85, 0xFFA977)),
        BoardSkin(BoardSkinId.NEON, "Cyber Neon",
            palette(0xE8EDF7, 0xF8FAFF, 0x273A65, 0x95A5CD, 0xC0D6FC, 0xDFE6FA, 0x5656D1, 0xB1469D, 0x4F43CB),
            palette(0x0A1020, 0x111C32, 0xC4EFFF, 0x425B87, 0x24496A, 0x1C304B, 0x44E5ED, 0xF38BE9, 0x4CF4E1)),
        BoardSkin(BoardSkinId.FROST, "Arctic Frost",
            palette(0xEAF0F5, 0xFCFEFF, 0x354F65, 0xA0B5C5, 0xC3DFEF, 0xE2EEF6, 0x427FA6, 0xB38A47, 0x245ABD),
            palette(0x192630, 0x243642, 0xD6EAF5, 0x718C9E, 0x3C6076, 0x304754, 0x9EDCF7, 0xE4CA93, 0x82BFFF))
    )
    val skins = originals + regionalSkins(originals)
    private val byId = skins.associateBy { it.id }
    operator fun get(id: BoardSkinId) = byId.getValue(id)

    // All adjustments happen once at registry construction, never per cell.
    private fun palette(
        background: Int, board: Int, given: Int, grid: Int, selection: Int, related: Int,
        primary: Int, reward: Int, player: Int
    ): BoardPalette {
        fun rgb(value: Int) = Color(value or 0xFF000000.toInt())
        val paper = rgb(background)
        val surface = rgb(board)
        val dark = surface.luminance() < .5f
        val endpoint = if (dark) Color.White else Color.Black
        val selected = rgb(selection)
        val wash = rgb(related)
        val accent = rgb(primary)
        val error = if (dark) Color(0xFFFF9290) else Color(0xFFBB243B)
        val mistake = lerp(surface, error, .18f)
        val hintWash = lerp(surface, rgb(reward), .17f)
        val matching = lerp(wash, rgb(player), .13f)
        val selectedMatch = lerp(selected, matching, .35f)
        val secondary = lerp(paper, selected, .4f)
        val darkestLightOrBrightestDark = listOf(surface, paper, selected, wash, mistake, hintWash, matching, secondary)
            .map { it.luminance() }.let { if (dark) it.max() else it.min() }
        fun legible(source: Color, minimum: Float = 4.55f): Color {
            val backdrop = darkestLightOrBrightestDark + .05f
            for (step in 0..40) {
                val result = lerp(source, endpoint, step / 40f)
                val ink = result.luminance() + .05f
                if (maxOf(ink, backdrop) / minOf(ink, backdrop) >= minimum) return result
            }
            return endpoint
        }
        val ink = legible(rgb(given))
        val emphasis = legible(accent)
        val gridInk = legible(rgb(grid), 3.05f)
        return BoardPalette(SudokuColors(
            paper = paper, paperSecondary = secondary, paperElevated = lerp(surface, wash, .35f),
            gridBackground = surface, ink = ink, fixedClue = ink, userNumber = legible(rgb(player)),
            inkSecondary = legible(lerp(ink, rgb(grid), .6f)), inkFaint = lerp(ink, paper, .46f),
            selectedCell = selected, relatedCell = wash, matchingCell = selectedMatch, matchingNumberCell = matching,
            correct = legible(lerp(accent, rgb(player), .18f)), error = legible(error), errorWash = mistake,
            hint = legible(rgb(reward)), hintWash = hintWash, pencil = legible(lerp(ink, rgb(grid), .45f)),
            lineThin = rgb(grid), lineThick = gridInk, outerLine = lerp(gridInk, ink, .55f),
            border = rgb(grid), shadow = if (dark) Color(0x44000000) else ink.copy(alpha = .12f),
            accent = emphasis, accentSoft = wash, pinkAccent = emphasis, pinkAccentSoft = selected,
            sageAccent = emphasis, sageAccentSoft = lerp(surface, accent, .16f),
            completionHighlight = lerp(surface, accent, .38f)
        ))
    }
}
