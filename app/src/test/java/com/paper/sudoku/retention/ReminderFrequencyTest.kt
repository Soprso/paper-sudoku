package com.paper.sudoku.retention

import com.paper.sudoku.domain.retention.ReminderFrequency
import org.junit.Assert.assertEquals
import org.junit.Test

class ReminderFrequencyTest {
    @Test
    fun defaultsUnknownStorageToBalanced() {
        assertEquals(ReminderFrequency.BALANCED, ReminderFrequency.fromStorage("unknown"))
    }

    @Test
    fun frequenciesHaveTheAdvertisedStages() {
        assertEquals(1, ReminderFrequency.GENTLE.delaysMillis.size)
        assertEquals(2, ReminderFrequency.BALANCED.delaysMillis.size)
        assertEquals(2, ReminderFrequency.OCCASIONAL.delaysMillis.size)
    }
}
