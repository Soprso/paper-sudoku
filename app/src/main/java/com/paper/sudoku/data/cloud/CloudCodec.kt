package com.paper.sudoku.data.cloud

import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import java.security.MessageDigest

/**
 * Converts the existing Room rows to and from plain Firestore maps.
 *
 * Maps are used instead of Firestore POJO reflection because the entities have
 * Kotlin default arguments and nullable fields, and because an explicit mapping
 * makes it possible to prove that no purchase-related field is ever written.
 * Local auto-generated primary keys are never uploaded; `sessionKey` is the
 * stable cross-device identity.
 */
object CloudCodec {

    const val SCHEMA_VERSION = 1L

    /** Stable, Firestore-safe document id derived from a session key. */
    fun documentId(sessionKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(sessionKey.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { byte -> "%02x".format(byte) }
    }

    fun isValidDocumentId(id: String): Boolean =
        id.isNotEmpty() &&
            id.length <= 1_500 &&
            !id.contains('/') &&
            id != "." &&
            id != ".." &&
            !id.startsWith("__") &&
            !id.endsWith("__")

    fun completedGameToMap(game: CompletedGameEntity): Map<String, Any?> = buildMap {
        put("sessionKey", game.sessionKey)
        game.puzzleId?.let { put("puzzleId", it) }
        put("difficulty", game.difficulty)
        game.level?.let { put("level", it) }
        game.dailyDate?.let { put("dailyDate", it) }
        put("isDaily", game.isDaily)
        put("durationMillis", game.durationMillis)
        put("mistakes", game.mistakes)
        put("hintsUsed", game.hintsUsed)
        put("completedAt", game.completedAt)
        put("wasPerfect", game.wasPerfect)
        put("score", game.score)
        game.originalGrid?.let { put("originalGrid", it) }
        game.completedGrid?.let { put("completedGrid", it) }
        put("manualEntryPoints", game.manualEntryPoints)
        put("rowBonusPoints", game.rowBonusPoints)
        put("columnBonusPoints", game.columnBonusPoints)
        put("boxBonusPoints", game.boxBonusPoints)
        put("puzzleCompletionBonus", game.puzzleCompletionBonus)
        put("difficultyMultiplier", game.difficultyMultiplier)
        put("finalScore", game.finalScore)
        put("schemaVersion", SCHEMA_VERSION)
    }

    fun completedGameFromMap(map: Map<String, *>): CompletedGameEntity? {
        val sessionKey = map.string("sessionKey") ?: return null
        return CompletedGameEntity(
            id = 0,
            sessionKey = sessionKey,
            puzzleId = map.longOrNull("puzzleId"),
            difficulty = map.string("difficulty") ?: return null,
            level = map.intOrNull("level"),
            dailyDate = map.string("dailyDate"),
            isDaily = map.bool("isDaily"),
            durationMillis = map.long("durationMillis"),
            mistakes = map.int("mistakes"),
            hintsUsed = map.int("hintsUsed"),
            completedAt = map.long("completedAt"),
            wasPerfect = map.bool("wasPerfect"),
            score = map.int("score"),
            originalGrid = map.string("originalGrid"),
            completedGrid = map.string("completedGrid"),
            manualEntryPoints = map.int("manualEntryPoints"),
            rowBonusPoints = map.int("rowBonusPoints"),
            columnBonusPoints = map.int("columnBonusPoints"),
            boxBonusPoints = map.int("boxBonusPoints"),
            puzzleCompletionBonus = map.int("puzzleCompletionBonus"),
            difficultyMultiplier = map.double("difficultyMultiplier", 1.0),
            finalScore = map.int("finalScore")
        )
    }

    fun sessionToMap(session: GameSessionEntity): Map<String, Any?> = buildMap {
        put("sessionKey", session.sessionKey)
        put("mode", session.mode)
        session.puzzleId?.let { put("puzzleId", it) }
        session.dailyDate?.let { put("dailyDate", it) }
        put("difficulty", session.difficulty)
        session.level?.let { put("level", it) }
        put("initialGrid", session.initialGrid)
        put("solution", session.solution)
        put("playerGrid", session.playerGrid)
        put("notes", session.notes)
        put("hintedCells", session.hintedCells)
        put("lockedCells", session.lockedCells)
        put("mistakes", session.mistakes)
        put("hintsUsed", session.hintsUsed)
        put("elapsedMillis", session.elapsedMillis)
        put("status", session.status)
        put("startedAt", session.startedAt)
        put("updatedAt", session.updatedAt)
        session.completedAt?.let { put("completedAt", it) }
        put("score", session.score)
        put("manualEntryPoints", session.manualEntryPoints)
        put("rowBonusPoints", session.rowBonusPoints)
        put("columnBonusPoints", session.columnBonusPoints)
        put("boxBonusPoints", session.boxBonusPoints)
        put("puzzleCompletionBonus", session.puzzleCompletionBonus)
        put("schemaVersion", SCHEMA_VERSION)
    }

    fun sessionFromMap(map: Map<String, *>): GameSessionEntity? {
        val sessionKey = map.string("sessionKey") ?: return null
        return GameSessionEntity(
            id = 0,
            sessionKey = sessionKey,
            mode = map.string("mode") ?: return null,
            puzzleId = map.longOrNull("puzzleId"),
            dailyDate = map.string("dailyDate"),
            difficulty = map.string("difficulty") ?: return null,
            level = map.intOrNull("level"),
            initialGrid = map.string("initialGrid") ?: return null,
            solution = map.string("solution") ?: return null,
            playerGrid = map.string("playerGrid") ?: return null,
            notes = map.string("notes") ?: "",
            hintedCells = map.string("hintedCells") ?: "",
            lockedCells = map.string("lockedCells") ?: "",
            mistakes = map.int("mistakes"),
            hintsUsed = map.int("hintsUsed"),
            elapsedMillis = map.long("elapsedMillis"),
            status = map.string("status") ?: return null,
            startedAt = map.long("startedAt"),
            updatedAt = map.long("updatedAt"),
            completedAt = map.longOrNull("completedAt"),
            score = map.int("score"),
            manualEntryPoints = map.int("manualEntryPoints"),
            rowBonusPoints = map.int("rowBonusPoints"),
            columnBonusPoints = map.int("columnBonusPoints"),
            boxBonusPoints = map.int("boxBonusPoints"),
            puzzleCompletionBonus = map.int("puzzleCompletionBonus")
        )
    }

    fun settingsToMap(settings: SyncableSettings): Map<String, Any?> = buildMap {
        put("schemaVersion", SCHEMA_VERSION)
        put("soundEnabled", settings.soundEnabled)
        put("hapticsEnabled", settings.hapticsEnabled)
        put("highlightMatchingNumbers", settings.highlightMatchingNumbers)
        put("highlightMistakes", settings.highlightMistakes)
        put("immediateConflictWarnings", settings.immediateConflictWarnings)
        put("autoRemoveConflictingNotes", settings.autoRemoveConflictingNotes)
        put("mistakeLimit", settings.mistakeLimit)
        put("themeMode", settings.themeMode)
        put("fieldUpdatedAt", settings.updatedAt)
    }

    fun settingsFromMap(map: Map<String, *>): SyncableSettings {
        val stamps = (map["fieldUpdatedAt"] as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (key, value) ->
                val name = key as? String ?: return@mapNotNull null
                val stamp = (value as? Number)?.toLong() ?: return@mapNotNull null
                name to stamp
            }
            ?.toMap()
            ?: emptyMap()
        return SyncableSettings(
            soundEnabled = map.bool("soundEnabled", true),
            hapticsEnabled = map.bool("hapticsEnabled", true),
            highlightMatchingNumbers = map.bool("highlightMatchingNumbers", true),
            highlightMistakes = map.bool("highlightMistakes", true),
            immediateConflictWarnings = map.bool("immediateConflictWarnings", true),
            autoRemoveConflictingNotes = map.bool("autoRemoveConflictingNotes", true),
            mistakeLimit = map.int("mistakeLimit", 3).coerceIn(0, 5),
            themeMode = map.string("themeMode") ?: "LIGHT",
            updatedAt = stamps
        )
    }

    fun profileToMap(profile: SyncableProfile): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "name" to profile.name,
        "avatarId" to profile.avatarId,
        "customized" to profile.customized,
        "updatedAt" to profile.updatedAt
    )

