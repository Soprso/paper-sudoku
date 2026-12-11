package com.paper.sudoku.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.model.ContinueInfo
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.LevelProgress
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate

data class DailyUi(
    val difficulty: Difficulty,
    val completed: Boolean,
    val inProgress: Boolean,
    val elapsedMillis: Long,
    val progress: Float,
    val sessionKey: String
)

data class LevelUi(
    val progress: LevelProgress
) {
    val difficulty: Difficulty get() = progress.difficulty
    val currentLevel: Int get() = progress.currentLevel
    val chapterPercent: Int get() = progress.chapterPercent
    val chapter: Int get() = progress.chapter
    val completedLevels: Set<Int> get() = progress.completedLevels
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val date: LocalDate = LocalDate.now(),
    val daily: DailyUi? = null,
    val levels: Map<Difficulty, LevelUi> = emptyMap(),
    val continueGame: ContinueInfo? = null,
    val activeGames: Map<Difficulty, ContinueInfo> = emptyMap(),
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val showDailyPrompt: Boolean = false
)

class HomeViewModel(
    private val puzzleRepository: PuzzleRepository,
    private val gameRepository: GameRepository,
    private val statisticsRepository: StatisticsRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    private var loadJob: Job? = null

    /**
     * Sticky flag for the daily invitation. It is set once when the prompt
     * becomes due for the day (and the date is persisted immediately) and
     * stays true across refreshes until the user dismisses it or completes
     * today's puzzle.
     */
    private var dailyPromptActive = false

    init {
        refresh(force = true)
        viewModelScope.launch { evaluateDailyPrompt() }
        viewModelScope.launch {
            while (isActive) {
                delay(60_000)
                if (LocalDate.now() != _state.value.date) {
                    refresh(force = true)
                    evaluateDailyPrompt()
                }
            }
        }
    }

    fun refresh(force: Boolean = false) {
        if (!force && loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update {
                it.copy(
                    isLoading = it.daily == null && it.levels.isEmpty(),
                    isRefreshing = it.daily != null,
                    error = null
                )
            }
            try {
                val today = LocalDate.now()
                val dailyPuzzle = puzzleRepository.getOrCreateDailyPuzzle(today)
                val dailyKey = GameRepository.dailySessionKey(today)
                val dailySession = gameRepository.getSessionByKey(dailyKey)
                val daily = buildDailyUi(dailyPuzzle.difficulty, dailySession, dailyKey)

                val levels = Difficulty.entries.associateWith { difficulty ->
                    LevelUi(statisticsRepository.levelProgress(difficulty))
                }

                val activeGames = Difficulty.entries.associateWith { difficulty ->
                    gameRepository.getActiveSessionByDifficulty(difficulty)?.toContinueInfo()
                }.filter { it.value != null }.mapValues { it.value!! }
                val streak = statisticsRepository.currentStreak(today)
                val longest = statisticsRepository.overview(today).longestStreak
                if (daily.completed) {
                    dailyPromptActive = false
                }
                _state.value = HomeUiState(
                    isLoading = false,
                    isRefreshing = false,
                    error = null,
                    date = today,
                    daily = daily,
                    levels = levels,
                    continueGame = null,
                    activeGames = activeGames,
                    currentStreak = streak,
                    longestStreak = longest,
                    showDailyPrompt = dailyPromptActive
                )
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = error.message ?: "Could not prepare today's puzzle."
                    )
                }
            }
        }
    }

    /**
     * Decides whether today's daily invitation should be shown.
     *
     * It is shown at most once per calendar day. The moment it becomes due,
     * the date is persisted, so resuming the app, returning to Home or
     * switching tabs on the same day will not show it again. Completing
     * today's puzzle also keeps it hidden for the rest of the day.
     */
    private suspend fun evaluateDailyPrompt() {
        val today = LocalDate.now()
        val lastShown = settingsRepository.dailyPromptLastShownDate.first()
        val completed = isDailyPuzzleCompleted(today)
        dailyPromptActive = lastShown != today && !completed
        if (dailyPromptActive) {
            settingsRepository.markDailyPromptShown(today)
        }
        _state.update { it.copy(showDailyPrompt = dailyPromptActive) }
    }

    private suspend fun isDailyPuzzleCompleted(today: LocalDate): Boolean {
        val session = gameRepository.getSessionByKey(GameRepository.dailySessionKey(today))
        val status = session?.status?.let { runCatching { GameStatus.valueOf(it) }.getOrNull() }
        return status == GameStatus.COMPLETED
    }

    /** Hides the invitation without navigating. The date was already marked, so it will not reappear today. */
    fun dismissDailyPrompt() {
        dailyPromptActive = false
        _state.update { it.copy(showDailyPrompt = false) }
    }

    private fun buildDailyUi(
        difficulty: Difficulty,
        session: GameSessionEntity?,
        sessionKey: String
    ): DailyUi {
        val status = session?.status?.let { runCatching { GameStatus.valueOf(it) }.getOrNull() }
        val progress = if (session == null) {
            0f
        } else {
            val filled = session.playerGrid.count { it in '1'..'9' }
            val clues = session.initialGrid.count { it in '1'..'9' }
            val solvable = (81 - clues).coerceAtLeast(1)
            ((filled - clues).coerceAtLeast(0).toFloat() / solvable).coerceIn(0f, 1f)
        }
        return DailyUi(
            difficulty = difficulty,
            completed = status == GameStatus.COMPLETED,
            inProgress = status == GameStatus.IN_PROGRESS,
            elapsedMillis = session?.elapsedMillis ?: 0L,
            progress = if (status == GameStatus.COMPLETED) 1f else progress,
            sessionKey = sessionKey
        )
    }

    private fun GameSessionEntity.toContinueInfo(): ContinueInfo {
        val mode = GameMode.fromStorage(mode)
        val level = level
        val filled = playerGrid.count { it in '1'..'9' }
        return ContinueInfo(
            sessionKey = sessionKey,
            difficulty = Difficulty.fromStorage(difficulty),
            level = level,
            mode = mode,
            elapsedMillis = elapsedMillis,
            filledCells = filled
        )
    }

    companion object {
        fun factory(app: SudokuApplication): androidx.lifecycle.ViewModelProvider.Factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return HomeViewModel(
                    puzzleRepository = app.puzzleRepository,
                    gameRepository = app.gameRepository,
                    statisticsRepository = app.statisticsRepository,
                    settingsRepository = app.settingsRepository
                ) as T
            }
        }
    }
}
