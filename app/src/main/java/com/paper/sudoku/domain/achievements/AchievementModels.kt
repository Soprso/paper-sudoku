package com.paper.sudoku.domain.achievements

import com.paper.sudoku.domain.model.Difficulty

/** The six player ranks, derived only from the existing combined lifetime score. */
enum class PlayerRank(
    val letter: String,
    val title: String,
    val minScore: Int
) {
    E("E", "Beginner", 0),
    D("D", "Apprentice", 10_000),
    C("C", "Solver", 50_000),
    B("B", "Expert", 150_000),
    A("A", "Master", 350_000),
    S("S", "Grandmaster", 1_000_000);

    companion object {
        fun forScore(score: Int): PlayerRank =
            entries.lastOrNull { score >= it.minScore } ?: E

        fun next(rank: PlayerRank): PlayerRank? = entries.getOrNull(rank.ordinal + 1)
    }
}

data class RankProgress(
    val rank: PlayerRank,
    val score: Int,
    val nextRank: PlayerRank?,
    val pointsToNext: Int,
    val progress: Float,
    val bandStart: Int,
    val bandEnd: Int
) {
    companion object {
        fun from(score: Int): RankProgress {
            val safeScore = score.coerceAtLeast(0)
            val rank = PlayerRank.forScore(safeScore)
            val next = PlayerRank.next(rank)
            val start = rank.minScore
            val end = next?.minScore ?: start
            val progress = if (next == null) {
                1f
            } else {
                ((safeScore - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
            }
            return RankProgress(
                rank = rank,
                score = safeScore,
                nextRank = next,
                pointsToNext = if (next == null) 0 else (next.minScore - safeScore).coerceAtLeast(0),
                progress = progress,
                bandStart = start,
                bandEnd = if (next == null) safeScore else end
            )
        }
    }
}

enum class AchievementCategory(val title: String, val subtitle: String) {
    SCORE("Score milestones", "Points earned across every solved page."),
    PUZZLES("Puzzle milestones", "Pages finished, one at a time."),
    STREAK("Daily streaks", "Consecutive days of Daily Sudoku."),
    SPEED("Speed solver", "Finish a page against the clock."),
    PRECISION("Precision", "Clean solves with no slips or hints."),
    MASTERY("Difficulty mastery", "Ten pages on each difficulty."),
    MINI("Mini Sudoku", "Milestones for your 6 × 6 puzzles."),
    HEX("16×16 Sudoku", "Milestones for your 4 × 4 box puzzles.")
}

enum class AchievementIcon {
    COIN,
    STAR,
    TROPHY,
    GRID,
    FLAME,
    STOPWATCH,
    LIGHTNING,
    SHIELD,
    CROWN
}

enum class AchievementMetric {
    LIFETIME_SCORE,
    DISTINCT_PUZZLES,
    STREAK,
    BEST_TIME,
    FLAWLESS,
    NO_HINTS,
    PERFECT,
    CONSISTENT_PERFECT,
    DIFFICULTY
}

/**
 * A stable definition. Progress and unlock state are supplied at evaluation
 * time so definitions stay immutable and easy to extend.
 */
data class AchievementDefinition(
    val id: String,
    val name: String,
    val description: String,
    val category: AchievementCategory,
    val requirement: String,
    val metric: AchievementMetric,
    val target: Int,
    val unit: String,
    val icon: AchievementIcon,
    val difficulty: Difficulty? = null,
    val thresholdMillis: Long? = null
)

data class AchievementProgress(
    val definition: AchievementDefinition,
    val current: Int,
    val bestValue: Int,
    val bestTimeMillis: Long?,
    val conditionMet: Boolean,
    val unlocked: Boolean
) {
    val fraction: Float
        get() = if (definition.target <= 0) {
            1f
        } else {
            (current.toFloat() / definition.target.toFloat()).coerceIn(0f, 1f)
        }
}

/** Authoritative, already-aggregated inputs for a pure evaluation pass. */
data class AchievementSnapshot(
    val lifetimeScore: Int = 0,
    val distinctPuzzles: Int = 0,
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val bestTimeMillis: Long? = null,
    val flawlessPuzzles: Int = 0,
    val noHintPuzzles: Int = 0,
    val perfectPuzzles: Int = 0,
    val difficultyCounts: Map<Difficulty, Int> = emptyMap(),
    val mini: com.paper.sudoku.domain.board.BoardStatistics = com.paper.sudoku.domain.board.BoardStatistics(),
    val hex: com.paper.sudoku.domain.board.BoardStatistics = com.paper.sudoku.domain.board.BoardStatistics()
)

data class AchievementUiState(
    val rank: RankProgress,
    val achievements: List<AchievementProgress>,
    val pendingNotifications: List<AchievementProgress>
)
