package com.paper.sudoku.cloud

import com.paper.sudoku.data.cloud.CloudMerge
import com.paper.sudoku.data.cloud.CloudSyncPolicy
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.data.cloud.ProfileResolution
import com.paper.sudoku.data.cloud.SyncableProfile
import com.paper.sudoku.data.cloud.SyncableSettings
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.domain.model.GameStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure conflict-resolution checks. Every rule here is deterministic and runs
 * without Android, Firebase or a clock, so the merge policy can be verified on
 * the JVM.
 */
class CloudMergeTest {

    @Test
    fun `same attempt backup cannot reset Fast Pencil or transfer it to a new attempt`() {
        val remote = session("level:EASY:1", GameStatus.IN_PROGRESS, 100)
        val local = remote.copy(fastPencilUses = 3, fastPencilBonus = true)
        fun merged(start: Long) = CloudMerge.mergeSessions(
            listOf(local), listOf(remote.copy(startedAt = start)), emptySet()
        ).single()
        assertEquals(local, merged(remote.startedAt))
        assertEquals(remote.copy(startedAt = 2), merged(2))
    }

    @Test
    fun `restore from cloud keeps every completion when local is empty`() {
        val remote = listOf(
            completed("level:EASY:1", difficulty = "EASY", level = 1, score = 120),
            completed("level:EASY:2", difficulty = "EASY", level = 2, score = 90)
        )

        val merged = CloudMerge.mergeCompletedGames(local = emptyList(), remote = remote)

        assertEquals(2, merged.size)
        assertEquals(remote.map { it.sessionKey }, merged.map { it.sessionKey })
        assertTrue(merged.all { it.id == 0L })
    }

    @Test
    fun `initial backup keeps every local completion when cloud is empty`() {
        val local = listOf(
            completed("daily:2026-12-14", difficulty = "MEDIUM", daily = "2026-12-14", score = 300)
        )

        val merged = CloudMerge.mergeCompletedGames(local = local, remote = emptyList())

        assertEquals(local.map { it.sessionKey }, merged.map { it.sessionKey })
        assertEquals(300, merged.single().score)
    }

    @Test
    fun `same puzzle on two devices becomes one completion with the best score and time`() {
        val local = completed(
            key = "level:HARD:4",
            difficulty = "HARD",
            level = 4,
            score = 700,
            finalScore = 700,
            duration = 8_000,
            completedAt = 1_000,
            mistakes = 2,
            hints = 1
        )
        val remote = completed(
            key = "level:HARD:4",
            difficulty = "HARD",
            level = 4,
            score = 950,
            finalScore = 950,
            duration = 9_500,
            completedAt = 2_000,
            mistakes = 0,
            hints = 0
        )

        val merged = CloudMerge.mergeCompletedGames(listOf(local), listOf(remote))

        assertEquals(1, merged.size)
        val row = merged.single()
        assertEquals(950, row.score)
        assertEquals(950, row.finalScore)
        assertEquals(8_000L, row.durationMillis)
        assertEquals(1_000L, row.completedAt)
        assertEquals(0, row.mistakes)
        assertEquals(0, row.hintsUsed)
        assertTrue(row.wasPerfect)
    }

    @Test
    fun `merging keeps the base and multiplier adjusted score from one row`() {
        val local = completed(
            key = "level:EXPERT:2",
            difficulty = "EXPERT",
            level = 2,
            score = 500,
            finalScore = 750
        )
        val remote = completed(
            key = "level:EXPERT:2",
            difficulty = "EXPERT",
            level = 2,
            score = 700,
            finalScore = 1_050
        )

        val merged = CloudMerge.mergeCompletedGames(listOf(local), listOf(remote)).single()

        // The best run keeps its own breakdown; the base score must not be
        // replaced by the higher multiplier-adjusted score.
        assertEquals(700, merged.score)
        assertEquals(1_050, merged.finalScore)
    }

    @Test
    fun `merging the same cloud rows twice never duplicates or adds scores`() {
        val remote = completed("shop:abc", difficulty = "DIABOLICAL", score = 1_500)
        val local = completed("shop:abc", difficulty = "DIABOLICAL", score = 1_100)

        val once = CloudMerge.mergeCompletedGames(listOf(local), listOf(remote))
        val twice = CloudMerge.mergeCompletedGames(once, listOf(remote))

        assertEquals(1, twice.size)
        assertEquals(1_500, twice.single().score)
    }

    @Test
    fun `a completed puzzle is never resurrected by a stale in-progress row`() {
        val completed = completed("daily:2026-12-14", difficulty = "EASY", daily = "2026-12-14")
        val staleSession = session(
            key = "daily:2026-12-14",
            status = GameStatus.IN_PROGRESS,
            updatedAt = 10
        )

        val merged = CloudMerge.mergeSessions(
            local = emptyList(),
            remote = listOf(staleSession),
            completedSessionKeys = setOf(completed.sessionKey)
        )

        assertTrue(merged.isEmpty())
    }

