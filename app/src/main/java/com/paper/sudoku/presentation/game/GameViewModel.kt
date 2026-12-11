package com.paper.sudoku.presentation.game

import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.data.repository.StoredGame
import com.paper.sudoku.domain.game.MoveOutcome
import com.paper.sudoku.domain.game.ScoringConfig
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameSnapshot
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuCell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate

data class CompletionSummary(
    val durationMillis: Long,
    val difficulty: Difficulty,
    val mistakes: Int,
    val hintsUsed: Int,
    val isPersonalBest: Boolean,
    val bestMillis: Long?,
    val nextLevel: Int?,
    val isDaily: Boolean,
    val finalScore: Int = 0,
    val baseScore: Int = 0,
    val difficultyMultiplier: Double = 1.0
)

data class GameUiState(
    val isLoading: Boolean = true,
    val isFinishing: Boolean = false,
    val error: String? = null,
    val mode: GameMode = GameMode.LEVEL,
    val difficulty: Difficulty = Difficulty.EASY,
    val level: Int? = null,
    val isDaily: Boolean = false,
    val dailyDate: LocalDate? = null,
    val cells: List<SudokuCell> = emptyList(),
    val selectedIndex: Int? = null,
    val highlightedNumber: Int = 0,
    val pencilMode: Boolean = false,
    val mistakes: Int = 0,
    val hintsUsed: Int = 0,
    val status: GameStatus = GameStatus.IN_PROGRESS,
    val paused: Boolean = false,
    val errorIndices: Set<Int> = emptySet(),
    val conflictIndices: Set<Int> = emptySet(),
    val completedNumbers: Set<Int> = emptySet(),
    val canUndo: Boolean = false,
    val completion: CompletionSummary? = null,
    val showCompletionOverlay: Boolean = false,
    val showGameOverOverlay: Boolean = false,
    val isReview: Boolean = false,
    val currentScore: Int = 0,
    /**
     * Unique identifier for the board-load that produced this state. Bumped on
     * every successful [load] and [restart] (brand-new puzzle, restored
     * session, re-opened board alike) so the board's loading presentation —
     * the progressive reveal of every visible number together with the
     * one-time reveal sound — replays for each genuine open/resume. 0 means
     * no board has been loaded yet.
     */
    val boardLoadId: Int = 0
)

enum class FeedbackEvent {
    TAP,
    SOFT,
    ERROR,
    SUCCESS,
    CORRECT_ENTRY
}

/**
 * A one-shot request to show the "locked cell" speech bubble above the given
 * cell. The presentation layer refreshes (never stacks) the bubble on each
 * new event and dismisses it itself after the animation finishes.
 */
data class LockBubbleEvent(
    val id: String,
    val index: Int
)

/**
 * A one-shot request to show the contextual hint bulb near a selected
 * editable cell. The presentation layer refreshes (never stacks) the bulb
 * on each new event and dismisses it itself after the animation finishes.
 * The reminder is purely presentational: it never triggers or consumes a
 * hint.
 */
data class HintBulbEvent(
    val id: String,
    val index: Int
)

