package com.paper.sudoku.data.retention

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.paper.sudoku.MainActivity
import com.paper.sudoku.R
import com.paper.sudoku.domain.retention.ReminderMessage

enum class ReminderNotificationStatus {
    AVAILABLE,
    PERMISSION_REQUIRED,
    APP_BLOCKED,
    CHANNEL_BLOCKED
}

sealed interface ReminderPostResult {
    data object Posted : ReminderPostResult
    data class Skipped(val status: ReminderNotificationStatus) : ReminderPostResult
    data class Failed(val error: Throwable) : ReminderPostResult
}

/**
 * Single owner of notification permission, channel, PendingIntent and posting
 * behavior. Channel settings are never overwritten after user creation.
 */
class ReminderNotificationManager(context: Context) {
    private val appContext = context.applicationContext
    private val notificationManager = appContext.getSystemService(NotificationManager::class.java)
    private val compatManager = NotificationManagerCompat.from(appContext)

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        if (notificationManager.getNotificationChannel(CHANNEL_ID) != null) return
        notificationManager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = CHANNEL_DESCRIPTION
                setShowBadge(true)
            }
        )
        Log.i(TAG, "Notification channel created id=$CHANNEL_ID importance=${NotificationManager.IMPORTANCE_DEFAULT}")
    }

    fun status(): ReminderNotificationStatus {
        if (Build.VERSION.SDK_INT >= 33 &&
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return ReminderNotificationStatus.PERMISSION_REQUIRED
        }
        if (!compatManager.areNotificationsEnabled()) {
            return ReminderNotificationStatus.APP_BLOCKED
        }
        if (Build.VERSION.SDK_INT >= 26 &&
            notificationManager.getNotificationChannel(CHANNEL_ID)?.importance ==
            NotificationManager.IMPORTANCE_NONE
        ) {
            return ReminderNotificationStatus.CHANNEL_BLOCKED
        }
        return ReminderNotificationStatus.AVAILABLE
    }

    fun channelImportance(): Int? =
        if (Build.VERSION.SDK_INT >= 26) {
            notificationManager.getNotificationChannel(CHANNEL_ID)?.importance
        } else {
            null
        }

    @SuppressLint("MissingPermission")
    fun post(
        message: ReminderMessage,
        notificationId: Int = notificationId(message.category),
    ): ReminderPostResult {
        ensureChannel()
        val currentStatus = status()
        if (currentStatus != ReminderNotificationStatus.AVAILABLE) {
            Log.i(TAG, "Notification skipped status=$currentStatus")
            return ReminderPostResult.Skipped(currentStatus)
        }
        return runCatching {
            compatManager.notify(notificationId, buildNotification(message))
            Log.i(TAG, "Notification submitted id=$notificationId channel=$CHANNEL_ID")
            ReminderPostResult.Posted
        }.getOrElse {
            Log.e(TAG, "Notification submission failed id=$notificationId", it)
            ReminderPostResult.Failed(it)
        }
    }

    fun cancel(notificationId: Int = NOTIFICATION_ID) {
        compatManager.cancel(notificationId)
    }

    fun cancelAllEngagementNotifications() {
        listOf(NOTIFICATION_ID, DAILY_NOTIFICATION_ID, STREAK_NOTIFICATION_ID, UNFINISHED_NOTIFICATION_ID,
            CHAMPIONSHIP_NOTIFICATION_ID)
            .forEach(compatManager::cancel)
    }

    fun appSettingsIntent(): Intent =
        Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, appContext.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    fun channelSettingsIntent(): Intent =
        if (Build.VERSION.SDK_INT >= 26) {
            Intent(android.provider.Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                putExtra(android.provider.Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        } else {
            appSettingsIntent()
        }

    private fun buildNotification(message: ReminderMessage): android.app.Notification =
        NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_sudoku)
            .setLargeIcon(BitmapFactory.decodeResource(
                appContext.resources, R.drawable.paper_logo_mark
            ))
            .setContentTitle(message.title)
            .setContentText(message.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    appContext,
                    0,
                    Intent(appContext, MainActivity::class.java).apply {
                        message.destination?.let { putExtra(MainActivity.NOTIFICATION_ROUTE_EXTRA, it) }
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .build()

    companion object {
        private const val TAG = "PaperSudoku.Notification"
        const val CHANNEL_ID = "sudoku_reminders"
        const val NOTIFICATION_ID = 2401
        const val DAILY_NOTIFICATION_ID = 2403
        const val STREAK_NOTIFICATION_ID = 2404
        const val UNFINISHED_NOTIFICATION_ID = 2405
        const val CHAMPIONSHIP_NOTIFICATION_ID = 2406
        const val CHANNEL_NAME = "Sudoku reminders"
        const val CHANNEL_DESCRIPTION = "Friendly reminders to return to a Sudoku puzzle"

        private fun notificationId(category: com.paper.sudoku.domain.retention.EngagementCategory): Int =
            when (category) {
                com.paper.sudoku.domain.retention.EngagementCategory.DAILY -> DAILY_NOTIFICATION_ID
                com.paper.sudoku.domain.retention.EngagementCategory.STREAK -> STREAK_NOTIFICATION_ID
                com.paper.sudoku.domain.retention.EngagementCategory.UNFINISHED -> UNFINISHED_NOTIFICATION_ID
                com.paper.sudoku.domain.retention.EngagementCategory.COMEBACK -> NOTIFICATION_ID
                com.paper.sudoku.domain.retention.EngagementCategory.CHAMPIONSHIP -> CHAMPIONSHIP_NOTIFICATION_ID
            }
    }
}
