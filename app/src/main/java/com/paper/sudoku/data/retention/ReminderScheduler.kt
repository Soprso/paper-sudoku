package com.paper.sudoku.data.retention

import android.content.Context
import com.paper.sudoku.BuildConfig
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.retention.ReminderMessages
import com.paper.sudoku.domain.retention.EngagementCategory
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import android.util.Log
import java.util.concurrent.TimeUnit

class ReminderScheduler(
    context: Context,
    private val settings: SettingsRepository
) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val notificationManager = ReminderNotificationManager(appContext)
    private val mutationMutex = Mutex()

    suspend fun reschedule(reason: String = "unspecified") {
        mutationMutex.withLock {
            Log.i(TAG, "Scheduling initiated reason=$reason")
            val generation = settings.advanceReminderScheduleGeneration()
            workManager.cancelUniqueWork(WORK_NAME)
            scheduleEligible(generation)
        }
    }

    /**
     * Repairs missing work on startup/foreground without shifting an existing
     * reminder every time the app is opened.
     */
    suspend fun recover(force: Boolean = false) {
        val state = settings.reminderState()
        if (!state.enabled || notificationManager.status() != ReminderNotificationStatus.AVAILABLE) {
            cancel("not eligible during recovery")
            return
        }
        if (state.lastActivityAt <= 0L) settings.ensureReminderAnchor()
        if (!force && workManager.getWorkInfosForUniqueWork(WORK_NAME).get()
                .any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
        ) return
        reschedule("recovery")
    }

    private suspend fun scheduleEligible(generation: Long) {
        var state = settings.reminderState()
        if (!state.enabled || notificationManager.status() != ReminderNotificationStatus.AVAILABLE) return
        if (!state.dailyEnabled && !state.streakEnabled && !state.comebackEnabled &&
            !state.unfinishedEnabled
        ) return
        if (state.lastActivityAt <= 0L) {
            settings.ensureReminderAnchor()
            state = settings.reminderState()
        }
        val nextIndex = ReminderScheduleMath.nextStage(state.lastReminderStage)
        // A delayed worker may have missed a stage. Keep the one-reminder-per-
        // day promise instead of immediately emitting several catch-up alerts.
        val delays = buildList {
            if (state.comebackEnabled) {
                ReminderScheduleMath.delayMillis(
                    state.frequency, state.lastActivityAt, state.now, state.lastReminderStage
                )?.let(::add)
            }
            if (state.dailyEnabled) {
                val at = EngagementCoordinator(settings, (appContext as com.paper.sudoku.SudokuApplication).gameRepository,
                    (appContext as com.paper.sudoku.SudokuApplication).statisticsRepository)
                    .dailyReminderAt(state.now, state.dailyReminderMinutes)
                add((at - state.now).coerceAtLeast(0L))
            }
            if (state.unfinishedEnabled) add(6L * 60L * 60L * 1000L)
            if (state.quietHoursEnabled) {
                EngagementCoordinator(
                    settings,
                    (appContext as com.paper.sudoku.SudokuApplication).gameRepository,
                    (appContext as com.paper.sudoku.SudokuApplication).statisticsRepository
                ).nextQuietHoursEnd(state.now, state.quietStartMinutes, state.quietEndMinutes)
                    ?.let { add((it - state.now).coerceAtLeast(0L)) }
            }
        }
        val delay = delays.minOrNull() ?: return
        enqueue(delay, generation)
        Log.i(TAG, "Successor scheduled generation=$generation stage=$nextIndex delayMs=$delay")
    }

    suspend fun cancel(reason: String = "unspecified") {
        mutationMutex.withLock {
            settings.advanceReminderScheduleGeneration()
            workManager.cancelUniqueWork(WORK_NAME)
            notificationManager.cancelAllEngagementNotifications()
            Log.i(TAG, "Reminder work cancelled reason=$reason")
        }
    }

    suspend fun sendDebugNotification(): ReminderPostResult {
        check(BuildConfig.DEBUG) { "Debug notification tools are unavailable in release builds" }
        return notificationManager.post(ReminderMessages.choose(0, emptySet(), null), DEBUG_NOTIFICATION_ID)
    }

    suspend fun scheduleDebugBackgroundTest(delaySeconds: Long = 30L) {
        check(BuildConfig.DEBUG) { "Debug notification tools are unavailable in release builds" }
        workManager.enqueueUniqueWork(
            DEBUG_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInputData(androidx.work.Data.Builder().putBoolean(ReminderWorker.KEY_DEBUG_TEST, true).build())
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
        )
        Log.i(TAG, "Debug background reminder scheduled delaySeconds=$delaySeconds")
    }

    suspend fun sendDebugCategoryNotification(category: EngagementCategory): ReminderPostResult {
        check(BuildConfig.DEBUG) { "Debug notification tools are unavailable in release builds" }
        return notificationManager.post(debugMessage(category))
    }

    suspend fun scheduleDebugCategoryBackgroundTest(
        category: EngagementCategory,
        delaySeconds: Long = 30L
    ) {
        check(BuildConfig.DEBUG) { "Debug notification tools are unavailable in release builds" }
        workManager.enqueueUniqueWork(
            "$DEBUG_WORK_NAME.${category.name.lowercase()}",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInputData(
                    androidx.work.Data.Builder()
                        .putBoolean(ReminderWorker.KEY_DEBUG_TEST, true)
                        .putString(ReminderWorker.KEY_DEBUG_CATEGORY, category.name)
                        .build()
                )
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
        )
    }

    suspend fun scheduleDebugEligibilityTest(
        category: EngagementCategory,
        delaySeconds: Long = 30L
    ) {
        check(BuildConfig.DEBUG) { "Debug notification tools are unavailable in release builds" }
        workManager.enqueueUniqueWork(
            "$DEBUG_WORK_NAME.eligibility.${category.name.lowercase()}",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInputData(
                    androidx.work.Data.Builder()
                        .putBoolean(ReminderWorker.KEY_DEBUG_ELIGIBILITY, true)
                        .putString(ReminderWorker.KEY_DEBUG_CATEGORY, category.name)
                        .build()
                )
                .setInitialDelay(delaySeconds, TimeUnit.SECONDS)
                .build()
        )
    }

    private fun debugMessage(category: EngagementCategory) = when (category) {
        EngagementCategory.DAILY -> ReminderMessages.dailyChallenge.first()
        EngagementCategory.STREAK -> ReminderMessages.streak(7)
        EngagementCategory.UNFINISHED -> ReminderMessages.unfinished.first()
        EngagementCategory.COMEBACK -> ReminderMessages.choose(0, emptySet(), null)
        EngagementCategory.CHAMPIONSHIP -> ReminderMessages.championship(
            ReminderMessages.ChampionshipKind.REGISTRATION, "debug"
        )
    }

    private fun enqueue(delay: Long, generation: Long) {
        workManager.enqueueUniqueWork(
            WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ReminderWorker>()
                .setInputData(androidx.work.Data.Builder()
                    .putLong(ReminderWorker.KEY_GENERATION, generation)
                    .build())
                .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                .build()
        )
    }

    companion object {
        const val WORK_NAME = "paper_sudoku_inactivity_reminder"
        const val DEBUG_WORK_NAME = "paper_sudoku_debug_reminder"
        const val DEBUG_NOTIFICATION_ID = 2402
        private const val TAG = "PaperSudoku.ReminderScheduler"
    }
}
