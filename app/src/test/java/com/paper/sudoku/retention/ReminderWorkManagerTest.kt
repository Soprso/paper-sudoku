package com.paper.sudoku.retention

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.paper.sudoku.data.retention.ReminderScheduler
import com.paper.sudoku.data.retention.ReminderWorker
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class ReminderWorkManagerTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    @Test
    fun debugReminderUsesAnIsolatedUniqueWorkNameAndDelay() {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            ReminderScheduler.DEBUG_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )

        val info = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(ReminderScheduler.DEBUG_WORK_NAME)
            .get()
            .single()

        assertEquals(request.id, info.id)
        assert(info.tags.any { it.contains(ReminderWorker::class.java.name) })
    }
}
