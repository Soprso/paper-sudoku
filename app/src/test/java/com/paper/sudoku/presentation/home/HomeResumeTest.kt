package com.paper.sudoku.presentation.home

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModel
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.model.Difficulty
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
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HomeResumeTest {
    private lateinit var db: AppDatabase
    private lateinit var prefsFile: File
    private lateinit var prefsScope: CoroutineScope
    private lateinit var settings: SettingsRepository
    private val owner = PartitionState.readyGuest()
    private val viewModels = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries().build()
        prefsFile = File(context.cacheDir, "home-${UUID.randomUUID()}.preferences_pb")
        prefsScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = prefsScope) { prefsFile },
            partitionState = owner
        )
    }

    @After
    fun tearDown() = runBlocking {
        viewModels.clear()
        prefsScope.coroutineContext[Job]!!.cancelAndJoin()
        db.close()
        prefsFile.delete()
        Dispatchers.resetMain()
    }

    @Test
    fun `Home exposes latest timestamp per difficulty and keeps resume identity and filtering`() = runBlocking {
        var now = 100L
        val games = GameRepository(db, clock = { now }, partitionState = owner)
        val easy = games.ensureSession(TestPuzzles.easyPuzzle.copy(level = 1), GameMode.LEVEL).entity
        now = 200L
        val medium = games.ensureSession(
            TestPuzzles.easyPuzzle.copy(difficulty = Difficulty.MEDIUM, level = 1), GameMode.LEVEL
        ).entity
        now = 300L
        val latestEasy = games.ensureSession(TestPuzzles.easyPuzzle.copy(level = 2), GameMode.LEVEL).entity
        // Extra modes, finished rows and another owner's progress must not appear.
        db.gameSessionDao().upsert(easy.copy(id = 0, sessionKey = "daily:test", mode = "DAILY", updatedAt = 900L))
        db.gameSessionDao().upsert(easy.copy(id = 0, sessionKey = "shop:test", mode = "SHOP", updatedAt = 901L))
        db.gameSessionDao().upsert(easy.copy(id = 0, sessionKey = "failed", status = "FAILED", updatedAt = 902L))
        db.gameSessionDao().upsert(easy.copy(id = 0, ownerUid = "other", updatedAt = 903L))
        val puzzles = PuzzleRepository(
            db.puzzleDao(), db.dailyPuzzleDao(),
            source = { difficulty, _ ->
                GeneratedPuzzle(
                    TestPuzzles.easyPuzzle.initial, TestPuzzles.easyPuzzle.solution,
                    difficulty, difficulty
                )
            },
            partitionState = owner
        )
        val vm = ViewModelProvider(viewModels, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = HomeViewModel(
                puzzles, games, StatisticsRepository(db, partitionState = owner), settings
            ) as T
        })[HomeViewModel::class.java]
        val state = withTimeout(30_000) { vm.state.first { !it.isLoading && it.daily != null } }
        assertEquals(HomeLoadStage.READY, state.loadStage)
        assertNull(state.dbError)
        assertEquals(2, state.activeGames.size)
        val sorted = state.activeGames.values.sortedByDescending { it.lastPlayedAt }
        assertEquals(listOf(latestEasy.sessionKey, medium.sessionKey), sorted.map { it.sessionKey })
        assertEquals(listOf(300L, 200L), sorted.map { it.lastPlayedAt })
        assertEquals(2, sorted.first().level)
        assertEquals(GameMode.LEVEL, sorted.first().mode)
        assertEquals(latestEasy.playerGrid.count { it in '1'..'9' }, sorted.first().filledCells)
    }

    @Test
    fun `interruption notice resolves the exact marked session for the active owner`() = runBlocking {
        var now = 500L
        val games = GameRepository(db, clock = { now }, partitionState = owner)
        val exact = games.ensureSession(
            TestPuzzles.easyPuzzle.copy(level = 7), GameMode.LEVEL
        ).entity
        db.gameSessionDao().upsert(exact.copy(
            playerGrid = "123456789" + exact.playerGrid.drop(9),
            elapsedMillis = 12_345L,
            mistakes = 2,
            updatedAt = 500L
        ))
        settings.markGameplayActive(exact.sessionKey)
        val puzzles = PuzzleRepository(
            db.puzzleDao(), db.dailyPuzzleDao(),
            source = { difficulty, _ ->
                GeneratedPuzzle(TestPuzzles.easyPuzzle.initial, TestPuzzles.easyPuzzle.solution, difficulty, difficulty)
            },
            partitionState = owner
        )
        val vm = HomeViewModel(puzzles, games, StatisticsRepository(db, partitionState = owner), settings)
        val state = withTimeout(30_000) { vm.state.first { !it.isLoading && it.daily != null } }
        assertTrue(state.showInterruptionNotice)
        assertEquals(exact.sessionKey, state.continueGame?.sessionKey)
        assertEquals(7, state.continueGame?.level)
        assertEquals(12_345L, state.continueGame?.elapsedMillis)
        vm.dismissInterruptionNotice()
        assertFalse(vm.state.value.showInterruptionNotice)
        assertTrue(games.getSessionByKey(exact.sessionKey) != null)
    }
}