class GameViewModel(
    private val puzzleRepository: PuzzleRepository,
    private val gameRepository: GameRepository,
    private val statisticsRepository: StatisticsRepository,
    private val settingsRepository: SettingsRepository,
    private val savedStateHandle: SavedStateHandle,
    private val applicationScope: CoroutineScope
) : ViewModel() {

    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()

    private val _elapsedMillis = MutableStateFlow(0L)
    val elapsedMillis: StateFlow<Long> = _elapsedMillis.asStateFlow()

    private val _feedback = MutableSharedFlow<FeedbackEvent>(extraBufferCapacity = 16)
    val feedback = _feedback.asSharedFlow()

    private val _lineCompletionEvents = MutableSharedFlow<LineCompletionEvent>(extraBufferCapacity = 8)
    val lineCompletionEvents = _lineCompletionEvents.asSharedFlow()
    private val _scorePopupEvents = MutableSharedFlow<ScoreEvent>(extraBufferCapacity = 32)
    val scorePopupEvents = _scorePopupEvents.asSharedFlow()

    private val _lockBubbleEvents = MutableSharedFlow<LockBubbleEvent>(extraBufferCapacity = 8)
    val lockBubbleEvents = _lockBubbleEvents.asSharedFlow()
    private var lockBubbleSequence = 0

    private val settingsFlow = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )
    val settings: StateFlow<AppSettings> = settingsFlow

    private var storedGame: StoredGame? = null
    private var session: SudokuGameSession? = null
    private var baseElapsed = 0L
    private var running = false
    private var runStartedAt = 0L
    private var loadJob: Job? = null
    private var completionStarted = false
    /** Bumped once per successful board load/restart; each value drives one loading presentation. */
    private var boardLoadCounter = 0
    private var pendingPuzzleScoreEvent: ScoreEvent? = null

    private val saveMutex = Mutex()
    private val saveSignal = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val replay: Boolean = savedStateHandle.get<Boolean>("replay") ?: false
    private val routeMode: GameMode = GameMode.fromStorage(savedStateHandle.get<String>("mode"))
    private val routeDifficulty: Difficulty =
        Difficulty.fromStorage(savedStateHandle.get<String>("difficulty"))
    private val routeLevel: Int = (savedStateHandle.get<Int>("level") ?: 0).takeIf { it > 0 } ?: 1
    private val routeDate: LocalDate? = savedStateHandle.get<String>("date")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }

    init {
        viewModelScope.launch {
            settingsFlow.collect { settings ->
                session?.mistakeLimit = settings.mistakeLimit
                session?.autoRemoveConflictingNotes = settings.autoRemoveConflictingNotes
            }
        }
        viewModelScope.launch {
            saveSignal.collect {
                delay(130)
                persistNow()
            }
        }
        viewModelScope.launch {
            while (isActive) {
                if (running) {
                    _elapsedMillis.value = currentElapsed()
                    delay(250)
                } else {
                    delay(750)
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(10_000)
                if (running && session?.currentStatus == GameStatus.IN_PROGRESS) {
                    persistNow()
                }
            }
        }
        load()
    }

    fun load() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val puzzle = when (routeMode) {
                    GameMode.DAILY -> {
                        val date = routeDate ?: LocalDate.now()
                        puzzleRepository.getOrCreateDailyPuzzle(date)
                    }

                    else -> puzzleRepository.getOrCreateLevelPuzzle(routeDifficulty, routeLevel)
                }
                val mode = when {
                    routeMode == GameMode.DAILY -> GameMode.DAILY
                    replay -> GameMode.REPLAY
                    else -> GameMode.LEVEL
                }
                val stored = gameRepository.ensureSession(puzzle, mode, replay = replay)
                storedGame = stored
                baseElapsed = stored.elapsedMillis
                _elapsedMillis.value = baseElapsed
                val gameSession = SudokuGameSession(
                    puzzle = stored.puzzle,
                    restoredSnapshot = stored.snapshot,
                    mistakeLimit = settingsFlow.value.mistakeLimit,
                    autoRemoveConflictingNotes = settingsFlow.value.autoRemoveConflictingNotes
                )
                session = gameSession
                completionStarted = false

                val review = stored.snapshot.status == GameStatus.COMPLETED
                val summary = if (review) {
                    val result = gameRepository.completeSession(
                        stored,
                        stored.snapshot,
                        stored.elapsedMillis,
                        stored.snapshot.score
                    )
                    val baseScore = stored.snapshot.score
                    val multiplier = ScoringConfig.multiplierFor(stored.puzzle.difficulty)
                    val adjustedScore = ScoringConfig.finalBoardScore(baseScore, stored.puzzle.difficulty)
                    val best = statisticsRepository.bestTime(stored.puzzle.difficulty)
                    val next = if (stored.puzzle.level != null) {
                        statisticsRepository.levelProgress(stored.puzzle.difficulty).currentLevel
                    } else {
                        null
                    }
                    CompletionSummary(
                        durationMillis = stored.elapsedMillis,
                        difficulty = stored.puzzle.difficulty,
                        mistakes = stored.snapshot.mistakes,
                        hintsUsed = stored.snapshot.hintsUsed,
                        isPersonalBest = false,
                        bestMillis = best,
                        nextLevel = next,
                        isDaily = stored.puzzle.dailyDate != null,
                        finalScore = if (adjustedScore > 0) adjustedScore else baseScore,
                        baseScore = baseScore,
                        difficultyMultiplier = multiplier
                    )
                } else {
                    null
                }

                _state.value = GameUiState(
                    isLoading = false,
                    mode = stored.entity.mode.let { GameMode.fromStorage(it) },
                    difficulty = stored.puzzle.difficulty,
                    level = stored.puzzle.level,
                    isDaily = stored.puzzle.dailyDate != null,
                    dailyDate = stored.puzzle.dailyDate,
                    selectedIndex = null,
                    pencilMode = false,
                    highlightedNumber = 0,
                    mistakes = stored.snapshot.mistakes,
                    hintsUsed = stored.snapshot.hintsUsed,
                    status = stored.snapshot.status,
                    paused = false,
                    completion = summary,
                    showCompletionOverlay = false,
                    showGameOverOverlay = stored.snapshot.status == GameStatus.FAILED,
                    isReview = review,
                    currentScore = session?.currentScore ?: 0
                )
                syncBoard(boardLoadId = ++boardLoadCounter)
                if (stored.snapshot.status == GameStatus.IN_PROGRESS) {
                    startTimer()
                } else {
                    running = false
                }
            } catch (error: Exception) {
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "The puzzle could not be loaded."
                    )
                }
            }
        }
    }

    fun onCellSelected(index: Int) {
        val current = _state.value
        if (current.paused || current.isLoading) return
        val game = session ?: return
        game.selectCell(index)
        val value = game.snapshot().grid[index]
        _state.update {
            it.copy(
                selectedIndex = index,
                highlightedNumber = if (value in 1..9) value else 0
            )
        }
        _feedback.tryEmit(FeedbackEvent.TAP)
    }

    fun togglePencilMode() {
        if (_state.value.paused) return
        _state.update { it.copy(pencilMode = !it.pencilMode) }
        _feedback.tryEmit(FeedbackEvent.SOFT)
    }

    fun onNumberPressed(digit: Int) {
        val current = _state.value
        if (current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
        val game = session ?: return
        if (game.selectedIndex == null) {
            _state.update { it.copy(highlightedNumber = digit) }
            _feedback.tryEmit(FeedbackEvent.TAP)
            return
        }
        val outcome = if (current.pencilMode) {
            game.togglePencilNote(digit)
        } else {
            game.enterValue(digit)
        }
        if (!outcome.changed) {
            // A blocked attempt on a locked cell explains itself with the
            // speech bubble, and nothing else (no sound, no score) repeats.
            if (outcome.lockedCellBlocked != null) {
                emitLockBubble(outcome.lockedCellBlocked!!)
            }
            return
        }
        _state.update {
            it.copy(
                highlightedNumber = if (current.pencilMode) 0 else digit
            )
        }
        if (!current.pencilMode) {
            if (!outcome.mistakeAdded) {
                _feedback.tryEmit(FeedbackEvent.CORRECT_ENTRY)
            }
            outcome.scoreEvents
                .filter { it.type == ScoreEventType.CORRECT_ENTRY }
                .forEach { _scorePopupEvents.tryEmit(it) }
            pendingPuzzleScoreEvent = outcome.scoreEvents.firstOrNull {
                it.type == ScoreEventType.PUZZLE_COMPLETION
            }
            emitCompletionWave(outcome)
        }
        handleOutcome(outcome, noteAction = current.pencilMode)
    }

    fun onErase() {
        val current = _state.value
        if (current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
        val game = session ?: return
        val outcome = game.eraseSelected()
        if (!outcome.changed) {
            if (outcome.lockedCellBlocked != null) {
                emitLockBubble(outcome.lockedCellBlocked!!)
            }
            return
        }
        _state.update { it.copy(highlightedNumber = 0) }
        handleOutcome(outcome)
    }

    fun onUndo() {
        val current = _state.value
        if (current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
        val game = session ?: return
        val outcome = game.undo()
        if (!outcome.changed) {
            // Undo blocked by a locked cell: keep the value safe and explain it.
            if (outcome.lockedCellBlocked != null) {
                emitLockBubble(outcome.lockedCellBlocked!!)
            }
            return
        }
        val selected = game.selectedIndex
        val value = selected?.let { game.snapshot().grid[it] } ?: 0
        _state.update {
            it.copy(highlightedNumber = if (value in 1..9) value else 0)
        }
        handleOutcome(outcome, noteAction = true)
    }

    fun onHint() {
        val current = _state.value
        if (current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
        val game = session ?: return
        val outcome = game.useHint()
        if (!outcome.changed) return
        val selected = game.selectedIndex
        val value = selected?.let { game.snapshot().grid[it] } ?: 0
        _state.update {
            it.copy(highlightedNumber = if (value in 1..9) value else 0)
        }
        emitCompletionWave(outcome)
        pendingPuzzleScoreEvent = outcome.scoreEvents.firstOrNull {
            it.type == ScoreEventType.PUZZLE_COMPLETION
        }
        handleOutcome(outcome, hintAction = true)
    }

    fun pauseGame() {
        val current = _state.value
        if (current.status != GameStatus.IN_PROGRESS || current.isLoading) return
        pauseTimer()
        _state.update { it.copy(paused = true) }
        saveSignal.tryEmit(Unit)
    }

    fun resumeGame() {
        val current = _state.value
        if (current.status != GameStatus.IN_PROGRESS || current.isLoading) return
        _state.update { it.copy(paused = false) }
        startTimer()
    }

    fun onAppBackgrounded() {
        val current = _state.value
        if (current.isLoading) return
        if (current.status == GameStatus.IN_PROGRESS) {
            pauseTimer()
            if (!current.paused) {
                _state.update { it.copy(paused = true) }
            }
            saveSignal.tryEmit(Unit)
        }
    }

    fun onExit() {
        val stored = storedGame
        val game = session
        if (stored == null || game == null || game.currentStatus != GameStatus.IN_PROGRESS) {
            onAppBackgrounded()
            return
        }
        pauseTimer()
        val snapshot = game.snapshot()
        val elapsed = currentElapsed()
        // Navigation clears the ViewModel immediately, so the final save runs on
        // an application-scoped coroutine instead of viewModelScope.
        applicationScope.launch {
            saveMutex.withLock {
                runCatching {
                    gameRepository.saveProgress(stored, snapshot, elapsed)
                }
            }
        }
    }

    fun dismissCompletionOverlay() {
        _state.update { it.copy(showCompletionOverlay = false, isReview = true) }
    }

    fun showCompletionResult() {
        if (_state.value.completion != null) {
            _state.update { it.copy(showCompletionOverlay = true) }
        }
    }

    fun restart() {
        val stored = storedGame ?: return
        viewModelScope.launch {
            try {
                val fresh = gameRepository.reset(stored)
                storedGame = fresh
                baseElapsed = 0L
                _elapsedMillis.value = 0L
                val gameSession = SudokuGameSession(
                    puzzle = fresh.puzzle,
                    restoredSnapshot = fresh.snapshot,
                    mistakeLimit = settingsFlow.value.mistakeLimit,
                    autoRemoveConflictingNotes = settingsFlow.value.autoRemoveConflictingNotes
                )
                session = gameSession
                completionStarted = false
                _state.value = GameUiState(
                    isLoading = false,
                    mode = GameMode.fromStorage(fresh.entity.mode),
                    difficulty = fresh.puzzle.difficulty,
                    level = fresh.puzzle.level,
                    isDaily = fresh.puzzle.dailyDate != null,
                    dailyDate = fresh.puzzle.dailyDate,
                    paused = false
                )
                syncBoard(boardLoadId = ++boardLoadCounter)
                startTimer()
            } catch (error: Exception) {
                _state.update {
                    it.copy(error = error.message ?: "Could not restart this puzzle.")
                }
            }
        }
    }

    private fun emitLockBubble(index: Int) {
        lockBubbleSequence++
        _lockBubbleEvents.tryEmit(LockBubbleEvent(id = lockBubbleSequence.toString(), index = index))
    }

    private fun emitCompletionWave(outcome: MoveOutcome) {
        if (outcome.completedRows.isEmpty() &&
            outcome.completedColumns.isEmpty() &&
            outcome.completedSubgrids.isEmpty()
        ) {
            return
        }
        val puzzleKey = storedGame?.entity?.sessionKey ?: return
        // One entry can finish at most one row, one column and one subgrid.
        // Keep them in a single event so the UI can merge overlapping cells.
        _lineCompletionEvents.tryEmit(
            LineCompletionEvent(
                puzzleKey = puzzleKey,
                row = outcome.completedRows.firstOrNull(),
                column = outcome.completedColumns.firstOrNull(),
                subgrid = outcome.completedSubgrids.firstOrNull(),
                scoreEvents = outcome.scoreEvents.filter {
                    it.type == ScoreEventType.ROW_COMPLETION ||
                        it.type == ScoreEventType.COLUMN_COMPLETION ||
                        it.type == ScoreEventType.SUBGRID_COMPLETION
                }
            )
        )
    }

    private fun handleOutcome(
        outcome: MoveOutcome,
        noteAction: Boolean = false,
        hintAction: Boolean = false
    ) {
        syncBoard()
        if (outcome.completed) {
            _feedback.tryEmit(FeedbackEvent.SUCCESS)
            finishCompleted()
            return
        }
        if (outcome.outOfMistakes) {
            pauseTimer()
            _state.update { it.copy(showGameOverOverlay = true) }
            _feedback.tryEmit(FeedbackEvent.ERROR)
            viewModelScope.launch { persistNow() }
            return
        }
        when {
            outcome.mistakeAdded -> _feedback.tryEmit(FeedbackEvent.ERROR)
            noteAction || hintAction -> _feedback.tryEmit(FeedbackEvent.SOFT)
            else -> _feedback.tryEmit(FeedbackEvent.TAP)
        }
        saveSignal.tryEmit(Unit)
    }

    private fun finishCompleted() {
        if (completionStarted) return
        completionStarted = true
        val stored = storedGame ?: return
        val game = session ?: return
        pauseTimer()
        val snapshot = game.snapshot()
        val duration = currentElapsed()
        val baseScore = game.currentScore
        val multiplier = ScoringConfig.multiplierFor(stored.puzzle.difficulty)
        val adjustedScore = ScoringConfig.finalBoardScore(baseScore, stored.puzzle.difficulty)
        _state.update { it.copy(isFinishing = true, paused = false) }
        viewModelScope.launch {
            try {
                val result = gameRepository.completeSession(stored, snapshot, duration, adjustedScore)
                pendingPuzzleScoreEvent?.let(_scorePopupEvents::tryEmit)
                pendingPuzzleScoreEvent = null
                val best = when {
                    result.previousBestMillis == null -> duration
                    result.isPersonalBest -> duration
                    else -> result.previousBestMillis
                }
                val next = if (stored.puzzle.level != null) {
                    statisticsRepository.levelProgress(stored.puzzle.difficulty).currentLevel
                } else {
                    null
                }
                val summary = CompletionSummary(
                    durationMillis = duration,
                    difficulty = stored.puzzle.difficulty,
                    mistakes = snapshot.mistakes,
                    hintsUsed = snapshot.hintsUsed,
                    isPersonalBest = result.isPersonalBest,
                    bestMillis = best,
                    nextLevel = next,
                    isDaily = stored.puzzle.dailyDate != null,
                    finalScore = adjustedScore,
                    baseScore = baseScore,
                    difficultyMultiplier = multiplier
                )
                storedGame = stored.copy(
                    entity = stored.entity.copy(
                        status = GameStatus.COMPLETED.name,
                        elapsedMillis = duration,
                        completedAt = result.completedAt
                    ),
                    snapshot = snapshot,
                    elapsedMillis = duration
                )
                _state.update {
                    it.copy(
                        isFinishing = false,
                        status = GameStatus.COMPLETED,
                        isReview = true,
                        completion = summary,
                        showCompletionOverlay = true,
                        paused = false,
                        canUndo = false
                    )
                }
                syncBoard()
            } catch (error: Exception) {
                completionStarted = false
                _state.update {
                    it.copy(
                        isFinishing = false,
                        error = error.message ?: "The result could not be saved."
                    )
                }
            }
        }
    }

    /**
     * Pushes the session's current board state to the UI.
     *
     * When [boardLoadId] is non-null the update also carries it, marking
     * this emission as a fresh board open so the one-time loading
     * presentation (progressive reveal of every visible number plus the
     * reveal sound) plays for exactly this load. Move-by-move and
     * completion syncs pass no id and never retrigger it.
     */
    private fun syncBoard(boardLoadId: Int? = null) {
        val game = session ?: return
        val snapshot = game.snapshot()
        val errors = game.incorrectIndices()
        val conflicts = game.conflictIndices()
        val cells = (0 until 81).map { snapshot.cell(it) }
        val completed = (1..9).filter { game.isNumberComplete(it) }.toSet()
        _state.update {
            it.copy(
                cells = cells,
                selectedIndex = game.selectedIndex,
                mistakes = snapshot.mistakes,
                hintsUsed = snapshot.hintsUsed,
                status = snapshot.status,
                errorIndices = errors,
                conflictIndices = conflicts,
                completedNumbers = completed,
                canUndo = game.canUndo,
                currentScore = game.currentScore,
                boardLoadId = boardLoadId ?: it.boardLoadId
            )
        }
    }

    private suspend fun persistNow() {
        val stored = storedGame ?: return
        val game = session ?: return
        if (game.currentStatus != GameStatus.IN_PROGRESS &&
            game.currentStatus != GameStatus.FAILED
        ) {
            return
        }
        saveMutex.withLock {
            try {
                val snapshot = game.snapshot()
                val elapsed = currentElapsed()
                val entity = gameRepository.saveProgress(stored, snapshot, elapsed)
                storedGame = stored.copy(entity = entity, snapshot = snapshot, elapsedMillis = elapsed)
            } catch (_: Exception) {
                // A transient save failure should never interrupt play. The next
                // save/stop will retry with the latest board.
            }
        }
    }

    private fun startTimer() {
        if (running) return
        runStartedAt = SystemClock.elapsedRealtime()
        running = true
        _elapsedMillis.value = baseElapsed
    }

    private fun pauseTimer() {
        if (!running) return
        baseElapsed = currentElapsed()
        running = false
        _elapsedMillis.value = baseElapsed
    }

    private fun currentElapsed(): Long =
        baseElapsed + if (running) (SystemClock.elapsedRealtime() - runStartedAt) else 0L

    override fun onCleared() {
        running = false
        super.onCleared()
    }
}
