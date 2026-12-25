package com.paper.sudoku.data.cloud

import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.PlayerProfile

/**
 * Deterministic merge rules for the optional cloud backup.
 *
 * These functions are pure: no Android, Firebase or clock access. That keeps the
 * conflict-resolution policy independently testable and guarantees the merge
 * cannot re-award a completion or achievement.
 */
object CloudMerge {

    /** Session rows that participate in backup: live games and failed runs. */
    fun isBackupSession(session: GameSessionEntity): Boolean =
        session.status == GameStatus.IN_PROGRESS.name ||
            session.status == GameStatus.FAILED.name

    /**
     * Merges one completion identity (`sessionKey`).
     *
     * The same level or daily puzzle can legitimately be solved on two devices
     * while offline. There must still be exactly one completion row, otherwise
     * lifetime score, level progress and achievement counts would double. The
     * merged row keeps the best score and best time seen on either device, the
     * earliest completion time, and the lowest mistake/hint counts. Achievements
     * are derived from this single row, so none of these choices can award a
     * one-time reward twice.
     */
    fun mergeCompleted(
        local: CompletedGameEntity?,
        remote: CompletedGameEntity
    ): CompletedGameEntity {
        if (local == null) return remote.copy(id = 0)

        // Keep one row's score breakdown intact (base score and multiplier-adjusted
        // final score must always belong together). The higher final score wins;
        // on a tie the higher base score does. Mixing the two fields across rows
        // would inflate lifetime points, so they are never combined separately.
        val bestScoring = when {
            local.finalScore > remote.finalScore -> local
            remote.finalScore > local.finalScore -> remote
            local.score >= remote.score -> local
            else -> remote
        }
        val earliestCompletedAt = minOf(local.completedAt, remote.completedAt)
        val bestDuration = listOf(local.durationMillis, remote.durationMillis)
            .filter { it > 0L }
            .minOrNull()
            ?: 0L
        val mistakes = minOf(local.mistakes, remote.mistakes)
        val hints = minOf(local.hintsUsed, remote.hintsUsed)

        return bestScoring.copy(
            id = local.id,
            durationMillis = bestDuration,
            mistakes = mistakes,
            hintsUsed = hints,
            completedAt = earliestCompletedAt,
            futureSight = local.futureSight || remote.futureSight,
            wasPerfect = mistakes == 0 && hints == 0 && !local.futureSight && !remote.futureSight,
            originalGrid = bestScoring.originalGrid ?: local.originalGrid ?: remote.originalGrid,
            completedGrid = bestScoring.completedGrid ?: local.completedGrid ?: remote.completedGrid
        )
    }

    /** Union of completion identities, with [mergeCompleted] applied per key. */
    fun mergeCompletedGames(
        local: List<CompletedGameEntity>,
        remote: List<CompletedGameEntity>
    ): List<CompletedGameEntity> {
        val merged = LinkedHashMap<String, CompletedGameEntity>()
        local.forEach { merged[it.sessionKey] = it }
        remote.forEach { incoming ->
            merged[incoming.sessionKey] = mergeCompleted(merged[incoming.sessionKey], incoming)
        }
        return merged.values.toList()
    }

    /** Neither side may overwrite a divergent edit with the same protected revision. */
    internal fun conflictingNotes(a: GameSessionEntity, b: GameSessionEntity): Boolean {
        val revision = GameRepository.noteGeneration(a.notes)
        return revision > 0 && a.startedAt == b.startedAt && a.initialGrid == b.initialGrid &&
            revision == GameRepository.noteGeneration(b.notes) && a.notes != b.notes
    }

    /** Completed games are terminal. Within an attempt, compare protected
     * note revisions before falling back to the last save timestamp. */
    fun mergeSessions(
        local: List<GameSessionEntity>,
        remote: List<GameSessionEntity>,
        completedSessionKeys: Set<String>
    ): List<GameSessionEntity> {
        val merged = LinkedHashMap<String, GameSessionEntity>()
        local.asSequence()
            .filter { isBackupSession(it) && it.sessionKey !in completedSessionKeys }
            .forEach { merged[it.sessionKey] = it }
        remote.asSequence()
            .filter { isBackupSession(it) && it.sessionKey !in completedSessionKeys }
            .forEach { incoming ->
                val existing = merged[incoming.sessionKey]
                if (existing != null && conflictingNotes(existing, incoming)) return@forEach
                val sameBoard = existing != null && existing.startedAt == incoming.startedAt &&
                    existing.initialGrid == incoming.initialGrid
                val generation = if (sameBoard) GameRepository.noteGeneration(incoming.notes)
                    .compareTo(GameRepository.noteGeneration(existing!!.notes)) else 0
                if (existing == null || generation > 0 || (generation == 0 && incoming.updatedAt >= existing.updatedAt)) {
                    // Ad credits are device-local, not part of the Firestore document.
                    // Restoring our own backup must not replenish this attempt.
                    val sameAttempt = existing?.takeIf {
                        it.ownerUid == incoming.ownerUid && it.startedAt == incoming.startedAt &&
                            it.initialGrid == incoming.initialGrid
                    }
                    merged[incoming.sessionKey] = incoming.copy(
                        id = 0,
                        fastPencilUses = sameAttempt?.fastPencilUses ?: 0,
                        fastPencilBonus = sameAttempt?.fastPencilBonus ?: false
                    )
                }
            }
        return merged.values.toList()
    }

