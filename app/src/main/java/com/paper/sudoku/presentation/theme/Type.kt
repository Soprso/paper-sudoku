package com.paper.sudoku.presentation.theme

import androidx.compose.material3.Typography
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.AppFont

val PatrickHandFamily = FontFamily(
    Font(R.font.patrick_hand_regular, FontWeight.Normal)
)

private val ManropeFamily = FontFamily(
    Font(R.font.manrope_regular, FontWeight.Normal),
    Font(R.font.manrope_medium, FontWeight.Medium),
    Font(R.font.manrope_semibold, FontWeight.SemiBold),
    Font(R.font.manrope_bold, FontWeight.Bold)
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun variableFontFamily(resource: Int) = FontFamily(
    *listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
        .map { weight ->
            Font(
                resource,
                weight = weight,
                variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
            )
        }.toTypedArray()
)

private val NunitoFamily = variableFontFamily(R.font.nunito_variable)
private val LoraFamily = variableFontFamily(R.font.lora_variable)

fun AppFont.fontFamily(): FontFamily = when (this) {
    AppFont.PATRICK_HAND -> PatrickHandFamily
    AppFont.MANROPE -> ManropeFamily
    AppFont.NUNITO -> NunitoFamily
    AppFont.LORA -> LoraFamily
}

val LocalAppFontFamily = staticCompositionLocalOf { PatrickHandFamily }

/** Keeps existing explicit-font consumers (including board digits) theme-aware. */
val HandwrittenFamily: FontFamily
    @Composable get() = LocalAppFontFamily.current

/** Existing call sites share the selected Material typography without per-screen edits. */
val PaperTypography: Typography
    @Composable get() = MaterialTheme.typography

/**
 * Typography tiers that receive different optical corrections.
 *
 * Patrick Hand's cap height, x-height and advances are smaller than the other
 * bundled families at the same `sp`, and the deficit reads strongest at small
 * sizes. Small text therefore receives the largest correction, while display
 * text (where cap height dominates) receives the smallest.
 */
enum class OpticalTier(val patrickHandScale: Float) {
    /** Display and headline styles, 22sp and above. */
    Display(1.06f),

    /** Title and body styles, roughly 16-21sp. */
    Body(1.08f),

    /** Label styles, 15sp and below. */
    Label(1.10f)
}

/**
 * Per-tier optical multipliers for the selected font.
 *
 * Non-Patrick-Hand families use [None] (every factor is 1f), so their sizes are
 * bit-for-bit identical to the original typography table.
 */
@Immutable
data class OpticalScale(
    val display: Float = 1f,
    val body: Float = 1f,
    val label: Float = 1f
) {
    val isIdentity: Boolean
        get() = display == 1f && body == 1f && label == 1f

    fun factor(tier: OpticalTier): Float = when (tier) {
        OpticalTier.Display -> display
        OpticalTier.Body -> body
        OpticalTier.Label -> label
    }

    /**
     * Pure conversion shared by composables and text-measurement code, so a
     * measured style and its rendered style can never drift apart.
     */
    fun scaledSp(base: Float, tier: OpticalTier): TextUnit =
        (base * factor(tier)).sp

    companion object {
        val None = OpticalScale()

        fun forFont(font: AppFont): OpticalScale =
            if (font == AppFont.PATRICK_HAND) {
                OpticalScale(
                    display = OpticalTier.Display.patrickHandScale,
                    body = OpticalTier.Body.patrickHandScale,
                    label = OpticalTier.Label.patrickHandScale
                )
            } else {
                None
            }
    }
}

val LocalOpticalScale = staticCompositionLocalOf { OpticalScale.None }

/**
 * Scales a hardcoded text size for the current font and the given tier.
 *
 * Only call this for text sizes. Distances, padding, stroke widths, board
 * geometry and canvas coordinates stay in dp/px and must not use it.
 */
@Composable
fun opticalSp(base: Float, tier: OpticalTier): TextUnit =
    LocalOpticalScale.current.scaledSp(base, tier)

/**
 * One central typography scale for the whole app.
 *
 * Sizes were nudged up by roughly 1–2sp for phone readability while keeping the
 * existing Patrick Hand family, weights and hierarchy. Display and Sudoku board
 * digits are intentionally left unchanged so large numerals and grid cells stay
 * balanced.
 *
 * Patrick Hand is optically enlarged per [OpticalTier] because its glyphs are
 * shorter and much narrower than the other bundled families at the same size.
 * `fontSize` and `lineHeight` scale together so line spacing and container fit
 * stay proportionally unchanged; letter spacing is not scaled.
 */
fun paperTypography(font: AppFont): Typography {
    val family = font.fontFamily()
    val scale = OpticalScale.forFont(font)
    val display = scale.display
    val body = scale.body
    val label = scale.label
    return Typography(
        displayLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = (58f * display).sp,
            lineHeight = (62f * display).sp,
            letterSpacing = 0.5.sp
        ),
        displayMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = (44f * display).sp,
            lineHeight = (48f * display).sp
        ),
        displaySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = (34f * display).sp,
            lineHeight = (39f * display).sp
        ),
        headlineLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = (31f * display).sp,
            lineHeight = (39f * display).sp,
            letterSpacing = (-0.5).sp
        ),
        headlineMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = (26f * display).sp,
            lineHeight = (34f * display).sp,
            letterSpacing = (-0.3).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = (22f * display).sp,
            lineHeight = (29f * display).sp
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = (19f * body).sp,
            lineHeight = (26f * body).sp
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = (17f * body).sp,
            lineHeight = (23f * body).sp
        ),
        titleSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = (15f * body).sp,
            lineHeight = (21f * body).sp
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = (17f * body).sp,
            lineHeight = (25f * body).sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = (15f * body).sp,
            lineHeight = (22f * body).sp
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = (13f * body).sp,
            lineHeight = (19f * body).sp
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = (15f * label).sp,
            lineHeight = (21f * label).sp,
            letterSpacing = 0.1.sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = (13f * label).sp,
            lineHeight = (18f * label).sp,
            letterSpacing = 0.4.sp
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = (11f * label).sp,
            lineHeight = (15f * label).sp,
            letterSpacing = 1.4.sp
        )
    )
}
