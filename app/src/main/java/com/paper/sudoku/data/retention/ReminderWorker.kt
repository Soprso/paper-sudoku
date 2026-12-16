package com.paper.sudoku.data.retention

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.paper.sudoku.MainActivity
import com.paper.sudoku.R
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.domain.retention.ReminderMessages
import com.paper.sudoku.domain.retention.ReminderMode

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SudokuApplication
        val state = app.settingsRepository.reminderState()
        if (!state.enabled || state.lastActivityAt <= 0L) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return Result.success()
        val elapsed = state.now - state.lastActivityAt
        val index = state.frequency.delaysMillis.indexOfFirst { elapsed >= it }
        if (index < 0) {
            app.reminderScheduler.reschedule()
            return Result.success()
        }
        val nextIndex = (state.lastReminderStage + 1).coerceAtLeast(0)
        if (nextIndex > index) {
            app.reminderScheduler.reschedule()
            return Result.success()
        }
        val message = ReminderMessages.choose(
            nextIndex,
            buildSet {
                if (state.usedMini) add(ReminderMode.MINI)
                if (state.usedHex) add(ReminderMode.HEX)
                if (state.usedDaily) add(ReminderMode.DAILY)
                if (state.hasAchievements) add(ReminderMode.ACHIEVEMENT)
            },
            state.lastMessageId
        )
        createChannel()
        NotificationManagerCompat.from(applicationContext).notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(applicationContext, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(message.title)
                .setContentText(message.body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(applicationContext, 0, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .build()
        )
        app.settingsRepository.recordReminderShown(nextIndex, message.id)
        app.reminderScheduler.reschedule()
        return Result.success()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL_ID, "Sudoku reminders", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Friendly reminders to return to a Sudoku puzzle"
            }
            applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "sudoku_reminders"
        const val NOTIFICATION_ID = 2401
    }
}
