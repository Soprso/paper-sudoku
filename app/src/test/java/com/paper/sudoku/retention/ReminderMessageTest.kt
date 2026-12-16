package com.paper.sudoku.retention

import com.paper.sudoku.domain.retention.ReminderMessages
import com.paper.sudoku.domain.retention.ReminderMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ReminderMessageTest {
    @Test
    fun avoidsTheImmediatelyPreviousMessage() {
        val first = ReminderMessages.choose(0, emptySet(), null)
        val next = ReminderMessages.choose(0, emptySet(), first.id)
        assertNotEquals(first.id, next.id)
    }

    @Test
    fun modeSpecificMessagesRequireHistory() {
        assertEquals(ReminderMode.GENERAL, ReminderMessages.choose(0, emptySet(), null).mode)
        assertEquals(ReminderMode.MINI, ReminderMessages.choose(0, setOf(ReminderMode.MINI), null).mode)
    }
}
