package com.paper.sudoku.presentation.theme

import android.content.Context
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.AppFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The typography table is shared by every font, but Patrick Hand is optically
 * enlarged per tier so its perceived size matches the other families. These
 * tests pin that contract: the other three families keep the original numbers
 * exactly, while Patrick Hand multiplies both font size and line height by the
 * documented factor and leaves letter spacing alone.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 34])
class AppTypographyTest {
    @Test
    fun `every bundled font resource is loadable without network access`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        listOf(
            R.font.patrick_hand_regular,
            R.font.manrope_regular, R.font.manrope_medium,
            R.font.manrope_semibold, R.font.manrope_bold,
            R.font.nunito_variable, R.font.lora_variable
        ).forEach { assertNotNull(ResourcesCompat.getFont(context, it)) }
    }

    @Test
    fun `non Patrick Hand families keep the original typography values`() {
        val base = paperTypography(AppFont.MANROPE)

        // Anchors from the original table, so an accidental global scale fails.
        assertEquals(58f, base.displayLarge.fontSize.value, 0f)
        assertEquals(62f, base.displayLarge.lineHeight.value, 0f)
        assertEquals(15f, base.bodyMedium.fontSize.value, 0f)
        assertEquals(22f, base.bodyMedium.lineHeight.value, 0f)
        assertEquals(11f, base.labelSmall.fontSize.value, 0f)
        assertEquals(15f, base.labelSmall.lineHeight.value, 0f)

        listOf(AppFont.NUNITO, AppFont.LORA).forEach { font ->
            val actual = paperTypography(font)
            stylesOf(base).zip(stylesOf(actual)).forEach { (expected, candidate) ->
                val (name, expectedStyle) = expected
                val (_, actualStyle) = candidate
                assertEquals("$font $name size", expectedStyle.fontSize, actualStyle.fontSize)
                assertEquals("$font $name line height", expectedStyle.lineHeight, actualStyle.lineHeight)
                assertEquals("$font $name letter spacing", expectedStyle.letterSpacing, actualStyle.letterSpacing)
                assertEquals("$font $name weight", expectedStyle.fontWeight, actualStyle.fontWeight)
                assertEquals("$font $name family", font.fontFamily(), actualStyle.fontFamily)
            }
        }
    }

    @Test
    fun `Patrick Hand scales font size and line height by tier`() {
        val base = paperTypography(AppFont.MANROPE)
        val patrickHand = paperTypography(AppFont.PATRICK_HAND)

        stylesOf(base).zip(stylesOf(patrickHand)).forEach { (expected, candidate) ->
            val (name, baseStyle) = expected
            val (_, phStyle) = candidate
            val tier = tierOf(name)
            val factor = tier.patrickHandScale

            assertEquals(
                "$name size",
                baseStyle.fontSize.value * factor,
                phStyle.fontSize.value,
                0.001f
            )
            assertEquals(
                "$name line height",
                baseStyle.lineHeight.value * factor,
                phStyle.lineHeight.value,
                0.001f
            )
            assertEquals("$name letter spacing", baseStyle.letterSpacing, phStyle.letterSpacing)
            assertEquals("$name weight", baseStyle.fontWeight, phStyle.fontWeight)
            assertEquals("$name family", AppFont.PATRICK_HAND.fontFamily(), phStyle.fontFamily)
        }
    }

    @Test
    fun `Patrick Hand is larger than the other families at every style`() {
        val base = paperTypography(AppFont.MANROPE)
        val patrickHand = paperTypography(AppFont.PATRICK_HAND)
        stylesOf(base).zip(stylesOf(patrickHand)).forEach { (expected, candidate) ->
            assertTrue(
                "${expected.first} should be optically enlarged",
                candidate.second.fontSize.value > expected.second.fontSize.value
            )
            assertTrue(
                "${expected.first} line height should be optically enlarged",
                candidate.second.lineHeight.value > expected.second.lineHeight.value
            )
        }
    }

    @Test
    fun `hierarchy stays ordered within each role group for every family`() {
        val groups = listOf(
            listOf("displayLarge", "displayMedium", "displaySmall"),
            listOf("headlineLarge", "headlineMedium", "headlineSmall"),
            listOf("titleLarge", "titleMedium", "titleSmall"),
            listOf("bodyLarge", "bodyMedium", "bodySmall"),
            listOf("labelLarge", "labelMedium", "labelSmall")
        )
        AppFont.entries.forEach { font ->
            val byName = stylesOf(paperTypography(font)).toMap()
            groups.forEach { group ->
                val sizes = group.map { byName.getValue(it).fontSize.value }
                assertEquals("$font $group order", sizes.sortedDescending(), sizes)
            }
            // Cross-group boundaries are not asserted because each role is scaled
            // by its own tier: Patrick Hand's labelLarge (15 x 1.10) is slightly
            // larger than its titleSmall (15 x 1.08) by design.
            val display = groups[0].minOf { byName.getValue(it).fontSize.value }
            val headline = groups[1].maxOf { byName.getValue(it).fontSize.value }
            val title = groups[2].maxOf { byName.getValue(it).fontSize.value }
            assertTrue("$font display/headline", display >= headline)
            assertTrue("$font headline/title", headline >= title)
        }
    }

    @Test
    fun `optical scale is tier specific and identity for other fonts`() {
        val patrickHand = OpticalScale.forFont(AppFont.PATRICK_HAND)
        assertEquals(1.06f, patrickHand.factor(OpticalTier.Display), 0f)
        assertEquals(1.08f, patrickHand.factor(OpticalTier.Body), 0f)
        assertEquals(1.10f, patrickHand.factor(OpticalTier.Label), 0f)
        assertNotEquals(patrickHand.factor(OpticalTier.Label), patrickHand.factor(OpticalTier.Display))

        assertEquals(14.3f, patrickHand.scaledSp(13f, OpticalTier.Label).value, 0.001f)

        listOf(AppFont.MANROPE, AppFont.NUNITO, AppFont.LORA).forEach { font ->
            val scale = OpticalScale.forFont(font)
            assertTrue("$font must be identity", scale.isIdentity)
            OpticalTier.entries.forEach { tier ->
                assertEquals(1f, scale.factor(tier), 0f)
                assertEquals(15f, scale.scaledSp(15f, tier).value, 0f)
            }
        }
    }

    private fun stylesOf(typography: Typography): List<Pair<String, TextStyle>> = listOf(
        "displayLarge" to typography.displayLarge,
        "displayMedium" to typography.displayMedium,
        "displaySmall" to typography.displaySmall,
        "headlineLarge" to typography.headlineLarge,
        "headlineMedium" to typography.headlineMedium,
        "headlineSmall" to typography.headlineSmall,
        "titleLarge" to typography.titleLarge,
        "titleMedium" to typography.titleMedium,
        "titleSmall" to typography.titleSmall,
        "bodyLarge" to typography.bodyLarge,
        "bodyMedium" to typography.bodyMedium,
        "bodySmall" to typography.bodySmall,
        "labelLarge" to typography.labelLarge,
        "labelMedium" to typography.labelMedium,
        "labelSmall" to typography.labelSmall
    )

    private fun tierOf(styleName: String): OpticalTier = when (styleName) {
        "displayLarge", "displayMedium", "displaySmall",
        "headlineLarge", "headlineMedium", "headlineSmall" -> OpticalTier.Display
        "titleLarge", "titleMedium", "titleSmall",
        "bodyLarge", "bodyMedium", "bodySmall" -> OpticalTier.Body
        else -> OpticalTier.Label
    }
}
