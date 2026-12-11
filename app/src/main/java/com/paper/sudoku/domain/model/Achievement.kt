package com.paper.sudoku.domain.model

/**
 * A badge tier for a single difficulty track.
 *
 * Badges are awarded every 10 distinct levels completed on a difficulty. Daily
 * completions are intentionally excluded from these counts, and replaying an
 * already-finished level does not add to the total (we count DISTINCT levels,
 * not rows), so a track never double-counts.
 */
data class BadgeTier(
    val threshold: Int,
    val name: String
)

/**
 * The badge track for one [Difficulty]: how many distinct levels are complete,
 * which tiers are unlocked, and where the next badge sits.
 */
data class DifficultyAchievement(
    val difficulty: Difficulty,
    val completedDistinctLevels: Int,
    val unlocked: List<BadgeTier>,
    val next: BadgeTier?,
    val nextProgress: Int
) {
    /** How many more distinct levels to complete before the next badge (0 if none). */
    val remainingForNext: Int get() = next?.let { maxOf(0, it.threshold - completedDistinctLevels) } ?: 0
}

/**
 * The full achievements view shown on the Solved screen.
 *
 * Dailies are reported separately so they can never inflate the per-difficulty
 * badge tracks.
 */
data class Achievements(
    val totalCompleted: Int,
    val dailyCompleted: Int,
    val levelCompleted: Int,
    val latestDailyCompletedAt: Long?,
    val tracks: List<DifficultyAchievement>
)
