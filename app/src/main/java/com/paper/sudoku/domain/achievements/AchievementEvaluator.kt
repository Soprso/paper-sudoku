package com.paper.sudoku.domain.achievements

/**
 * Pure achievement evaluation. It never writes anything and never awards score;
 * it only compares an authoritative [AchievementSnapshot] with the catalogue.
 *
 * [previouslyUnlocked] keeps badges earned in the past unlocked even if the
 * current streak has since reset. The repository supplies it from DataStore.
 */
object AchievementEvaluator {

    fun evaluate(
        snapshot: AchievementSnapshot,
        previouslyUnlocked: Set<String> = emptySet()
    ): List<AchievementProgress> {
        fun mode(stats: com.paper.sudoku.domain.board.BoardStatistics) = with(stats) {
            AchievementSnapshot(distinctPuzzles = completed, currentStreak = currentStreak,
                longestStreak = longestStreak, bestTimeMillis = best, flawlessPuzzles = flawless,
                noHintPuzzles = noHints, perfectPuzzles = perfectRun, difficultyCounts = completedByDifficulty)
        }
        val mini = mode(snapshot.mini)
        val hex = mode(snapshot.hex)
        return AchievementCatalog.all.map { definition ->
            progress(definition, when (definition.category) {
                AchievementCategory.MINI -> mini
                AchievementCategory.HEX -> hex
                else -> snapshot
            },
                previouslyUnlocked)
        }
    }

    private fun progress(definition: AchievementDefinition, snapshot: AchievementSnapshot,
                         previouslyUnlocked: Set<String>): AchievementProgress {
        val conditionValue = when (definition.metric) {
            AchievementMetric.LIFETIME_SCORE -> snapshot.lifetimeScore
            AchievementMetric.DISTINCT_PUZZLES -> snapshot.distinctPuzzles
            AchievementMetric.STREAK -> snapshot.longestStreak
            AchievementMetric.BEST_TIME -> 0
            AchievementMetric.FLAWLESS -> snapshot.flawlessPuzzles
            AchievementMetric.NO_HINTS -> snapshot.noHintPuzzles
            AchievementMetric.PERFECT -> snapshot.perfectPuzzles
            AchievementMetric.CONSISTENT_PERFECT -> snapshot.perfectPuzzles
            AchievementMetric.DIFFICULTY -> snapshot.difficultyCounts[definition.difficulty] ?: 0
        }

        val conditionMet = when (definition.metric) {
            AchievementMetric.BEST_TIME -> {
                val best = snapshot.bestTimeMillis
                val threshold = definition.thresholdMillis
                best != null && best > 0L && threshold != null && best <= threshold
            }
            else -> conditionValue >= definition.target
        }

        val current = when (definition.metric) {
            // Progress is meaningful only as locked/unlocked for a best time.
            AchievementMetric.BEST_TIME -> if (conditionMet) 1 else 0
            // Streak progress is shown as the current consecutive run.
            AchievementMetric.STREAK -> snapshot.currentStreak
            else -> conditionValue
        }

        return AchievementProgress(
            definition = definition,
            current = current,
            bestValue = if (definition.metric == AchievementMetric.STREAK) {
                snapshot.longestStreak
            } else {
                conditionValue
            },
            bestTimeMillis = if (definition.metric == AchievementMetric.BEST_TIME) {
                snapshot.bestTimeMillis
            } else {
                null
            },
            conditionMet = conditionMet,
            unlocked = conditionMet || definition.id in previouslyUnlocked
        )
    }
}