    fun profileFromMap(map: Map<String, *>): SyncableProfile = SyncableProfile(
        name = map.string("name") ?: com.paper.sudoku.domain.model.PlayerProfile.DEFAULT_NAME,
        avatarId = map.string("avatarId")
            ?: com.paper.sudoku.domain.model.PlayerProfile.DEFAULT_AVATAR_ID,
        customized = map.bool("customized"),
        updatedAt = map.long("updatedAt")
    )

    fun achievementsToMap(
        unlocked: Map<String, Long>,
        updatedAt: Long
    ): Map<String, Any?> = mapOf(
        "schemaVersion" to SCHEMA_VERSION,
        "unlocked" to unlocked,
        "updatedAt" to updatedAt
    )

    fun achievementsFromMap(map: Map<String, *>): Map<String, Long> =
        (map["unlocked"] as? Map<*, *>)
            ?.entries
            ?.mapNotNull { (key, value) ->
                val id = key as? String ?: return@mapNotNull null
                val time = (value as? Number)?.toLong() ?: return@mapNotNull null
                id to time
            }
            ?.toMap()
            ?: emptyMap()

    private fun Map<*, *>.string(key: String): String? =
        (this[key] as? String)?.takeIf { it.isNotEmpty() }

    private fun Map<*, *>.long(key: String, default: Long = 0L): Long =
        (this[key] as? Number)?.toLong() ?: default

    private fun Map<*, *>.longOrNull(key: String): Long? =
        (this[key] as? Number)?.toLong()

    private fun Map<*, *>.int(key: String, default: Int = 0): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<*, *>.intOrNull(key: String): Int? =
        (this[key] as? Number)?.toInt()

    private fun Map<*, *>.double(key: String, default: Double = 0.0): Double =
        (this[key] as? Number)?.toDouble() ?: default

    private fun Map<*, *>.bool(key: String, default: Boolean = false): Boolean =
        this[key] as? Boolean ?: default
}
