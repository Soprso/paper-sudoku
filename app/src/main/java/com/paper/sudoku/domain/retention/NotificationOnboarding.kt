package com.paper.sudoku.domain.retention

import com.paper.sudoku.domain.model.AppSettings

object NotificationOnboarding {
    fun shouldShow(
        supportsRuntimePermission: Boolean,
        permissionGranted: Boolean,
        settings: AppSettings
    ): Boolean =
        supportsRuntimePermission &&
            !permissionGranted &&
            !settings.notificationOnboardingCompleted &&
            !settings.notificationPermissionAsked &&
            !settings.remindersPreferenceSet
}

internal enum class StartupPopup { NONE, NOTIFICATION, DAILY }

internal fun startupPopup(homeReady: Boolean, permissionPending: Boolean,
                          notify: Boolean, daily: Boolean) = when {
    !homeReady || permissionPending -> StartupPopup.NONE
    notify -> StartupPopup.NOTIFICATION
    daily -> StartupPopup.DAILY
    else -> StartupPopup.NONE
}
