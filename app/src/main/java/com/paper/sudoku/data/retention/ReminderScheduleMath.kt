package com.paper.sudoku.data.retention

import com.paper.sudoku.domain.retention.ReminderFrequency

/**
 * Shared production reminder timing rules. Keeping the scheduler and worker on
 * the same calculation prevents a request from being scheduled for one stage
 * and evaluated as a different stage when it executes.
 */
object ReminderScheduleMath {
    fun nextStage(lastReminderStage: Int): Int = (lastReminderStage + 1).coerceAtLeast(0)

    fun dueStage(
        frequency: ReminderFrequency,
        lastActivityAt: Long,
        now: Long,
        lastReminderStage: Int
    ): Int? {
        val elapsed = now - lastActivityAt
        val eligibleIndex = frequency.delaysMillis.indexOfFirst { elapsed >= it }
        val nextStage = nextStage(lastReminderStage)
        return nextStage.takeIf { eligibleIndex >= 0 && it <= eligibleIndex }
    }

    fun delayMillis(
        frequency: ReminderFrequency,
        lastActivityAt: Long,
        now: Long,
        lastReminderStage: Int
    ): Long? {
        val nextStage = nextStage(lastReminderStage)
        val threshold = frequency.delaysMillis.getOrNull(nextStage) ?: return null
        val elapsed = now - lastActivityAt
        return (threshold - elapsed).coerceAtLeast(0L)
    }
}
