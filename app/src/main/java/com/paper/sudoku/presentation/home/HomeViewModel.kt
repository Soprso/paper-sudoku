package com.paper.sudoku.presentation.home

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.entity.CompletedGameEntity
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
import kotlinx.coroutines.flow.drop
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

/**
 * Classified database error categories for user-facing guidance.
 * Preserves the original exception for logging and debugging.
 */
sealed interface DbError {
    /** User-facing title for the error card. */
    val title: String
    /** User-facing guidance message. */
    val message: String
    /** Whether the error is likely transient and a retry may succeed. */
    val isTransient: Boolean

    data class Corruption(
        override val title: String = "Saved data could not be read",
        override val message: String = "The app could not safely open your saved games. Your data has been preserved. Please avoid uninstalling the app and contact support if this persists.",
        override val isTransient: Boolean = false,
        val cause: Throwable
    ) : DbError

    data class Locked(
        override val title: String = "Database temporarily unavailable",
        override val message: String = "Another process is accessing your game data. Please wait a moment and try again.",
        override val isTransient: Boolean = true,
        val cause: Throwable
    ) : DbError

    data class Storage(
        override val title: String = "Storage issue",
        override val message: String = "Your device may be low on storage space. Please free up some space and try again.",
        override val isTransient: Boolean = true,
        val cause: Throwable
    ) : DbError

    data class Migration(
        override val title: String = "Data upgrade failed",
        override val message: String = "The app could not complete a data upgrade. Your saved games are preserved. Please contact support if this persists.",
        override val isTransient: Boolean = false,
        val cause: Throwable
    ) : DbError

    data class Unknown(
        override val title: String = "Could not prepare today's puzzle",
        override val message: String = "An unexpected problem occurred. Please try again, or contact support if this continues.",
        override val isTransient: Boolean = true,
        val cause: Throwable
    ) : DbError

    companion object {
        /** Classifies a database-related exception into a [DbError]. */
        fun fromException(exception: Exception): DbError {
            // Unwrap common wrapper exceptions
            val cause = exception.cause ?: exception
            val message = cause.message?.lowercase() ?: ""

            return when {
                cause is SQLiteDatabaseCorruptException ->
                    Corruption(cause = cause)

                cause is SQLiteDiskIOException ->
                    // Disk I/O errors often indicate corruption or failing storage
                    if (message.contains("malformed") || message.contains("corrupt")) {
                        Corruption(cause = cause)
                    } else {
                        Unknown(cause = cause)
                    }

                cause is SQLiteFullException ->
                    Storage(cause = cause)

                cause is SQLiteException -> when {
                    // "database is locked" or "database table is locked"
                    message.contains("locked") -> Locked(cause = cause)
                    // Migration-related errors often mention version or migration
                    message.contains("migration") || message.contains("version") ||
                        message.contains("no such table") || message.contains("no such column") ->
                        Migration(cause = cause)
                    // "malformed" or "corrupt" in message
                    message.contains("malformed") || message.contains("corrupt") ->
                        Corruption(cause = cause)
                    // I/O errors
                    message.contains("i/o") || message.contains("io error") ||
                        message.contains("disk") || message.contains("no space") ->
                        Storage(cause = cause)
                    else -> Unknown(cause = cause)
                }

                // Room throws IllegalStateException for schema mismatches
                cause is IllegalStateException -> when {
                    message.contains("migration") || message.contains("version") ||
                        message.contains("schema") || message.contains("identity") ->
                        Migration(cause = cause)
                    else -> Unknown(cause = cause)
                }

                else -> Unknown(cause = cause)
            }
        }
    }
}

enum class HomeLoadStage { START, DAILY, LEVELS, SAVES, READY }

