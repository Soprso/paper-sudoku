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
    @Test fun `journal labels stay complete at adaptive column widths for every font`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        for (font in AppFont.entries) for (scale in listOf(1f, 1.3f, 2f)) {
            val typography = paperTypography(font)
            val measurer = TextMeasurer(createFontFamilyResolver(context), Density(1f, scale), LayoutDirection.Ltr)
            for (screenWidth in listOf(320, 360, 411, 600)) {
                val available = screenWidth - 32
                val columns = journalColumns(available.toFloat(), scale)
                val contentWidth = (available - 10 * (columns - 1)) / columns - 24
                val labels = listOf(
                    "Mini Sudoku" to typography.titleSmall,
                    "16×16 Sudoku" to typography.titleSmall,
                    "Diabolical" to typography.titleMedium,
                    "6 × 6 · Digits 1–6" to typography.bodySmall,
                    "New · 4 × 4 boxes · 1–9, A–G" to typography.bodySmall,
                    "12,345 completed" to typography.bodySmall,
                    "Chapter 123 · 100%" to typography.labelSmall,
                    "Resume\nBoard 12345" to typography.labelMedium
                )
                for ((label, style) in labels) {
                    val width = when {
                        label.startsWith("Resume") -> contentWidth - 48 - 6 - 8 - 18
                        label.endsWith("Sudoku") || label == "Diabolical" || label.endsWith("completed") ->
                            contentWidth - 36 - 8
                        else -> contentWidth
                    }
                    val measured = measurer.measure(label, style, constraints = Constraints(maxWidth = width))
                    assertFalse("$font / $scale / $screenWidth: $label", measured.hasVisualOverflow)
                    assertEquals(label.length, measured.getLineEnd(measured.lineCount - 1))
                }
            }
        }
    }
}
