package com.paper.sudoku.data.retention

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.domain.retention.ReminderMessages
import com.paper.sudoku.domain.retention.ReminderMode
import com.paper.sudoku.domain.retention.EngagementCategory

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SudokuApplication
        if (app.deletion.acceptedUid != null) return Result.success()
        val notifications = app.reminderNotificationManager
        if (inputData.getBoolean(KEY_DEBUG_ELIGIBILITY, false)) {
            val candidate = app.engagementCoordinator.nextCandidate()
            val requested = inputData.getString(KEY_DEBUG_CATEGORY)
                ?.let { runCatching { EngagementCategory.valueOf(it) }.getOrNull() }
            if (candidate != null && (requested == null || candidate.category == requested)) {
                Log.i(TAG, "Debug eligibility candidate=${candidate.category}")
                notifications.post(candidate.message)
            } else {
                Log.i(TAG, "Debug eligibility suppressed requested=$requested actual=${candidate?.category}")
            }
            return Result.success()
        }
        if (inputData.getBoolean(KEY_DEBUG_TEST, false)) {
            val category = inputData.getString(KEY_DEBUG_CATEGORY)
                ?.let { runCatching { EngagementCategory.valueOf(it) }.getOrNull() }
            val debugMessage = when (category) {
                EngagementCategory.DAILY -> ReminderMessages.dailyChallenge.first()
                EngagementCategory.STREAK -> ReminderMessages.streak(7)
                EngagementCategory.UNFINISHED -> ReminderMessages.unfinished.first()
                EngagementCategory.COMEBACK, null ->
                    ReminderMessages.choose(0, emptySet(), null)
                EngagementCategory.CHAMPIONSHIP ->
                    ReminderMessages.championship(ReminderMessages.ChampionshipKind.REGISTRATION, "debug")
            }
            val result = notifications.post(
                debugMessage,
                ReminderScheduler.DEBUG_NOTIFICATION_ID
            )
            Log.i(TAG, "Debug worker completed outcome=$result")
            return when (result) {
                is ReminderPostResult.Failed -> Result.failure()
                else -> Result.success()
            }
        }
        val state = app.settingsRepository.reminderState()
        val expectedGeneration = inputData.getLong(KEY_GENERATION, state.scheduleGeneration)
        if (expectedGeneration != state.scheduleGeneration) {
            Log.i(TAG, "Skipping stale worker generation=$expectedGeneration current=${state.scheduleGeneration}")
            return Result.success()
        }
        if (!state.enabled) return Result.success()
        val postedCandidate = app.engagementCoordinator.postNext(notifications)
        if (postedCandidate != null) {
            val (candidate, result) = postedCandidate
            Log.i(TAG, "Engagement post category=${candidate.category} outcome=$result")
            return when (result) {
                ReminderPostResult.Posted -> {
                    if (candidate.category == com.paper.sudoku.domain.retention.EngagementCategory.COMEBACK) {
                        app.settingsRepository.recordReminderShown(
                            state.lastReminderStage + 1, candidate.message.id
                        )
                    }
                    app.reminderScheduler.reschedule("engagement posted")
                    Result.success()
                }
                is ReminderPostResult.Skipped -> Result.success()
                is ReminderPostResult.Failed -> Result.failure()
            }
        }
        app.reminderScheduler.reschedule("no eligible engagement candidate")
        return Result.success()
    }

    companion object {
        const val KEY_GENERATION = "schedule_generation"
        const val KEY_DEBUG_TEST = "debug_test"
        const val KEY_DEBUG_CATEGORY = "debug_category"
        const val KEY_DEBUG_ELIGIBILITY = "debug_eligibility"
        private const val TAG = "PaperSudoku.ReminderWorker"
    }
}
