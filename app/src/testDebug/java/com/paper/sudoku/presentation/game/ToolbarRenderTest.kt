package com.paper.sudoku.presentation.game

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.paper.sudoku.presentation.game.studio.*
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.data.repository.PencilPack
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.theme.PaperSudokuTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h830dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ToolbarRenderTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun alignedControls() {
        for (i in 0 until 8) {
            val width = listOf(320, 480, 360, 411, 300, 420, 344, 390)[i]
            val scale = listOf(1f, 1f, 1.3f, 1.15f, 1.8f, 1.5f, 1f, 1.25f)[i]
            val density = 822f / width
            val theme = if (i % 2 == 0) ThemeMode.LIGHT else ThemeMode.DARK
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val view = ComposeView(controller.get())
            controller.get().setContentView(view)
            view.setContent {
                CompositionLocalProvider(LocalDensity provides Density(density, scale)) {
                    PaperSudokuTheme(theme, AppFont.entries[i % 4]) {
                        val palette = BoardSkinRegistry[BoardSkinId.entries[i]].resolve(i % 2 == 1)
                        CompositionLocalProvider(LocalBoardPalette provides palette,
                            LocalSudokuColors provides palette.colors,
                            LocalBoardShape provides if (i % 2 == 0) androidx.compose.ui.graphics.RectangleShape
                                else androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            LocalBoardWallpaper provides BoardWallpaper.entries[i]) {
                            Column(Modifier.fillMaxSize().background(palette.colors.paper).padding(horizontal = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                                repeat(5) { mode ->
                                    val state = GameUiState(geometry = when (mode) {
                                        1 -> BoardGeometry.MINI; 2 -> BoardGeometry.HEX; else -> BoardGeometry.CLASSIC },
                                        isDaily = mode == 3, shopTitle = if (mode == 4) "Vault" else null,
                                        pencilBadge = if (mode == 1) "🔒" else "128")
                                    ToolsRow(state, {}, {}, {}, {}, gameplaySizing(width.dp, if (i > 4) 340.dp else 750.dp),
                                        {}, if (mode < 3) SightAction(if (mode == 1) "🔒" else "3") {} else null)
                                }
                            }
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
            val controls = nodes(root.rootSemanticsNode).filter { SemanticsActions.OnClick in it.config }
            check(controls.size == 28)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File("build/reports/tools/$width.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            val rows = controls.groupBy { it.positionInRoot.y }
            check(rows.values.map { it.size } == listOf(6,6,6,5,5))
            for (row in rows.values) {
                check(row.map { it.size.height }.distinct().size == 1)
                check(row.all { it.size.width >= density * 48 - 2 && it.size.height >= density * 48 - 2 })
            }
            controller.pause().stop().destroy()
        }
    }
}
