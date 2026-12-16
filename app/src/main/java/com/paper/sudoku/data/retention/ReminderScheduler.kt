package com.paper.sudoku.data.retention

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.paper.sudoku.data.preferences.SettingsRepository
import java.util.concurrent.TimeUnit

class ReminderScheduler(
    context: Context,
    private val settings: SettingsRepository
) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)

    suspend fun reschedule() {
        workManager.cancelUniqueWork(WORK_NAME)
        val state = settings.reminderState()
        if (!state.enabled || state.lastActivityAt <= 0L) return
        if (Build.VERSION.SDK_INT >= 33 &&
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val elapsed = state.now - state.lastActivityAt
        val nextIndex = state.lastReminderStage + 1
        val next = state.frequency.delaysMillis.getOrNull(nextIndex) ?: return
        // A delayed worker may have missed a stage. Keep the one-reminder-per-
        // day promise instead of immediately emitting several catch-up alerts.
        enqueue((next - elapsed).coerceAtLeast(24L * 60L * 60L * 1000L)
            .takeIf { nextIndex > 0 || state.lastReminderStage >= 0 }
            ?: (next - elapsed).coerceAtLeast(0L))
    }

    fun cancel() = workManager.cancelUniqueWork(WORK_NAME)

    private fun enqueue(delay: Long) {
        workManager.enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
        )
    }

    companion object {
        const val WORK_NAME = "paper_sudoku_inactivity_reminder"
    }
}
