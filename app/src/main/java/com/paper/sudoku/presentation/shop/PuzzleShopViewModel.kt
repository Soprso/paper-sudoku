package com.paper.sudoku.presentation.shop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PuzzleShopUiState(
    val isLoading: Boolean = true,
    val solvedPuzzleIds: Set<String> = emptySet(),
    val grandfatheredPuzzleIds: Set<String> = emptySet(),
    val vaultPurchased: Boolean = false,
    val ownerPartition: String = "guest",
    val totalPuzzles: Int = ShopPuzzleCatalog.all.size,
    val completedCount: Int = 0
)

internal fun PuzzleShopUiState.withLoadedShopProgress(
    solvedPuzzleIds: Set<String>,
    grandfatheredPuzzleIds: Set<String>,
    totalPuzzles: Int,
    completedCount: Int
) = copy(
    isLoading = false,
    solvedPuzzleIds = solvedPuzzleIds,
    grandfatheredPuzzleIds = grandfatheredPuzzleIds,
    totalPuzzles = totalPuzzles,
    completedCount = completedCount
)

/**
 * Reads the permanent Shop completion records and maps them back to the
 * catalogue's stable puzzle ids.
 *
 * Solved status is never stored in a separate flag: it is derived from the
 * existing `completed_games` rows, exactly like lifetime score and
 * achievements. Clearing a session for replay therefore cannot erase it.
 */
class PuzzleShopViewModel(
    private val gameRepository: GameRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PuzzleShopUiState())
    val state: StateFlow<PuzzleShopUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        refresh()
        viewModelScope.launch {
            settingsRepository.challengeVaultAccess.collect { access ->
                _state.update {
                    it.copy(
                        vaultPurchased = access.vaultPurchased
                    )
                }
            }
        }
        viewModelScope.launch {
            settingsRepository.activePartition.collect { owner ->
                if (_state.value.ownerPartition != owner) {
                    loadJob?.cancel()
                    _state.value = PuzzleShopUiState(
                        ownerPartition = owner,
                        totalPuzzles = ShopPuzzleCatalog.all.size
                    )
                    refresh()
                }
            }
        }
    }

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            val ownerAtStart = _state.value.ownerPartition
            val solvedGrids = runCatching { gameRepository.completedShopGrids() }
                .getOrDefault(emptySet())
            val unfinishedGrids = runCatching { gameRepository.unfinishedShopGrids() }
                .getOrDefault(emptySet())
            if (_state.value.ownerPartition != ownerAtStart) return@launch
            val solvedIds = ShopPuzzleCatalog.all.asSequence()
                .filter { it.grid in solvedGrids }
                .map { it.id }
                .toSet()
            _state.update {
                it.withLoadedShopProgress(
                    solvedPuzzleIds = solvedIds,
                    grandfatheredPuzzleIds = ShopPuzzleCatalog.all.asSequence()
                        .filter { puzzle -> puzzle.grid in unfinishedGrids || puzzle.grid in solvedGrids }
                        .map { puzzle -> puzzle.id }
                        .toSet(),
                    totalPuzzles = ShopPuzzleCatalog.all.size,
                    completedCount = solvedIds.size
                )
            }
        }
    }

    companion object {
        fun factory(app: SudokuApplication): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PuzzleShopViewModel(app.gameRepository, app.settingsRepository) as T
                }
            }
    }
}
