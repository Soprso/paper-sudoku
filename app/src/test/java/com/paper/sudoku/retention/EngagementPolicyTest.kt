package com.paper.sudoku.retention

import com.paper.sudoku.data.retention.EngagementCoordinator
import com.paper.sudoku.domain.retention.ReminderMessages
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure policy coverage; repository-backed candidate tests remain in the
 * WorkManager/instrumented layer because Room owns the player state fixtures.
 */
class EngagementPolicyTest {
    @Test
    fun quietHoursHandlesTheMidnightBoundary() {
        assertTrue(EngagementCoordinator.isQuietAtMinutes(23 * 60, 22 * 60, 8 * 60))
        assertTrue(EngagementCoordinator.isQuietAtMinutes(2 * 60, 22 * 60, 8 * 60))
        assertFalse(EngagementCoordinator.isQuietAtMinutes(12 * 60, 22 * 60, 8 * 60))
        assertFalse(EngagementCoordinator.isQuietAtMinutes(23 * 60, 8 * 60, 22 * 60))
        assertTrue(ReminderMessages.dailyChallenge.size >= 15)
    }
}
