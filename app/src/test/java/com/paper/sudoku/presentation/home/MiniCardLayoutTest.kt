package com.paper.sudoku.presentation.home

import android.content.Context
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.domain.model.AppFont
import com.paper.sudoku.presentation.theme.paperTypography
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Automated font/width checks, not device or screenshot validation. The card
 * deliberately has no fixed height or line limits: larger type can wrap. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MiniCardLayoutTest {
    @Test fun `vertical Mini labels stay complete at Classic column widths for every font`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (font in AppFont.entries) for (scale in listOf(1f, 1.3f, 2f)) {
            val typography = paperTypography(font)
            val measurer = TextMeasurer(createFontFamilyResolver(context), Density(1f, scale), LayoutDirection.Ltr)
            for (screenWidth in listOf(320, 360, 411, 600)) {
                // Home padding 20 each side, same 12dp gutter and 14dp card padding.
                val contentWidth = (screenWidth - 40 - 12) / 2 - 28
                val labels = listOf(
                    "Mini Sudoku" to typography.titleMedium,
                    "6 × 6 · Digits 1–6" to typography.bodySmall,
                    "12,345 completed" to typography.bodySmall,
                    "Chapter 123 · 100%" to typography.labelSmall,
                    "Resume\nBoard 12345" to typography.labelMedium
                )
                for ((label, style) in labels) {
                    val width = if (label.startsWith("Resume")) contentWidth - 48 else contentWidth
                    val measured = measurer.measure(label, style, constraints = Constraints(maxWidth = width))
                    assertFalse("$font / $scale / $screenWidth: $label", measured.hasVisualOverflow)
                    assertEquals(label.length, measured.getLineEnd(measured.lineCount - 1))
                }
            }
        }
    }
}
