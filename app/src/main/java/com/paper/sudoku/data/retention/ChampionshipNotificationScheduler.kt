package com.paper.sudoku.data.retention

import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import android.content.Context
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.championship.ChampionshipApiClient
import com.paper.sudoku.data.championship.ChampionshipRepository
import com.paper.sudoku.data.championship.FirebaseContestIdentity
import com.paper.sudoku.data.championship.SubmissionJournal
import com.paper.sudoku.data.championship.RoundState
import com.paper.sudoku.domain.retention.ReminderMessages
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

internal class ChampionshipNotificationScheduler(
    context: Context,
    private val settings: com.paper.sudoku.data.preferences.SettingsRepository
) {
    private val app = context.applicationContext as SudokuApplication
    private val work = WorkManager.getInstance(app)

    suspend fun recover() {
        cancel()
        if (!BuildConfig.CHAMPIONSHIP_ENABLED) return
        val state = settings.reminderState()
        if (!state.enabled || !state.championshipNotificationsEnabled ||
            app.reminderNotificationManager.status() != ReminderNotificationStatus.AVAILABLE
        ) return
        val uid = app.authRepository.currentAccount.value?.uid ?: return
        val origin = BuildConfig.CHAMPIONSHIP_ORIGIN.takeIf { it.isNotEmpty() } ?: return
        val repo = repository(origin)
        val event = runCatching { repo.event() }.onFailure(app::contestFailure).getOrNull() ?: return
        app.observeContest(uid, event)
        val now = Instant.ofEpochMilli(state.now)
        val jobs = listOf(
            ReminderMessages.ChampionshipKind.REGISTRATION to event.registrationOpens,
            ReminderMessages.ChampionshipKind.PREPARATION to event.opens.minus(14, ChronoUnit.HOURS),
            ReminderMessages.ChampionshipKind.OPENING to event.opens,
            ReminderMessages.ChampionshipKind.UNFINISHED to event.closes.minus(2, ChronoUnit.HOURS),
            ReminderMessages.ChampionshipKind.RESULTS to event.publishedAt
        )
        for ((kind, at) in jobs) {
            if (at.isAfter(now)) {
                val delay = Duration.between(now, at).toMillis().coerceAtLeast(0)
                val request = OneTimeWorkRequestBuilder<ChampionshipNotificationWorker>()
                    .setInputData(androidx.work.Data.Builder()
                        .putString(ChampionshipNotificationWorker.EVENT, event.id)
                        .putString(ChampionshipNotificationWorker.KIND, kind.name)
                        .putString(ChampionshipNotificationWorker.OWNER, uid)
                        .putLong(ChampionshipNotificationWorker.SCHEDULED_AT, at.toEpochMilli())
                        .build())
                    .addTag(TAG)
                    .setInitialDelay(delay, TimeUnit.MILLISECONDS)
                    .build()
                work.enqueueUniqueWork(
                    "$WORK_PREFIX.${uid.hashCode()}.${event.id}.${kind.name}",
                    ExistingWorkPolicy.REPLACE, request
                )
            }
        }
    }

    suspend fun cancel() {
        work.cancelAllWorkByTag(TAG)
    }

    private fun repository(origin: String): ChampionshipRepository {
        val client = ChampionshipApiClient(origin, FirebaseContestIdentity(app.authRepository))
        return ChampionshipRepository(client, SubmissionJournal.android(app, origin))
    }

    companion object {
        const val TAG = "paper_sudoku_championship_notifications"
        const val WORK_PREFIX = TAG
    }
}

