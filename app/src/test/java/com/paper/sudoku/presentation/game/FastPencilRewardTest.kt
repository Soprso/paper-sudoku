package com.paper.sudoku.presentation.game

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GeneratedPuzzle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FastPencilRewardTest {
    @Test fun adCallbacksStayWithTheirToolAndSpendOnce() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).allowMainThreadQueries().build()
        val file = File(app.cacheDir, "${UUID.randomUUID()}.preferences_pb")
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val settings = SettingsRepository(PreferenceDataStoreFactory.create(scope = scope) { file })
        val stats = StatisticsRepository(db)
        val games = GameRepository(db)
        val puzzle = TestPuzzles.easyPuzzle
        val puzzles = PuzzleRepository(db.puzzleDao(), db.dailyPuzzleDao(), source = { difficulty, _ ->
            GeneratedPuzzle(puzzle.initial, puzzle.solution, difficulty, difficulty)
        })
        val stored = games.ensureSession(puzzle, GameMode.LEVEL)
        games.saveProgress(stored, stored.snapshot.copy(fastPencilUses = 3, hintsUsed = 3), 0)
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val vm = GameViewModel(puzzles, games, stats, AchievementsRepository(db, stats, settings),
            settings, SavedStateHandle(), scope)
        try {
            withTimeout(15_000) { vm.state.first { it.fastPencilAllowance != null } }
            vm.onHint()
            val oldHint = vm.beginRewardedAd()!!
            oldHint.onDismissed()
            vm.onFastPencil()
            assertEquals(RewardTool.FAST_PENCIL, vm.state.value.rewardedOffer?.tool)
            vm.beginRewardedAd()!!.onFailed()
            assertTrue(vm.state.value.rewardedOffer!!.adUnavailable)
            val pencil = vm.beginRewardedAd()!!
            assertNull(vm.beginRewardedAd())
            pencil.onShown()
            oldHint.onReward()
            assertTrue(vm.state.value.paused)
            assertNull(vm.state.value.hintDialog)
            pencil.onReward()
            pencil.onReward()
            assertTrue(vm.state.value.cells.all { it.notes.isEmpty() })
            pencil.onDismissed()
            assertTrue(vm.state.value.cells.any { it.notes.isNotEmpty() })
            assertTrue(vm.state.value.hintAllowance.requiresReward)
            assertEquals(3, vm.state.value.hintsUsed)
            vm.onUndo()
            pencil.onDismissed()
            assertTrue(vm.state.value.cells.all { it.notes.isEmpty() })
            vm.onHint()
            val hint = vm.beginRewardedAd()!!
            hint.onReward()
            hint.onDismissed()
            assertNotNull(vm.state.value.hintDialog)
            assertTrue(vm.state.value.fastPencilAllowance!!.requiresReward)
        } finally {
            vm.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            scope.coroutineContext[Job]!!.cancelAndJoin()
            db.close()
            file.delete()
            Dispatchers.resetMain()
        }
    }
}
