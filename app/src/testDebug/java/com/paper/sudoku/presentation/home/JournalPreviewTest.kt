package com.paper.sudoku.presentation.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.paper.sudoku.R
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.paper.sudoku.data.repository.BoardEntry
import com.paper.sudoku.data.repository.BoardHistory
import com.paper.sudoku.data.repository.LoginGift
import com.paper.sudoku.data.repository.LoginReceipt
import com.paper.sudoku.data.repository.LoginState
import com.paper.sudoku.data.repository.LoginStatus
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.theme.LocalSudokuColors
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
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JournalPreviewTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> =
        listOf(node) + node.children.flatMap(::nodes)

    @Test fun preview() {
        val today = LocalDate.now()
        val first = BoardEntry("1", 1, Difficulty.EASY, null, 0, null)
        val history = BoardHistory("guest", emptyList(), first, first, 0, 0, true)
        val state = HomeUiState(isLoading = false,
            levels = Difficulty.entries.associateWith { LevelUi(LevelProgress(it, 1, emptySet(), 1, 0)) },
            daily = DailyUi(Difficulty.forDailyDate(today.toEpochDay()), false, false, 0, 0f, "today"))
        for ((theme, width, scale) in listOf(Triple(ThemeMode.LIGHT, 411, 1f), Triple(ThemeMode.DARK, 411, 1f),
            Triple(ThemeMode.LIGHT, 360, 1f), Triple(ThemeMode.DARK, 320, 1.5f), Triple(ThemeMode.LIGHT, 600, 1f))) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val activity = controller.get()
            val view = ComposeView(activity)
            val clock = BroadcastFrameClock()
            val scope = CoroutineScope(Dispatchers.Unconfined + clock)
            val recomposer = Recomposer(scope.coroutineContext)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            view.setParentCompositionContext(recomposer)
            val clicks = mutableListOf<String>()
            activity.setContentView(view)
            view.setContent {
                CompositionLocalProvider(LocalDensity provides Density(822f / width, scale)) {
                    PaperSudokuTheme(theme) {
                        Box(Modifier.fillMaxSize()) {
                            Image(painterResource(if (LocalSudokuColors.current.isDark)
                                R.drawable.matte_midnight else R.drawable.matte_ivory),
                                null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
                            val receipt = LoginReceipt("test", 3, 8, 1, 18, List(7) { LoginGift(1,1) },
                                1893456000000L, 10000, false, if (theme == ThemeMode.DARK) 3 else 7)
                            HomeScreen(state = if (width == 411) state else state.copy(activeGames = mapOf(
                                Difficulty.EASY to ContinueInfo("test", Difficulty.EASY, 1, GameMode.LEVEL, 10000, 23))),
                                dailyRewards = {
                                    RewardCard(LoginState("test", LoginStatus.CONFIRMED, receipt),
                                        if (!receipt.claimed) "Day 3 · Reward available" else "3-day streak · Claimed",
                                        false) { clicks += "rewards" }
                                },
                                onBattle = { clicks += "battle" },
                                settings = AppSettings(), onPlayDaily = { clicks += "daily" }, onPractice = { clicks += "guide" },
                                hexHistory = history, onChooseHexBoard = { clicks += "hex" }, onAcknowledgeHex = {},
                                miniHistory = history, onPlayMini = { clicks += "mini" }, onChooseMiniBoard = {}, onAcknowledgeMini = {},
                                onPlayLevel = { d, _, _ -> clicks += d.name }, onContinue = { clicks += it.sessionKey },
                                onRetry = {}, onRefresh = { clicks += "refresh" },
                                onDismissDailyPrompt = {}, onDismissInterruptionNotice = {}, onResumeInterrupted = {})
                        }
                    }
                }
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1100))
            // Explicitly drive Compose layers; idling Android alone can capture the first transparent frame.
            repeat(60) {
                Snapshot.sendApplyNotifications()
                clock.sendFrame(it * 16_666_667L)
            }
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(120))
            val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(image))
            val file = File("build/reports/journal/home-$theme-$width.png")
            file.parentFile?.mkdirs()
            file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (width == 411 || width == 600) {
                val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
                val actions = nodes(root.rootSemanticsNode).filter { SemanticsActions.OnClick in it.config }
                val selectors = actions.filter {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.any { name ->
                        name.endsWith("board progress") } == true
                }
                check(selectors.size == 6) { selectors.toString() }
                for (node in actions - selectors.toSet()) {
                    node.config[SemanticsActions.OnClick].action?.invoke()
                }
                check(clicks.containsAll(listOf("guide", "refresh", "rewards", "battle", "daily", "mini", "hex", "MEDIUM", "HARD",
                    "DIABOLICAL", if (width == 411) "EASY" else "test"))) { clicks.toString() }
            }
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
        }
    }
}
