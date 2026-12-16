package com.paper.sudoku.retention

import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.retention.NotificationOnboarding
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationOnboardingTest {
    @Test
    fun freshAndroid13UserSeesIntroduction() {
        assertTrue(NotificationOnboarding.shouldShow(true, false, AppSettings()))
    }

    @Test
    fun grantedPermissionSkipsIntroduction() {
        assertFalse(NotificationOnboarding.shouldShow(true, true, AppSettings()))
    }

    @Test
    fun maybeLaterOrDeniedChoiceDoesNotRepeat() {
        assertFalse(NotificationOnboarding.shouldShow(true, false, AppSettings(notificationOnboardingCompleted = true)))
        assertFalse(NotificationOnboarding.shouldShow(true, false, AppSettings(notificationPermissionAsked = true)))
    }

    @Test
    fun existingManualPreferenceIsPreserved() {
        assertFalse(NotificationOnboarding.shouldShow(true, false, AppSettings(remindersPreferenceSet = true)))
    }

    @Test
    fun preAndroid13DoesNotNeedRuntimeIntroduction() {
        assertFalse(NotificationOnboarding.shouldShow(false, false, AppSettings()))
    }
}
