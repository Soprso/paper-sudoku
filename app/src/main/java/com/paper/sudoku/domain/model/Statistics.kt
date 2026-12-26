package com.paper.sudoku.domain.model

import java.time.LocalDate

data class LevelProgress(
    val difficulty: Difficulty,
    val currentLevel: Int,
    val completedLevels: Set<Int>,
    val chapter: Int,
    val chapterPercent: Int
) {
    val highestUnlockedLevel: Int get() = maxOf(1, currentLevel)
}

data class DailyInfo(
    val date: LocalDate,
    val puzzle: SudokuPuzzle,
    val completed: Boolean,
    val completedAt: Long?,
    val elapsedMillis: Long,
    val hasSession: Boolean,
    val sessionInProgress: Boolean
)

data class ContinueInfo(
    val sessionKey: String,
    val difficulty: Difficulty,
    val level: Int?,
    val mode: GameMode,
    val elapsedMillis: Long,
    val filledCells: Int,
    val lastPlayedAt: Long = 0L
)

data class StatisticsOverview(
    val totalCompleted: Int = 0,
    val totalGamesPlayed: Int = 0,
    val winRatePercent: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val bestTimes: Map<Difficulty, Long> = emptyMap(),
    val totalSolvingTimeMillis: Long = 0L,
    val totalHintsUsed: Int = 0,
    val totalScore: Int = 0,
    val completionsByDifficulty: Map<Difficulty, Int> = emptyMap(),
    val lastSevenDays: List<DayCount> = emptyList(),
    val highestSingleScore: Int = 0,
    val averageScore: Int = 0,
    val scoreByDifficulty: Map<Difficulty, ScoreAggregate> = emptyMap(),
    val dailyScore: ScoreAggregate = ScoreAggregate(),
    val normalScore: ScoreAggregate = ScoreAggregate(),
    val mini: com.paper.sudoku.domain.board.BoardStatistics = com.paper.sudoku.domain.board.BoardStatistics(),
    val hex: com.paper.sudoku.domain.board.BoardStatistics = com.paper.sudoku.domain.board.BoardStatistics()
) {
    data class DayCount(val date: LocalDate, val count: Int)
}

data class ScoreAggregate(
    val score: Int = 0,
    val puzzles: Int = 0,
    val averageScore: Int = 0,
    val highestScore: Int = 0,
    val mostRecentCompletedAt: Long = 0L
)

data class CompletionResult(
    val completedAt: Long,
    val durationMillis: Long,
    val isPersonalBest: Boolean,
    val previousBestMillis: Long?,
    val recordedScore: Int? = null
)