    @Test
    fun `duplicate live sessions keep the most recently updated board`() {
        val local = session("level:EASY:1", GameStatus.IN_PROGRESS, updatedAt = 50, mistakes = 1)
        val remote = session("level:EASY:1", GameStatus.IN_PROGRESS, updatedAt = 80, mistakes = 3)
        val failed = session("level:EASY:9", GameStatus.FAILED, updatedAt = 20)

        val merged = CloudMerge.mergeSessions(
            local = listOf(local, failed),
            remote = listOf(remote),
            completedSessionKeys = emptySet()
        )

        assertEquals(2, merged.size)
        val live = merged.first { it.sessionKey == "level:EASY:1" }
        assertEquals(80L, live.updatedAt)
        assertEquals(3, live.mistakes)
        assertTrue(merged.any { it.status == GameStatus.FAILED.name })
    }

    @Test
    fun `achievements merge as a union and keep the earliest unlock time`() {
        val merged = CloudMerge.mergeAchievementTimestamps(
            local = mapOf("first" to 5_000L),
            remote = mapOf("first" to 2_000L, "second" to 9_000L)
        )

        assertEquals(setOf("first", "second"), merged.keys)
        assertEquals(2_000L, merged["first"])
        assertEquals(9_000L, merged["second"])
    }

    @Test
    fun `settings merge per field so two devices keep both edits`() {
        val local = SyncableSettings(
            soundEnabled = false,
            hapticsEnabled = true,
            updatedAt = mapOf(
                SyncableSettings.FIELD_SOUND to 10L,
                SyncableSettings.FIELD_HAPTICS to 100L
            )
        )
        val remote = SyncableSettings(
            soundEnabled = true,
            hapticsEnabled = false,
            updatedAt = mapOf(
                SyncableSettings.FIELD_SOUND to 50L,
                SyncableSettings.FIELD_HAPTICS to 40L
            )
        )

        val merged = CloudMerge.mergeSettings(local, remote, remoteExists = true)

        // Sound: remote is newer -> true. Haptics: local is newer -> true.
        assertTrue(merged.soundEnabled)
        assertTrue(merged.hapticsEnabled)
        assertEquals(50L, merged.updatedAt[SyncableSettings.FIELD_SOUND])
        assertEquals(100L, merged.updatedAt[SyncableSettings.FIELD_HAPTICS])
    }

    @Test
    fun `a fresh install restores cloud settings instead of overwriting them with defaults`() {
        val fresh = SyncableSettings()
        val cloud = SyncableSettings(
            soundEnabled = false,
            mistakeLimit = 5,
            themeMode = "LIGHT"
        )

        val merged = CloudMerge.mergeSettings(fresh, cloud, remoteExists = true)

        assertFalse(merged.soundEnabled)
        assertEquals(5, merged.mistakeLimit)
    }

    @Test
    fun `a customized local profile is never replaced by the cloud copy`() {
        val local = SyncableProfile(name = "Ada", avatarId = "fox", customized = true, updatedAt = 10)
        val cloud = SyncableProfile(name = "Google Name", avatarId = "cat", customized = false, updatedAt = 20)

        assertEquals(
            ProfileResolution.UPLOAD_LOCAL,
            CloudMerge.resolveProfile(local, cloud, remoteExists = true)
        )
    }

    @Test
    fun `a newer customized cloud profile wins over an older customized local one`() {
        val local = SyncableProfile(name = "Ada", avatarId = "fox", customized = true, updatedAt = 10)
        val cloud = SyncableProfile(name = "Grace", avatarId = "bunny", customized = true, updatedAt = 20)

        assertEquals(
            ProfileResolution.APPLY_CLOUD,
            CloudMerge.resolveProfile(local, cloud, remoteExists = true)
        )
    }

    @Test
    fun `a brand new local profile adopts the cloud identity`() {
        val fresh = SyncableProfile()
        val cloud = SyncableProfile(name = "Grace", avatarId = "bunny", customized = true, updatedAt = 20)

        assertEquals(
            ProfileResolution.APPLY_CLOUD,
            CloudMerge.resolveProfile(fresh, cloud, remoteExists = true)
        )
    }

    @Test
    fun `a name adopted from Google is not reverted by an older cloud default`() {
        val googleProfile = SyncableProfile(
            name = "Grace Hopper",
            avatarId = "fox",
            customized = false,
            updatedAt = 200
        )
        val oldCloudDefault = SyncableProfile(
            name = "Sudoku Player",
            avatarId = "fox",
            customized = false,
            updatedAt = 100
        )

        assertEquals(
            ProfileResolution.UPLOAD_LOCAL,
            CloudMerge.resolveProfile(googleProfile, oldCloudDefault, remoteExists = true)
        )
    }

    @Test
    fun `a fresh local profile still adopts an uncustomized cloud identity`() {
        val fresh = SyncableProfile()
        val cloud = SyncableProfile(
            name = "Grace Hopper",
            avatarId = "fox",
            customized = false,
            updatedAt = 100
        )

        assertEquals(
            ProfileResolution.APPLY_CLOUD,
            CloudMerge.resolveProfile(fresh, cloud, remoteExists = true)
        )
    }

