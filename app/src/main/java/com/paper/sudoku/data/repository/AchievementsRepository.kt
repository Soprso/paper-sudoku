package com.paper.sudoku.data.repository

import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.dao.CompletedGameDao
import com.paper.sudoku.domain.model.Achievements
import com.paper.sudoku.domain.model.BadgeTier
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.DifficultyAchievement

/**
 * Computes the per-difficulty badge tracks from the persistent completion
 * records.
 *
 * A badge is earned at 10, 20, 30, 40 and 50 *distinct* levels completed on a
 * difficulty. Counts come from `DISTINCT level`, so replaying a finished level
 * or solving the same level twice never awards extra progress, and daily
 * puzzles (which have no level) are excluded entirely.
 */
class AchievementsRepository(val database: AppDatabase) {

    private val completedDao: CompletedGameDao = database.completedGameDao()

    /** The five badge tiers, in the order they unlock. */
    private val tiers = listOf(
        BadgeTier(10, "Rookie"),
        BadgeTier(20, "Apprentice"),
        BadgeTier(30, "Solver"),
        BadgeTier(40, "Master"),
        BadgeTier(50, "Legend")
    )

    suspend fun achievements(): Achievements {
        val games = completedDao.getAll()
        val byDifficulty = games
            .filterNot { it.isDaily }
            .groupBy { Difficulty.fromStorage(it.difficulty) }

        val tracks = Difficulty.entries.map { difficulty ->
            val distinct = completedDao.distinctCompletedLevelCount(difficulty.name)
            val unlocked = tiers.filter { it.threshold <= distinct }
            val next = tiers.firstOrNull { it.threshold > distinct }
            // Progress within the current 10-step band: with the next tier at
            // `threshold`, the band starts at threshold - 10.
            val progress = when (next) {
                null -> 10
                else -> maxOf(0, distinct - (next.threshold - 10))
            }
            DifficultyAchievement(
                difficulty = difficulty,
                completedDistinctLevels = distinct,
                unlocked = unlocked,
                next = next,
                nextProgress = progress
            )
        }

        return Achievements(
            totalCompleted = games.size,
            dailyCompleted = completedDao.dailyCompletionCount(),
            levelCompleted = completedDao.levelCompletionCount(),
            latestDailyCompletedAt = completedDao.latestDailyCompletedAt(),
            tracks = tracks
        )
    }
}
