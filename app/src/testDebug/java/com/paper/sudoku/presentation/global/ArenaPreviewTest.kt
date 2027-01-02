package com.paper.sudoku.presentation.global

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.presentation.navigation.Routes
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
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArenaPreviewTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun privateAccountHasLeaderboardAccessWithoutPublishing() {
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            try {
                val view = ComposeView(host.get())
                host.get().setContentView(view)
                val destination = mutableStateOf<String?>(null)
                view.setContent {
                    PaperSudokuTheme(theme) {
                        Surface(Modifier.fillMaxSize()) {
                            if (destination.value == null) {
                                GlobalScreen(true, null, "Choose a public name to join the leaderboard.", emptyList(),
                                    AppSettings(), {}, { destination.value = it })
                            } else {
                                Column { JoinCard("", true, {}) { error("Unexpected publication") } }
                            }
                        }
                    }
                }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(800))
                val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(image))
                val file = File("build/reports/journal/arena-$theme.png")
                file.parentFile?.mkdirs()
                file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner.rootSemanticsNode
                val actions = nodes(root).filter { SemanticsActions.OnClick in it.config }
                check(destination.value == null)
                actions.single().config[SemanticsActions.OnClick].action!!.invoke()
                check(destination.value == Routes.LEADERBOARDS)
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
                view.draw(Canvas(image))
                File(file.parentFile, "participation-$theme.png").outputStream().use {
                    image.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                check(nodes(root).none { node ->
                    node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Join leaderboard" } == true &&
                        SemanticsActions.OnClick in node.config && SemanticsProperties.Disabled !in node.config
                })
            } finally {
                host.pause().stop().destroy()
            }
        }
    }
}