data class HomeUiState(
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    /** Classified database error for tailored guidance. Null if no error or non-database error. */
    val dbError: DbError? = null,
    val date: LocalDate = LocalDate.now(),
    val daily: DailyUi? = null,
    val levels: Map<Difficulty, LevelUi> = emptyMap(),
    val continueGame: ContinueInfo? = null,
    val activeGames: Map<Difficulty, ContinueInfo> = emptyMap(),
    val currentStreak: Int = 0,
    val longestStreak: Int = 0,
    val showDailyPrompt: Boolean = false,
    val showInterruptionNotice: Boolean = false,
    val loadStage: HomeLoadStage = HomeLoadStage.START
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
     * becomes due for the day (persisted only on presentation) and
     * stays true across refreshes until the user dismisses it or completes
     * today's puzzle.
     */
    private var dailyPromptActive = false

    /**
     * Per-run flag so the interruption notice is shown at most once. Once the
     * user dismisses it, it stays hidden for the rest of this app session even
     * if the marker is still set; a fresh launch re-evaluates it.
     */
    private var interruptionNoticeDismissed = false

    init {
        refresh(force = true)
        viewModelScope.launch { evaluateDailyPrompt() }
        viewModelScope.launch {
            // A sign-in or sign-out switches the local partition. Reload the
            // whole Home surface so the previous account's progress is never
            // shown for the new owner.
            settingsRepository.activePartition.drop(1).collect {
                dailyPromptActive = false
                interruptionNoticeDismissed = false
                refresh(force = true)
                evaluateDailyPrompt()
            }
        }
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
                    error = null,
                    dbError = null
                )
            }
            try {
                val today = LocalDate.now()
                val dailyPuzzle = puzzleRepository.getOrCreateDailyPuzzle(today)
                val dailyKey = GameRepository.dailySessionKey(today)
                val dailySession = gameRepository.getSessionByKey(dailyKey)
                val dailyCompletion = gameRepository.getCompletion(dailyKey)
                val daily = buildDailyUi(
                    difficulty = dailyPuzzle.difficulty,
                    session = dailySession,
                    sessionKey = dailyKey,
                    completion = dailyCompletion
                )
                reportInitialLoad(HomeLoadStage.DAILY)

                val levels = Difficulty.entries.associateWith { difficulty ->
                    LevelUi(statisticsRepository.levelProgress(difficulty))
                }
                reportInitialLoad(HomeLoadStage.LEVELS)

                val activeGames = Difficulty.entries.associateWith { difficulty ->
                    gameRepository.getActiveSessionByDifficulty(difficulty)?.toContinueInfo()
                }.filter { it.value != null }.mapValues { it.value!! }
                reportInitialLoad(HomeLoadStage.SAVES)
                val streak = statisticsRepository.currentStreak(today)
                val longest = statisticsRepository.overview(today).longestStreak
                if (daily.completed) {
                    dailyPromptActive = false
                }
                val interruptedGame = interruptedGame(activeGames)
                _state.value = HomeUiState(
                    loadStage = HomeLoadStage.READY,
                    isLoading = false,
                    isRefreshing = false,
                    error = null,
                    dbError = null,
                    date = today,
                    daily = daily,
                    levels = levels,
                    activeGames = activeGames,
                    currentStreak = streak,
                    longestStreak = longest,
                    showDailyPrompt = dailyPromptActive,
                    continueGame = interruptedGame,
                    showInterruptionNotice = interruptedGame != null
                )
            } catch (error: Exception) {
                val dbError = DbError.fromException(error)
                _state.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = dbError.message,
                        dbError = dbError
                    )
                }
            }
        }
    }

    private fun reportInitialLoad(stage: HomeLoadStage) {
        _state.update { if (it.isLoading && stage > it.loadStage) it.copy(loadStage = stage) else it }
    }

    /**
     * Resolves the interruption marker against live sessions for the active
     * partition. The marker is only a crash/unclean-exit signal; the session
     * row remains the source of truth for the exact puzzle and saved state.
     */
    private suspend fun interruptedGame(
        activeGames: Map<Difficulty, ContinueInfo>
    ): ContinueInfo? {
        if (interruptionNoticeDismissed) return null
        val markerKeys = settingsRepository.activeInterruptions.first()
        return activeGames.values
            .filter { it.sessionKey in markerKeys }
            .maxByOrNull { it.lastPlayedAt }
    }

    /**
     * Decides whether today's daily invitation should be shown.
     *
     * It is shown at most once per calendar day. When Home actually presents it,
     * the date is persisted, so resuming the app, returning to Home or
     * switching tabs on the same day will not show it again. Completing
     * today's puzzle also keeps it hidden for the rest of the day.
     */
    private suspend fun evaluateDailyPrompt() {
        val today = LocalDate.now()
        val lastShown = settingsRepository.dailyPromptLastShownDate.first()
        val completed = isDailyPuzzleCompleted(today)
        dailyPromptActive = lastShown != today && !completed
        _state.update { it.copy(showDailyPrompt = dailyPromptActive) }
    }

    fun dailyPromptPresented(date: LocalDate) {
        if (dailyPromptActive && date == LocalDate.now()) {
            viewModelScope.launch { settingsRepository.markDailyPromptShown(date) }
        }
    }

    private suspend fun isDailyPuzzleCompleted(today: LocalDate): Boolean {
        val key = GameRepository.dailySessionKey(today)
        val session = gameRepository.getSessionByKey(key)
        val status = session?.status?.let { runCatching { GameStatus.valueOf(it) }.getOrNull() }
        return status == GameStatus.COMPLETED || gameRepository.getCompletion(key) != null
    }

    /** Hides the invitation without navigating. The date was already marked, so it will not reappear today. */
    fun dismissDailyPrompt() {
        dailyPromptActive = false
        _state.update { it.copy(showDailyPrompt = false) }
    }

    /**
     * Computes whether the interruption notice should be shown: the last run
     * left at least one classic session active without a confirmed normal
     * exit, and that session is still a live, continuable (IN_PROGRESS) game.
     * Completed, failed and quarantined sessions never match, so they are
     * excluded by the intersection with [activeGames]. The notice is not shown
     * after the user has dismissed it within this app run.
     */
    private suspend fun evaluateInterruptionNotice(
        activeGames: Map<Difficulty, ContinueInfo>
    ): Boolean {
        if (interruptionNoticeDismissed) return false
        val markerKeys = settingsRepository.activeInterruptions.first()
        if (markerKeys.isEmpty()) return false
        val liveKeys = activeGames.values.map { it.sessionKey }.toSet()
        return markerKeys.any { it in liveKeys }
    }

    /** Dismisses the interruption notice for this app run; it will not reappear until the next launch. */
    fun dismissInterruptionNotice() {
        interruptionNoticeDismissed = true
        _state.update { it.copy(showInterruptionNotice = false) }
    }

    private fun buildDailyUi(
        difficulty: Difficulty,
        session: GameSessionEntity?,
        sessionKey: String,
        completion: CompletedGameEntity?
    ): DailyUi {
        val status = session?.status?.let { runCatching { GameStatus.valueOf(it) }.getOrNull() }
        // Completion history wins: it survives a restore or a missing/cleared
        // session row, and it can never be re-awarded because completion rows
        // are de-duplicated by sessionKey.
        val completed = completion != null || status == GameStatus.COMPLETED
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
            completed = completed,
            inProgress = !completed && status == GameStatus.IN_PROGRESS,
            elapsedMillis = completion?.durationMillis
                ?: session?.elapsedMillis
                ?: 0L,
            progress = if (completed) 1f else progress,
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
            filledCells = filled,
            lastPlayedAt = updatedAt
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
