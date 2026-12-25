package com.paper.sudoku.domain.board

import com.paper.sudoku.domain.model.Difficulty
import java.time.LocalDate

/** One played puzzle, even after resuming or restarting. Dates are recorded
 * in the player's local calendar at completion, not the restoring device's zone. */
data class BoardResult(
    val difficulty: Difficulty,
    val elapsed: Long,
    val previousMillis: Long,
    val completedDay: LocalDate?,
    val score: Int,
    val mistakes: Int,
    val hints: Int,
    val futureSight: Boolean = false
)

data class BoardStatistics(
    val results: List<BoardResult> = emptyList(),
    val legacyCompleted: Int = 0,
    val legacyPoints: Int = 0,
    val legacyBest: Long? = null,
    val today: LocalDate = LocalDate.now()
) {
    private val wins = results.filter { it.completedDay != null }
    val completed = wins.size + legacyCompleted
    val played = results.size + legacyCompleted
    val points = legacyPoints + wins.sumOf { it.score }
    val timePlayed = results.sumOf { it.elapsed + it.previousMillis }
    private val times = wins.map { it.elapsed }.filter { it > 0 }
    val best = listOfNotNull(legacyBest, times.minOrNull()).minOrNull()
    val average = if (times.isEmpty()) null else times.sum() / times.size
    val playedByDifficulty = results.groupingBy { it.difficulty }.eachCount()
    val completedByDifficulty = wins.groupingBy { it.difficulty }.eachCount()
    val pointsByDifficulty = wins.groupBy { it.difficulty }.mapValues { (_, results) ->
        results.sumOf { it.score }
    }
    val flawless = wins.count { it.mistakes == 0 }
    val noHints = wins.count { it.hints == 0 && !it.futureSight }
    val perfectRun: Int
    val currentStreak: Int
    val longestStreak: Int

    init {
        var run = 0
        var bestRun = 0
        for (win in wins) {
            run = if (win.mistakes == 0 && win.previousMillis == 0L) run + 1 else 0
            bestRun = maxOf(bestRun, run)
        }
        perfectRun = bestRun
        var previous: LocalDate? = null
        var days = 0
        var longest = 0
        for (date in wins.mapNotNull { it.completedDay }.distinct().sorted()) {
            days = if (previous?.plusDays(1) == date) days + 1 else 1
            longest = maxOf(longest, days)
            previous = date
        }
        currentStreak = if (previous == today || previous == today.minusDays(1)) days else 0
        longestStreak = longest
    }
}
