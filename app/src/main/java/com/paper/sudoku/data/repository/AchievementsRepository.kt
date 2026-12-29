package com.paper.sudoku.data.repository

import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.play.playProgress
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.achievements.AchievementEvaluator
import com.paper.sudoku.domain.achievements.AchievementSnapshot
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.achievements.RankProgress
import com.paper.sudoku.domain.championship.displayedLifetime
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
 * Rank and score milestones use the gameplay baseline plus the owner's separate
 * confirmed credit projection. Nothing here writes, recalculates
 * or awards score. Unlock IDs and pending notifications live in DataStore, which
 * keeps unlocking idempotent without a database migration.
 */
class AchievementsRepository(
    private val database: AppDatabase,
    private val statisticsRepository: StatisticsRepository,
    private val settingsRepository: SettingsRepository,
    private val partitionState: PartitionState = PartitionState.readyGuest(),
    private val credits: suspend (String, Boolean) -> Long = { _, _ -> 0L }
) {
    private val completedDao = database.completedGameDao()

    /** Serialises evaluation so concurrent completion/profile passes cannot
     * queue the same unlock notification twice. */
    private val evaluationMutex = Mutex()

    /**
     * Seeds badges earned before this feature existed without queueing a flood
     * of notifications. Called once at app start, before any new completion can
     * occur, so genuinely new badges still notify normally.
     */
    suspend fun initialize() {
        if (!settingsRepository.achievementSystemInitialized.first()) evaluate(notify = false)
    }

    suspend fun evaluate(today: LocalDate = LocalDate.now(), notify: Boolean = true,
                         expectedOwner: String? = null, refreshCredits: Boolean = expectedOwner != null,
                         scoreAdded: Int = 0): AchievementUiState =
        evaluationMutex.withLock {
            partitionState.awaitReady()
            val owner = partitionState.current
            check(expectedOwner == null || expectedOwner == owner)
            val gameplay = statisticsRepository.overview(today)
            val overview = gameplay.copy(totalScore = displayedLifetime(gameplay.totalScore.toLong(),
                credits(owner, refreshCredits)))
            val games = completedDao.getAllForOwner(owner)
            check(partitionState.current == owner)
            val snapshot = buildSnapshot(overview, games)

            val evaluated = AchievementEvaluator.evaluate(snapshot, settingsRepository.earnedFor(owner))
            val conditionUnlocked = evaluated
                .filter { it.conditionMet }
                .map { it.definition.id }
                .toSet()

            val (unlockedNow, pendingIds) = settingsRepository.recordAchievements(owner, conditionUnlocked, notify,
                RankProgress.from(overview.totalScore).rank.ordinal,
                RankProgress.from(overview.totalScore - scoreAdded).rank.ordinal,
                playProgress(evaluated, overview.totalScore, dailyCount(games)))
            check(partitionState.current == owner)
            val achievements = AchievementEvaluator.evaluate(snapshot, unlockedNow)

            AchievementUiState(
                rank = RankProgress.from(overview.totalScore),
                achievements = achievements,
                pendingNotifications = achievements.filter { it.definition.id in pendingIds }
            )
        }

    private fun dailyCount(games: List<CompletedGameEntity>) = games.asSequence().filter { it.isDaily }
        .mapNotNull { it.dailyDate }.mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.distinct().count()

    /** Read-only catch-up for an existing installation. Do not seed notifications or refresh Firebase. */
    internal suspend fun playHistory(owner: String) = evaluationMutex.withLock {
        check(partitionState.current == owner)
        val stats = statisticsRepository.overview()
        val score = displayedLifetime(stats.totalScore.toLong(), settingsRepository.lifetimeCredits(owner))
        val games = completedDao.getAllForOwner(owner)
        val earned = settingsRepository.earnedFor(owner)
        check(partitionState.current == owner)
        playProgress(AchievementEvaluator.evaluate(buildSnapshot(stats.copy(totalScore = score), games), earned),
            score, dailyCount(games))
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
            mini = overview.mini,
            hex = overview.hex,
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
                .filter { it.hintsUsed == 0 && !it.futureSight }
                .map { puzzleKey(it) }
                .toSet()
                .size,
            perfectPuzzles = games
                .filter { it.mistakes == 0 && it.hintsUsed == 0 && !it.futureSight }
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
