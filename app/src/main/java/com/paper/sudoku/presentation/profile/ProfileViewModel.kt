package com.paper.sudoku.presentation.profile

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.auth.SignInCancelledException
import com.paper.sudoku.data.cloud.AuthSession
import com.paper.sudoku.data.cloud.CloudAccount
import com.paper.sudoku.data.cloud.CloudSyncCoordinator
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.data.cloud.GuestClaimNotice
import com.paper.sudoku.data.cloud.GuestImportPrompt
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.domain.model.ProfileStatistics
import com.paper.sudoku.domain.model.StatisticsOverview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.time.LocalDate

data class ProfileUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val overview: StatisticsOverview? = null,
    val stats: ProfileStatistics? = null,
    val history: ProfileHistory? = null,
    val profile: PlayerProfile = PlayerProfile(),
    val achievements: AchievementUiState? = null,
    val challengeVaultPurchased: Boolean = false,
    /** Null while signed out. */
    val account: CloudAccount? = null,
    val syncState: CloudSyncState = CloudSyncState.SignedOut,
    /** A one-time consent request to copy guest progress into the account. */
    val guestImportPrompt: GuestImportPrompt? = null,
    /** Informational notice for accounts that do not own the guest partition. */
    val guestClaimNotice: GuestClaimNotice? = null,
    /** Sign-in specific message; sync status is shown separately. */
    val authError: String? = null
)

/**
 * Profile state combines the existing statistics repository (unchanged
 * calculations) with the locally stored player identity. It never writes
 * completion records, so scores and history remain untouched.
 *
 * The optional Google account and sync status are additive: signed out, the
 * screen behaves exactly as before.
 */