    @Test
    fun `an explicit cloud customization outranks a Google-derived local name`() {
        val googleProfile = SyncableProfile(
            name = "Grace Hopper",
            avatarId = "fox",
            customized = false,
            updatedAt = 200
        )
        val cloudCustom = SyncableProfile(
            name = "Ada",
            avatarId = "bunny",
            customized = true,
            updatedAt = 50
        )

        assertEquals(
            ProfileResolution.APPLY_CLOUD,
            CloudMerge.resolveProfile(googleProfile, cloudCustom, remoteExists = true)
        )
    }

    @Test
    fun `signed out and offline never attempt a cloud merge`() {
        assertTrue(CloudSyncPolicy.isLocalOnly(signedIn = false))
        assertFalse(CloudSyncPolicy.isLocalOnly(signedIn = true))
        assertFalse(CloudSyncPolicy.shouldAttemptSync(signedIn = false, online = true))
        assertFalse(CloudSyncPolicy.shouldAttemptSync(signedIn = true, online = false))
        assertTrue(CloudSyncPolicy.shouldAttemptSync(signedIn = true, online = true))
    }

    @Test
    fun `every sync state has calm status copy`() {
        listOf(
            CloudSyncState.SignedOut,
            CloudSyncState.SigningIn,
            CloudSyncState.InitialBackup,
            CloudSyncState.Restoring,
            CloudSyncState.Synchronizing,
            CloudSyncState.FullySynchronized,
            CloudSyncState.OfflinePending,
            CloudSyncState.Failed("test")
        ).forEach { state ->
            assertTrue(CloudSyncPolicy.statusMessage(state).isNotBlank())
        }
    }

    @Test
    fun `purchase related keys are recognised and gameplay keys are not`() {
        listOf("purchase", "billing", "entitlement", "premium", "token", "sku", "order")
            .forEach { token ->
                assertTrue(CloudMerge.isPurchaseRelatedKey(token))
                assertTrue(CloudMerge.isPurchaseRelatedKey("$token-id"))
            }
        listOf("score", "sessionKey", "difficulty", "mistakeLimit", "themeMode")
            .forEach { key -> assertFalse(CloudMerge.isPurchaseRelatedKey(key)) }
    }

    @Test
    fun `a restored completion rebuilds a completed daily session for Home and review`() {
        val game = completed(
            key = "daily:2026-12-14",
            difficulty = "MEDIUM",
            daily = "2026-12-14",
            duration = 5_000,
            completedAt = 9_000
        ).copy(
            originalGrid = "0".repeat(81),
            completedGrid = "1".repeat(81)
        )

        val session = CloudMerge.completedSessionFromGame(game)

        assertNotNull(session)
        assertEquals(GameStatus.COMPLETED.name, session!!.status)
        assertEquals("daily:2026-12-14", session.sessionKey)
        assertEquals("DAILY", session.mode)
        assertEquals("1".repeat(81), session.playerGrid)
        assertEquals(5_000L, session.elapsedMillis)
        assertEquals(4_000L, session.startedAt)
    }

    @Test
    fun `a completion without a solved grid cannot fabricate a session`() {
        val game = completed(
            key = "daily:2026-12-14",
            difficulty = "MEDIUM",
            daily = "2026-12-14"
        )

        assertNull(CloudMerge.completedSessionFromGame(game))
    }

    private fun completed(
        key: String,
        difficulty: String,
        level: Int? = null,
        daily: String? = null,
        score: Int = 100,
        finalScore: Int = score,
        duration: Long = 60_000,
        completedAt: Long = 1_000,
        mistakes: Int = 0,
        hints: Int = 0
    ) = CompletedGameEntity(
        id = 0,
        sessionKey = key,
        puzzleId = null,
        difficulty = difficulty,
        level = level,
        dailyDate = daily,
        isDaily = daily != null,
        durationMillis = duration,
        mistakes = mistakes,
        hintsUsed = hints,
        completedAt = completedAt,
        wasPerfect = mistakes == 0 && hints == 0,
        score = score,
        finalScore = finalScore
    )

    private fun session(
        key: String,
        status: GameStatus,
        updatedAt: Long,
        mistakes: Int = 0
    ) = GameSessionEntity(
        id = 0,
        sessionKey = key,
        mode = "LEVEL",
        puzzleId = null,
        dailyDate = null,
        difficulty = "EASY",
        level = 1,
        initialGrid = "0".repeat(81),
        solution = "1".repeat(81),
        playerGrid = "0".repeat(81),
        notes = "",
        hintedCells = "",
        lockedCells = "",
        mistakes = mistakes,
        hintsUsed = 0,
        elapsedMillis = 5_000,
        status = status.name,
        startedAt = 1,
        updatedAt = updatedAt
    )
}