    /**
     * Rebuilds the `COMPLETED` session row for a puzzle that was completed on
     * another device.
     *
     * Completed sessions are deliberately not uploaded (the completion row is
     * the canonical record), but a device that restores history still needs a
     * completed session for today's daily card and for "review puzzle". A row
     * is only produced when the solved 81-cell grid is known, so it can never
     * be mistaken for an unfinished attempt.
     */
    fun completedSessionFromGame(game: CompletedGameEntity): GameSessionEntity? {
        val completedGrid = game.completedGrid
            ?.takeIf { it.length == GRID_CELLS }
            ?: return null
        val initialGrid = game.originalGrid
            ?.takeIf { it.length == GRID_CELLS }
            ?: completedGrid
        val elapsed = game.durationMillis.coerceAtLeast(0L)
        return GameSessionEntity(
            id = 0,
            sessionKey = game.sessionKey,
            mode = if (game.isDaily) GameMode.DAILY.name else GameMode.LEVEL.name,
            puzzleId = game.puzzleId,
            dailyDate = game.dailyDate,
            difficulty = game.difficulty,
            level = game.level,
            initialGrid = initialGrid,
            solution = completedGrid,
            playerGrid = completedGrid,
            notes = "",
            hintedCells = "",
            lockedCells = "",
            mistakes = game.mistakes,
            hintsUsed = game.hintsUsed,
            elapsedMillis = elapsed,
            status = GameStatus.COMPLETED.name,
            startedAt = (game.completedAt - elapsed).coerceAtLeast(0L),
            updatedAt = game.completedAt,
            completedAt = game.completedAt,
            score = game.score,
            manualEntryPoints = game.manualEntryPoints,
            rowBonusPoints = game.rowBonusPoints,
            columnBonusPoints = game.columnBonusPoints,
            boxBonusPoints = game.boxBonusPoints,
            puzzleCompletionBonus = game.puzzleCompletionBonus
        )
    }

    /** Achievements are a union; the earliest known unlock time is kept. */
    fun mergeAchievementTimestamps(
        local: Map<String, Long>,
        remote: Map<String, Long>
    ): Map<String, Long> {
        val merged = local.toMutableMap()
        remote.forEach { (id, time) ->
            val existing = merged[id]
            if (existing == null || (time > 0L && time < existing)) {
                merged[id] = time
            }
        }
        return merged
    }

    /**
     * Per-field settings merge.
     *
     * A field changed locally after the cloud copy wins; a field changed on
     * another device wins only when its stamp is newer. When both stamps are
     * zero (a legacy/fresh install) and the cloud document exists, the cloud
     * value is preferred so a reinstall restores the user's preferences.
     */
    fun mergeSettings(
        local: SyncableSettings,
        remote: SyncableSettings,
        remoteExists: Boolean
    ): SyncableSettings {
        if (!remoteExists) return local
        fun field(name: String): Boolean {
            val localStamp = local.updatedAt[name] ?: 0L
            val remoteStamp = remote.updatedAt[name] ?: 0L
            return when {
                remoteStamp > localStamp -> true
                remoteStamp < localStamp -> false
                remoteStamp == 0L -> true
                else -> false
            }
        }

        val useRemoteSound = field(SyncableSettings.FIELD_SOUND)
        val useRemoteHaptics = field(SyncableSettings.FIELD_HAPTICS)
        val useRemoteMatching = field(SyncableSettings.FIELD_HIGHLIGHT_MATCHING)
        val useRemoteMistakes = field(SyncableSettings.FIELD_HIGHLIGHT_MISTAKES)
        val useRemoteWarnings = field(SyncableSettings.FIELD_CONFLICT_WARNINGS)
        val useRemoteNotes = field(SyncableSettings.FIELD_AUTO_REMOVE_NOTES)
        val useRemoteMistakeLimit = field(SyncableSettings.FIELD_MISTAKE_LIMIT)
        val useRemoteTheme = field(SyncableSettings.FIELD_THEME)

        val stamps = SyncableSettings.ALL_FIELDS.associateWith { name ->
            maxOf(local.updatedAt[name] ?: 0L, remote.updatedAt[name] ?: 0L)
        }
        return SyncableSettings(
            soundEnabled = if (useRemoteSound) remote.soundEnabled else local.soundEnabled,
            hapticsEnabled = if (useRemoteHaptics) remote.hapticsEnabled else local.hapticsEnabled,
            highlightMatchingNumbers = if (useRemoteMatching) {
                remote.highlightMatchingNumbers
            } else {
                local.highlightMatchingNumbers
            },
            highlightMistakes = if (useRemoteMistakes) {
                remote.highlightMistakes
            } else {
                local.highlightMistakes
            },
            immediateConflictWarnings = if (useRemoteWarnings) {
                remote.immediateConflictWarnings
            } else {
                local.immediateConflictWarnings
            },
            autoRemoveConflictingNotes = if (useRemoteNotes) {
                remote.autoRemoveConflictingNotes
            } else {
                local.autoRemoveConflictingNotes
            },
            mistakeLimit = (if (useRemoteMistakeLimit) remote.mistakeLimit else local.mistakeLimit)
                .coerceIn(0, 5),
            themeMode = if (useRemoteTheme) remote.themeMode else local.themeMode,
            updatedAt = stamps
        )
    }

