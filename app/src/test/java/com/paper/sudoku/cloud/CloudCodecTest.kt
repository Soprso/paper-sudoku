package com.paper.sudoku.cloud

import com.paper.sudoku.data.cloud.CloudCodec
import com.paper.sudoku.data.cloud.CloudMerge
import com.paper.sudoku.data.cloud.SyncableProfile
import com.paper.sudoku.data.cloud.SyncableSettings
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.domain.model.GameStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Firestore document mapping checks: stable ids, lossless round-trips and a
 * hard guarantee that purchase data is never part of a backed-up document.
 */
class CloudCodecTest {

    @Test
    fun `document ids are stable firestore safe hashes`() {
        val first = CloudCodec.documentId("daily:2026-12-14")
        val second = CloudCodec.documentId("daily:2026-12-14")

        assertEquals(first, second)
        assertEquals(64, first.length)
        assertTrue(CloudCodec.isValidDocumentId(first))
        assertFalse(first.contains('/'))
        assertTrue(first.none { it.isUpperCase() })
    }

    @Test
    fun `completed games survive a map round trip`() {
        val game = completedGame()

        val restored = CloudCodec.completedGameFromMap(CloudCodec.completedGameToMap(game))

        assertNotNull(restored)
        assertEquals(game.copy(id = 0), restored)
    }

    @Test
    fun `live sessions survive a map round trip with the full board state`() {
        val session = session()

        val restored = CloudCodec.sessionFromMap(CloudCodec.sessionToMap(session))

        assertNotNull(restored)
        assertEquals(session.copy(id = 0), restored)
    }

    @Test
    fun `settings and their per field stamps survive a map round trip`() {
        val settings = SyncableSettings(
            soundEnabled = false,
            hapticsEnabled = true,
            highlightMatchingNumbers = false,
            highlightMistakes = true,
            immediateConflictWarnings = false,
            autoRemoveConflictingNotes = true,
            mistakeLimit = 5,
            themeMode = "LIGHT",
            updatedAt = mapOf(
                SyncableSettings.FIELD_SOUND to 101L,
                SyncableSettings.FIELD_THEME to 202L
            )
        )

        val restored = CloudCodec.settingsFromMap(CloudCodec.settingsToMap(settings))

        assertEquals(settings, restored)
    }

    @Test
    fun `profile identity survives a map round trip`() {
        val profile = SyncableProfile(
            name = "Grace",
            avatarId = "bunny",
            customized = true,
            updatedAt = 42L
        )

        assertEquals(profile, CloudCodec.profileFromMap(CloudCodec.profileToMap(profile)))
    }

    @Test
    fun `achievement timestamps survive a map round trip`() {
        val unlocked = mapOf("first" to 10L, "second" to 20L)

        val restored = CloudCodec.achievementsFromMap(
            CloudCodec.achievementsToMap(unlocked, updatedAt = 30L)
        )

        assertEquals(unlocked, restored)
    }

    @Test
    fun `no backed up document contains purchase fields`() {
        val documents = listOf(
            CloudCodec.completedGameToMap(completedGame()),
            CloudCodec.sessionToMap(session()),
            CloudCodec.settingsToMap(SyncableSettings()),
            CloudCodec.profileToMap(SyncableProfile()),
            CloudCodec.achievementsToMap(mapOf<String, Long>("first" to 1L), updatedAt = 2L)
        )

        documents.forEach { document ->
            assertFalse(
                "Purchase data must never be uploaded: ${document.keys}",
                CloudMerge.containsPurchaseData(document)
            )
        }
    }

    @Test
    fun `malformed documents are rejected instead of creating partial rows`() {
        assertEquals(null, CloudCodec.completedGameFromMap(mapOf("sessionKey" to "x")))
        assertEquals(null, CloudCodec.sessionFromMap(emptyMap<String, Any>()))
    }

    private fun completedGame() = CompletedGameEntity(
        id = 17,
        sessionKey = "shop:givens",
        puzzleId = 3,
        difficulty = "HARD",
        level = 4,
        dailyDate = null,
        isDaily = false,
        durationMillis = 123_456,
        mistakes = 1,
        hintsUsed = 2,
        completedAt = 1_700_000_000_000,
        wasPerfect = false,
        score = 900,
        originalGrid = "0".repeat(81),
        completedGrid = "1".repeat(81),
        manualEntryPoints = 500,
        rowBonusPoints = 30,
        columnBonusPoints = 20,
        boxBonusPoints = 10,
        puzzleCompletionBonus = 100,
        difficultyMultiplier = 1.5,
        finalScore = 1_350
    )

    private fun session() = GameSessionEntity(
        id = 9,
        sessionKey = "level:MEDIUM:7",
        mode = "LEVEL",
        puzzleId = 12,
        dailyDate = null,
        difficulty = "MEDIUM",
        level = 7,
        initialGrid = "0".repeat(81),
        solution = "1".repeat(81),
        playerGrid = "2".repeat(81),
        notes = "note-data",
        hintedCells = "0,4,8",
        lockedCells = "1,2",
        mistakes = 2,
        hintsUsed = 1,
        elapsedMillis = 90_000,
        status = GameStatus.IN_PROGRESS.name,
        startedAt = 1_000,
        updatedAt = 2_000,
        completedAt = null,
        score = 400,
        manualEntryPoints = 300,
        rowBonusPoints = 40,
        columnBonusPoints = 30,
        boxBonusPoints = 20,
        puzzleCompletionBonus = 10
    )
}
