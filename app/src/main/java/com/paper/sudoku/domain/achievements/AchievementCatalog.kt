package com.paper.sudoku.domain.achievements

import com.paper.sudoku.domain.model.Difficulty

/**
 * The initial achievement catalogue.
 *
 * Every entry is derived from data already persisted in `completed_games` or
 * from the existing statistics aggregate. No new score source is introduced.
 */
object AchievementCatalog {

    val all: List<AchievementDefinition> = listOf(
        // A. Score milestones (combined lifetime score, the existing total).
        def(
            id = "score_1000",
            name = "First Steps",
            description = "The first thousand points are the hardest.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 1,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 1_000,
            unit = "points",
            icon = AchievementIcon.COIN
        ),
        def(
            id = "score_10000",
            name = "Getting Serious",
            description = "A quiet habit is taking shape.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 10,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 10_000,
            unit = "points",
            icon = AchievementIcon.COIN
        ),
        def(
            id = "score_50000",
            name = "Rising Solver",
            description = "Your notebook is filling with wins.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 50,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 50_000,
            unit = "points",
            icon = AchievementIcon.STAR
        ),
        def(
            id = "score_100000",
            name = "Score Hunter",
            description = "Six figures of calm persistence.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 100,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 100_000,
            unit = "points",
            icon = AchievementIcon.STAR
        ),
        def(
            id = "score_250000",
            name = "High Achiever",
            description = "A quarter of a million points on paper.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 250,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 250_000,
            unit = "points",
            icon = AchievementIcon.STAR
        ),
        def(
            id = "score_500000",
            name = "Halfway to Legend",
            description = "Half a million points, one page at a time.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 500,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 500_000,
            unit = "points",
            icon = AchievementIcon.TROPHY
        ),
        def(
            id = "score_1000000",
            name = "Millionaire",
            description = "A seven-figure score, written by hand.",
            category = AchievementCategory.SCORE,
            requirement = "Earn 1,000,000 lifetime points",
            metric = AchievementMetric.LIFETIME_SCORE,
            target = 1_000_000,
            unit = "points",
            icon = AchievementIcon.TROPHY
        ),

        // B. Puzzle completion milestones (distinct puzzles, no replay double-counting).
        def(
            id = "puzzles_1",
            name = "First Victory",
            description = "Every notebook starts with a single page.",
            category = AchievementCategory.PUZZLES,
            requirement = "Complete 1 puzzle",
            metric = AchievementMetric.DISTINCT_PUZZLES,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.GRID
        ),
        def(
            id = "puzzles_10",
            name = "Getting Started",
            description = "Ten pages behind you.",
            category = AchievementCategory.PUZZLES,
            requirement = "Complete 10 puzzles",
            metric = AchievementMetric.DISTINCT_PUZZLES,
            target = 10,
            unit = "puzzles",
            icon = AchievementIcon.GRID
        ),
        def(
            id = "puzzles_50",
            name = "Dedicated Solver",
            description = "Fifty finished pages.",
            category = AchievementCategory.PUZZLES,
            requirement = "Complete 50 puzzles",
            metric = AchievementMetric.DISTINCT_PUZZLES,
            target = 50,
            unit = "puzzles",
            icon = AchievementIcon.GRID
        ),
        def(
            id = "puzzles_100",
            name = "Sudoku Enthusiast",
            description = "A hundred pages of quiet focus.",
            category = AchievementCategory.PUZZLES,
            requirement = "Complete 100 puzzles",
            metric = AchievementMetric.DISTINCT_PUZZLES,
            target = 100,
            unit = "puzzles",
            icon = AchievementIcon.GRID
        ),
        def(
            id = "puzzles_250",
            name = "Puzzle Veteran",
            description = "Two hundred and fifty pages solved.",
            category = AchievementCategory.PUZZLES,
            requirement = "Complete 250 puzzles",
            metric = AchievementMetric.DISTINCT_PUZZLES,
            target = 250,
            unit = "puzzles",
            icon = AchievementIcon.GRID
        ),
        def(
            id = "puzzles_500",
            name = "Sudoku Legend",
            description = "Five hundred pages, a true legend.",
            category = AchievementCategory.PUZZLES,
            requirement = "Complete 500 puzzles",
            metric = AchievementMetric.DISTINCT_PUZZLES,
            target = 500,
            unit = "puzzles",
            icon = AchievementIcon.GRID
        ),

        // C. Consecutive-day streaks (existing streak calculation).
        def(
            id = "streak_3",
            name = "Three-Day Spark",
            description = "A spark becomes a routine.",
            category = AchievementCategory.STREAK,
            requirement = "Reach a 3-day daily streak",
            metric = AchievementMetric.STREAK,
            target = 3,
            unit = "days",
            icon = AchievementIcon.FLAME
        ),
        def(
            id = "streak_7",
            name = "Week Warrior",
            description = "Seven days in a row.",
            category = AchievementCategory.STREAK,
            requirement = "Reach a 7-day daily streak",
            metric = AchievementMetric.STREAK,
            target = 7,
            unit = "days",
            icon = AchievementIcon.FLAME
        ),
        def(
            id = "streak_14",
            name = "Two-Week Habit",
            description = "Two full weeks of daily play.",
            category = AchievementCategory.STREAK,
            requirement = "Reach a 14-day daily streak",
            metric = AchievementMetric.STREAK,
            target = 14,
            unit = "days",
            icon = AchievementIcon.FLAME
        ),
        def(
            id = "streak_30",
            name = "Monthly Dedication",
            description = "A month of showing up.",
            category = AchievementCategory.STREAK,
            requirement = "Reach a 30-day daily streak",
            metric = AchievementMetric.STREAK,
            target = 30,
            unit = "days",
            icon = AchievementIcon.FLAME
        ),
        def(
            id = "streak_60",
            name = "Unstoppable",
            description = "Sixty days and counting.",
            category = AchievementCategory.STREAK,
            requirement = "Reach a 60-day daily streak",
            metric = AchievementMetric.STREAK,
            target = 60,
            unit = "days",
            icon = AchievementIcon.FLAME
        ),
        def(
            id = "streak_100",
            name = "Century Streak",
            description = "One hundred consecutive days.",
            category = AchievementCategory.STREAK,
            requirement = "Reach a 100-day daily streak",
            metric = AchievementMetric.STREAK,
            target = 100,
            unit = "days",
            icon = AchievementIcon.FLAME
        ),

        // D. Speed solver (stored pause-aware completion durations).
        def(
            id = "speed_10",
            name = "Quick Thinker",
            description = "A page in ten minutes or less.",
            category = AchievementCategory.SPEED,
            requirement = "Finish a puzzle in 10:00 or less",
            metric = AchievementMetric.BEST_TIME,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.STOPWATCH,
            thresholdMillis = 10 * 60 * 1000L
        ),
        def(
            id = "speed_5",
            name = "Speed Solver",
            description = "Five minutes of clear thinking.",
            category = AchievementCategory.SPEED,
            requirement = "Finish a puzzle in 5:00 or less",
            metric = AchievementMetric.BEST_TIME,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.LIGHTNING,
            thresholdMillis = 5 * 60 * 1000L
        ),
        def(
            id = "speed_3",
            name = "Lightning Mind",
            description = "Three minutes, no hesitation.",
            category = AchievementCategory.SPEED,
            requirement = "Finish a puzzle in 3:00 or less",
            metric = AchievementMetric.BEST_TIME,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.LIGHTNING,
            thresholdMillis = 3 * 60 * 1000L
        ),

        // E. Precision (stored mistakes and hints used).
        def(
            id = "precision_flawless",
            name = "Flawless Start",
            description = "A clean page with no mistakes.",
            category = AchievementCategory.PRECISION,
            requirement = "Complete a puzzle with zero mistakes",
            metric = AchievementMetric.FLAWLESS,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.SHIELD
        ),
        def(
            id = "precision_no_hints",
            name = "No Looking Back",
            description = "Solved entirely on your own.",
            category = AchievementCategory.PRECISION,
            requirement = "Complete a puzzle without hints",
            metric = AchievementMetric.NO_HINTS,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.SHIELD
        ),
        def(
            id = "precision_perfect",
            name = "Perfect Solver",
            description = "No mistakes and no hints.",
            category = AchievementCategory.PRECISION,
            requirement = "Complete a puzzle with zero mistakes and zero hints",
            metric = AchievementMetric.PERFECT,
            target = 1,
            unit = "puzzles",
            icon = AchievementIcon.STAR
        ),
        def(
            id = "precision_consistent",
            name = "Consistent Perfection",
            description = "Ten clean solves, each one on its own.",
            category = AchievementCategory.PRECISION,
            requirement = "Complete 10 puzzles with zero mistakes and zero hints",
            metric = AchievementMetric.CONSISTENT_PERFECT,
            target = 10,
            unit = "puzzles",
            icon = AchievementIcon.SHIELD
        ),

        // F. Difficulty mastery (actual stored difficulty of each completion).
        def(
            id = "mastery_easy",
            name = "Easy Explorer",
            description = "Ten gentle pages.",
            category = AchievementCategory.MASTERY,
            requirement = "Complete 10 Easy puzzles",
            metric = AchievementMetric.DIFFICULTY,
            target = 10,
            unit = "puzzles",
            icon = AchievementIcon.CROWN,
            difficulty = Difficulty.EASY
        ),
        def(
            id = "mastery_medium",
            name = "Medium Master",
            description = "Ten thoughtful pages.",
            category = AchievementCategory.MASTERY,
            requirement = "Complete 10 Medium puzzles",
            metric = AchievementMetric.DIFFICULTY,
            target = 10,
            unit = "puzzles",
            icon = AchievementIcon.CROWN,
            difficulty = Difficulty.MEDIUM
        ),
        def(
            id = "mastery_hard",
            name = "Hard Challenger",
            description = "Ten pages that pushed back.",
            category = AchievementCategory.MASTERY,
            requirement = "Complete 10 Hard puzzles",
            metric = AchievementMetric.DIFFICULTY,
            target = 10,
            unit = "puzzles",
            icon = AchievementIcon.CROWN,
            difficulty = Difficulty.HARD
        ),
        def(
            id = "mastery_diabolical",
            name = "Diabolical Conqueror",
            description = "Ten pages only for the determined.",
            category = AchievementCategory.MASTERY,
            requirement = "Complete 10 Diabolical puzzles",
            metric = AchievementMetric.DIFFICULTY,
            target = 10,
            unit = "puzzles",
            icon = AchievementIcon.CROWN,
            difficulty = Difficulty.DIABOLICAL
        )
    ) + miniBadges() + hexBadges()

