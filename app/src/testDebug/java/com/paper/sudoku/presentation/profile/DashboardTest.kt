package com.paper.sudoku.presentation.profile

import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.*

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.domain.achievements.*
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.domain.championship.*
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.theme.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1100dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardTest {
    @Test fun datesAndUndatedTotalsStaySeparate() {
        val row = CompletedGameEntity(sessionKey = "daily:test", puzzleId = null, difficulty = "HARD", level = null,
            dailyDate = "2024-02-29", isDaily = true, durationMillis = 9000, mistakes = 0, hintsUsed = 0,
            completedAt = Instant.parse("2024-03-01T12:00:00Z").toEpochMilli(), wasPerfect = true, score = 432)
        val history = ProfileHistory.from(listOf(row, row.copy(sessionKey = "classic", isDaily = false)),
            ProfileStatistics(mini = BoardStatistics(legacyCompleted = 42)), ZoneOffset.UTC)
        check(history.daily == setOf(LocalDate.parse("2024-02-29")))
        check(history.frequency == mapOf(LocalDate.parse("2024-03-01") to 2))
        check(history.byMode[ProfileMode.CLASSIC]?.single()?.score == 432)
        for (month in listOf(YearMonth.of(2024, 2), YearMonth.of(2026, 3))) {
            val days = monthCells(month)
            check(days.size % 7 == 0 && days.filterNotNull().size == month.lengthOfMonth())
            days.forEachIndexed { i, day -> if (day != null) check(day.dayOfWeek.value == i % 7 + 1) }
        }
    }

    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun dashboardNavigation() {
        for ((theme, width, scale) in listOf(Triple(ThemeMode.LIGHT, 411, 1f), Triple(ThemeMode.DARK, 411, 1f),
            Triple(ThemeMode.DARK, 320, 1.6f))) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val view = ComposeView(controller.get())
            val clock = BroadcastFrameClock()
            val scope = CoroutineScope(Dispatchers.Unconfined + clock)
            val recomposer = Recomposer(scope.coroutineContext)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            view.setParentCompositionContext(recomposer)
            var frame = 0L
            controller.get().setContentView(view)
            val score = if (width == 320) 1000000 else 24600
            val badges = AchievementEvaluator.evaluate(AchievementSnapshot(lifetimeScore = score), setOf("score_1000"))
            val state = AchievementUiState(RankProgress.from(score), badges, emptyList())
            val stats = ProfileStatistics(classic = ModeStatistics(6, score, 5200, score / 6, 2, 300000,
                difficultyStats = mapOf(Difficulty.MEDIUM to DifficultyStatistics(6, score))))
            val today = LocalDate.now()
            val history = ProfileHistory.from((0..5).map { index ->
                CompletedGameEntity(sessionKey = "level:MEDIUM:$index", puzzleId = null, difficulty = "MEDIUM",
                    level = index, dailyDate = null, isDaily = false, durationMillis = 300000L + index * 2000,
                    mistakes = 0, hintsUsed = 0,
                    completedAt = today.minusDays(index.toLong()).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                    wasPerfect = index < 2, score = 4000 + index * 40)
            }, stats)
            val scroll = androidx.compose.foundation.ScrollState(0)
            view.setContent {
                CompositionLocalProvider(LocalDensity provides Density(822f / width, scale)) {
                    PaperSudokuTheme(theme) {
                        Column(Modifier.fillMaxSize().background(LocalSudokuColors.current.paper)
                            .verticalScroll(scroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Dashboard(StatisticsOverview(totalCompleted = 6, highestSingleScore = 5200, totalScore = score), stats, history, state, null, false, {})
                        }
                    }
                }
            }
            fun settle() {
                // Semantics actions run outside Android's normal input frame in Robolectric.
                repeat(40) {
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    clock.sendFrame(++frame * 16_666_667L)
                }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(650))
            }
            fun capture(page: String) {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                val file = File("build/reports/dashboard/$theme-$width-$page.png")
                file.parentFile?.mkdirs()
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            settle()
            val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
            fun click(name: String) {
                val item = nodes(root.rootSemanticsNode).first {
                    it.config.getOrNull(SemanticsProperties.Text)?.any { text -> text.text == name } == true ||
                        it.config.getOrNull(SemanticsProperties.ContentDescription)?.contains(name) == true
                }
                check(item.config[SemanticsActions.OnClick].action?.invoke() == true)
                settle()
            }
            capture("Activity")
            click("Previous month")
            click("Next month")
            if (width == 411) {
                click("Games")
                click("Medium")
                capture("Games")
                check(scroll.dispatchRawDelta(1400f) > 0)
                settle()
                click("Solve time")
                capture("History")
                scroll.dispatchRawDelta(-1400f)
                settle()
                click("Awards")
                capture("Awards")
                click("First Steps")
            }
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
        }
    }

    @Test fun earnedAndLockedMedalsStaySeparate() {
        val week = ChampionshipWeek(LocalDate.of(2024, 6, 1))
        val gold = MedalRecord(week, ChampionshipMedal.GOLD, week.resultsAt)
        val gallery = medalGallery(MedalShelf(listOf(gold, gold)).awards, public = false)
        check(gallery.getValue(ChampionshipMedal.GOLD).single() == gold)
        check(gallery.getValue(ChampionshipMedal.SILVER).isEmpty())
        check(gallery.getValue(ChampionshipMedal.BRONZE).isEmpty())
    }
}
