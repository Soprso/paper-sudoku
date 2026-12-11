package com.paper.sudoku.presentation.statistics

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.domain.model.StatisticsOverview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

data class StatisticsUiState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val overview: StatisticsOverview? = null,
    val recentCompletions: List<CompletedGameEntity> = emptyList()
)

class StatisticsViewModel(
    private val repository: StatisticsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(StatisticsUiState())
    val state: StateFlow<StatisticsUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        refresh()
    }

    fun refresh() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = _state.value.overview == null, error = null)
            try {
                val overview = repository.overview(LocalDate.now())
                val completions = repository.recentCompletions()
                _state.value = StatisticsUiState(
                    isLoading = false,
                    overview = overview,
                    recentCompletions = completions
                )
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = error.message ?: "Statistics could not be loaded."
                )
            }
        }
    }

    companion object {
        fun factory(app: SudokuApplication): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return StatisticsViewModel(app.statisticsRepository) as T
            }
        }
    }
}
