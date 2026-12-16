package com.paper.sudoku.data.repository

import androidx.room.withTransaction
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.domain.model.DifficultyStatistics
import com.paper.sudoku.domain.model.LevelProgress
import com.paper.sudoku.domain.model.ModeStatistics
import com.paper.sudoku.domain.model.ProfileStatistics
import com.paper.sudoku.domain.model.StatisticsOverview
import com.paper.sudoku.domain.model.ScoreAggregate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class StatisticsRepository(
    private val database: AppDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
    private val partitionState: PartitionState = PartitionState.readyGuest(),
    private val miniRepository: MiniRepository? = null,
    private val hexRepository: HexRepository? = null
) {
    private val completedDao = database.completedGameDao()
    private val sessionDao = database.gameSessionDao()
    private val dailyDao = database.dailyPuzzleDao()

    private suspend fun completedForActiveOwner(): List<CompletedGameEntity> {
        partitionState.awaitReady()
        return completedDao.getAllForOwner(partitionState.current)
    }

    suspend fun overview(today: LocalDate = LocalDate.now()): StatisticsOverview {
        partitionState.awaitReady()
        val owner = partitionState.current
        val games = completedDao.getAllForOwner(owner)
        val hex = hexRepository?.statistics(owner, today) ?: BoardStatistics(today = today)
        val mini = miniRepository?.statistics(owner, today) ?: BoardStatistics(today = today)
        val failed = sessionDao.countByStatusForOwner("FAILED", owner)
        val dailyDates = games.asSequence()
            .filter { it.isDaily }
            .mapNotNull { it.dailyDate }
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .distinct()
            .sorted()
            .toList()

        val totalCompleted = games.size
        val totalGames = totalCompleted + failed
        val bestTimes = games.groupBy { Difficulty.fromStorage(it.difficulty) }
            .mapValues { (_, list) -> list.minOf { it.durationMillis } }

        val counts = Difficulty.entries.associateWith { difficulty ->
            games.count { it.difficulty == difficulty.name }
        }
        val zone = ZoneId.systemDefault()
        val byDay = games.groupingBy {
            Instant.ofEpochMilli(it.completedAt).atZone(zone).toLocalDate()
        }.eachCount()
        val lastSevenDays = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            StatisticsOverview.DayCount(date, byDay[date] ?: 0)
        }

        return StatisticsOverview(
            totalCompleted = totalCompleted,
            totalGamesPlayed = totalGames,
            winRatePercent = if (totalGames == 0) 0 else (totalCompleted * 100) / totalGames,
            currentStreak = currentStreak(dailyDates, today),
            longestStreak = longestStreak(dailyDates),
            bestTimes = bestTimes,
            totalSolvingTimeMillis = games.sumOf { it.durationMillis },
            totalHintsUsed = games.sumOf { it.hintsUsed },
            totalScore = games.sumOf { it.score } + mini.points + hex.points,
            hex = hex,
            mini = mini,
            completionsByDifficulty = counts,
            lastSevenDays = lastSevenDays,
            highestSingleScore = games.maxOfOrNull { it.score } ?: 0,
            averageScore = if (games.isEmpty()) 0 else games.sumOf { it.score } / games.size,
            scoreByDifficulty = Difficulty.entries.associateWith { difficulty ->
                val matching = games.filter { it.difficulty == difficulty.name }
                ScoreAggregate(
                    score = matching.sumOf { it.score },
                    puzzles = matching.size,
                    averageScore = if (matching.isEmpty()) 0 else matching.sumOf { it.score } / matching.size,
                    highestScore = matching.maxOfOrNull { it.score } ?: 0,
                    mostRecentCompletedAt = matching.maxOfOrNull { it.completedAt } ?: 0L
                )
            },
            dailyScore = buildScoreAggregate(games.filter { it.isDaily }),
            normalScore = buildScoreAggregate(games.filterNot { it.isDaily })
        )
    }

    /**
     * Classic, Daily, Shop, Mini and 16×16 statistics for the Profile page.
     *
     * Reads the same [CompletedGameEntity] rows as [overview] and partitions
     * them by [CompletedGameEntity.isDaily] and the isolated `shop:` session
     * key. Mini contributes its independently recorded completions once, so
     * [ProfileStatistics.combinedLifetimeScore] matches
     * [StatisticsOverview.totalScore] exactly.
     */
    suspend fun profileStatistics(): ProfileStatistics {
        partitionState.awaitReady()
        val owner = partitionState.current
        val games = completedDao.getAllForOwner(owner)
        val shopGames = games.filter { GameRepository.isShopSession(it.sessionKey) }
        val dailyGames = games.filter { it.isDaily }
        val classicGames = games.filter {
            !it.isDaily && !GameRepository.isShopSession(it.sessionKey)
        }
        return ProfileStatistics(
            classic = buildModeStatistics(classicGames),
            daily = buildModeStatistics(dailyGames),
            shop = buildModeStatistics(shopGames),
            hex = hexRepository?.statistics(owner) ?: BoardStatistics(),
            mini = miniRepository?.statistics(owner) ?: BoardStatistics()
        )
    }

    suspend fun levelProgress(difficulty: Difficulty): LevelProgress {
        partitionState.awaitReady()
        val completed = completedDao.completedLevelsForOwner(
            difficulty.name,
            partitionState.current
        ).toSet()
        val current = (completed.maxOrNull() ?: 0) + 1
        val chapter = (current - 1) / 10 + 1
        val chapterStart = (chapter - 1) * 10 + 1
        val inChapter = completed.count { it in chapterStart until chapterStart + 10 }
        return LevelProgress(
            difficulty = difficulty,
            currentLevel = current,
            completedLevels = completed,
            chapter = chapter,
            chapterPercent = (inChapter * 100) / 10
        )
    }

    suspend fun currentStreak(today: LocalDate = LocalDate.now()): Int {
        val dates = completedForActiveOwner().asSequence()
            .filter { it.isDaily }
            .mapNotNull { it.dailyDate }
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .distinct()
            .sorted()
            .toList()
        return currentStreak(dates, today)
    }

    suspend fun bestTime(difficulty: Difficulty): Long? {
        val games = completedForActiveOwner().filter { it.difficulty == difficulty.name }
        return games.minOfOrNull { it.durationMillis }
    }

    suspend fun recentCompletions(): List<CompletedGameEntity> = completedForActiveOwner()

    suspend fun clearStatistics() {
        partitionState.awaitReady()
        val owner = partitionState.current
        database.withTransaction {
            completedDao.deleteAllForOwner(owner)
            sessionDao.deleteFinishedSessionsForOwner(owner)
            dailyDao.clearCompletionFlagsForOwner(owner)
        }
        miniRepository?.clearFinished(owner)
        hexRepository?.clearFinished(owner)
    }

    suspend fun completedDailyDates(): Set<LocalDate> =
        completedForActiveOwner().asSequence()
            .filter { it.isDaily }
            .mapNotNull { it.dailyDate }
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .toSet()

    private fun currentStreak(dates: List<LocalDate>, today: LocalDate): Int {
        if (dates.isEmpty()) return 0
        val distinct = dates.distinct().sortedDescending()
        val latest = distinct.first()
        if (latest.isBefore(today.minusDays(1))) return 0
        var expected = latest
        var streak = 0
        for (date in distinct) {
            if (date == expected) {
                streak++
                expected = expected.minusDays(1)
            } else if (date.isBefore(expected)) {
                break
            }
        }
        return streak
    }

    private fun longestStreak(dates: List<LocalDate>): Int {
        if (dates.isEmpty()) return 0
        val sorted = dates.distinct().sorted()
        var best = 1
        var run = 1
        for (index in 1 until sorted.size) {
            run = if (sorted[index] == sorted[index - 1].plusDays(1)) run + 1 else 1
            if (run > best) best = run
        }
        return best
    }

    private fun buildModeStatistics(games: List<CompletedGameEntity>): ModeStatistics {
        if (games.isEmpty()) {
            return ModeStatistics(
                scoreByDifficulty = Difficulty.entries.associateWith { ScoreAggregate() },
                difficultyStats = Difficulty.entries.associateWith { DifficultyStatistics() }
            )
        }
        val timed = games.mapNotNull { game -> game.durationMillis.takeIf { it > 0L } }
        return ModeStatistics(
            totalPuzzles = games.size,
            lifetimeScore = games.sumOf { it.score },
            highestScore = games.maxOfOrNull { it.score } ?: 0,
            averageScore = games.sumOf { it.score } / games.size,
            perfectWins = games.count { it.wasPerfect },
            bestTimeMillis = timed.minOrNull(),
            scoreByDifficulty = Difficulty.entries.associateWith { difficulty ->
                val matching = games.filter { it.difficulty == difficulty.name }
                ScoreAggregate(
                    score = matching.sumOf { it.score },
                    puzzles = matching.size,
                    averageScore = if (matching.isEmpty()) 0 else matching.sumOf { it.score } / matching.size,
                    highestScore = matching.maxOfOrNull { it.score } ?: 0,
                    mostRecentCompletedAt = matching.maxOfOrNull { it.completedAt } ?: 0L
                )
            },
            difficultyStats = Difficulty.entries.associateWith { difficulty ->
                val matching = games.filter { it.difficulty == difficulty.name }
                val matchingTimed = matching.mapNotNull { game ->
                    game.durationMillis.takeIf { it > 0L }
                }
                DifficultyStatistics(
                    puzzles = matching.size,
                    totalScore = matching.sumOf { it.score },
                    averageScore = if (matching.isEmpty()) 0 else matching.sumOf { it.score } / matching.size,
                    highestScore = matching.maxOfOrNull { it.score } ?: 0,
                    bestTimeMillis = matchingTimed.minOrNull(),
                    perfectWins = matching.count { it.wasPerfect }
                )
            }
        )
    }

    private fun buildScoreAggregate(games: List<CompletedGameEntity>): ScoreAggregate {
        if (games.isEmpty()) return ScoreAggregate()
        return ScoreAggregate(
            score = games.sumOf { it.score },
            puzzles = games.size,
            averageScore = games.sumOf { it.score } / games.size,
            highestScore = games.maxOf { it.score },
            mostRecentCompletedAt = games.maxOf { it.completedAt }
        )
    }
}