class ProfileViewModel(
    private val statisticsRepository: StatisticsRepository,
    private val settingsRepository: SettingsRepository,
    private val achievementsRepository: AchievementsRepository,
    private val authRepository: AuthSession,
    private val cloudSync: CloudSyncCoordinator
) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        // A pending online match can settle while Profile is already visible.
        viewModelScope.launch {
            settingsRepository.updates.map { it.owner to it.value("score") }.distinctUntilChanged().drop(1)
                .collect { (owner, id) ->
                    if (id != null && cloudSync.activePartition.value == owner) {
                        loadJob?.cancel()
                        refresh()
                    }
                }
        }
        viewModelScope.launch {
            settingsRepository.playerProfile.collect { profile ->
                _state.update { it.copy(profile = profile) }
            }
        }
        viewModelScope.launch {
            settingsRepository.challengeVaultAccess.collect { access ->
                _state.update { it.copy(challengeVaultPurchased = access.vaultPurchased) }
            }
        }
        viewModelScope.launch {
            authRepository.currentAccount.collect { account ->
                if (com.paper.sudoku.BuildConfig.DEBUG) {
                    android.util.Log.i(
                        "PaperAuthState",
                        "profileAccountPresent=${account != null}"
                    )
                }
                _state.update {
                    if (it.account?.uid == account?.uid) it.copy(account = account)
                    else it.copy(account = account, overview = null, stats = null, history = null, achievements = null, isLoading = true)
                }
                if (PartitionIds.normalize(account?.uid) == cloudSync.activePartition.value &&
                    _state.value.overview == null) refresh()
                // Account display updated; partition reload is driven by activePartition flow.
            }
        }
        viewModelScope.launch {
            cloudSync.activePartition.collect { activeOwner ->
                // Reload only when the active partition owner actually changes.
                // This runs after PartitionManager has switched the partition,
                // avoiding the race where auth state fires before partition activation.
                reloadForActivePartition()
            }
        }
        viewModelScope.launch {
            cloudSync.state.collect { syncState ->
                _state.update { it.copy(syncState = syncState) }
                if (syncState == CloudSyncState.FullySynchronized) {
                    loadJob?.cancel()
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            cloudSync.guestImportPrompt.collect { prompt ->
                _state.update { it.copy(guestImportPrompt = prompt) }
            }
        }
        viewModelScope.launch {
            cloudSync.guestClaimNotice.collect { notice ->
                _state.update { it.copy(guestClaimNotice = notice) }
            }
        }
        refresh()
    }

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            val owner = cloudSync.activePartition.value
            _state.update { it.copy(isLoading = it.overview == null, error = null) }
            try {
                val overview = statisticsRepository.overview(LocalDate.now())
                val stats = statisticsRepository.profileStatistics()
                // Project only dated results. Keep grids and other Room fields out of UI state.
                val history = runCatching {
                    withContext(Dispatchers.Default) {
                        val rows = statisticsRepository.recentCompletions()
                        check(rows.all { it.ownerUid == owner })
                        ProfileHistory.from(rows, stats)
                    }
                }.getOrNull()
                ensureActive()
                // Recognise historical progress and surface any pending unlocks.
                val achievements = runCatching {
                    achievementsRepository.evaluate(LocalDate.now(), expectedOwner = owner, refreshCredits = true)
                }.getOrNull()
                ensureActive()
                if (owner != cloudSync.activePartition.value ||
                    owner != PartitionIds.normalize(authRepository.currentAccount.value?.uid)) return@launch
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = null,
                        overview = overview.copy(totalScore = achievements?.rank?.score ?: overview.totalScore),
                        stats = stats,
                        history = history,
                        achievements = achievements
                    )
                }
            } catch (error: Exception) {
                ensureActive()
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "Profile could not be loaded."
                    )
                }
            }
        }
    }

    /**
     * Starts the system Google account picker. This is only ever called from the
     * explicit Profile card tap; nothing signs in automatically.
     */
    fun signIn(context: Context) {
        if (_state.value.account != null) return
        cloudSync.onSignInStarted()
        _state.update { it.copy(authError = null) }
        viewModelScope.launch {
            authRepository.signIn(context).onFailure { error ->
                cloudSync.onSignInFailed()
                // A dismissed picker is not an error worth alarming the player.
                _state.update {
                    it.copy(
                        authError = if (error is SignInCancelledException) {
                            null
                        } else {
                            error.message ?: "Sign-in could not be completed."
                        }
                    )
                }
            }
        }
    }

    /**
     * Ends the cloud session only. Local progress, profile and any existing
     * cloud documents stay exactly as they are.
     */
    fun signOut(context: Context) {
        viewModelScope.launch {
            authRepository.signOut(context)
            _state.update { it.copy(authError = null) }
            // Partition reload is driven by the activePartition flow observer,
            // which fires after PartitionManager switches to the guest partition.
        }
    }

    fun retrySync() {
        cloudSync.retry()
    }

    /** Copies guest progress into the newly signed-in account. */
    fun importGuestProgress() {
        val job = cloudSync.importGuestData() ?: return
        viewModelScope.launch {
            job.join()
            reloadForActivePartition()
        }
    }

    /** Keeps guest progress separate from the newly signed-in account. */
    fun keepGuestSeparate() {
        cloudSync.keepGuestSeparate()
    }

    /** Dismisses the informational guest-ownership notice. */
    fun dismissGuestClaimNotice() {
        cloudSync.dismissGuestClaimNotice()
    }

    private fun reloadForActivePartition() {
        loadJob?.cancel()
        loadJob = null
        // Hide the previous partition's numbers immediately; the repository
        // reload below runs against the newly active owner.
        _state.update {
            it.copy(overview = null, stats = null, history = null, achievements = null, isLoading = true)
        }
        refresh()
    }

    fun updateName(name: String) {
        viewModelScope.launch {
            settingsRepository.setPlayerName(name)
            cloudSync.requestSync()
        }
    }

    fun updateAvatar(avatarId: String) {
        viewModelScope.launch {
            settingsRepository.setPlayerAvatar(avatarId)
            cloudSync.requestSync()
        }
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
                        achievementsRepository = app.achievementsRepository,
                        authRepository = app.authRepository,
                        cloudSync = app.cloudSync
                    ) as T
                }
            }
    }
}