    private fun hexBadges() = buildList {
        fun badge(id: String, title: String, goal: String, metric: AchievementMetric, target: Int,
                  icon: AchievementIcon, difficulty: Difficulty? = null) {
            add(def("hex_$id", title, "16×16 Sudoku", AchievementCategory.HEX, goal, metric,
                target, "puzzles", icon, difficulty))
        }
        for ((count, title) in listOf(1 to "Beyond Nine", 5 to "Wide Horizons", 25 to "Grid Architect",
            100 to "Master of Sixteen")) {
            badge("solves_$count", title, "Complete $count distinct 16×16 ${if (count == 1) "puzzle" else "puzzles"}",
                AchievementMetric.DISTINCT_PUZZLES, count, AchievementIcon.GRID)
        }
        for (difficulty in Difficulty.entries) {
            badge(difficulty.name.lowercase(), "${difficulty.displayName} × 16", "Complete 3 ${difficulty.displayName} 16×16 puzzles",
                AchievementMetric.DIFFICULTY, 3, AchievementIcon.CROWN, difficulty)
        }
        badge("flawless", "Clean Grid", "Solve a 16×16 without mistakes", AchievementMetric.FLAWLESS, 1, AchievementIcon.SHIELD)
        badge("no_hints", "Solo Sixteen", "Solve a 16×16 without hints", AchievementMetric.NO_HINTS, 1, AchievementIcon.STAR)
    }

