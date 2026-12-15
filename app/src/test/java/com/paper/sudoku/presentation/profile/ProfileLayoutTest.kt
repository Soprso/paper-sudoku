package com.paper.sudoku.presentation.profile

import android.content.Context
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.domain.model.AppFont
import com.paper.sudoku.presentation.theme.fontFamily
import com.paper.sudoku.presentation.theme.paperTypography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * JVM sizing/text-layout checks only; these do not render the screen or replace
 * device validation. Native text measurement exercises the bundled font files.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileLayoutTest {
    @Test
    fun `metric grid changes columns at the content fit boundary`() {
        assertEquals(1, profileGridColumns(273.dp, 132.dp))
        assertEquals(2, profileGridColumns(274.dp, 132.dp))
        assertEquals(2, profileGridColumns(800.dp, 132.dp))
    }

    @Test
    fun `achievement grid supports one to three columns with font scale`() {
        assertEquals(1, profileGridColumns(280.dp, 144.dp, 3))
        assertEquals(2, profileGridColumns(320.dp, 144.dp, 3))
        assertEquals(3, profileGridColumns(600.dp, 144.dp, 3))
        assertEquals(1, profileGridColumns(320.dp, 144.dp * 2f, 3))
    }

    @Test
    fun `even very narrow windows retain a usable single column`() {
        assertEquals(1, profileGridColumns(0.dp, 144.dp))
        assertEquals(1, profileGridColumns(120.dp, 288.dp))
    }

    @Test
    fun `header actions wrap without losing text for all four fonts`() {
        forEachFontAndScale { measurer, font, scale ->
            val typography = paperTypography(font)
            // Narrow 320dp window, minus page/card padding, action padding and icon.
            val constraints = Constraints(maxWidth = 200)
            listOf("Edit name", "Change avatar").forEach { label ->
                val result = measurer.measure(
                    label, typography.labelLarge, constraints = constraints
                )
                assertFalse("$font at $scale: $label", result.hasVisualOverflow)
                assertEquals(label.length, result.getLineEnd(result.lineCount - 1))
            }
        }
    }

    @Test
    fun `metric columns reserve space for measured numbers in every font`() {
        forEachFontAndScale { measurer, font, scale ->
            // Same shared style the profile tile renders, including the
            // per-font optical scale, so measurement and layout cannot drift.
            val style = profileMetricNumberStyle(paperTypography(font), font.fontFamily())
            listOf("0", "12,345", "2,147,483,647", "120:59").forEach { value ->
                val measured = measurer.measure(value, style, softWrap = false)
                val minimumWidth = maxOf(132f * scale, measured.size.width + 56f).dp
                listOf(244.dp, 320.dp, 600.dp, 900.dp).forEach { width ->
                    val columns = profileGridColumns(width, minimumWidth)
                    if (columns == 2) {
                        val cellWidth = (width.value - 10f) / 2f
                        assertTrue("$font at $scale: $value", cellWidth >= minimumWidth.value)
                    }
                }
            }
        }
    }

    @Test
    fun `long badge names and progress remain complete when allowed to grow`() {
        forEachFontAndScale { measurer, font, scale ->
            val typography = paperTypography(font)
            listOf(
                "Consistent Perfection" to typography.labelLarge,
                "1,000 / 1,000 puzzles" to typography.bodySmall
            ).forEach { (text, style) ->
                val result = measurer.measure(text, style, constraints = Constraints(maxWidth = 124))
                assertFalse("$font at $scale: $text", result.hasVisualOverflow)
                assertEquals(text.length, result.getLineEnd(result.lineCount - 1))
            }
        }
    }

    private fun forEachFontAndScale(block: (TextMeasurer, AppFont, Float) -> Unit) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        AppFont.entries.forEach { font ->
            listOf(1f, 1.3f, 2f).forEach { scale ->
                block(
                    TextMeasurer(
                        defaultFontFamilyResolver = createFontFamilyResolver(context),
                        defaultDensity = Density(1f, scale),
                        defaultLayoutDirection = LayoutDirection.Ltr
                    ),
                    font,
                    scale
                )
            }
        }
    }
}
