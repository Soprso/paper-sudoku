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
import com.paper.sudoku.data.retention.ReminderScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val settingsRepository: SettingsRepository,
    private val statisticsRepository: StatisticsRepository,
    private val cloudSync: CloudSyncCoordinator,
    private val reminderScheduler: ReminderScheduler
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
            runCatching {
                settingsRepository.setRemindersEnabled(enabled)
                if (enabled) reminderScheduler.reschedule() else reminderScheduler.cancel()
            }.onFailure { _message.value = it.message ?: "Reminder settings could not be saved." }
        }
    }

    fun setReminderFrequency(frequency: ReminderFrequency) {
        viewModelScope.launch {
            runCatching {
                settingsRepository.setReminderFrequency(frequency)
                if (settings.value.remindersEnabled) reminderScheduler.reschedule()
            }.onFailure { _message.value = it.message ?: "Reminder frequency could not be saved." }
        }
    }

    fun markNotificationPermissionAsked() =
        viewModelScope.launch { settingsRepository.setNotificationPermissionAsked(true) }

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
                    app.reminderScheduler
                ) as T
            }
        }
    }
}
