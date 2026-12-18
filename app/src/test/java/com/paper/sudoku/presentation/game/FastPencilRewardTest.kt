package com.paper.sudoku.presentation.game

import android.app.Application
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.repository.PencilInventory
import com.paper.sudoku.data.repository.PencilBalance
import com.paper.sudoku.data.repository.PencilOperation
import com.paper.sudoku.data.repository.PencilProgress
import kotlinx.coroutines.flow.MutableStateFlow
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
    @Test fun guestZeroDuplicateUndoAndHintSeparation() = runBlocking {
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
        val inventory = object : PencilInventory {
            override val owner = MutableStateFlow<String?>(null)
            override val balance = MutableStateFlow<PencilBalance?>(null)
            override val progress = MutableStateFlow<PencilProgress?>(null)
            override suspend fun viewed(receipt: PencilOperation) = Unit
            override fun refresh() = Unit
            var spends = 0
            override suspend fun use(plan: PencilOperation, save: suspend (PencilOperation) -> Boolean): Boolean {
                val op = plan.copy(phase = "CONFIRMED")
                if (plan.phase == "PREPARED") db.pencilDao().insert(op)
                if (!save(op)) return false
                assertEquals("APPLIED", db.pencilDao().pending(op.uid)?.phase)
                spends++
                return true
            }
        }
        val vm = GameViewModel(puzzles, games, stats, AchievementsRepository(db, stats, settings),
            settings, SavedStateHandle(), scope, inventory = inventory)
        try {
            withTimeout(15_000) { vm.state.first { !it.isLoading } }
            var login = false
            var shop = false
            vm.onFastPencil({ login = true }, { shop = true })
            assertTrue(login)
            assertFalse(shop)
            inventory.owner.value = "test"
            inventory.balance.value = PencilBalance("test", 0, 0, 1, false, true)
            vm.onFastPencil(items = { shop = true })
            assertTrue(shop)
            assertEquals(0, inventory.spends)
            inventory.balance.value = inventory.balance.value!!.copy(paid = 5)
            // Fail after candidate mutation and the SQL session update, inside
            // the same transaction as the delivery marker.
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER fail_delivery BEFORE UPDATE ON pencil_outbox
                BEGIN SELECT RAISE(ABORT, 'failed marker'); END
            """)
            vm.onFastPencil()
            withTimeout(15_000) { vm.state.first { !it.pencilBusy } }
            val receipt = db.pencilDao().pending("test")!!
            assertEquals("CONFIRMED", receipt.phase)
            assertTrue(vm.canRecover(receipt))
            assertTrue(vm.state.value.cells.all { it.notes.isEmpty() })
            assertTrue(GameRepository.decodeNotes(games.getSessionByKey(stored.entity.sessionKey)!!.notes).isEmpty())
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_delivery")
            vm.onFastPencil(recovery = receipt)
            vm.onFastPencil()
            withTimeout(15_000) { vm.state.first { !it.pencilBusy } }
            vm.onFastPencil()
            assertEquals(1, inventory.spends)
            assertTrue(vm.state.value.cells.any { it.notes.isNotEmpty() })
            assertTrue(vm.state.value.hintAllowance.requiresReward)
            vm.onUndo()
            assertEquals(1, inventory.spends)
            assertTrue(vm.state.value.cells.all { it.notes.isEmpty() })
            vm.onHint()
            val hint = vm.beginRewardedAd()!!
            hint.onReward()
            hint.onDismissed()
            assertNotNull(vm.state.value.hintDialog)
            assertEquals(1, inventory.spends)
        } finally {
            vm.viewModelScope.coroutineContext[Job]!!.cancelAndJoin()
            scope.coroutineContext[Job]!!.cancelAndJoin()
            db.close()
            file.delete()
            Dispatchers.resetMain()
        }
    }
}
