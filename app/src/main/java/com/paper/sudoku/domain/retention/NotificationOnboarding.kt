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
