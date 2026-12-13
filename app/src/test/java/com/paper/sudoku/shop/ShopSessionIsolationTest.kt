package com.paper.sudoku.shop

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.domain.model.GameMode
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

/**
 * Proves that opening a curated Puzzle Shop board uses its own isolated
 * session and leaves daily and level progress untouched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShopSessionIsolationTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: GameRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = GameRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun shopSessionDoesNotTouchDailyLevelOrActiveGameState() = runBlocking {
        val shopPuzzle = ShopPuzzleCatalog.all.first().toPuzzle()
        val levelPuzzle = shopPuzzle.copy(level = 1)
        val dailyPuzzle = shopPuzzle.copy(level = null, dailyDate = java.time.LocalDate.of(2026, 12, 13))

        // Pre-existing daily record and normal level session.
        val dailyDao = database.dailyPuzzleDao()
        val daily = DailyPuzzleEntity(
            date = dailyPuzzle.dailyDate.toString(),
            puzzle = dailyPuzzle.initial.toGridString(),
            solution = dailyPuzzle.solution.toGridString(),
            difficulty = dailyPuzzle.difficulty.name,
            seed = 7L,
            generatedAt = 1L,
            completed = false
        )
        dailyDao.insertIfAbsent(daily)
        val level = repository.ensureSession(levelPuzzle, GameMode.LEVEL)
        val sessionDao = database.gameSessionDao()
        val levelBefore = sessionDao.getByKey(level.entity.sessionKey)
        assertNotNull(levelBefore)

        // Open the shop board through the same session architecture.
        val shop = repository.ensureSession(shopPuzzle, GameMode.SHOP)

        assertTrue(
            "Shop sessions must use their own key space",
            shop.entity.sessionKey.startsWith("shop:")
        )
        assertEquals(GameMode.SHOP.name, shop.entity.mode)
        assertEquals(null, shop.entity.dailyDate)
        assertEquals(null, shop.entity.level)
        assertEquals(level.entity.sessionKey, "level:${levelPuzzle.difficulty.name}:1")

        // The pre-existing daily row is byte-for-byte unchanged.
        assertEquals(daily, dailyDao.getByDate(daily.date))
        assertFalse(dailyDao.getByDate(daily.date)!!.completed)

        // The normal level session was neither reused nor rewritten.
        assertEquals(levelBefore, sessionDao.getByKey(level.entity.sessionKey))

        // Shop progress never masquerades as a normal active game.
        assertEquals(
            level.entity.sessionKey,
            sessionDao.getLatestActiveNonDaily()?.sessionKey
        )
        assertEquals(
            level.entity.sessionKey,
            sessionDao.getActiveSessionByDifficulty(levelPuzzle.difficulty.name)?.sessionKey
        )
    }

    @Test
    fun reopeningAShopPuzzleResumesTheSameSession() = runBlocking {
        val shopPuzzle = ShopPuzzleCatalog.all.first().toPuzzle()
        val first = repository.ensureSession(shopPuzzle, GameMode.SHOP)
        val second = repository.ensureSession(shopPuzzle, GameMode.SHOP)

        assertEquals(first.entity.sessionKey, second.entity.sessionKey)
        assertFalse("The second open should restore, not create", second.isNew)
    }
}
