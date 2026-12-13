package com.paper.sudoku.shop

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.StoredGame
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.game.ScoringConfig
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameSnapshot
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.ScoreBreakdown
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * End-to-end persistence checks for Puzzle Shop progress:
 *
 * - completions contribute to overall lifetime statistics only once;
 * - solved status comes from the permanent completion record and survives
 *   repository/app recreation;
 * - replay resets only the selected attempt and keeps the solved record.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShopProgressTest {

    private lateinit var database: AppDatabase
    private lateinit var gameRepository: GameRepository
    private lateinit var statisticsRepository: StatisticsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        gameRepository = GameRepository(database)
        statisticsRepository = StatisticsRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun firstCompletionCountsTowardsLifetimeButNotDailyOrClassic() = runBlocking {
        val shop = ShopPuzzleCatalog.all.first()
        val stored = gameRepository.ensureSession(shop.toPuzzle(), GameMode.SHOP)
        complete(stored, baseScore = 4_000)

        val overview = statisticsRepository.overview()
        val completedRow = database.completedGameDao().getAll().single()

        assertEquals(completedRow.score, overview.totalScore)
        assertEquals(1, overview.totalCompleted)
        assertTrue("A real solve must earn points", overview.totalScore > 0)

        val profile = statisticsRepository.profileStatistics()
        assertEquals(0, profile.classic.totalPuzzles)
        assertEquals(0, profile.daily.totalPuzzles)
        assertEquals(1, profile.shop.totalPuzzles)
        assertEquals(overview.totalScore, profile.combinedLifetimeScore)
        assertEquals(overview.totalScore, profile.shop.lifetimeScore)

        assertEquals(0, database.completedGameDao().dailyCompletionCount())
        assertEquals(
            "Shop play must not advance Classic level progression",
            1,
            statisticsRepository.levelProgress(shop.difficulty).currentLevel
        )
    }

    @Test
    fun solvedStatusSurvivesRecreationAndMarksOnlyTheCorrectCard() = runBlocking {
        val solved = ShopPuzzleCatalog.all[3]
        val stored = gameRepository.ensureSession(solved.toPuzzle(), GameMode.SHOP)
        complete(stored, baseScore = 3_500)

        // A new repository simulates an app/process restart against the same DB.
        val reopened = GameRepository(database)
        val solvedGrids = reopened.completedShopGrids()

        assertEquals(setOf(solved.grid), solvedGrids)
        assertNotNull(ShopPuzzleCatalog.findByGrid(solved.grid))

        val solvedIds = ShopPuzzleCatalog.all
            .filter { it.grid in solvedGrids }
            .map { it.id }
            .toSet()
        assertEquals(setOf(solved.id), solvedIds)
        assertFalse(solvedIds.contains(ShopPuzzleCatalog.all.first().id))
    }

    @Test
    fun replayStartsFromGivensAndClearsOnlyTheSelectedAttempt() = runBlocking {
        val first = ShopPuzzleCatalog.all[0]
        val second = ShopPuzzleCatalog.all[1]

        val firstSession = gameRepository.ensureSession(first.toPuzzle(), GameMode.SHOP)
        complete(firstSession, baseScore = 4_000)

        // Leave a partly played, independent second session.
        val secondSession = gameRepository.ensureSession(second.toPuzzle(), GameMode.SHOP)
        val progressed = progressedSnapshot(secondSession)
        gameRepository.saveProgress(secondSession, progressed, 12_000L)
        val secondBefore = database.gameSessionDao()
            .getByKey(secondSession.entity.sessionKey)
        assertNotNull(secondBefore)

        val replay = gameRepository.ensureSession(
            first.toPuzzle(),
            GameMode.SHOP,
            replay = true
        )

        val initial = first.toPuzzle().initial.values
        assertEquals(initial, replay.snapshot.grid)
        assertEquals(GameStatus.IN_PROGRESS, replay.snapshot.status)
        assertEquals(0, replay.snapshot.mistakes)
        assertEquals(0, replay.snapshot.hintsUsed)
        assertEquals(0, replay.snapshot.score)
        assertEquals(0L, replay.elapsedMillis)

        // The other puzzle's attempt is byte-for-byte untouched.
        assertEquals(
            secondBefore,
            database.gameSessionDao().getByKey(secondSession.entity.sessionKey)
        )
        // The permanent solved record survives the reset.
        assertEquals(setOf(first.grid), gameRepository.completedShopGrids())
    }

    @Test
    fun replayNeverAwardsADuplicateCompletionOrPoints() = runBlocking {
        val first = ShopPuzzleCatalog.all[0]
        val second = ShopPuzzleCatalog.all[1]

        val firstStored = gameRepository.ensureSession(first.toPuzzle(), GameMode.SHOP)
        complete(firstStored, baseScore = 4_000)
        val scoreAfterFirst = statisticsRepository.overview().totalScore

        // Replay the same board and solve it again.
        val replayStored = gameRepository.ensureSession(
            first.toPuzzle(),
            GameMode.SHOP,
            replay = true
        )
        complete(replayStored, baseScore = 9_000)

        assertEquals(
            "A replay must not add lifetime points",
            scoreAfterFirst,
            statisticsRepository.overview().totalScore
        )
        assertEquals(1, database.completedGameDao().getAll().size)
        assertEquals(1, statisticsRepository.overview().totalCompleted)
        assertEquals(1, statisticsRepository.profileStatistics().shop.totalPuzzles)

        // A genuinely new puzzle still counts normally.
        val secondStored = gameRepository.ensureSession(second.toPuzzle(), GameMode.SHOP)
        complete(secondStored, baseScore = 4_000)
        val scoreAfterSecond = statisticsRepository.overview().totalScore
        assertTrue(scoreAfterSecond > scoreAfterFirst)
        assertEquals(2, statisticsRepository.overview().totalCompleted)
        assertEquals(2, statisticsRepository.profileStatistics().shop.totalPuzzles)

        // Replaying either solved board still changes nothing.
        val secondReplay = gameRepository.ensureSession(
            second.toPuzzle(),
            GameMode.SHOP,
            replay = true
        )
        complete(secondReplay, baseScore = 9_000)
        assertEquals(scoreAfterSecond, statisticsRepository.overview().totalScore)
        assertEquals(2, database.completedGameDao().getAll().size)
        assertEquals(
            setOf(first.grid, second.grid),
            gameRepository.completedShopGrids()
        )
    }

    @Test
    fun shopReplayLeavesDailyAndClassicSessionsUntouched() = runBlocking {
        val shop = ShopPuzzleCatalog.all[2]
        val classicPuzzle = shop.toPuzzle().copy(
            level = 2,
            dailyDate = null,
            difficulty = Difficulty.MEDIUM
        )
        val dailyPuzzle = shop.toPuzzle().copy(
            level = null,
            dailyDate = LocalDate.of(2026, 12, 13),
            difficulty = Difficulty.MEDIUM
        )

        val levelSession = gameRepository.ensureSession(classicPuzzle, GameMode.LEVEL)
        gameRepository.saveProgress(levelSession, progressedSnapshot(levelSession), 7_000L)
        val levelBefore = database.gameSessionDao().getByKey(levelSession.entity.sessionKey)

        val dailySession = gameRepository.ensureSession(dailyPuzzle, GameMode.DAILY)
        gameRepository.saveProgress(dailySession, progressedSnapshot(dailySession), 9_000L)
        val dailyBefore = database.gameSessionDao().getByKey(dailySession.entity.sessionKey)

        val shopSession = gameRepository.ensureSession(shop.toPuzzle(), GameMode.SHOP)
        complete(shopSession, baseScore = 3_000)
        gameRepository.ensureSession(shop.toPuzzle(), GameMode.SHOP, replay = true)

        assertEquals(
            levelBefore,
            database.gameSessionDao().getByKey(levelSession.entity.sessionKey)
        )
        assertEquals(
            dailyBefore,
            database.gameSessionDao().getByKey(dailySession.entity.sessionKey)
        )

        val profile = statisticsRepository.profileStatistics()
        assertEquals(0, profile.classic.totalPuzzles)
        assertEquals(0, profile.daily.totalPuzzles)
        assertEquals(1, profile.shop.totalPuzzles)
    }

    private suspend fun complete(stored: StoredGame, baseScore: Int) {
        val snapshot = stored.snapshot.copy(
            grid = stored.puzzle.solution.values,
            notes = emptyMap(),
            hintedIndices = emptySet(),
            lockedIndices = emptySet(),
            mistakes = 0,
            hintsUsed = 0,
            status = GameStatus.COMPLETED,
            score = baseScore,
            scoreBreakdown = ScoreBreakdown(
                manualEntryPoints = baseScore,
                rowBonusPoints = 0,
                columnBonusPoints = 0,
                boxBonusPoints = 0,
                puzzleCompletionBonus = 0
            )
        )
        val adjusted = ScoringConfig.finalBoardScore(baseScore, stored.puzzle.difficulty)
        gameRepository.completeSession(stored, snapshot, 60_000L, adjusted)
    }

    private fun progressedSnapshot(stored: StoredGame): GameSnapshot {
        val grid = stored.puzzle.initial.values.toMutableList()
        val index = grid.indexOfFirst { it == 0 }
        check(index >= 0)
        grid[index] = stored.puzzle.solution.values[index]
        return stored.snapshot.copy(grid = grid, status = GameStatus.IN_PROGRESS)
    }
}
