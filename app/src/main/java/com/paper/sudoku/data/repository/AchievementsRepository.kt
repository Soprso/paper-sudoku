package com.paper.sudoku.data.repository

import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.achievements.AchievementEvaluator
import com.paper.sudoku.domain.achievements.AchievementSnapshot
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.achievements.RankProgress
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.StatisticsOverview
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

/**
 * Evaluates player rank and achievement badges from the existing completion
 * records and statistics aggregate.
 *
 * Rank and score milestones read [StatisticsOverview.totalScore], the same
 * aggregate the Profile page already displays. Nothing here writes, recalculates
 * or awards score. Unlock IDs and pending notifications live in DataStore, which
 * keeps unlocking idempotent without a database migration.
 */
class AchievementsRepository(
    private val database: AppDatabase,
    private val statisticsRepository: StatisticsRepository,
    private val settingsRepository: SettingsRepository,
    private val partitionState: PartitionState = PartitionState.readyGuest()
) {
    private val completedDao = database.completedGameDao()

    private suspend fun completedForActiveOwner(): List<CompletedGameEntity> {
        partitionState.awaitReady()
        return completedDao.getAllForOwner(partitionState.current)
    }

    /** Serialises evaluation so concurrent completion/profile passes cannot
     * queue the same unlock notification twice. */
    private val evaluationMutex = Mutex()

    /**
     * Seeds badges earned before this feature existed without queueing a flood
     * of notifications. Called once at app start, before any new completion can
     * occur, so genuinely new badges still notify normally.
     */
    suspend fun initialize() {
        evaluationMutex.withLock {
            if (settingsRepository.achievementSystemInitialized.first()) return
            val overview = statisticsRepository.overview()
            val games = completedForActiveOwner()
            val snapshot = buildSnapshot(overview, games)
            val unlocked = AchievementEvaluator.evaluate(snapshot)
                .filter { it.conditionMet }
                .map { it.definition.id }
                .toSet()
            settingsRepository.mergeUnlockedAchievements(unlocked)
            settingsRepository.markAchievementSystemInitialized()
        }
    }

    suspend fun evaluate(today: LocalDate = LocalDate.now()): AchievementUiState =
        evaluationMutex.withLock {
            val overview = statisticsRepository.overview(today)
            val games = completedForActiveOwner()
            val snapshot = buildSnapshot(overview, games)

            val persisted = settingsRepository.unlockedAchievementIds.first()
            val initialized = settingsRepository.achievementSystemInitialized.first()

            val conditionUnlocked = AchievementEvaluator.evaluate(snapshot)
                .filter { it.conditionMet }
                .map { it.definition.id }
                .toSet()

            if (!initialized) {
                // Seed historical progress silently so a long-time player is not
                // flooded with notifications the first time they open Profile.
                settingsRepository.mergeUnlockedAchievements(conditionUnlocked)
                settingsRepository.markAchievementSystemInitialized()
            } else {
                val newlyUnlocked = conditionUnlocked - persisted
                if (newlyUnlocked.isNotEmpty()) {
                    settingsRepository.mergeUnlockedAchievements(newlyUnlocked)
                    settingsRepository.addPendingAchievementNotifications(newlyUnlocked)
                }
            }

            val unlockedNow = settingsRepository.unlockedAchievementIds.first()
            val pendingIds = settingsRepository.pendingAchievementNotifications.first()
            val achievements = AchievementEvaluator.evaluate(snapshot, unlockedNow)

            AchievementUiState(
                rank = RankProgress.from(overview.totalScore),
                achievements = achievements,
                pendingNotifications = achievements.filter { it.definition.id in pendingIds }
            )
        }

    /** Dismisses one unlock notification permanently. */
    suspend fun dismissNotification(achievementId: String) {
        settingsRepository.removePendingAchievementNotification(achievementId)
    }

    private fun buildSnapshot(
        overview: StatisticsOverview,
        games: List<CompletedGameEntity>
    ): AchievementSnapshot {
        val bestTime = games.asSequence()
            .map { it.durationMillis }
            .filter { it > 0L }
            .minOrNull()

        return AchievementSnapshot(
            lifetimeScore = overview.totalScore,
            distinctPuzzles = games.map { puzzleKey(it) }.toSet().size,
            currentStreak = overview.currentStreak,
            longestStreak = overview.longestStreak,
            bestTimeMillis = bestTime,
            flawlessPuzzles = games
                .filter { it.mistakes == 0 }
                .map { puzzleKey(it) }
                .toSet()
                .size,
            noHintPuzzles = games
                .filter { it.hintsUsed == 0 }
                .map { puzzleKey(it) }
                .toSet()
                .size,
            perfectPuzzles = games
                .filter { it.mistakes == 0 && it.hintsUsed == 0 }
                .map { puzzleKey(it) }
                .toSet()
                .size,
            difficultyCounts = Difficulty.entries.associateWith { difficulty ->
                games
                    .filter { it.difficulty == difficulty.name }
                    .map { puzzleKey(it) }
                    .toSet()
                    .size
            }
        )
    }

    /**
     * Stable identity per puzzle: daily by date, classic by source puzzle id,
     * then by difficulty + level, and finally the unique session key for any
     * legacy row without those fields. Replays share the original puzzle's key,
     * so they never inflate completion or precision counts.
     */
    private fun puzzleKey(game: CompletedGameEntity): String = when {
        game.isDaily && game.dailyDate != null -> "daily:${game.dailyDate}"
        game.puzzleId != null && game.puzzleId > 0 -> "puzzle:${game.puzzleId}"
        game.level != null -> "level:${game.difficulty}:${game.level}"
        else -> "session:${game.sessionKey}"
    }
}
