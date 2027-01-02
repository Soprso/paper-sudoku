package com.paper.sudoku.presentation.game

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.*
import com.paper.sudoku.domain.board.BoardSession
import com.paper.sudoku.domain.board.BoardSnapshot
import com.paper.sudoku.domain.game.PlaySession
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.components.SudokuBoard
import com.paper.sudoku.presentation.game.studio.*
import com.paper.sudoku.presentation.theme.*
import kotlinx.coroutines.runBlocking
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
@Config(sdk = [34], application = Application::class, qualifiers = "w390dp-h650dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RegionalBoardTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun restoreAndRenderAllRegions() {
        val skins = BoardSkinRegistry.skins.filter { it.light.regions != null }
        val main = shadowOf(Looper.getMainLooper())
        for (g in BoardGeometry.entries) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val partitions = PartitionState.readyGuest()
                val board = runBlocking {
                    when (g) {
                        BoardGeometry.MINI -> MiniRepository(host.get(), partitions).open().snapshot
                        BoardGeometry.HEX -> HexRepository(host.get(), partitions).open().snapshot
                        else -> null
                    }
                }
                val original: PlaySession = if (board == null) SudokuGameSession(TestPuzzles.easyPuzzle) else BoardSession(board)
                val solution = board?.puzzle?.solution ?: TestPuzzles.solvedBoard.values
                val empty = original.snapshot().grid.indices.filter { original.snapshot().grid[it] == 0 }
                original.selectCell(empty[0])
                check(original.enterValue(solution[empty[0]]).changed)
                original.selectCell(empty[1])
                // Keep the next cell's pencil mark legal even if the mistake is in a peer.
                val wrong = g.digits.first { it != solution[empty[1]] && it != solution[empty[2]] }
                check(original.enterValue(wrong).mistakeAdded)
                original.selectCell(empty[2])
                check(original.togglePencilNote(solution[empty[2]]).changed)
                val snapshot = original.snapshot()
                val restored: PlaySession = when (snapshot) {
                    is BoardSnapshot -> BoardSession(snapshot)
                    is GameSnapshot -> SudokuGameSession(snapshot.puzzle, snapshot)
                    else -> error("Unexpected snapshot")
                }
                check(restored.currentScore == original.currentScore)
                val cells = g.indices.map(snapshot::cell)
                check(cells == g.indices.map(restored.snapshot()::cell))
                val view = ComposeView(host.get())
                host.get().setContentView(view)
                var choice by mutableIntStateOf(0)
                var tapped = -1
                view.setContent {
                    val dark = choice % 2 == 1
                    val palette = skins[choice / 4].resolve(dark)
                    val rounded = choice % 4 >= 2
                    val outline = if (rounded) RoundedCornerShape(16.dp) else RectangleShape
                    PaperSudokuTheme(if (dark) ThemeMode.DARK else ThemeMode.LIGHT) {
                        CompositionLocalProvider(LocalBoardPalette provides palette, LocalSudokuColors provides palette.colors,
                            LocalBoardShape provides outline, LocalBoardWallpaper provides BoardWallpaper.entries[choice % BoardWallpaper.entries.size]) {
                            Box(Modifier.fillMaxSize()) {
                                GameplayBackground()
                                Column(Modifier.padding(8.dp).width(if (rounded) 308.dp else 374.dp)) {
                                    SudokuBoard(cells, empty[0], 0, true, true, true,
                                        restored.incorrectIndices(), restored.conflictIndices(),
                                        hintFocusIndices = g.boxes[g.box(empty[3])].toSet(), hintTargetIndex = empty[3],
                                        hintPatternIndices = setOf(empty[4]), hintEliminationIndices = setOf(empty[5]),
                                        hintCandidateOverlay = mapOf(empty[5] to setOf(1, g.size)),
                                        hintEliminatedCandidates = mapOf(empty[5] to setOf(1)), geometry = g,
                                        onCellClick = { tapped = it })
                                    Spacer(Modifier.height(12.dp))
                                    BoardSample(palette, outline, g)
                                }
                            }
                        }
                    }
                }
                for (i in 0 until skins.size * 4) {
                    choice = i
                    main.idleFor(Duration.ofMillis(850))
                    val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner.unmergedRootSemanticsNode
                    val boardNodes = nodes(root).filter { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("sudoku_cell_") == true }
                    check(boardNodes.size == cells.size)
                    check(boardNodes[empty[0]].config[SemanticsProperties.Selected])
                    check(boardNodes[empty[1]].config[SemanticsProperties.ContentDescription].single().contains("incorrect"))
                    check(boardNodes[empty[2]].config[SemanticsProperties.ContentDescription].single().contains("notes"))
                    tapped = -1
                    boardNodes[empty[3]].config[SemanticsActions.OnClick].action!!.invoke()
                    check(tapped == empty[3])
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(bitmap))
                    val skin = skins[i / 4]
                    val file = File("build/reports/regions/${skin.id}-$g-${i%4}.png")
                    file.parentFile?.mkdirs()
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    val expected = skin.resolve(i % 2 == 1).regions!!.tones.map { it.gridBackground.toArgb() }.toSet()
                    val pixels = IntArray(bitmap.width * bitmap.height)
                    bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                    for (color in expected) check(pixels.count { it == color } > 1000) { "Missing region $color in $file" }
                    bitmap.recycle()
                }
                check(cells == g.indices.map(restored.snapshot()::cell))
                check(restored.currentScore == original.currentScore)
            } finally { host.pause().stop().destroy() }
        }
    }
}
