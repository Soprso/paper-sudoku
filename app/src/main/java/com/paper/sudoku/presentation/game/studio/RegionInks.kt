package com.paper.sudoku.presentation.game.studio

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.presentation.theme.SudokuColors

/** Shared by gameplay, the Studio swatches and the protected Future Sight canvas. */
internal class RegionInks(val tones: List<SudokuColors>) {
    operator fun get(g: BoardGeometry, index: Int): SudokuColors {
        val band = g.row(index) / g.boxHeight
        val stack = g.col(index) / g.boxWidth
        return tones[(band + stack) % tones.size]
    }
}

/** Each side of a light/dark boundary gets its own contrasting half-stroke. */
internal fun DrawScope.regionGrid(inks: RegionInks, g: BoardGeometry, preview: Boolean = false) {
    val cell = size.width / g.size
    val major = (if (preview) .7.dp else 1.1.dp).toPx()
    val minor = (if (preview) .45.dp else .6.dp).toPx().coerceAtLeast(1f)
    val w = g.boxWidth * cell
    val h = g.boxHeight * cell
    for (box in g.boxes) {
        val start = box.first()
        val c = inks[g, start]
        val x = g.col(start) * cell
        val y = g.row(start) * cell
        for (i in 1 until g.boxWidth) drawLine(c.lineThin, Offset(x+i*cell,y), Offset(x+i*cell,y+h), minor)
        for (i in 1 until g.boxHeight) drawLine(c.lineThin, Offset(x,y+i*cell), Offset(x+w,y+i*cell), minor)
        drawRect(c.lineThick, Offset(x + major/2, y + major/2), Size(w-major, h-major), style = Stroke(major))
    }
}

private fun rgb(value: Int) = Color(value or 0xFF000000.toInt())

internal fun regionalSkins(originals: List<BoardSkin>): List<BoardSkin> {
    fun design(id: BoardSkinId, name: String, shell: BoardSkinId, accent: Int, vararg papers: Int): BoardSkin {
        val base = originals.single { it.id == shell }
        fun variant(dark: Boolean): BoardPalette {
            val chrome = base.resolve(dark).colors
            val tones = papers.map { value ->
                val paper = rgb(value)
                // Retain the intentional light/dark rhythm even in night mode, but reduce glare.
                val surface = if (dark && paper.luminance() > .45f) lerp(paper, Color(0xFF4D5364), .09f) else paper
                region(chrome, surface, rgb(accent))
            }
            return BoardPalette(chrome, regions = RegionInks(tones))
        }
        return BoardSkin(id, name, variant(false), variant(true))
    }
    return listOf(
        design(BoardSkinId.SAGE_LINEN, "Sage & Linen", BoardSkinId.FOREST, 0x17614F, 0xB7D7BE, 0xFCEDD3),
        design(BoardSkinId.EMBER_NOIR, "Ember Noir", BoardSkinId.GOLD, 0xAD4910, 0x26272D, 0xFFB677, 0xFFFAE9),
        design(BoardSkinId.OCEAN_SANDS, "Ocean Sands", BoardSkinId.OCEAN, 0x006789, 0x96E2D7, 0xADD3FA, 0xFFE7BB),
        design(BoardSkinId.LAVENDER_BLOOM, "Lavender Bloom", BoardSkinId.AMETHYST, 0x6632A6, 0xD4C3F8, 0xFFDAE8),
        design(BoardSkinId.MIDNIGHT_ROYAL, "Midnight Royal", BoardSkinId.FROST, 0x364FAF, 0x14244A, 0xB9DEFF, 0xF6DCA3)
    )
}

/** Bound every overlay to one of these fills. Resolve ink once against the worst background,
 * so text never switches polarity or flickers during a selection crossfade. */
private fun region(chrome: SudokuColors, base: Color, dye: Color): SudokuColors {
    val dark = base.luminance() < .18f
    val pole = if (dark) Color.White else Color.Black
    val accent = if (dark) Color(0xFFFFC668) else dye
    val blue = if (dark) Color(0xFF79DFFF) else Color(0xFF004AB2)
    val red = if (dark) Color(0xFFFFA49F) else Color(0xFFAC002A)
    val purple = if (dark) Color(0xFFE1AAFF) else Color(0xFF76229D)
    fun wash(ink: Color, amount: Float) = lerp(base, ink, amount)
    val selected = wash(accent, .24f)
    val related = wash(accent, .11f)
    val match = wash(blue, .21f)
    val active = wash(blue, .27f)
    val mistake = wash(red, .15f)
    val hint = wash(purple, .14f)
    val fills = listOf(base, selected, related, match, active, mistake, hint)
    val limit = (if (dark) fills.maxOf { it.luminance() } else fills.minOf { it.luminance() }) + .05f
    fun ink(source: Color, minimum: Float = 4.8f): Color {
        for (step in 0..50) {
            val result = lerp(source, pole, step / 50f)
            val l = result.luminance() + .05f
            if (maxOf(l, limit) / minOf(l, limit) >= minimum) return result
        }
        return pole
    }
    val given = ink(if (dark) Color(0xFFFFFAEB) else Color(0xFF182032))
    val primary = ink(accent)
    return chrome.copy(paper = base, gridBackground = base, paperElevated = base,
        selectedCell = selected, relatedCell = related, matchingCell = active, matchingNumberCell = match,
        fixedClue = given, ink = given, userNumber = ink(blue), pencil = ink(lerp(given, blue, .24f)),
        errorWash = mistake, error = ink(red), hintWash = hint, hint = ink(purple), accent = primary,
        sageAccent = ink(blue), pinkAccent = primary, pinkAccentSoft = selected, completionHighlight = related,
        lineThin = ink(wash(given, .36f), 3.1f), lineThick = ink(wash(given, .78f)), outerLine = given)
}