    /**
     * Chooses which profile survives.
     *
     * A manually customized local identity is preserved unless a customized
     * cloud copy is newer. A fresh local profile adopts the cloud identity. When
     * neither side was customized, the newest copy wins: this is what lets a
     * name just populated from Google survive an older cloud copy that still
     * holds the default name, without ever overwriting an explicit choice.
     *
     * Google's display name is only adopted by
     * [com.paper.sudoku.data.preferences.SettingsRepository.applyGoogleIdentity],
     * so signing in again can never reset later customization.
     */
    fun resolveProfile(
        local: SyncableProfile,
        remote: SyncableProfile,
        remoteExists: Boolean
    ): ProfileResolution {
        if (!remoteExists) return ProfileResolution.UPLOAD_LOCAL
        if (local == remote) return ProfileResolution.IN_SYNC
        if (local.customized) {
            return if (remote.customized && remote.updatedAt > local.updatedAt) {
                ProfileResolution.APPLY_CLOUD
            } else {
                ProfileResolution.UPLOAD_LOCAL
            }
        }
        // An explicit cloud customization outranks a fresh or Google-derived
        // local profile, so a name chosen on another device is restored.
        if (remote.customized) return ProfileResolution.APPLY_CLOUD

        val localHasIdentity = local.updatedAt > 0L ||
            local.name != PlayerProfile.DEFAULT_NAME ||
            local.avatarId != PlayerProfile.DEFAULT_AVATAR_ID
        val cloudHasIdentity = remote.updatedAt > 0L ||
            remote.name != PlayerProfile.DEFAULT_NAME ||
            remote.avatarId != PlayerProfile.DEFAULT_AVATAR_ID
        return when {
            // The local profile was just populated from the Google account and is
            // newer than the old cloud default; uploading it keeps the header
            // and the account name consistent.
            localHasIdentity && remote.updatedAt < local.updatedAt ->
                ProfileResolution.UPLOAD_LOCAL
            cloudHasIdentity -> ProfileResolution.APPLY_CLOUD
            localHasIdentity -> ProfileResolution.UPLOAD_LOCAL
            else -> ProfileResolution.IN_SYNC
        }
    }

    /** Guard used by tests and the writer: purchase data must never be present. */
    fun isPurchaseRelatedKey(key: String): Boolean {
        val normalized = key.lowercase()
        return forbiddenTokens.any { normalized.contains(it) }
    }

    fun containsPurchaseData(map: Map<String, Any?>): Boolean =
        map.keys.any(::isPurchaseRelatedKey) ||
            map.values.filterIsInstance<Map<*, *>>().any { nested ->
                nested.entries.any { (key, _) ->
                    key is String && isPurchaseRelatedKey(key)
                }
            }

    private val forbiddenTokens = listOf(
        "purchase",
        "billing",
        "entitlement",
        "premium",
        "token",
        "sku",
        "order"
    )

    private const val GRID_CELLS = 81
}

internal fun verifySessionSnapshot(expected: Map<String, GameSessionEntity>, actual: List<GameSessionEntity>) {
    if (expected != actual.associateBy { it.sessionKey }) {
        throw java.io.InterruptedIOException("Local session changed during merge")
    }
}
