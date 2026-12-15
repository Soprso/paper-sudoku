package com.paper.sudoku.mini

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.cloud.*
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.partition.*
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.*
import com.paper.sudoku.domain.achievements.PlayerRank
import com.paper.sudoku.domain.mini.MiniDifficulty
import com.paper.sudoku.domain.mini.MiniSession
import com.paper.sudoku.domain.model.GameStatus
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MiniAccountTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private fun store() = PreferenceDataStoreFactory.create(scope = scope) {
        File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb")
    }
    private val partition = PartitionState.readyGuest()
    private val local = store()
    private val repo = MiniRepository(local, partition)
    private val settings = SettingsRepository(store(), partitionState = partition)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries().build()
    private val statistics = StatisticsRepository(db, partitionState = partition, miniRepository = repo)
    private val achievements = AchievementsRepository(db, statistics, settings, partition)

    @After fun close() {
        scope.cancel()
        db.close()
    }

    private suspend fun finish(repository: MiniRepository, attempt: MiniAttempt): Int {
        val game = MiniSession(attempt.snapshot)
        for (i in attempt.snapshot.grid.indices) if (attempt.snapshot.grid[i] == 0) {
            game.selectCell(i)
            game.enterValue(attempt.snapshot.puzzle.solution[i])
        }
        assertTrue(repository.save(attempt, game.snapshot(), 45000))
        assertFalse(repository.save(attempt, game.snapshot(), 45000))
        return game.currentScore
    }

    @Test fun `preview does not start a game and saved rating survives mistakes resume and next puzzle`() = runBlocking {
        val preview = repo.home.first()!!
        assertNull(preview.status)
        assertFalse(repo.hasGuestProgress())
        assertEquals(0, statistics.profileStatistics().mini.played)
        val first = repo.open()
        assertEquals(preview.difficulty, first.difficulty)
        assertEquals(MiniDifficulty.evaluate(first.snapshot.puzzle), first.difficulty)
        val session = MiniSession(first.snapshot)
        val hole = first.snapshot.grid.indexOf(0)
        session.selectCell(hole)
        session.enterValue(first.snapshot.puzzle.solution[hole] % 6 + 1)
        repo.save(first, session.snapshot(), 1000)
        val restarted = MiniRepository(local, partition)
        assertEquals(MiniCard(first.difficulty, GameStatus.IN_PROGRESS), restarted.home.first())
        val resumed = restarted.open()
        assertEquals(first.difficulty, resumed.difficulty)
        assertEquals(1, resumed.snapshot.mistakes)
        session.eraseSelected()
        restarted.save(resumed, session.snapshot(), 2000)
        finish(restarted, restarted.open())
        val next = restarted.home.first()!!
        assertNull(next.status)
        assertEquals(1, statistics.profileStatistics().mini.played)
        val nextGame = restarted.open()
        assertEquals(next.difficulty, nextGame.difficulty)
        assertNotEquals(first.snapshot.puzzle.key, nextGame.snapshot.puzzle.key)
    }

    @Test fun `lifetime rank counts Mini once and does not change Classic or Daily`() = runBlocking {
        val classic = CompletedGameEntity(sessionKey = "level:EASY:1", puzzleId = 1,
            difficulty = "EASY", level = 1, dailyDate = null, isDaily = false,
            durationMillis = 80000, mistakes = 0, hintsUsed = 0, completedAt = 1000, wasPerfect = true, score = 9700)
        db.completedGameDao().insertIfAbsent(classic)
        db.completedGameDao().insertIfAbsent(classic.copy(sessionKey = "daily:2026-12-15", isDaily = true,
            dailyDate = "2026-12-15", level = null, score = 150))
        achievements.initialize()
        assertEquals(PlayerRank.E, achievements.evaluate().rank.rank)
        val earned = finish(repo, repo.open())
        val profile = statistics.profileStatistics()
        assertEquals(9700, profile.classic.lifetimeScore)
        assertEquals(150, profile.daily.lifetimeScore)
        assertEquals(9850 + earned, profile.combinedLifetimeScore)
        assertEquals(profile.combinedLifetimeScore, statistics.overview().totalScore)
        val evaluation = achievements.evaluate()
        assertEquals(PlayerRank.D, evaluation.rank.rank)
        assertEquals(profile.combinedLifetimeScore, evaluation.rank.score)
        val id = "mini_solves_1"
        assertTrue(evaluation.pendingNotifications.any { it.definition.id == id })
        achievements.dismissNotification(id)
        val stamp = settings.achievementUnlockTimestampsFor("guest").getValue(id)
        val restored = AchievementsRepository(db, statistics, settings, partition).evaluate()
        assertFalse(restored.pendingNotifications.any { it.definition.id == id })
        assertEquals(stamp, settings.achievementUnlockTimestampsFor("guest")[id])
    }

    @Test fun `guest consent copies Mini and badges once and never into a second UID`() = runBlocking {
        val manager = PartitionManager(db, settings, partition, miniRepository = repo)
        val points = finish(repo, repo.open())
        achievements.evaluate()
        val unfinished = repo.open()
        manager.activate("a")
        assertTrue(manager.shouldOfferGuestImport("a"))
        assertEquals(0, statistics.overview().totalScore)
        assertEquals(GuestImportResult.IMPORTED, manager.importGuestInto("a"))
        assertEquals(GuestImportResult.NOTHING_NEW, manager.importGuestInto("a"))
        assertEquals(points, statistics.overview().totalScore)
        assertTrue("mini_solves_1" in settings.achievementUnlockTimestampsFor("a"))
        assertEquals(unfinished.snapshot, repo.open().snapshot)
        manager.activate("b")
        assertEquals(GuestImportResult.CLAIMED_BY_OTHER, manager.importGuestInto("b"))
        assertTrue(settings.achievementUnlockTimestampsFor("b").isEmpty())
        assertEquals(0, statistics.overview().totalScore)
        manager.activate(null)
        assertEquals(points, statistics.overview().totalScore)
        assertEquals(unfinished.snapshot, repo.open().snapshot)
        manager.activate("a")
        assertEquals(points, statistics.overview().totalScore)
    }

    @Test fun `reset clears only finished progress for the current owner`() = runBlocking {
        val guestPoints = finish(repo, repo.open())
        partition.activate("a")
        finish(repo, repo.open())
        val live = repo.open()
        statistics.clearStatistics()
        assertEquals(0, statistics.overview().totalScore)
        assertEquals(live.snapshot, repo.open().snapshot)
        partition.activate(null)
        assertEquals(guestPoints, statistics.overview().totalScore)
    }

    @Test fun `competing completions have one deterministic winner and unearned points are rejected`() = runBlocking {
        val other = MiniRepository(store(), partition)
        val first = repo.open()
        other.merge("guest", repo.documents("guest").values)
        val second = other.open()
        finish(repo, first)
        finish(other, second)
        val a = repo.documents("guest").values.single()
        val b = other.documents("guest").values.single()
        val tie = b.copy(updatedAt = a.updatedAt, payload = JSONObject(b.payload).put("elapsed", 53000).toString())
        assertEquals(a.merge(tie), tie.merge(a))
        repo.merge("guest", listOf(tie))
        assertEquals(1, statistics.overview().mini.completed)
        val invalid = JSONObject(a.payload)
        invalid.getJSONObject("game").put("score", 99999)
        val bad = a.copy(payload = invalid.toString())
        assertTrue(runCatching { other.merge("new", listOf(bad)) }.isFailure)
        assertEquals(0, other.statistics("new").points)
    }

    @Test fun `offline devices converge with one result per puzzle and terminal wins over stale saves`() = runBlocking {
        partition.activate("a")
        val other = MiniRepository(store(), partition)
        val cloud = mutableMapOf<String, MiniDocument>()
        suspend fun sync(device: MiniRepository) {
            syncMini("a", device, cloud.values.toList(), { true }) { localDoc ->
                val received = MiniDocument.fromMap(localDoc.toMap())
                val winner = cloud[received.key]?.merge(received) ?: received
                cloud[winner.key] = winner
                winner
            }
        }
        val first = repo.open()
        val game = MiniSession(first.snapshot)
        val i = first.snapshot.grid.indexOf(0)
        game.selectCell(i)
        game.enterValue(first.snapshot.puzzle.solution[i])
        repo.save(first, game.snapshot(), 9000)
        assertFalse(repo.save(first, first.snapshot, 9500))
        sync(repo)
        sync(other)
        val remote = other.open()
        assertEquals(game.snapshot(), remote.snapshot)
        assertEquals(first.difficulty, remote.difficulty)
        assertEquals(9000, remote.elapsed)
        val score = finish(repo, repo.open())
        other.save(remote, remote.snapshot, 12000)
        sync(repo)
        sync(other)
        assertFalse(other.resumable.first())
        val a = finish(repo, repo.open())
        val b = finish(other, other.open())
        repeat(3) { sync(other); sync(repo) }
        assertEquals(3, cloud.size)
        assertEquals(score + a + b, other.statistics("a").points)
        assertEquals(repo.statistics("a"), other.statistics("a"))
        assertEquals(3, repo.statistics("a").completed)
        partition.activate("b")
        assertTrue(runCatching { sync(repo) }.exceptionOrNull() is StaleSyncException)
        assertEquals(0, statistics.overview().totalScore)
        partition.activate("a")
        assertEquals(score + a + b, statistics.overview().totalScore)
    }

    @Test fun `v1 totals and unfinished game migrate once without fabricated historical detail`() = runBlocking {
        val original = repo.open()
        val game = repo.documents("guest").values.single().game
        local.edit {
            it[stringPreferencesKey("guest")] = JSONObject().put("game", game).put("elapsed", 12000)
                .put("completed", 6).put("points", 3250).put("best", 27000).toString()
        }
        val resumed = repo.open()
        assertEquals(original.snapshot, resumed.snapshot)
        assertEquals(12000L, resumed.elapsed)
        assertEquals(original.difficulty, resumed.difficulty)
        repeat(2) {
            val stats = statistics.profileStatistics().mini
            assertEquals(6, stats.completed)
            assertEquals(3250, stats.points)
            assertEquals(27000L, stats.best)
            assertNull(stats.average)
            assertTrue(stats.completedByDifficulty.isEmpty())
            assertEquals(0, stats.flawless)
        }
    }
}
