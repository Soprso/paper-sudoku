package com.paper.sudoku.presentation.shop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PuzzleShopUiState(
    val isLoading: Boolean = true,
    val solvedPuzzleIds: Set<String> = emptySet(),
    val totalPuzzles: Int = ShopPuzzleCatalog.all.size,
    val completedCount: Int = 0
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
    private val gameRepository: GameRepository
) : ViewModel() {

    private val _state = MutableStateFlow(PuzzleShopUiState())
    val state: StateFlow<PuzzleShopUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            val solvedGrids = runCatching { gameRepository.completedShopGrids() }
                .getOrDefault(emptySet())
            val solvedIds = ShopPuzzleCatalog.all.asSequence()
                .filter { it.grid in solvedGrids }
                .map { it.id }
                .toSet()
            _state.value = PuzzleShopUiState(
                isLoading = false,
                solvedPuzzleIds = solvedIds,
                totalPuzzles = ShopPuzzleCatalog.all.size,
                completedCount = solvedIds.size
            )
        }
    }

    companion object {
        fun factory(app: SudokuApplication): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return PuzzleShopViewModel(app.gameRepository) as T
                }
            }
    }
}
