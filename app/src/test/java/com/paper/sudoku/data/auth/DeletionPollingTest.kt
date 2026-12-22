package com.paper.sudoku.data.auth

import com.paper.sudoku.data.championship.ContestError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class DeletionPollingTest {
    @Test fun completionReturnsImmediatelyOrAfterProgress() = runTest {
        val stages = listOf("FROZEN", "AUTH", "RELEASE", "DONE").iterator()
        awaitDeletionDone { stages.next() }
        assertEquals(7000L, testScheduler.currentTime)
        awaitDeletionDone { "DONE" }
        assertEquals(7000L, testScheduler.currentTime)
    }

    @Test fun pendingTimesOutAndCanResume() = runTest {
        val error = runCatching { awaitDeletionDone { "FROZEN" } }.exceptionOrNull()
        assertEquals("TIMEOUT", (error as ContestError).code)
        assertEquals(300_000L, testScheduler.currentTime)
        awaitDeletionDone { "DONE" }
    }
}
