package com.paper.sudoku.data.retention

import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.retention.EngagementCategory
import com.paper.sudoku.domain.retention.ReminderMessage
import com.paper.sudoku.domain.retention.ReminderMessages
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.presentation.navigation.Routes

data class EngagementCandidate(
    val category: EngagementCategory,
    val message: ReminderMessage,
    val sessionKey: String? = null,
    val sessionUpdatedAt: Long? = null
)

/**
 * The only policy owner for engagement notifications. It deliberately reads
 * account-scoped repositories at evaluation time, so a stale worker cannot
 * notify for another account or for a deleted puzzle.
 */
class EngagementCoordinator(
    private val settings: SettingsRepository,
    private val games: GameRepository,
    private val statistics: StatisticsRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() }
) {
    private val postMutex = Mutex()

    suspend fun postNext(
        notifications: ReminderNotificationManager
    ): Pair<EngagementCandidate, ReminderPostResult>? = postMutex.withLock {
        val candidate = nextCandidate() ?: return@withLock null
        val result = notifications.post(candidate.message)
        if (result == ReminderPostResult.Posted) {
            settings.recordEngagementPosted(
                candidate.category.name.lowercase(),
                candidate.sessionKey,
                candidate.sessionUpdatedAt
            )
        }
        candidate to result
    }

    suspend fun nextCandidate(): EngagementCandidate? {
        val state = settings.reminderState(clock())
        val today = LocalDateTime.ofInstant(Instant.ofEpochMilli(state.now), zone()).toLocalDate()
        if (!state.enabled || !state.comebackEnabled && !state.dailyEnabled &&
            !state.streakEnabled && !state.unfinishedEnabled
        ) return null
        if (state.lastEngagementDate == today.toString()) return null
        if (state.quietHoursEnabled && inQuietHours(state.now, state.quietStartMinutes, state.quietEndMinutes)) {
            return null
        }

        val dailyKey = GameRepository.dailySessionKey(today)
        val dailyComplete = games.getCompletion(dailyKey) != null

        // Streak protection is intentionally limited to a real, non-zero streak
        // and an unsolved daily puzzle. It never invents a streak count.
        if (state.streakEnabled && !dailyComplete) {
            val streak = statistics.currentStreak(today)
            if (streak > 0) {
                return EngagementCandidate(
                    EngagementCategory.STREAK,
                    ReminderMessages.streak(streak).copy(
                        destination = Routes.game(GameMode.DAILY, Difficulty.EASY, date = today)
                    ),
                    dailyKey
                )
            }
        }
        if (state.dailyEnabled && !dailyComplete) {
            return EngagementCandidate(
                EngagementCategory.DAILY,
                ReminderMessages.dailyChallenge[
                    today.toEpochDay().mod(ReminderMessages.dailyChallenge.size.toLong()).toInt()
                ].copy(destination = Routes.game(GameMode.DAILY, Difficulty.EASY, date = today)),
                dailyKey
            )
        }
        if (state.unfinishedEnabled) {
            val session = games.getLatestActiveNonDaily()
            if (session != null &&
                (session.sessionKey != state.lastUnfinishedSessionKey ||
                    session.updatedAt != state.lastUnfinishedUpdatedAt) &&
                state.now - session.updatedAt >= UNFINISHED_DELAY
            ) {
                return EngagementCandidate(
                    EngagementCategory.UNFINISHED,
                    ReminderMessages.unfinished[
                        session.sessionKey.hashCode().mod(ReminderMessages.unfinished.size)
                    ].copy(
                        destination = Routes.game(
                            mode = runCatching { GameMode.valueOf(session.mode) }
                                .getOrDefault(GameMode.LEVEL),
                            difficulty = Difficulty.fromStorage(session.difficulty),
                            level = session.level,
                            date = session.dailyDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                        )
                    ),
                    session.sessionKey,
                    session.updatedAt
                )
            }
        }
        if (state.comebackEnabled && state.lastActivityAt > 0L) {
            val stage = ReminderScheduleMath.dueStage(
                state.frequency, state.lastActivityAt, state.now, state.lastReminderStage
            )
            if (stage != null) {
                return EngagementCandidate(
                    EngagementCategory.COMEBACK,
                    ReminderMessages.choose(stage, emptySet(), state.lastMessageId)
                )
            }
        }
        return null
    }

    fun inQuietHours(at: Long, start: Int, end: Int): Boolean {
        val minutes = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone()).toLocalTime()
            .toSecondOfDay() / 60
        return isQuietAtMinutes(minutes, start, end)
    }

    fun nextQuietHoursEnd(at: Long, start: Int, end: Int): Long? {
        if (!inQuietHours(at, start, end)) return null
        val date = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone()).toLocalDate()
        val endDate = if (start > end) {
            val minutes = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), zone())
                .toLocalTime().toSecondOfDay() / 60
            if (minutes >= start) date.plusDays(1) else date
        } else date
        return endDate.atTime(LocalTime.ofSecondOfDay((end * 60).toLong()))
            .atZone(zone()).toInstant().toEpochMilli()
    }

    fun dailyReminderAt(now: Long, minutes: Int): Long {
        val dateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone())
        var target = dateTime.toLocalDate().atTime(LocalTime.ofSecondOfDay((minutes * 60).toLong()))
        if (!target.isAfter(dateTime)) target = target.plusDays(1)
        return target.atZone(zone()).toInstant().toEpochMilli()
    }

    companion object {
        const val UNFINISHED_DELAY = 6L * 60L * 60L * 1000L

        fun isQuietAtMinutes(minutes: Int, start: Int, end: Int): Boolean =
            if (start == end) false
            else if (start < end) minutes >= start && minutes < end
            else minutes >= start || minutes < end
    }
}
