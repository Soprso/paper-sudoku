package com.paper.sudoku.presentation.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.domain.model.ProfileStatistics
import com.paper.sudoku.domain.model.StatisticsOverview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ProfileUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val overview: StatisticsOverview? = null,
    val stats: ProfileStatistics? = null,
    val profile: PlayerProfile = PlayerProfile(),
    val achievements: AchievementUiState? = null
)

/**
 * Profile state combines the existing statistics repository (unchanged
 * calculations) with the locally stored player identity. It never writes
 * completion records, so scores and history remain untouched.
 */
class ProfileViewModel(
    private val statisticsRepository: StatisticsRepository,
    private val settingsRepository: SettingsRepository,
    private val achievementsRepository: AchievementsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            settingsRepository.playerProfile.collect { profile ->
                _state.update { it.copy(profile = profile) }
            }
        }
        refresh()
    }

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = it.overview == null, error = null) }
            try {
                val overview = statisticsRepository.overview(LocalDate.now())
                val stats = statisticsRepository.profileStatistics()
                // Recognise historical progress and surface any pending unlocks.
                val achievements = runCatching {
                    achievementsRepository.evaluate(LocalDate.now())
                }.getOrNull()
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = null,
                        overview = overview,
                        stats = stats,
                        achievements = achievements
                    )
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "Profile could not be loaded."
                    )
                }
            }
        }
    }

    fun updateName(name: String) {
        viewModelScope.launch { settingsRepository.setPlayerName(name) }
    }

    fun updateAvatar(avatarId: String) {
        viewModelScope.launch { settingsRepository.setPlayerAvatar(avatarId) }
    }

    /**
     * Removes a shown unlock notification. The unlocked badge itself stays
     * earned; only the one-time notification is cleared.
     */
    fun dismissAchievementNotification(achievementId: String) {
        viewModelScope.launch {
            achievementsRepository.dismissNotification(achievementId)
            _state.update { current ->
                val achievements = current.achievements ?: return@update current
                current.copy(
                    achievements = achievements.copy(
                        pendingNotifications = achievements.pendingNotifications
                            .filterNot { it.definition.id == achievementId }
                    )
                )
            }
        }
    }

    companion object {
        fun factory(app: SudokuApplication): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return ProfileViewModel(
                        statisticsRepository = app.statisticsRepository,
                        settingsRepository = app.settingsRepository,
                        achievementsRepository = app.achievementsRepository
                    ) as T
                }
            }
    }
}
