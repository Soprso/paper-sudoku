package com.paper.sudoku.presentation.components

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchPreviewTest {
    @Test fun previewTileOpening() {
        for (night in listOf(false, true)) {
            val theme = if (night) "DARK" else "LIGHT"
            val art = OpeningArt(RuntimeEnvironment.getApplication(), night)
            val folder = File("build/reports/tiles/$theme").apply { mkdirs() }
            var lastWidth = 0
            for (i in listOf(0, 15, 30, 45)) {
                val image = Bitmap.createBitmap(822, 1828, Bitmap.Config.ARGB_8888)
                art.draw(Canvas(image), i / 45f)
                assertEquals(255, Color.alpha(image.getPixel(0, 0)))
                val width = (260..562).count {
                    val pixel = image.getPixel(it, 1186)
                    Color.blue(pixel) - Color.red(pixel) > 55
                }
                if (i > 0) assertTrue("Bar must advance in $theme at $i: $width", width > lastWidth)
                lastWidth = width
                File(folder, "$i.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                image.recycle()
            }
            assertTrue(lastWidth >= 295)
        }
    }
}
