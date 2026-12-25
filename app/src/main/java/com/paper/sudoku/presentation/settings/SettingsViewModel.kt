package com.paper.sudoku.presentation.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.cloud.CloudSyncCoordinator
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.AppFont
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.domain.retention.ReminderFrequency
import com.paper.sudoku.domain.retention.EngagementCategory
import com.paper.sudoku.data.retention.ReminderScheduler
import com.paper.sudoku.data.retention.ReminderNotificationManager
import com.paper.sudoku.data.retention.ReminderNotificationStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val statisticsRepository: StatisticsRepository,
    private val cloudSync: CloudSyncCoordinator,
    private val reminderScheduler: ReminderScheduler,
    private val reminderNotificationManager: ReminderNotificationManager
) : ViewModel() {

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    private val _isResetting = MutableStateFlow(false)
    val isResetting: StateFlow<Boolean> = _isResetting.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()
    private val _notificationStatus = MutableStateFlow(ReminderNotificationStatus.PERMISSION_REQUIRED)
    val notificationStatus: StateFlow<ReminderNotificationStatus> = _notificationStatus.asStateFlow()
    private val _nextReminderAt = MutableStateFlow<Long?>(null)
    val nextReminderAt: StateFlow<Long?> = _nextReminderAt.asStateFlow()
    private val reminderMutationMutex = Mutex()
    private var permissionRequestActive = false

    fun setSound(enabled: Boolean) = request { settingsRepository.setSoundEnabled(enabled) }

    fun setHaptics(enabled: Boolean) = request { settingsRepository.setHapticsEnabled(enabled) }

    fun setHighlightMatching(enabled: Boolean) =
        request { settingsRepository.setHighlightMatchingNumbers(enabled) }

    fun setHighlightMistakes(enabled: Boolean) =
        request { settingsRepository.setHighlightMistakes(enabled) }

    fun setConflictWarnings(enabled: Boolean) =
        request { settingsRepository.setImmediateConflictWarnings(enabled) }

    fun setAutoRemoveNotes(enabled: Boolean) =
        request { settingsRepository.setAutoRemoveConflictingNotes(enabled) }

    fun setMistakeLimit(limit: Int) = request { settingsRepository.setMistakeLimit(limit) }

    fun setThemeMode(mode: ThemeMode) = request { settingsRepository.setThemeMode(mode) }

    fun setRemindersEnabled(enabled: Boolean) {
        viewModelScope.launch {
            reminderMutationMutex.withLock {
                runCatching {
                    if (!enabled) permissionRequestActive = false
                    if (enabled) {
                        permissionRequestActive = false
                        reminderNotificationManager.ensureChannel()
                        if (reminderNotificationManager.status() != ReminderNotificationStatus.AVAILABLE) {
                            refreshNotificationStatus()
                            return@runCatching
                        }
                    }
                    settingsRepository.setRemindersEnabled(enabled)
                    if (enabled) reminderScheduler.reschedule("settings enabled")
                    else reminderScheduler.cancel("settings disabled")
                    refreshNotificationStatus()
                }.onFailure { _message.value = it.message ?: "Reminder settings could not be saved." }
            }
        }
    }

    fun setReminderFrequency(frequency: ReminderFrequency) {
        viewModelScope.launch {
            runCatching {
                settingsRepository.setReminderFrequency(frequency)
                if (settings.value.remindersEnabled) reminderScheduler.reschedule("frequency changed")
            }.onFailure { _message.value = it.message ?: "Reminder frequency could not be saved." }
        }
    }

    fun setEngagementCategory(category: String, enabled: Boolean) {
        viewModelScope.launch {
            reminderMutationMutex.withLock {
                settingsRepository.setEngagementCategoryEnabled(category, enabled)
                if (settings.value.remindersEnabled) reminderScheduler.reschedule("category changed")
            }
        }
    }

    fun setChampionshipNotifications(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.setChampionshipNotificationsEnabled(enabled)
            if (settings.value.remindersEnabled) reminderScheduler.reschedule("championship notifications changed")
        }
    }

    fun setQuietHours(enabled: Boolean, startMinutes: Int = 22 * 60, endMinutes: Int = 8 * 60) {
        viewModelScope.launch {
            settingsRepository.setQuietHours(enabled, startMinutes, endMinutes)
            reminderScheduler.reschedule("quiet hours changed")
        }
    }

    fun setDailyReminderMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setDailyReminderMinutes(minutes)
            reminderScheduler.reschedule("daily reminder time changed")
        }
    }

    fun markNotificationPermissionAsked() {
        permissionRequestActive = true
        viewModelScope.launch { settingsRepository.setNotificationPermissionAsked(true) }
    }

    fun handleNotificationPermissionResult(granted: Boolean) {
        viewModelScope.launch {
            reminderMutationMutex.withLock {
                if (!permissionRequestActive) {
                    refreshNotificationStatus()
                    return@withLock
                }
                permissionRequestActive = false
                runCatching {
                    if (granted && reminderNotificationManager.status() ==
                        ReminderNotificationStatus.AVAILABLE
                    ) {
                        settingsRepository.setRemindersEnabled(true)
                        reminderScheduler.reschedule("permission granted")
                    } else {
                        settingsRepository.setRemindersEnabled(false)
                        reminderScheduler.cancel("permission denied or unavailable")
                        if (!granted) {
                            _message.value = "Notifications are off, so Sudoku reminders remain disabled."
                        }
                    }
                    refreshNotificationStatus()
                }.onFailure {
                    _message.value = it.message ?: "Reminder permission could not be saved."
                }
            }
        }
    }

    fun refreshNotificationStatus() {
        reminderNotificationManager.ensureChannel()
        _notificationStatus.value = reminderNotificationManager.status()
        viewModelScope.launch {
            val state = settingsRepository.reminderState()
            val delay = state.frequency.delaysMillis.getOrNull(state.lastReminderStage + 1)
            _nextReminderAt.value = delay?.let { state.lastActivityAt + it }
        }
    }

    fun openNotificationSettings(context: android.content.Context) {
        context.startActivity(reminderNotificationManager.channelSettingsIntent())
    }

    fun sendDebugNotification() {
        viewModelScope.launch {
            runCatching { reminderScheduler.sendDebugNotification() }
                .onFailure { _message.value = it.message ?: "Test notification failed." }
        }
    }

    fun scheduleDebugBackgroundTest() {
        viewModelScope.launch {
            runCatching { reminderScheduler.scheduleDebugBackgroundTest() }
                .onFailure { _message.value = it.message ?: "Background reminder test failed." }
        }
    }

    fun previewDebugCategory(category: EngagementCategory) {
        viewModelScope.launch {
            runCatching { reminderScheduler.sendDebugCategoryNotification(category) }
                .onFailure { _message.value = it.message ?: "Category preview failed." }
        }
    }

    fun scheduleDebugCategory(category: EngagementCategory) {
        viewModelScope.launch {
            runCatching { reminderScheduler.scheduleDebugCategoryBackgroundTest(category) }
                .onFailure { _message.value = it.message ?: "Category background test failed." }
        }
    }

    fun scheduleDebugEligibility(category: EngagementCategory) {
        viewModelScope.launch {
            runCatching { reminderScheduler.scheduleDebugEligibilityTest(category) }
                .onFailure { _message.value = it.message ?: "Eligibility test failed." }
        }
    }

    // Appearance is device-local: no cloud sync request or per-account timestamp.
    fun setFontStyle(font: AppFont) {
        viewModelScope.launch {
            runCatching { settingsRepository.setFontStyle(font) }
                .onFailure { _message.value = "This font preference could not be saved." }
        }
    }

    fun resetStatistics() {
        if (_isResetting.value) return
        viewModelScope.launch {
            _isResetting.value = true
            try {
                statisticsRepository.clearStatistics()
                // A deliberate reset must also apply to the optional cloud
                // backup, otherwise the next merge would restore the rows.
                runCatching { cloudSync.clearCloudProgress() }
                _message.value = "Statistics have been reset."
            } catch (error: Exception) {
                _message.value = error.message ?: "Statistics could not be reset."
            } finally {
                _isResetting.value = false
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun request(block: suspend () -> Unit) {
        viewModelScope.launch {
            runCatching { block() }
                .onSuccess { cloudSync.requestSync() }
                .onFailure {
                    _message.value = it.message ?: "This setting could not be saved."
                }
        }
    }

    companion object {
        fun factory(app: SudokuApplication): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return SettingsViewModel(
                    app.settingsRepository,
                    app.statisticsRepository,
                    app.cloudSync,
                    app.reminderScheduler,
                    app.reminderNotificationManager
                ) as T
            }
        }
    }
}