    private fun miniBadges() = buildList {
        fun badge(id: String, name: String, requirement: String, metric: AchievementMetric,
                  target: Int, icon: AchievementIcon, difficulty: Difficulty? = null,
                  time: Long? = null) {
            add(def("mini_$id", name, "Mini Sudoku · 6 × 6", AchievementCategory.MINI,
                requirement, metric, target, if (metric == AchievementMetric.STREAK) "days" else "puzzles",
                icon, difficulty, time))
        }
        for ((count, name) in listOf(1 to "First Mini", 5 to "Getting Started", 10 to "Mini Enthusiast",
            25 to "Mini Master", 50 to "Mini Legend", 100 to "Mini Champion")) {
            badge("solves_$count", name, if (count == 1) "Complete your first Mini Sudoku"
                else "Complete $count Mini puzzles", AchievementMetric.DISTINCT_PUZZLES, count, AchievementIcon.GRID)
        }
        for ((difficulty, name) in listOf(Difficulty.EASY to "Easy Does It", Difficulty.MEDIUM to "Stepping Up",
            Difficulty.HARD to "Think Small, Think Hard", Difficulty.DIABOLICAL to "Diabolical Mind")) {
            badge(difficulty.name.lowercase(), name, "Complete 5 ${difficulty.displayName} Mini puzzles",
                AchievementMetric.DIFFICULTY, 5, AchievementIcon.CROWN, difficulty)
        }
        badge("flawless", "Flawless Mini", "Finish a Mini without mistakes",
            AchievementMetric.FLAWLESS, 1, AchievementIcon.SHIELD)
        badge("no_hints", "No Hints Needed", "Finish a Mini without hints",
            AchievementMetric.NO_HINTS, 1, AchievementIcon.STAR)
        badge("speed", "Speed Solver", "Finish a Mini in 60 seconds or less",
            AchievementMetric.BEST_TIME, 1, AchievementIcon.STOPWATCH, time = 60_000)
        badge("perfect_run", "Perfect Streak", "Finish 3 consecutive Minis without mistakes",
            AchievementMetric.CONSISTENT_PERFECT, 3, AchievementIcon.TROPHY)
        for ((days, name) in listOf(3 to "Mini Momentum", 7 to "Mini Dedication", 14 to "Mini Consistency")) {
            badge("days_$days", name, "Complete Minis on $days consecutive days",
                AchievementMetric.STREAK, days, AchievementIcon.FLAME)
        }
    }

    private fun def(
        id: String,
        name: String,
        description: String,
        category: AchievementCategory,
        requirement: String,
        metric: AchievementMetric,
        target: Int,
        unit: String,
        icon: AchievementIcon,
        difficulty: Difficulty? = null,
        thresholdMillis: Long? = null
    ) = AchievementDefinition(
        id = id,
        name = name,
        description = description,
        category = category,
        requirement = requirement,
        metric = metric,
        target = target,
        unit = unit,
        icon = icon,
        difficulty = difficulty,
        thresholdMillis = thresholdMillis
    )
}
