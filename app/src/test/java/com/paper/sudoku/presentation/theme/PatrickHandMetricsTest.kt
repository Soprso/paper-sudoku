package com.paper.sudoku.presentation.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.AppFont
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Measures real glyph ink from the bundled font files and checks that the
 * optical scale actually closes the cap-height/x-height gap against Manrope.
 *
 * These are metric checks, not rendering tests: they guard the reason the scale
 * exists and would fail if the factors were removed or inverted.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PatrickHandMetricsTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `unscaled Patrick Hand is shorter than Manrope at the same size`() {
        val patrickHand = paint(R.font.patrick_hand_regular, 100f)
        val manrope = paint(R.font.manrope_regular, 100f)

        val ratio = inkHeight(patrickHand, "H") / inkHeight(manrope, "H")
        assertTrue("raw cap ratio was $ratio", ratio < 0.96f)
    }

    @Test
    fun `display tier reaches cap height parity with Manrope`() {
        val patrickHand = paint(R.font.patrick_hand_regular, 100f * OpticalTier.Display.patrickHandScale)
        val manrope = paint(R.font.manrope_regular, 100f)

        val ratio = inkHeight(patrickHand, "H") / inkHeight(manrope, "H")
        assertTrue("scaled cap ratio was $ratio", ratio in 0.95f..1.05f)
    }

    @Test
    fun `label tier closes most of the x-height gap`() {
        val patrickHand = paint(R.font.patrick_hand_regular, 100f * OpticalTier.Label.patrickHandScale)
        val manrope = paint(R.font.manrope_regular, 100f)

        val ratio = inkHeight(patrickHand, "x") / inkHeight(manrope, "x")
        assertTrue("scaled x-height ratio was $ratio", ratio in 0.90f..1.04f)
    }

    @Test
    fun `optical scale does not stretch Patrick Hand to Manrope width`() {
        // The correction targets perceived size; the narrow handwriting shape
        // is intentional and must remain clearly narrower.
        val patrickHand = paint(R.font.patrick_hand_regular, 100f * OpticalTier.Display.patrickHandScale)
        val manrope = paint(R.font.manrope_regular, 100f)

        val phWidth = inkWidth(patrickHand, "Difficulty")
        val manropeWidth = inkWidth(manrope, "Difficulty")
        assertTrue("widths were $phWidth vs $manropeWidth", phWidth < manropeWidth * 0.92f)
    }

    @Test
    fun `every family exposes the expected typography scale`() {
        AppFont.entries.forEach { font ->
            val scale = OpticalScale.forFont(font)
            if (font == AppFont.PATRICK_HAND) {
                assertTrue(!scale.isIdentity)
            } else {
                assertTrue("$font must not be scaled", scale.isIdentity)
            }
        }
    }

    private fun paint(resource: Int, size: Float): Paint {
        val loaded = ResourcesCompat.getFont(context, resource)
            ?: error("missing font resource $resource")
        // Pin the weight axis so variable fonts and static files are compared
        // at the same 400 weight the app uses for body text.
        val typeface = Typeface.create(loaded, 400, false)
        return Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.typeface = typeface
            textSize = size
        }
    }

    private fun inkHeight(paint: Paint, text: String): Float {
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        return bounds.height().toFloat()
    }

    private fun inkWidth(paint: Paint, text: String): Float {
        val bounds = Rect()
        paint.getTextBounds(text, 0, text.length, bounds)
        return bounds.width().toFloat()
    }
}