internal class ChampionshipNotificationWorker(
    context: Context, params: WorkerParameters
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SudokuApplication
        if (!BuildConfig.CHAMPIONSHIP_ENABLED) return Result.success()
        val uid = app.authRepository.currentAccount.value?.uid
        val owner = inputData.getString(OWNER)
        if (uid == null || uid != owner) return Result.success()
        val settings = app.settingsRepository
        val state = settings.reminderState()
        if (!state.enabled || !state.championshipNotificationsEnabled ||
            app.reminderNotificationManager.status() != ReminderNotificationStatus.AVAILABLE
        ) return Result.success()
        val kind = runCatching {
            ReminderMessages.ChampionshipKind.valueOf(inputData.getString(KIND).orEmpty())
        }.getOrNull() ?: return Result.success()
        val eventId = inputData.getString(EVENT) ?: return Result.success()
        val origin = BuildConfig.CHAMPIONSHIP_ORIGIN.takeIf { it.isNotEmpty() } ?: return Result.success()
        val repo = ChampionshipRepository(
            ChampionshipApiClient(origin, FirebaseContestIdentity(app.authRepository)),
            SubmissionJournal.android(app, origin)
        )
        val event = runCatching { repo.event(eventId) }.onFailure(app::contestFailure).getOrNull() ?: return Result.success()
        app.observeContest(uid, event)
        val now = Instant.ofEpochMilli(state.now)
        if (isStale(kind, event, now)) return Result.success()
        val coordinator = app.engagementCoordinator
        if (state.quietHoursEnabled &&
            coordinator.inQuietHours(state.now, state.quietStartMinutes, state.quietEndMinutes)
        ) return Result.success()
        val key = "$eventId:${kind.name}"
        if (!eligible(repo, uid, event, kind)) return Result.success()
        if (!settings.claimChampionshipNotification(key)) return Result.success()
        val result = app.reminderNotificationManager.post(
            ReminderMessages.championship(kind, eventId),
            ReminderNotificationManager.CHAMPIONSHIP_NOTIFICATION_ID
        )
        if (result == ReminderPostResult.Posted) {
            // Championship alerts are time-sensitive and take precedence over
            // the generic one-per-day comeback reminder.
            settings.recordEngagementPosted("championship")
        } else {
            settings.releaseChampionshipNotification(key)
        }
        return Result.success()
    }

    private suspend fun eligible(
        repo: ChampionshipRepository, uid: String,
        event: com.paper.sudoku.data.championship.Event,
        kind: ReminderMessages.ChampionshipKind
    ): Boolean {
        return when (kind) {
            ReminderMessages.ChampionshipKind.REGISTRATION ->
                event.phase == com.paper.sudoku.data.championship.Phase.REGISTRATION &&
                    event.remainingSeats > 0 &&
                    runCatching {
                        repo.eligibility(uid, event.id, ZoneId.systemDefault().id).reason == "AVAILABLE"
                    }.getOrDefault(false)
            ReminderMessages.ChampionshipKind.PREPARATION ->
                event.phase == com.paper.sudoku.data.championship.Phase.REGISTRATION &&
                    active(repo, uid, event.id)
            ReminderMessages.ChampionshipKind.OPENING ->
                event.phase == com.paper.sudoku.data.championship.Phase.PLAYING &&
                    active(repo, uid, event.id)
            ReminderMessages.ChampionshipKind.UNFINISHED -> {
                if (event.phase != com.paper.sudoku.data.championship.Phase.PLAYING) false
                else {
                    val entry = runCatching { repo.entry(uid, event.id) }.getOrNull()
                    entry != null && !entry.registration.inactive &&
                        entry.slots.values.none { it.state == RoundState.IN_PROGRESS } &&
                        entry.slots.values.any { it.state == RoundState.NOT_STARTED }
                }
            }
            ReminderMessages.ChampionshipKind.RESULTS ->
                event.phase == com.paper.sudoku.data.championship.Phase.PUBLISHED &&
                    active(repo, uid, event.id) &&
                    runCatching { repo.results(uid, event.id, true); true }.getOrDefault(false)
        }
    }

    private suspend fun active(repo: ChampionshipRepository, uid: String, id: String): Boolean =
        runCatching { !repo.registration(uid, id).inactive }.getOrDefault(false)

    private fun isStale(
        kind: ReminderMessages.ChampionshipKind,
        event: com.paper.sudoku.data.championship.Event,
        now: Instant
    ): Boolean = when (kind) {
        ReminderMessages.ChampionshipKind.REGISTRATION -> !now.isBefore(event.opens)
        ReminderMessages.ChampionshipKind.PREPARATION -> !now.isBefore(event.opens)
        ReminderMessages.ChampionshipKind.OPENING -> !now.isBefore(event.closes)
        ReminderMessages.ChampionshipKind.UNFINISHED -> !now.isBefore(event.closes)
        ReminderMessages.ChampionshipKind.RESULTS ->
            now.isAfter(event.publishedAt.plus(24, ChronoUnit.HOURS))
    }

    companion object {
        const val EVENT = "event_id"
        const val KIND = "kind"
        const val OWNER = "owner"
        const val SCHEDULED_AT = "scheduled_at"
    }
}
