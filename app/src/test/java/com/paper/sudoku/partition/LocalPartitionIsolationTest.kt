package com.paper.sudoku.partition

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.auth.eraseAccount
import com.paper.sudoku.data.repository.PencilPurchase
import com.paper.sudoku.data.repository.PencilOperation
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.game.ScoringConfig
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameSnapshot
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.ScoreBreakdown
import com.paper.sudoku.domain.model.SudokuPuzzle
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Proves that gameplay storage is partitioned by account.
 *
 * Account A's sessions, completions, statistics and daily completion state must
 * be invisible to Account B and to the guest, and switching the active partition
 * must never move existing rows.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalPartitionIsolationTest {

    private lateinit var database: AppDatabase
    private lateinit var state: PartitionState
    private lateinit var games: GameRepository
    private lateinit var statistics: StatisticsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        state = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        games = GameRepository(database, partitionState = state)
        statistics = StatisticsRepository(database, partitionState = state)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `account sessions and completions are invisible to other partitions`() = runBlocking {
        state.activate("uid-a")
        val storedA = games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)
        complete(storedA)

        assertEquals("uid-a", storedA.entity.ownerUid)
        assertEquals(1, statistics.overview().totalCompleted)
        assertNotNull(games.getCompletion(storedA.entity.sessionKey))

        state.activate("uid-b")
        assertNull(games.getSessionByKey(storedA.entity.sessionKey))
        assertNull(games.getCompletion(storedA.entity.sessionKey))
        assertEquals(0, statistics.overview().totalCompleted)
        assertEquals(1, statistics.levelProgress(TestPuzzles.easyPuzzle.difficulty).currentLevel)

        state.activate(null)
        assertNull(games.getSessionByKey(storedA.entity.sessionKey))
        assertEquals(0, statistics.overview().totalCompleted)
    }

    @Test
    fun `deletion is pinned to the confirmed owner even after switch`() = runBlocking {
        val owners = listOf("alice", PartitionIds.GUEST, "bob")
        for (owner in owners) {
            state.activate(owner)
            games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)
            insertDaily(owner, LocalDate.of(2026, 12, 14))
            database.completedGameDao().insertIfAbsent(completed(owner, "old"))
            database.pencilPurchaseDao().insert(PencilPurchase(owner, "mock", "fast_pencil_5", 5))
            database.pencilDao().insert(PencilOperation(owner, "id", "attempt", "board", "input", "result"))
        }
        repeat(2) { database.eraseAccount("alice") }
        for (owner in owners) {
            val expected = if (owner == "alice") 0 else 1
            assertEquals(expected, database.gameSessionDao().getAllForOwner(owner).size)
            assertEquals(expected, database.completedGameDao().getAllForOwner(owner).size)
            assertEquals(expected, database.dailyPuzzleDao().countForOwner(owner))
            assertEquals(expected, database.pencilPurchaseDao().pending(owner).size)
            assertEquals(expected == 0, database.pencilDao().pending(owner) == null)
        }
        assertEquals("bob", state.current)
        assertTrue(runCatching { database.eraseAccount(PartitionIds.GUEST) }.isFailure)
    }

    @Test
    fun `hint usage follows the saved attempt and its owner`() = runBlocking {
        state.activate("uid-a")
        val a = games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)
        games.saveProgress(a, a.snapshot.copy(hintsUsed = 2), 1000)
        assertEquals(0, games.ensureSession(TestPuzzles.easyPuzzle, GameMode.REPLAY).snapshot.hintsUsed)
        state.activate("uid-b")
        val b = games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)
        assertEquals(0, b.snapshot.hintsUsed)
        games.saveProgress(b, b.snapshot.copy(hintsUsed = 1), 1000)
        state.activate("uid-a")
        assertEquals(2, games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL).snapshot.hintsUsed)
        state.activate("uid-b")
        assertEquals(1, games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL).snapshot.hintsUsed)
    }

    @Test
    fun `A to B to A keeps each partition independent`() = runBlocking {
        state.activate("uid-a")
        complete(games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL))

        state.activate("uid-b")
        val storedB = games.ensureSession(
            TestPuzzles.easyPuzzle.copy(level = 2),
            GameMode.LEVEL
        )
        complete(storedB)

        state.activate("uid-a")
        assertEquals(1, statistics.overview().totalCompleted)
        assertNull(games.getCompletion(storedB.entity.sessionKey))
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-a").size)

        state.activate("uid-b")
        assertEquals(1, statistics.overview().totalCompleted)
        assertNotNull(games.getCompletion(storedB.entity.sessionKey))
        assertNull(games.getCompletion("level:EASY:1"))
    }

    @Test
    fun `daily completion flags are per owner`() = runBlocking {
        val date = LocalDate.of(2026, 12, 14)
        insertDaily(PartitionIds.GUEST, date)
        insertDaily("uid-a", date)
        insertDaily("uid-b", date)

        state.activate("uid-a")
        val daily = games.ensureSession(
            TestPuzzles.easyPuzzle.copy(level = null, dailyDate = date),
            GameMode.DAILY
        )
        complete(daily)

        state.activate("uid-a")
        assertTrue(database.dailyPuzzleDao().getByDateForOwner(date.toString(), "uid-a")!!.completed)
        assertFalse(database.dailyPuzzleDao().getByDateForOwner(date.toString(), "uid-b")!!.completed)
        assertFalse(
            database.dailyPuzzleDao().getByDateForOwner(date.toString(), PartitionIds.GUEST)!!.completed
        )

        state.activate("uid-b")
        assertEquals(0, statistics.overview().totalCompleted)
    }

    @Test
    fun `clearing statistics only clears the active owner`() = runBlocking {
        database.completedGameDao().insertIfAbsent(completed("uid-a", "level:EASY:1"))
        database.completedGameDao().insertIfAbsent(completed("uid-b", "level:EASY:1"))

        state.activate("uid-a")
        statistics.clearStatistics()

        assertEquals(0, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-b").size)
    }

    @Test
    fun `same session key can live independently in two partitions`() = runBlocking {
        state.activate("uid-a")
        val a = games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)
        state.activate("uid-b")
        val b = games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)

        assertEquals(a.entity.sessionKey, b.entity.sessionKey)
        assertTrue(a.entity.id != b.entity.id)
        assertEquals(2, database.gameSessionDao().getAll().size)
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-b").size)
    }

    private suspend fun complete(stored: com.paper.sudoku.data.repository.StoredGame) {
        val snapshot = solvedSnapshot(stored)
        val adjusted = ScoringConfig.finalBoardScore(snapshot.score, stored.puzzle.difficulty)
        games.completeSession(stored, snapshot, 60_000L, adjusted)
    }

    private fun solvedSnapshot(
        stored: com.paper.sudoku.data.repository.StoredGame
    ): GameSnapshot = stored.snapshot.copy(
        grid = stored.puzzle.solution.values,
        notes = emptyMap(),
        hintedIndices = emptySet(),
        lockedIndices = emptySet(),
        mistakes = 0,
        hintsUsed = 0,
        status = GameStatus.COMPLETED,
        score = 1_000,
        scoreBreakdown = ScoreBreakdown(manualEntryPoints = 1_000)
    )

    private suspend fun insertDaily(owner: String, date: LocalDate) {
        database.dailyPuzzleDao().insertIfAbsent(
            DailyPuzzleEntity(
                date = date.toString(),
                ownerUid = owner,
                puzzle = TestPuzzles.EASY_PUZZLE,
                solution = TestPuzzles.SOLVED,
                difficulty = "EASY",
                seed = 1L,
                generatedAt = 1L
            )
        )
    }

    private fun completed(owner: String, key: String) = CompletedGameEntity(
        ownerUid = owner,
        sessionKey = key,
        puzzleId = null,
        difficulty = "EASY",
        level = 1,
        dailyDate = null,
        isDaily = false,
        durationMillis = 60_000,
        mistakes = 0,
        hintsUsed = 0,
        completedAt = 1_000,
        wasPerfect = true,
        score = 100
    )
}
