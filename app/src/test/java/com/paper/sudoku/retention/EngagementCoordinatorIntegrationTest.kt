package com.paper.sudoku.retention

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.data.retention.EngagementCoordinator
import com.paper.sudoku.domain.retention.EngagementCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/**
 * Uses the real DataStore, Room DAOs, GameRepository, StatisticsRepository and
 * EngagementCoordinator. Only the Android notification submission is omitted;
 * that boundary is covered by ReminderWorkManagerTest and device validation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EngagementCoordinatorIntegrationTest {
    private val now = Instant.parse("2026-12-20T15:00:00Z").toEpochMilli()
    private var clockNow = now
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var games: GameRepository
    private lateinit var stats: StatisticsRepository
    private lateinit var state: PartitionState
    private lateinit var scope: CoroutineScope
    private lateinit var file: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        state = PartitionState.readyGuest()
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        file = File(context.cacheDir, "engagement-${UUID.randomUUID()}.preferences_pb")
        val store: DataStore<Preferences> = PreferenceDataStoreFactory.create(scope = scope) { file }
        settings = SettingsRepository(store, clock = { clockNow }, partitionState = state)
        games = GameRepository(db, clock = { clockNow }, partitionState = state)
        stats = StatisticsRepository(db, partitionState = state)
    }

    @After
    fun tearDown() {
        db.close()
        scope.cancel()
        file.delete()
    }

    private suspend fun coordinator() = EngagementCoordinator(
        settings, games, stats, clock = { clockNow }, zone = { ZoneId.of("UTC") }
    )

    private suspend fun enable(vararg categories: String) {
        settings.setEngagementCategoryEnabled("comeback", true)
        categories.forEach { settings.setEngagementCategoryEnabled(it, true) }
        settings.setQuietHours(false, 22 * 60, 8 * 60)
    }

    @Test
    fun dailyChallengeIsSelectedAndCompletedChallengeIsSuppressed() = runBlocking {
        enable("daily")
        val engine = coordinator()
        assertEquals(EngagementCategory.DAILY, engine.nextCandidate()!!.category)

        db.completedGameDao().upsert(completed(GameRepository.dailySessionKey(today())))
        assertNull(engine.nextCandidate())
    }

    @Test
    fun existingStreakHasPriorityOverDailyChallenge() = runBlocking {
        enable("daily", "streak")
        db.completedGameDao().upsert(completed("daily:${today().minusDays(1)}"))
        val candidate = coordinator().nextCandidate()
        assertEquals(EngagementCategory.STREAK, candidate?.category)
        assertTrue(candidate?.message?.title?.contains("1-day") == true)
    }

    @Test
    fun comebackUsesRealThresholdAndDoesNotCreateBacklog() = runBlocking {
        enable("comeback")
        clockNow = now - 13 * 60 * 60 * 1000
        settings.recordMeaningfulActivity("CLASSIC")
        clockNow = now
        // The default Balanced first threshold is 12h, and the controlled
        // clock is exactly 13h after the activity.
        val candidate = coordinator().nextCandidate()
        assertEquals(EngagementCategory.COMEBACK, candidate?.category)
        settings.recordReminderShown(0, candidate!!.message.id)
        assertNull(coordinator().nextCandidate())
    }

    @Test
    fun unfinishedPuzzleRequiresSixHoursAndIsDeduplicatedByProgress() = runBlocking {
        enable("unfinished")
        val key = "level:EASY:1"
        val old = now - EngagementCoordinator.UNFINISHED_DELAY - 1
        db.gameSessionDao().upsert(session(key, old))
        val engine = coordinator()
        val first = engine.nextCandidate()
        assertEquals(EngagementCategory.UNFINISHED, first?.category)

        settings.recordEngagementPosted("unfinished", key, old)
        assertNull(engine.nextCandidate())

        db.gameSessionDao().upsert(session(key, old + 1))
        clockNow = now + 24 * 60 * 60 * 1000
        assertEquals(EngagementCategory.UNFINISHED, engine.nextCandidate()?.category)
    }

    @Test
    fun quietHoursAndGlobalDailyLimitSuppressEveryCategory() = runBlocking {
        settings.setEngagementCategoryEnabled("comeback", true)
        settings.setEngagementCategoryEnabled("daily", true)
        settings.setQuietHours(true, 22 * 60, 8 * 60)
        val quietEngine = EngagementCoordinator(
            settings, games, stats,
            clock = { Instant.parse("2026-12-20T23:00:00Z").toEpochMilli() },
            zone = { ZoneId.of("UTC") }
        )
        assertNull(quietEngine.nextCandidate())

        settings.setQuietHours(false, 22 * 60, 8 * 60)
        settings.recordEngagementPosted("daily")
        assertNull(coordinator().nextCandidate())
    }

    @Test
    fun accountSwitchCannotReadAnotherPartitionsUnfinishedPuzzle() = runBlocking {
        enable("unfinished")
        db.gameSessionDao().upsert(session("guest-level", now - 7 * 60 * 60 * 1000))
        state.activate("account-b")
        assertNull(coordinator().nextCandidate())
    }

    private fun today(): LocalDate = Instant.ofEpochMilli(now).atZone(ZoneId.of("UTC")).toLocalDate()

    private fun completed(key: String) = CompletedGameEntity(
        ownerUid = state.current,
        sessionKey = key,
        puzzleId = 1L,
        difficulty = "EASY",
        level = 1,
        dailyDate = key.removePrefix("daily:").takeIf { key.startsWith("daily:") },
        isDaily = key.startsWith("daily:"),
        durationMillis = 1000,
        mistakes = 0,
        hintsUsed = 0,
        completedAt = now,
        wasPerfect = true
    )

    private fun session(key: String, updatedAt: Long) = GameSessionEntity(
        ownerUid = state.current,
        sessionKey = key,
        mode = "LEVEL",
        puzzleId = 1L,
        dailyDate = null,
        difficulty = "EASY",
        level = 1,
        initialGrid = "0".repeat(81),
        solution = "1".repeat(81),
        playerGrid = "0".repeat(81),
        notes = "",
        hintedCells = "",
        mistakes = 0,
        hintsUsed = 0,
        elapsedMillis = 1000,
        status = "IN_PROGRESS",
        startedAt = updatedAt - 1000,
        updatedAt = updatedAt
    )
}
