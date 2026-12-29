package com.paper.sudoku.presentation

import android.app.Application
import android.graphics.Insets
import android.graphics.Rect
import android.view.DisplayCutout
import android.os.Looper
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.core.view.WindowCompat
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.theme.PaperSudokuTheme
import com.paper.sudoku.domain.model.ThemeMode
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 35, 36], application = Application::class, qualifiers = "w640dp-h360dp-xhdpi")
class WindowInsetsTest {
    @Test fun navigationAvoidsSideBarsAndUsesTallestBottomInsetOnlyOnce() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        try {
            val activity = host.get()
            WindowCompat.setDecorFitsSystemWindows(activity.window, false)
            val view = ComposeView(activity)
            activity.setContentView(view, android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
            view.setContent {
                PaperSudokuTheme(ThemeMode.LIGHT) {
                    PaperBottomBar(null, AppSettings(soundEnabled = false, hapticsEnabled = false)) {}
                }
            }
            fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            settle()
            val child = view.getChildAt(0)
            fun buttons(node: SemanticsNode): List<SemanticsNode> =
                if (SemanticsActions.OnClick in node.config) listOf(node) else node.children.flatMap(::buttons)
            for (ime in listOf(0, 240, 0)) {
                child.dispatchApplyWindowInsets(WindowInsets.Builder()
                    .setDisplayCutout(DisplayCutout(Insets.of(90, 0, 0, 0),
                        Rect(0, 260, 90, 460), null, null, null))
                    .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 56, 48))
                    .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, ime))
                    .setVisible(WindowInsets.Type.ime(), ime != 0).build())
                settle()
                val targets = buttons((child as ViewRootForTest).semanticsOwner.rootSemanticsNode)
                assertEquals(5, targets.size)
                for (target in targets) {
                    val bounds = target.boundsInRoot
                    assertTrue("$bounds", bounds.left >= 90 && bounds.right <= child.width - 56)
                    assertTrue("$bounds", bounds.bottom <= child.height - maxOf(48, ime))
                }
                assertEquals(126 + maxOf(48, ime), child.height)
            }
        } finally {
            host.pause().stop().destroy()
        }
    }
}
