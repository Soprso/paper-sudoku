package com.paper.sudoku.retention

import com.paper.sudoku.data.retention.ReminderScheduleMath
import com.paper.sudoku.domain.retention.ReminderFrequency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReminderScheduleMathTest {
    private val day = 24L * 60L * 60L * 1000L

    @Test
    fun occasionalFirstStageUsesTheSameEligibilityRuleAsWorker() {
        val activity = 1_000_000L
        val now = activity + 72L * 60L * 60L * 1000L

        assertEquals(
            0,
            ReminderScheduleMath.dueStage(
                ReminderFrequency.OCCASIONAL,
                activity,
                now,
                -1
            )
        )
        assertEquals(
            0L,
            ReminderScheduleMath.delayMillis(
                ReminderFrequency.OCCASIONAL,
                activity,
                now,
                -1
            )
        )
    }

    @Test
    fun occasionalSecondStageIsScheduledSevenDaysAfterActivityBoundary() {
        val activity = 1_000_000L
        val now = activity + 72L * 60L * 60L * 1000L

        assertNull(
            ReminderScheduleMath.dueStage(
                ReminderFrequency.OCCASIONAL,
                activity,
                now,
                0
            )
        )
        assertEquals(
            4L * day,
            ReminderScheduleMath.delayMillis(
                ReminderFrequency.OCCASIONAL,
                activity,
                now,
                0
            )
        )
    }

    @Test
    fun pendingFirstStageDoesNotMoveWhenOnlyNowChanges() {
        val activity = 1_000_000L
        val first = ReminderScheduleMath.delayMillis(
            ReminderFrequency.BALANCED,
            activity,
            activity,
            -1
        )
        val later = ReminderScheduleMath.delayMillis(
            ReminderFrequency.BALANCED,
            activity,
            activity + day,
            -1
        )

        assertEquals(12L * 60L * 60L * 1000L, first)
        assertEquals(0L, later)
    }
}
