package com.paper.sudoku.presentation.game

import android.os.SystemClock
import com.paper.sudoku.data.repository.SightInventory
import com.paper.sudoku.data.repository.SightReveal
import com.paper.sudoku.data.repository.supportsSight
import com.paper.sudoku.data.repository.prepareReveal
import com.paper.sudoku.data.repository.PencilInventory
import com.paper.sudoku.data.repository.PencilOperation
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.retention.GameplayActivityTracker
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.BoardAttempt
import com.paper.sudoku.data.repository.BoardRepository
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.data.repository.HexRepository
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.cloud.CosmeticEntitlementClient
import com.paper.sudoku.domain.achievements.AchievementCategory
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.data.repository.StoredGame
import com.paper.sudoku.domain.game.HintAllowanceUi
import com.paper.sudoku.domain.game.MoveOutcome
import com.paper.sudoku.domain.game.PlaySession
import com.paper.sudoku.domain.game.RewardedHintAllowance
import com.paper.sudoku.domain.game.ScoringConfig
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.achievements.AchievementProgress
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.hints.EliminationHintApplier
import com.paper.sudoku.domain.hints.HintBoard
import com.paper.sudoku.domain.hints.HintPosition
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.HintSessionIdentity
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.hints.SudokuHintEngine
import com.paper.sudoku.domain.hints.TemporaryHintState
import com.paper.sudoku.domain.board.BoardPosition
import com.paper.sudoku.domain.board.BoardSession
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.BoardShape
import com.paper.sudoku.domain.model.BoardStudioPreferences
import com.paper.sudoku.domain.model.BoardWallpaper
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.domain.model.SudokuCell
import com.paper.sudoku.domain.model.SudokuPuzzle
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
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
    val difficultyMultiplier: Double = 1.0,
    val geometry: BoardGeometry = BoardGeometry.CLASSIC,
    val perfect: Boolean = false
)

/**
 * The progressive hint conversation currently on screen.
 *
 * [level] is the confirmation step: 0 = nothing revealed yet, 1 = gentle nudge,
 * 2 = technique, 3 = reasoning, 4 = answer. A placement fills its cell through
 * the existing hint mechanism; an elimination only becomes part of the temporary
 * logical state when the player explicitly applies it, which is recorded by
 * [eliminationApplied]. [board] captures the board at the time the hint was
 * computed so a changed board can never receive a stale deduction.
 */
data class HintDialogState(
    val level: Int = 0,
    val result: HintResult,
    val board: HintPosition,
    val eliminationApplied: Boolean = false
) {
    /** Reopening may explain more, but never reveal/apply a move without confirmation. */
    fun reopen(current: HintPosition): HintDialogState? {
        if (board != current || level == 0 || eliminationApplied) return null
        return if (level < 3) copy(level = level + 1) else this
    }
}

data class RewardedOfferState(
    val adUnavailable: Boolean = false
)

/**
 * The transient board highlight that accompanies a hint. Only the lives of the
 * current hint; cleared on dismissal, completion, or when the board is replaced.
 * [targetIndex] is null until the reasoning level for a placement hint, so
 * earlier levels point at a unit without singling out the answer cell.
 * Elimination fields are populated only for elimination techniques and are
 * presentation-only.
 */
data class HintHighlight(
    val focusIndices: Set<Int> = emptySet(),
    val patternIndices: Set<Int> = emptySet(),
    val targetIndex: Int? = null,
    val eliminationIndices: Set<Int> = emptySet(),
    val candidateOverlay: Map<Int, Set<Int>> = emptyMap(),
    val eliminatedCandidates: Map<Int, Set<Int>> = emptyMap()
)

internal val GameUiState.freeHintBadge: String?
    get() = if (isReview || status != GameStatus.IN_PROGRESS || isLoading) null
    else hintAllowance.freeHintsRemaining.toString()

data class GameUiState(
    val geometry: BoardGeometry = BoardGeometry.CLASSIC,
    val isLoading: Boolean = true,
    val isFinishing: Boolean = false,
    val error: String? = null,
    val mode: GameMode = GameMode.LEVEL,
    val difficulty: Difficulty = Difficulty.EASY,
    val level: Int? = null,
    val isDaily: Boolean = false,
    val dailyDate: LocalDate? = null,
    /** Title of the curated Puzzle Shop challenge, when playing one. */
    val shopTitle: String? = null,
    val cells: List<SudokuCell> = emptyList(),
    val selectedIndex: Int? = null,
    val highlightedNumber: Int = 0,
    val pencilMode: Boolean = false,
    val mistakes: Int = 0,
    val hintsUsed: Int = 0,
    val pencilBusy: Boolean = false,
    val pencilBadge: String? = null,
    /**
     * The current free/bonus hint allowance, snapshotted from the single
     * [RewardedHintAllowance] source of truth. It changes only when a hint is
     * actually consumed or a reward is confirmed.
     */
    val hintAllowance: HintAllowanceUi = HintAllowanceUi(
        freeHintsRemaining = RewardedHintAllowance.DEFAULT_FREE_HINTS,
        bonusHintsAvailable = 0
    ),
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
     * session, re-opened board alike). Zero means no board has been loaded.
     */
    val boardLoadId: Int = 0,
    val restoredBoard: Boolean = false,
    val manualEntry: Int? = null,
    /**
     * One-time notice shown when an existing session couldn't be restored and
     * its saved data was preserved instead. Cleared by [dismissSessionNotice]
     * and never re-emitted, because subsequent loads find the healthy
     * replacement session.
     */
    val sessionNotice: String? = null,
    /**
     * Dismissible warning shown after three consecutive persistence attempts
     * fail. It clears automatically the moment a save succeeds and is never
     * re-emitted while the same failure streak continues (even after
     * dismissal).
     */
    val saveFailureWarning: String? = null,
    /** The progressive hint conversation currently on screen, if any. */
    val hintDialog: HintDialogState? = null,
    /** Temporary hint highlight on the board, if any. */
    val hintHighlight: HintHighlight? = null,
    /** Non-null while the exhausted free allowance is being offered a reward. */
    val rewardedOffer: RewardedOfferState? = null,
    /** True from ad opt-in until the SDK reports that the ad closed or failed. */
    val rewardedAdInProgress: Boolean = false,
    /**
     * A badge earned by the just-finished puzzle, shown once as an unlock
     * notification. It is cleared on dismissal and never queued twice.
     */
    val achievementUnlock: AchievementProgress? = null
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
    private val achievementsRepository: AchievementsRepository,
    private val settingsRepository: SettingsRepository,
    private val savedStateHandle: SavedStateHandle,
    private val applicationScope: CoroutineScope,
    /**
     * Optional hook used to request a background cloud merge after a local
     * save. It is ignored when signed out and never blocks gameplay.
     */
     private val onCloudSyncRequested: (Boolean) -> Unit = {},
     miniRepository: MiniRepository? = null,
     hexRepository: HexRepository? = null,
     private val gameplayActivityTracker: GameplayActivityTracker? = null,
     private val inventory: PencilInventory? = null,
     private val sight: SightInventory? = null
) : ViewModel() {

    // A login during a guest puzzle must not overwrite the account's existing game.
    private val guestAttempt get() = savedStateHandle.get<Boolean>("continueGuest") == true
    private val guestGames by lazy { gameRepository.forGuestAttempt() }
    private val games get() = if (guestAttempt) guestGames else gameRepository

    private val boardRepository: BoardRepository? = hexRepository ?: miniRepository
    private val routePrefix = if (hexRepository != null) "hex" else "mini"
    private val _state = MutableStateFlow(GameUiState())
    val state: StateFlow<GameUiState> = _state.asStateFlow()

    private val _elapsedMillis = MutableStateFlow(0L)
    val elapsedMillis: StateFlow<Long> = _elapsedMillis.asStateFlow()

    private val _feedback = MutableSharedFlow<FeedbackEvent>(extraBufferCapacity = 16)
    val feedback = _feedback.asSharedFlow()
    private val _pencilMessages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val pencilMessages = _pencilMessages.asSharedFlow()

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

    internal val boardStudio = settingsRepository.boardStudio.stateIn(
        viewModelScope, SharingStarted.Eagerly, BoardStudioPreferences()
    )
    internal val studioOwner = settingsRepository.cosmeticOwner
    private var preparingAd = false
    private val studioVisible = MutableStateFlow(false)
    internal val boardStudioOpen = studioVisible.asStateFlow()
    private val studioNotice = MutableStateFlow<String?>(null)
    internal val boardStudioNotice = studioNotice.asStateFlow()
    private var studioAd: RewardedHintAdManager.Callbacks? = null
    private val pendingWallpapers = MutableStateFlow(emptySet<BoardWallpaper>())
    internal val earnedWallpapers = pendingWallpapers.asStateFlow()
    private val wallpaperSuccess = MutableStateFlow<BoardWallpaper?>(null)
    internal val wallpaperUnlocked = wallpaperSuccess.asStateFlow()
    private val pendingUnlocks = MutableStateFlow(emptySet<BoardSkinId>())
    internal val earnedSkins = pendingUnlocks.asStateFlow()
    private var resumeAfterStudio = false

    internal fun selectBoardSkin(id: BoardSkinId) {
        if (studioAd != null) return
        val prefs = boardStudio.value
        if (prefs.owner == PartitionIds.GUEST && id in pendingUnlocks.value) return saveEarnedSkin(id)
        if (!prefs.locked(id)) saveStyle { settingsRepository.setBoardSkin(id, prefs.owner) }
    }

    internal fun selectBoardShape(shape: BoardShape) {
        val owner = boardStudio.value.owner
        if (studioAd == null) saveStyle { settingsRepository.setBoardShape(shape, owner) }
    }

    internal fun selectBoardWallpaper(wallpaper: BoardWallpaper) {
        if (studioAd != null) return
        val prefs = boardStudio.value
        if (prefs.owner == PartitionIds.GUEST && wallpaper in pendingWallpapers.value) return saveEarnedWallpaper(wallpaper)
        if (!prefs.locked(wallpaper)) saveStyle { settingsRepository.setBoardWallpaper(wallpaper, prefs.owner) }
    }

    internal fun clearWallpaperSuccess(id: BoardWallpaper) {
        wallpaperSuccess.compareAndSet(id, null)
    }

    private fun saveEarnedWallpaper(id: BoardWallpaper) {
        pendingWallpapers.update { it + id }
        saveStyle {
            settingsRepository.unlockAndSelectWallpaper(id)
            pendingWallpapers.update { it - id }
            if (studioVisible.value && studioOwner.value == PartitionIds.GUEST) wallpaperSuccess.value = id
        }
    }

    private fun saveStyle(write: suspend () -> Unit) {
        studioNotice.value = null
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                write()
            } catch (_: java.io.IOException) {
                studioNotice.value = "Couldn’t save this style. Tap the card to retry."
            }
        }
    }

    private fun saveEarnedSkin(id: BoardSkinId) {
        // A failed disk write can be retried without watching a second ad.
        pendingUnlocks.update { it + id }
        saveStyle {
            settingsRepository.unlockAndSelectSkin(id)
            pendingUnlocks.update { it - id }
        }
    }

    internal fun beginSkinAd(id: BoardSkinId): RewardedHintAdManager.Callbacks? {
        if (studioOwner.value != PartitionIds.GUEST || boardStudio.value.owner != PartitionIds.GUEST) return null
        if (!boardStudio.value.locked(id) || id in pendingUnlocks.value) return null
        return beginStudioAd(RewardedHintAdManager.Purpose.Skin(id)) { saveEarnedSkin(id) }
    }

    internal fun beginWallpaperAd(id: BoardWallpaper): RewardedHintAdManager.Callbacks? {
        if (studioOwner.value != PartitionIds.GUEST || boardStudio.value.owner != PartitionIds.GUEST) return null
        if (!boardStudio.value.locked(id) || id in pendingWallpapers.value) return null
        return beginStudioAd(RewardedHintAdManager.Purpose.Wallpaper(id)) { saveEarnedWallpaper(id) }
    }

    internal fun retryVerification(client: CosmeticEntitlementClient) {
        if (!preparingAd && studioAd == null) client.retry(boardStudio.value.owner)
    }

    internal suspend fun showCosmetic(
        owner: String, purpose: RewardedHintAdManager.Purpose, client: CosmeticEntitlementClient,
        ready: Boolean, show: (RewardedHintAdManager.Callbacks, String?) -> Unit
    ) {
        if (!studioVisible.value || preparingAd || studioAd != null || !client.current(owner) ||
            owner != boardStudio.value.owner) return
        val id = when (purpose) {
            is RewardedHintAdManager.Purpose.Skin -> purpose.id.takeIf { boardStudio.value.locked(it) }?.storageKey
            is RewardedHintAdManager.Purpose.Wallpaper -> purpose.id.takeIf { boardStudio.value.locked(it) }?.storageKey
            RewardedHintAdManager.Purpose.Hint -> null
        } ?: return
        if (id in boardStudio.value.verifying) return retryVerification(client)
        if (!ready) {
            studioNotice.value = "No ad is available right now. Please try again shortly."
            return
        }
        if (owner == PartitionIds.GUEST) {
            when (purpose) {
                is RewardedHintAdManager.Purpose.Skin -> beginSkinAd(purpose.id)
                is RewardedHintAdManager.Purpose.Wallpaper -> beginWallpaperAd(purpose.id)
                else -> null
            }?.let { show(it, null) }
            return
        }
        preparingAd = true
        studioNotice.value = "Preparing your reward…"
        try {
            val nonce = client.prepare(owner, id)
            if (nonce == null) {
                studioNotice.value = "Already unlocked. Refreshing your collection…"
                return
            }
            val callbacks = if (!client.current(owner) || !studioVisible.value || boardStudio.value.owner != owner) null
                else beginStudioAd(purpose, cancel = { client.finish(owner, id, nonce, false) }) {
                    client.finish(owner, id, nonce, true)
                    viewModelScope.launch {
                        val updated = boardStudio.first { prefs ->
                            prefs.owner != owner || when (purpose) {
                                is RewardedHintAdManager.Purpose.Skin -> !prefs.locked(purpose.id)
                                is RewardedHintAdManager.Purpose.Wallpaper -> !prefs.locked(purpose.id)
                                else -> false
                            }
                        }
                        if (updated.owner == owner && studioVisible.value && purpose is RewardedHintAdManager.Purpose.Wallpaper)
                            wallpaperSuccess.value = purpose.id
                    }
                }
            if (callbacks != null) show(callbacks, nonce) else client.finish(owner, id, nonce, false)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            if (client.current(owner)) studioNotice.value = "Couldn’t prepare this reward. Please try again later."
        } finally {
            preparingAd = false
            if (studioNotice.value == "Preparing your reward…") studioNotice.value = null
        }
    }

    private fun beginStudioAd(
        target: RewardedHintAdManager.Purpose,
        cancel: () -> Unit = {},
        grant: () -> Unit
    ): RewardedHintAdManager.Callbacks? {
        val ui = state.value
        if (!studioVisible.value || studioAd != null || ui.rewardedAdInProgress || ui.rewardedOffer != null) return null
        studioNotice.value = null
        wallpaperSuccess.value = null
        return object : RewardedHintAdManager.Callbacks {
            override val purpose = target
            private var earned = false

            override fun onShown() = Unit // Studio already owns the timer pause.

            override fun onReward() {
                if (studioAd !== this || earned) return
                earned = true
                grant()
            }

            override fun onDismissed() = finish("Ad closed before the reward was earned. You can try again.")
            override fun onFailed() = finish("No ad is available right now. Please try again shortly.")

            private fun finish(message: String) {
                if (studioAd !== this) return
                studioAd = null
                if (!earned) {
                    cancel()
                    studioNotice.value = message
                }
            }
        }.also { studioAd = it }
    }

    // Freeze only the clock: the regular pause overlay clears hint state, saves
    // the session and removes the board that should remain visible here.
    internal fun openBoardStudio() {
        val ui = state.value
        if (studioVisible.value || ui.isLoading || ui.isFinishing || ui.pencilBusy || ui.rewardedAdInProgress) return
        resumeAfterStudio = running && !ui.paused
        pauseTimer()
        studioVisible.value = true
    }

    internal fun closeBoardStudio() {
        if (!studioVisible.value || studioAd != null) return
        wallpaperSuccess.value = null
        studioNotice.value = null
        studioVisible.value = false
        val ui = state.value
        if (resumeAfterStudio && !ui.paused && !ui.isLoading && !ui.isFinishing &&
            ui.status == GameStatus.IN_PROGRESS) startTimer()
        resumeAfterStudio = false
    }

    private var storedGame: StoredGame? = null
    private var session: PlaySession? = null
    private var boardAttempt: BoardAttempt? = null
    private var completionAnimationKey: String? = null
    private var boardRouteConsumed = false
    private val geometry = boardRepository?.geometry ?: BoardGeometry.CLASSIC
    private val hintEngine = SudokuHintEngine()
    /** Per-attempt free hints and rewarded-ad callbacks. */
    private val rewardedHintAllowance = RewardedHintAllowance()
    private var lastAd: RewardedHintAdManager.Callbacks? = null
    /**
     * In-memory logical eliminations from hints the player has already applied.
     * Never persisted and never written to the board or pencil notes. It is
     * dropped whenever the puzzle, board, or session changes.
     */
    private var temporaryHintState: TemporaryHintState? = null
    private var dismissedHint: HintDialogState? = null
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
    /** Consecutive failed persistence attempts; a successful save resets it to zero. */
    private var consecutiveSaveFailures = 0
    /** True while the current failure streak has already surfaced the warning, so
     *  later failures of the same streak do not re-display it. */
    private var saveFailureWarningShown = false
    private val replay: Boolean = savedStateHandle.get<Boolean>("replay") ?: false
    private val routeMode: GameMode = GameMode.fromStorage(savedStateHandle.get<String>("mode"))
    private val activityMode = when {
        hexRepository != null -> "HEX"
        miniRepository != null -> "MINI"
        routeMode == GameMode.DAILY -> "DAILY"
        else -> "CLASSIC"
    }
    private val routeDifficulty: Difficulty =
        Difficulty.fromStorage(savedStateHandle.get<String>("difficulty"))
    private val routeLevel: Int = (savedStateHandle.get<Int>("level") ?: 0).takeIf { it > 0 } ?: 1
    private val routeDate: LocalDate? = savedStateHandle.get<String>("date")
        ?.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private val routeShopId: String? = savedStateHandle.get<String>("shop")
        ?.takeIf { it.isNotBlank() }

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
        if (boardRepository == null) load()
        else viewModelScope.launch {
            boardRepository.active.collect {
                if (guestAttempt && boardAttempt?.owner == PartitionIds.GUEST) return@collect
                loadJob?.cancel()
                pauseTimer()
                session = null
                boardAttempt = null
                loadGame()
            }
        }
    }

    fun load() = loadGame()

    private fun loadGame(restart: BoardAttempt? = null) {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            if (boardRepository != null) _state.value = GameUiState(geometry = geometry)
            else _state.update { it.copy(isLoading = true, error = null) }
            try {
                if (boardRepository != null) {
                    val boardKey = if (boardRouteConsumed) null else
                        (savedStateHandle.get<String>("${routePrefix}ActiveBoard") ?: savedStateHandle.get<String>("${routePrefix}Board"))
                            ?.takeIf { it.isNotBlank() }
                    val owner = if (boardRouteConsumed) null else
                        (savedStateHandle.get<String>("${routePrefix}ActiveOwner") ?: savedStateHandle.get<String>("${routePrefix}Owner"))
                            ?.takeIf { it.isNotBlank() }
                    val next = restart == null && boardKey == null &&
                        session?.currentStatus == GameStatus.COMPLETED
                    val attempt = boardRepository.open(restart, boardKey = boardKey, next = next, expectedOwner = owner, continueGuest = guestAttempt)
                    boardRouteConsumed = true
                    if (!guestAttempt && attempt.owner != boardRepository.active.value) return@launch
                    savedStateHandle["${routePrefix}ActiveBoard"] = attempt.snapshot.puzzle.key
                    savedStateHandle["${routePrefix}ActiveOwner"] = attempt.owner
                    runCatching { achievementsRepository.initialize() }
                    if (!isActive || (!guestAttempt && attempt.owner != boardRepository.active.value)) return@launch
                    boardAttempt = attempt
                    session = BoardSession(attempt.snapshot, settingsFlow.value.mistakeLimit,
                        settingsFlow.value.autoRemoveConflictingNotes)
                    baseElapsed = attempt.elapsed
                    _elapsedMillis.value = baseElapsed
                    dismissedHint = null
                    completionStarted = false
                    pendingPuzzleScoreEvent = null
                    rewardedHintAllowance.reset()
                    // Publish readiness together with all cells, never an empty playable board.
                    syncBoard(boardLoadId = ++boardLoadCounter, initial = GameUiState(
                        isLoading = false, geometry = geometry, difficulty = attempt.difficulty,
                        showGameOverOverlay = attempt.snapshot.status == GameStatus.FAILED
                    ))
                    if (attempt.snapshot.status == GameStatus.IN_PROGRESS) startTimer()
                    if (attempt.owner != PartitionIds.GUEST) onCloudSyncRequested(false)
                    return@launch
                }
                val puzzle = when (routeMode) {
                    GameMode.DAILY -> {
                        val date = routeDate ?: LocalDate.now()
                        puzzleRepository.getOrCreateDailyPuzzle(date)
                    }

                    GameMode.SHOP -> {
                        val id = requireNotNull(routeShopId) {
                            "A Puzzle Shop challenge needs its catalogue id."
                        }
                        ShopPuzzleCatalog.requirePuzzle(id).toPuzzle()
                    }

                    else -> puzzleRepository.getOrCreateLevelPuzzle(routeDifficulty, routeLevel)
                }
                if (routeMode == GameMode.SHOP && !canOpenChallengeVault(puzzle)) {
                    throw IllegalStateException(
                        "The Challenge Vault is locked. Purchase access from the Shop to continue."
                    )
                }
                val mode = when {
                    routeMode == GameMode.DAILY -> GameMode.DAILY
                    routeMode == GameMode.SHOP -> GameMode.SHOP
                    replay -> GameMode.REPLAY
                    else -> GameMode.LEVEL
                }
                val stored = games.ensureSession(puzzle, mode, replay = replay)
                storedGame = stored
                if (stored.isNew && stored.snapshot.status == GameStatus.IN_PROGRESS) {
                    gameplayActivityTracker?.record(activityMode)
                }
                baseElapsed = stored.elapsedMillis
                _elapsedMillis.value = baseElapsed
                val gameSession = SudokuGameSession(
                    puzzle = stored.puzzle,
                    mode = mode,
                    restoredSnapshot = stored.snapshot,
                    mistakeLimit = settingsFlow.value.mistakeLimit,
                    autoRemoveConflictingNotes = settingsFlow.value.autoRemoveConflictingNotes
                )
                session = gameSession
                dismissedHint = null
                completionStarted = false
                temporaryHintState = null
                rewardedHintAllowance.reset()

                val review = stored.snapshot.status == GameStatus.COMPLETED
                val summary = if (review) {
                    val result = games.completeSession(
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
                    shopTitle = ShopPuzzleCatalog.findByGrid(stored.puzzle.initial.toGridString())?.title,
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
                    currentScore = session?.currentScore ?: 0,
                    sessionNotice = if (stored.quarantinedPrevious) {
                        "Your previous game couldn't be restored. We've safely preserved its saved data, and you can start a fresh board."
                    } else null
                )
                syncBoard(boardLoadId = ++boardLoadCounter)
                if (stored.snapshot.status == GameStatus.IN_PROGRESS) {
                    startTimer()
                    // Record that this classic session is active so an interruption
                    // (process death before a confirmed normal exit) is detected on
                    // next launch. Daily puzzles have their own flow and are skipped.
                    if (mode == GameMode.LEVEL || mode == GameMode.REPLAY) {
                        viewModelScope.launch {
                            settingsRepository.markGameplayActive(stored.entity.sessionKey)
                        }
                    }
                } else {
                    running = false
                }
            } catch (error: Exception) {
                if (!isActive) return@launch
                _state.update {
                    it.copy(
                        isLoading = false,
                        error = error.message ?: "The puzzle could not be loaded."
                    )
                }
            }
        }
    }

    /**
     * The UI is not the security boundary. Existing in-progress and completed
     * sessions remain playable, but a new/replayed Vault session requires the
     * locally cached, Play-verified permanent entitlement.
     */
    private suspend fun canOpenChallengeVault(puzzle: SudokuPuzzle): Boolean {
        if (settingsRepository.hasPurchasedChallengeVault()) return true
        val key = GameRepository.shopSessionKey(puzzle)
        return games.getSessionByKey(key) != null || games.getCompletion(key) != null
    }

    fun onCellSelected(index: Int) {
        val current = _state.value
        if (boardRepository != null && (current.hintDialog != null || current.isFinishing)) return
        if (current.pencilBusy || current.paused || current.isLoading) return
        val game = session ?: return
        game.selectCell(index)
        val value = game.snapshot().grid[index]
        _state.update {
            it.copy(
                selectedIndex = index,
                highlightedNumber = if (value in geometry.digits) value else 0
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
        if (digit !in geometry.digits) return
        val current = _state.value
        if (current.pencilBusy || current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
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
            emitCompletionWave(outcome, current.selectedIndex)
        }
        gameplayActivityTracker?.record(activityMode)
        handleOutcome(outcome, noteAction = current.pencilMode,
            manualEntry = current.selectedIndex.takeUnless { current.pencilMode })
    }

    fun onErase() {
        val current = _state.value
        if (current.pencilBusy || current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
        val game = session ?: return
        val outcome = game.eraseSelected()
        if (!outcome.changed) {
            if (outcome.lockedCellBlocked != null) {
                emitLockBubble(outcome.lockedCellBlocked!!)
            }
            return
        }
        _state.update { it.copy(highlightedNumber = 0) }
        gameplayActivityTracker?.record(activityMode)
        handleOutcome(outcome)
    }

    fun onUndo() {
        val current = _state.value
        if (current.pencilBusy || current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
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
            it.copy(highlightedNumber = if (value in geometry.digits) value else 0)
        }
        handleOutcome(outcome, noteAction = true)
    }

    private fun plan(uid: String, game: PlaySession): PencilOperation? {
        val partition = boardAttempt?.owner ?: storedGame?.entity?.ownerUid
        if (partition != uid && partition != PartitionIds.GUEST) return null
        val identity = boardAttempt?.persistentId ?: storedGame?.entity?.let(PencilOperation::classicIdentity)
            ?: return null
        return PencilOperation.plan(uid, identity, geometry, game.snapshot())
    }

    internal fun sightAvailable(state: GameUiState): Boolean =
        supportsSight(routeMode) && supportsSight(state.mode) && !state.isDaily && state.shopTitle == null &&
        boardAttempt?.replay != true

    internal val sightBalances = sight?.balances ?: kotlinx.coroutines.flow.MutableStateFlow(null)
    internal fun sightBalance(uid: String) = sightBalances.value?.takeIf { it.uid == uid }?.count ?: 0
    internal fun refreshSight(uid: String) { viewModelScope.launch { sight?.refresh(uid) } }

    private fun sightAttempt() = boardAttempt?.persistentId ?: storedGame?.entity?.let(PencilOperation::classicIdentity)

    private fun sightAssisted(): Boolean {
        val owner = boardAttempt?.owner ?: storedGame?.entity?.ownerUid ?: return false
        val uid = if (owner == PartitionIds.GUEST) inventory?.owner?.value ?: return false else owner
        return sight?.assisted(uid, sightAttempt() ?: return false) == true
    }

    internal fun prepareSight(uid: String): SightReveal? {
        val wallet = sight ?: return null
        val game = session ?: return null
        val attempt = sightAttempt() ?: return null
        fun eligible(): Boolean {
            val now = _state.value
            val owner = boardAttempt?.owner ?: storedGame?.entity?.ownerUid
            return inventory?.owner?.value == uid && (owner == uid || owner == PartitionIds.GUEST) &&
                session === game && sightAvailable(now) && now.status == GameStatus.IN_PROGRESS &&
                !now.isLoading && !now.isFinishing && !now.paused && !now.pencilBusy &&
                now.hintDialog == null && now.rewardedOffer == null && !now.rewardedAdInProgress
        }
        if (!eligible() || sightBalance(uid) <= 0) return null
        return game.prepareReveal { operation ->
            eligible() && wallet.consume(uid, attempt, operation) && eligible()
        }
    }

    fun canRecover(receipt: PencilOperation): Boolean {
        val game = session ?: return false
        return boardAttempt?.replay != true && inventory?.owner?.value == receipt.uid &&
            plan(receipt.uid, game)?.copy(id = receipt.id, phase = "CONFIRMED") == receipt
    }

    fun acceptReceipt(receipt: PencilOperation) {
        viewModelScope.launch {
            try { inventory?.viewed(receipt) } catch (_: Exception) {
                _pencilMessages.tryEmit("Receipt still pending. Please retry.")
                inventory?.refresh()
            }
        }
    }

    fun onFastPencil(login: () -> Unit = {}, items: () -> Unit = {}, recovery: PencilOperation? = null) {
        val current = _state.value
        if (current.pencilBusy || current.paused || current.isLoading || current.isFinishing || current.hintDialog != null ||
            current.rewardedOffer != null || current.rewardedAdInProgress ||
            current.status != GameStatus.IN_PROGRESS) return
        val game = session ?: return
        if (boardAttempt?.replay == true) {
            _pencilMessages.tryEmit("Fast Pencil is disabled in unsaved replays. No pencil used.")
            return
        }
        val uid = inventory?.owner?.value ?: return login()
        val wallet = inventory.balance.value?.takeIf { it.uid == uid }
        if (recovery == null) {
            if (wallet == null || wallet.busy || wallet.delivery.isNotEmpty()) {
                inventory.refresh()
                _pencilMessages.tryEmit(if (wallet == null) "Inventory unavailable. Please retry."
                    else "Previous activation pending recovery · Synchronizing inventory")
                return
            }
            if (wallet.total == 0L) return items()
        } else if (!canRecover(recovery)) return
        val request = recovery ?: plan(uid, game)
        if (request == null) {
            _pencilMessages.tryEmit("No missing candidates to add.")
            return
        }
        _state.update { it.copy(pencilBusy = true) }
        viewModelScope.launch {
            try {
                // Flush manual edits before reserving. On recovery the exact input
                // fingerprint must still match; never apply to a newer position.
                withContext(NonCancellable) {
                    saveMutex.withLock {
                        check(session === game && inventory.owner.value == uid)
                        saveAttempt(game)
                    }
                }
                if (!viewModelScope.isActive || session !== game || inventory.owner.value != uid) return@launch
                val changed = inventory.use(request) { receipt ->
                    withContext(NonCancellable) {
                        saveMutex.withLock {
                            if (session !== game || !viewModelScope.isActive || !canRecover(receipt) ||
                                !game.fastPencil().changed) return@withLock false
                            try {
                                saveAttempt(game, receipt)
                            } catch (error: Exception) {
                                game.undo()
                                throw error
                            }
                            if (session === game) syncBoard()
                            true
                        }
                    }
                }
                if (session !== game || inventory.owner.value != uid) return@launch
                if (changed) {
                    gameplayActivityTracker?.record(activityMode)
                    _feedback.tryEmit(FeedbackEvent.SOFT)
                    _pencilMessages.tryEmit("Candidates added · Inventory confirmed")
                    onCloudSyncRequested(false)
                } else _pencilMessages.tryEmit("Activation interrupted. Check recovery before retrying.")
            } catch (_: Exception) {
                inventory.refresh()
                _pencilMessages.tryEmit("Activation interrupted · Checking inventory and recovery")
            } finally {
                _state.update { it.copy(pencilBusy = false) }
            }
        }
    }

    private suspend fun saveAttempt(game: PlaySession, receipt: PencilOperation? = null) {
        val elapsed = currentElapsed()
        when (game) {
            is BoardSession -> check(checkNotNull(boardRepository).save(checkNotNull(boardAttempt), game.snapshot(), elapsed, receipt))
            is SudokuGameSession -> {
                val stored = checkNotNull(storedGame)
                val snapshot = game.snapshot()
                val entity = games.saveProgress(stored, snapshot, elapsed, requireWrite = true, pencil = receipt)
                storedGame = stored.copy(entity = entity, snapshot = snapshot, elapsedMillis = elapsed)
            }
            else -> error("Unknown session")
        }
    }

    fun signInFromGame(signIn: suspend () -> Boolean) {
        val game = session ?: return
        pauseGame()
        viewModelScope.launch {
            try {
                if (boardAttempt?.replay != true) saveMutex.withLock { saveAttempt(game) }
                savedStateHandle["continueGuest"] = true
                if (!signIn()) savedStateHandle["continueGuest"] = false
            } catch (_: Exception) {
                _pencilMessages.tryEmit("Could not save and sign in. Try again.")
            } finally { resumeGame() }
        }
    }

    /**
     * Requests a hint. The first three hints of every attempt open the existing
     * progressive conversation exactly as before. Once those are spent, the
     * request turns into an explicit rewarded-ad offer and no hint is analysed
     * or counted until the SDK confirms the reward.
     */
    fun onHint() {
        val current = _state.value
        if (current.rewardedAdInProgress || current.rewardedOffer != null) return
        if (current.pencilBusy || current.paused || current.isLoading || current.status != GameStatus.IN_PROGRESS) return
        if (current.hintDialog != null) {
            if (current.hintDialog.level in 1..2) advanceHint()
            return
        }
        if (rewardedHintAllowance.requiresReward(current.hintsUsed)) {
            _state.update { it.copy(rewardedOffer = RewardedOfferState()) }
            _feedback.tryEmit(FeedbackEvent.SOFT)
            gameplayActivityTracker?.record(activityMode)
            return
        }
        openHintConversation()
        gameplayActivityTracker?.record(activityMode)
    }

    /** Opens the existing four-step hint conversation for the current board. */
    private fun openHintConversation() {
        val board = currentHintBoard() ?: return
        val resumed = dismissedHint?.reopen(board)
        dismissedHint = null
        val result = resumed?.result ?: findHintFor(board)
        val level = resumed?.level ?: if (result is HintResult.HintAvailable) 1 else 0
        _state.update {
            it.copy(
                hintDialog = HintDialogState(
                    level = level,
                    result = result,
                    board = board
                ),
                hintHighlight = highlightFor(result, level),
                rewardedOffer = null
            )
        }
        _feedback.tryEmit(FeedbackEvent.SOFT)
    }

    fun dismissRewardedOffer() {
        _state.update { it.copy(rewardedOffer = null) }
    }

    /**
     * Capture the tool and attempt at opt-in. A stale SDK callback cannot
     * reward a different tool, a restarted board, or a subsequent ad.
     */
    fun beginRewardedAd(): RewardedHintAdManager.Callbacks? {
        if (studioVisible.value || studioAd != null) return null
        val current = _state.value
        val offer = current.rewardedOffer ?: return null
        val attempt = session ?: return null
        if (current.rewardedAdInProgress || current.isLoading || current.paused ||
            attempt.currentStatus != GameStatus.IN_PROGRESS) return null
        if (!rewardedHintAllowance.beginAd()) return null
        _state.update { it.copy(rewardedOffer = null, rewardedAdInProgress = true) }
        return object : RewardedHintAdManager.Callbacks {
            override val purpose = RewardedHintAdManager.Purpose.Hint
            private fun valid() = lastAd === this && session === attempt &&
                viewModelScope.isActive && !_state.value.isLoading

            override fun onShown() {
                if (valid() && _state.value.rewardedAdInProgress) pauseGame()
            }

            override fun onReward() {
                if (!valid()) return
                val late = rewardedHintAllowance.onRewardEarned()
                _state.update { it.copy(hintAllowance = rewardedHintAllowance.snapshot(it.hintsUsed)) }
                if (late) {
                    resumeGame()
                    openHintConversation()
                }
            }

            override fun onDismissed() {
                if (!valid() || !_state.value.rewardedAdInProgress) return
                val earned = rewardedHintAllowance.onAdClosed()
                _state.update { it.copy(rewardedAdInProgress = false) }
                resumeGame()
                if (earned) openHintConversation()
            }

            override fun onFailed() {
                if (!valid() || !_state.value.rewardedAdInProgress) return
                rewardedHintAllowance.onAdFailed()
                _state.update { it.copy(rewardedAdInProgress = false, rewardedOffer = offer.copy(adUnavailable = true)) }
                resumeGame()
            }
        }.also { lastAd = it }
    }

    /**
     * Advances one step: clue → technique → reasoning → reveal answer.
     * The board is re-checked first; if it changed since the hint was computed,
     * the stale deduction is discarded and a fresh one is analysed instead.
     */
    fun advanceHint() {
        val dialog = _state.value.hintDialog ?: return
        val available = dialog.result as? HintResult.HintAvailable ?: return
        val board = currentHintBoard() ?: return
        if (board != dialog.board) {
            replaceWithFreshHint(board)
            return
        }
        if (dialog.level >= 4) return
        val nextLevel = dialog.level + 1
        if (nextLevel >= 4) {
            when (val hint = available.hint) {
                is SudokuHint.Placement -> {
                    // The player explicitly chose "Reveal answer": fill the cell
                    // with the existing hint mechanism so provenance, scoring
                    // exclusions and persistence all behave exactly as before.
                    val filled = applyHintFill(hint)
                    if (!filled) {
                        // The target stopped being a valid placement; recompute honestly.
                        replaceWithFreshHint(board)
                        return
                    }
                    // Completing the puzzle takes over the screen; don't leave the
                    // hint card floating over the completion flow.
                    if (_state.value.status != GameStatus.IN_PROGRESS) {
                        _state.update { it.copy(hintDialog = null, hintHighlight = null) }
                        return
                    }
                    _state.update {
                        it.copy(
                            hintDialog = dialog.copy(level = 4),
                            hintHighlight = highlightFor(available, 4)
                        )
                    }
                }

                is SudokuHint.Elimination -> {
                    // Revealing an elimination never fills a cell, removes notes,
                    // or changes gameplay state. The player must still choose
                    // "Apply elimination" explicitly.
                    _state.update {
                        it.copy(
                            hintDialog = dialog.copy(level = 4),
                            hintHighlight = highlightFor(available, 4)
                        )
                    }
                }
            }
        } else {
            _state.update {
                it.copy(
                    hintDialog = dialog.copy(level = nextLevel),
                    hintHighlight = highlightFor(available, nextLevel)
                )
            }
        }
        _feedback.tryEmit(FeedbackEvent.TAP)
    }

    /**
     * Applies a revealed elimination to the logical candidate state only.
     *
     * The board and the player's pencil notes are untouched. Numbered boards also retain
     * the deduction across resumes, since it belongs to this exact attempt.
     * The hint counter is incremented here, exactly once, because this is the
     * moment the player explicitly accepts the deduction. Merely opening or
     * reading the card never counts.
     */
    fun applyEliminationHint() {
        val dialog = _state.value.hintDialog ?: return
        if (dialog.level < 4 || dialog.eliminationApplied) return
        val available = dialog.result as? HintResult.HintAvailable ?: return
        val hint = available.hint as? SudokuHint.Elimination ?: return
        val board = currentHintBoard() ?: return
        if (board != dialog.board) {
            replaceWithFreshHint(board)
            return
        }
        val outcome = if (board is BoardPosition) {
            (session as BoardSession).eliminate(hint)
        } else {
            val classic = board as HintBoard
            val state = logicalStateFor(classic) ?: return
            val updated = EliminationHintApplier.apply(classic, state, hint)
            if (updated == null) {
                replaceWithFreshHint(board)
                return
            }
            val game = session as? SudokuGameSession ?: return
            game.recordEliminationHint().also { if (it.changed) temporaryHintState = updated }
        }
        if (!outcome.changed) return

        // The elimination was actually applied, so this hint is consumed.
        rewardedHintAllowance.consumeBonusHint()
        handleOutcome(outcome, hintAction = true)
        _state.update {
            it.copy(
                hintDialog = dialog.copy(level = 4, eliminationApplied = true),
                hintHighlight = highlightFor(available, 4)
            )
        }
        _feedback.tryEmit(FeedbackEvent.TAP)
    }

    /** Closes the hint conversation and clears its board highlight. */
    fun dismissHint() {
        if (_state.value.hintDialog == null && _state.value.hintHighlight == null) return
        dismissedHint = _state.value.hintDialog
        _state.update { it.copy(hintDialog = null, hintHighlight = null) }
    }

    /**
     * Recomputes an honest hint after the board changed or a deduction became
     * stale, and returns the conversation to the gentle first step.
     */
    private fun replaceWithFreshHint(board: HintPosition) {
        val fresh = findHintFor(board)
        val level = if (fresh is HintResult.HintAvailable) 1 else 0
        _state.update {
            it.copy(
                hintDialog = HintDialogState(
                    level = level,
                    result = fresh,
                    board = board
                ),
                hintHighlight = highlightFor(fresh, level)
            )
        }
    }

    /** Runs the engine against the current board and logical eliminations. */
    private fun findHintFor(board: HintPosition): HintResult =
        if (board is BoardPosition) (session as BoardSession).hint()
        else hintEngine.findHint(
            board = board as HintBoard,
            eliminatedCandidates = logicalEliminations(board),
            preferredCell = session?.selectedIndex
        )

    private fun hintIdentity(): HintSessionIdentity? {
        val stored = storedGame ?: return null
        val game = session as? SudokuGameSession ?: return null
        return HintSessionIdentity(
            puzzleKey = stored.entity.sessionKey,
            difficulty = game.puzzle.difficulty.name,
            level = game.puzzle.level,
            dailyDate = game.puzzle.dailyDate?.toString()
        )
    }

    /**
     * Returns the temporary state only if it still belongs to this puzzle and
     * board. A puzzle change, restart, completion or unexpected board edit
     * therefore discards every dependent elimination instead of applying it to
     * an unrelated position.
     */
    private fun logicalStateFor(board: HintBoard): TemporaryHintState? {
        val identity = hintIdentity() ?: return null
        val existing = temporaryHintState
        if (existing != null && existing.matches(identity, board.values)) return existing
        return TemporaryHintState.start(identity, board.values).also {
            temporaryHintState = it
        }
    }

    private fun logicalEliminations(board: HintBoard): Map<Int, Set<Int>> =
        logicalStateFor(board)?.eliminatedCandidates.orEmpty()

    /**
     * The logical board the hint engine reasons about. Givens and the verified
     * solution are taken from the session's puzzle; displayed values include the
     * player's current entries. The solution is only used to judge correctness,
     * never as the source of a deduction.
     */
    private fun currentHintBoard(): HintPosition? {
        (session as? BoardSession)?.let { return it.position() }
        val game = session as? SudokuGameSession ?: return null
        val snapshot = game.snapshot()
        val givens = (0 until 81).filter { game.puzzle.isGiven(it) }.toSet()
        return HintBoard(
            values = snapshot.grid,
            solution = game.puzzle.solution.values,
            givenIndices = givens
        )
    }

    /** Fills exactly the deduced cell through the existing hint path. */
    private fun applyHintFill(hint: SudokuHint.Placement): Boolean {
        val game = session ?: return false
        val before = game.snapshot().grid
        if (before[hint.targetIndex] != 0) return false
        val outcome = game.useHint(hint)
        if (!outcome.changed) return false

        // The answer was revealed, so this hint is consumed. A banked bonus is
        // spent first; a free hint was already accounted for by hintsUsed.
        rewardedHintAllowance.consumeBonusHint()
        val snapshot = game.snapshot()
        if (snapshot.grid[hint.targetIndex] != hint.answer) return false
        // A proven placement preserves earlier eliminations on other cells.
        temporaryHintState = hintIdentity()?.let { identity ->
            (currentHintBoard() as? HintBoard)?.let { temporaryHintState?.afterPlacement(identity, it, hint) }
        }
        val selected = game.selectedIndex
        val value = selected?.let { snapshot.grid[it] } ?: 0
        _state.update {
            it.copy(highlightedNumber = if (value in geometry.digits) value else 0)
        }
        emitCompletionWave(outcome)
        pendingPuzzleScoreEvent = outcome.scoreEvents.firstOrNull {
            it.type == ScoreEventType.PUZZLE_COMPLETION
        }
        handleOutcome(outcome, hintAction = true)
        return true
    }

    /**
     * Level 1 and 2 highlight the relevant unit without singling out a cell;
     * levels 3 and 4 additionally highlight the placement target. For eliminations,
     * show the pattern, then candidate evidence, then the exact removals.
     */
    private fun highlightFor(result: HintResult, level: Int): HintHighlight? {
        val hint = (result as? HintResult.HintAvailable)?.hint ?: return null
        if (level <= 0) return null
        return when (hint) {
            is SudokuHint.Placement -> HintHighlight(
                focusIndices = hint.focusIndices,
                targetIndex = if (level >= 3) hint.targetIndex else null
            )

            is SudokuHint.Elimination -> HintHighlight(
                focusIndices = hint.focusIndices,
                patternIndices = if (level >= 2) hint.patternIndices else emptySet(),
                eliminationIndices = if (level >= 4) hint.eliminationIndices else emptySet(),
                candidateOverlay = if (level >= 3) hint.candidateEvidence else emptyMap(),
                eliminatedCandidates = if (level >= 4) {
                    hint.eliminations.associate { it.index to it.digits }
                } else {
                    emptyMap()
                }
            )
        }
    }

    fun pauseGame() {
        val current = _state.value
        if (current.status != GameStatus.IN_PROGRESS || current.isLoading) return
        pauseTimer()
        _state.update {
            it.copy(paused = true, hintDialog = null, hintHighlight = null)
        }
        saveSignal.tryEmit(Unit)
    }

    fun resumeGame() {
        val current = _state.value
        if (current.status != GameStatus.IN_PROGRESS || current.isLoading) return
        _state.update { it.copy(paused = false) }
        startTimer()
    }

    fun onAppBackgrounded() {
        // AdMob's full-screen Activity stops the host. Keep Studio's clock
        // freeze instead of opening Pause and clearing the active hint.
        if (studioAd != null) return
        val current = _state.value
        if (current.isLoading) return
        if (current.status == GameStatus.IN_PROGRESS) {
            pauseTimer()
            if (!current.paused) {
                _state.update {
                    it.copy(paused = true, hintDialog = null, hintHighlight = null)
                }
            }
            saveSignal.tryEmit(Unit)
        }
    }

    fun onExit() {
        // The activation owns both the manual flush and the candidate transaction.
        // Never queue the tentative in-memory fill as an ordinary exit save.
        if (_state.value.pencilBusy) {
            pauseTimer()
            return
        }
        if (boardRepository != null) {
            pauseTimer()
            saveBoard()
            return
        }
        temporaryHintState = null
        val stored = storedGame
        val game = session as? SudokuGameSession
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
                try {
                    // An earlier autosave may have advanced our own Room revision
                    // while this exit (including a last-second Undo) was queued.
                    val latest = storedGame?.takeIf { session === game && it.entity.id == stored.entity.id }
                        ?: return@withLock
                    games.saveProgress(latest, snapshot, elapsed)
                    noteSaveSuccess()
                    // The exit is confirmed; forget this session's interruption
                    // marker so it is not reported on the next launch. Other
                    // sessions' markers (if any) are untouched.
                    settingsRepository.clearInterruptionMarker(stored.entity.sessionKey)
                } catch (_: Exception) {
                    noteSaveFailure()
                }
            }
        }
    }

    fun dismissCompletionOverlay() {
        _state.update { it.copy(showCompletionOverlay = false, isReview = true) }
    }

    fun dismissSessionNotice() {
        _state.update { it.copy(sessionNotice = null) }
    }

    /** Dismisses the one-time achievement notification after it is shown. */
    fun dismissAchievementUnlock() {
        val unlocked = _state.value.achievementUnlock ?: return
        _state.update { it.copy(achievementUnlock = null) }
        viewModelScope.launch {
            achievementsRepository.dismissNotification(unlocked.definition.id)
        }
    }

    /**
     * Dismisses the save-failure warning without resetting the failure streak:
     * later failures of the same streak stay silent until a successful save
     * resets it and a new streak reaches the threshold again.
     */
    fun dismissSaveFailureWarning() {
        _state.update { it.copy(saveFailureWarning = null) }
    }

    fun showCompletionResult() {
        if (_state.value.completion != null) {
            _state.update { it.copy(showCompletionOverlay = true) }
        }
    }

    fun restart() {
        if (_state.value.pencilBusy) return
        boardAttempt?.let { return loadGame(it) }
        val stored = storedGame ?: return
        viewModelScope.launch {
            try {
                val fresh = games.reset(stored)
                storedGame = fresh
                baseElapsed = 0L
                _elapsedMillis.value = 0L
                val gameSession = SudokuGameSession(
                    puzzle = fresh.puzzle,
                    mode = GameMode.fromStorage(fresh.entity.mode),
                    restoredSnapshot = fresh.snapshot,
                    mistakeLimit = settingsFlow.value.mistakeLimit,
                    autoRemoveConflictingNotes = settingsFlow.value.autoRemoveConflictingNotes
                )
                session = gameSession
                dismissedHint = null
                completionStarted = false
                temporaryHintState = null
                rewardedHintAllowance.reset()
                _state.value = GameUiState(
                    isLoading = false,
                    mode = GameMode.fromStorage(fresh.entity.mode),
                    difficulty = fresh.puzzle.difficulty,
                    level = fresh.puzzle.level,
                    isDaily = fresh.puzzle.dailyDate != null,
                    dailyDate = fresh.puzzle.dailyDate,
                    shopTitle = ShopPuzzleCatalog.findByGrid(fresh.puzzle.initial.toGridString())?.title,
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

    private fun emitCompletionWave(outcome: MoveOutcome, sourceCell: Int? = null) {
        if (outcome.completedRows.isEmpty() &&
            outcome.completedColumns.isEmpty() &&
            outcome.completedSubgrids.isEmpty()
        ) {
            return
        }
        val puzzleKey = boardAttempt?.id ?: storedGame?.entity?.sessionKey ?: return
        // One entry can finish at most one row, one column and one subgrid.
        // Keep them in a single event so the UI can merge overlapping cells.
        _lineCompletionEvents.tryEmit(
            LineCompletionEvent(
                puzzleKey = puzzleKey,
                sourceCell = sourceCell,
                geometry = geometry,
                celebrateBoard = outcome.completed,
                row = outcome.completedRows.firstOrNull(),
                column = outcome.completedColumns.firstOrNull(),
                subgrid = outcome.completedSubgrids.firstOrNull(),
                scoreEvents = outcome.scoreEvents.filter {
                    it.type == ScoreEventType.ROW_COMPLETION ||
                        it.type == ScoreEventType.COLUMN_COMPLETION ||
                        it.type == ScoreEventType.SUBGRID_COMPLETION ||
                        (geometry != BoardGeometry.CLASSIC && it.type == ScoreEventType.PUZZLE_COMPLETION)
                }
            )
        )
    }

    private fun handleOutcome(
        outcome: MoveOutcome,
        noteAction: Boolean = false,
        hintAction: Boolean = false,
        manualEntry: Int? = null
    ) {
        syncBoard(manualEntry = manualEntry)
        if (boardRepository != null && !hintAction) {
            dismissedHint = null
            _state.update { it.copy(hintDialog = null, hintHighlight = null) }
        }
        if (!hintAction && temporaryHintState != null) {
            val grid = session?.snapshot()?.grid
            if (temporaryHintState?.boardValues != grid) {
                temporaryHintState = null
                dismissedHint = null
                _state.update { it.copy(hintDialog = null, hintHighlight = null) }
            }
        }
        if (outcome.completed) {
            temporaryHintState = null
            _feedback.tryEmit(FeedbackEvent.SUCCESS)
            finishCompleted()
            return
        }
        if (outcome.outOfMistakes) {
            temporaryHintState = null
            pauseTimer()
            _state.update {
                it.copy(
                    showGameOverOverlay = true,
                    hintDialog = null,
                    hintHighlight = null
                )
            }
            _feedback.tryEmit(FeedbackEvent.ERROR)
            if (boardRepository != null) saveBoard() else viewModelScope.launch { persistNow() }
            return
        }
        when {
            outcome.mistakeAdded -> _feedback.tryEmit(FeedbackEvent.ERROR)
            noteAction || hintAction -> _feedback.tryEmit(FeedbackEvent.SOFT)
            else -> _feedback.tryEmit(FeedbackEvent.TAP)
        }
        if (boardRepository != null) saveBoard() else saveSignal.tryEmit(Unit)
    }

    // Enqueue the immutable snapshot before navigation can clear this VM.
    private fun saveBoard() {
        if (_state.value.pencilBusy) return
        val repository = boardRepository ?: return
        val attempt = boardAttempt ?: return
        val snapshot = (session as? BoardSession)?.snapshot() ?: return
        val elapsed = currentElapsed()
        val assisted = snapshot.status == GameStatus.COMPLETED && sightAssisted()
        applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                if (!repository.save(attempt, snapshot, elapsed, futureSight = assisted)) return@launch
                noteSaveSuccess()
                if (repository.active.value != attempt.owner) return@launch
                val completed = snapshot.status == GameStatus.COMPLETED
                if (completed) {
                    val mode = if (geometry == BoardGeometry.HEX) "HEX" else "MINI"
                    runCatching { settingsRepository.updateLocal(attempt.owner) {
                        put("game:$mode", attempt.id)
                    } }
                    val pending = runCatching {
                        achievementsRepository.evaluate(expectedOwner = attempt.owner, refreshCredits = true,
                            scoreAdded = snapshot.score).pendingNotifications
                    }.getOrDefault(emptyList())
                    val category = if (geometry == BoardGeometry.HEX) AchievementCategory.HEX else AchievementCategory.MINI
                    val badge = pending.firstOrNull { it.definition.category == category }
                        ?: pending.firstOrNull()
                    if (badge != null) viewModelScope.launch {
                        if (boardAttempt?.id == attempt.id && repository.active.value == attempt.owner) {
                            _state.update { it.copy(achievementUnlock = badge) }
                        }
                    }
                }
                if (attempt.owner != PartitionIds.GUEST && repository.active.value == attempt.owner) {
                    onCloudSyncRequested(completed)
                }
            } catch (_: Exception) {
                _state.update { it.copy(saveFailureWarning = SAVE_FAILURE_WARNING_TEXT) }
            }
        }
    }

    fun finishBoardAnimation(animationKey: String) {
        if (completionAnimationKey != animationKey || !_state.value.isFinishing) return
        _state.update { it.copy(isFinishing = false, showCompletionOverlay = true, isReview = true) }
    }

    /** Compatibility name for the existing numbered-board call sites. */
    fun finishMiniAnimation(attemptId: String) = finishBoardAnimation(attemptId)

    private fun finishCompleted() {
        if (completionStarted) return
        completionStarted = true
        temporaryHintState = null
        boardAttempt?.let { attempt ->
            completionAnimationKey = attempt.id
            pauseTimer()
            saveBoard()
            val duration = currentElapsed()
            _state.update {
                it.copy(isFinishing = true, hintDialog = null, hintHighlight = null,
                    completion = CompletionSummary(
                        durationMillis = duration,
                        difficulty = it.difficulty,
                        mistakes = it.mistakes,
                        hintsUsed = it.hintsUsed,
                        isPersonalBest = !attempt.replay && (attempt.previousBest?.let { best -> duration < best } ?: true),
                        bestMillis = if (attempt.replay) attempt.previousBest else minOf(duration, attempt.previousBest ?: duration),
                        nextLevel = null,
                        isDaily = false,
                        finalScore = it.currentScore,
                        baseScore = it.currentScore,
                        geometry = geometry,
                        perfect = it.mistakes == 0 && it.hintsUsed == 0 && !sightAssisted()
                    )
                )
            }
            // A configuration change can cancel the UI wave collector.
            viewModelScope.launch {
                delay(6500)
                finishMiniAnimation(attempt.id)
            }
            return
        }
        val stored = storedGame ?: return
        val game = session as? SudokuGameSession ?: return
        pauseTimer()
        completionAnimationKey = stored.entity.sessionKey
        val snapshot = game.snapshot()
        val duration = currentElapsed()
        val baseScore = game.currentScore
        val multiplier = ScoringConfig.multiplierFor(stored.puzzle.difficulty)
        val adjustedScore = ScoringConfig.finalBoardScore(baseScore, stored.puzzle.difficulty)
        _state.update { it.copy(isFinishing = true, paused = false) }
        viewModelScope.launch {
            try {
                val assisted = sightAssisted()
                val result = games.completeSession(stored, snapshot, duration, adjustedScore, futureSight = assisted)
                if (result.recordedScore != null) {
                    val owner = stored.entity.ownerUid
                    val mode = when {
                        stored.puzzle.dailyDate != null -> "DAILY"
                        GameRepository.isShopSession(stored.entity.sessionKey) -> "VAULT"
                        else -> "CLASSIC"
                    }
                    val id = "${result.completedAt}:${stored.entity.sessionKey}"
                    runCatching { settingsRepository.updateLocal(owner) {
                        val updated = put("game:$mode", id)
                        if (mode == "DAILY") updated.put("daily", id) else updated
                    } }
                }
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
                    difficultyMultiplier = multiplier,
                    perfect = snapshot.mistakes == 0 && snapshot.hintsUsed == 0 && !assisted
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
                        isFinishing = true,
                        status = GameStatus.COMPLETED,
                        isReview = false,
                        completion = summary,
                        showCompletionOverlay = false,
                        paused = false,
                        canUndo = false,
                        hintDialog = null,
                        hintHighlight = null
                    )
                }
                syncBoard()
                // Persist any newly earned badges. This never awards score and
                // never touches the completion record itself; failures here must
                // not break the completed-game flow.
                val unlocked = runCatching { achievementsRepository.evaluate(expectedOwner = stored.entity.ownerUid,
                    refreshCredits = false, scoreAdded = result.recordedScore ?: 0) }
                    .getOrNull()
                    ?.pendingNotifications
                    ?.firstOrNull()
                if (unlocked != null) {
                    _state.update { it.copy(achievementUnlock = unlocked) }
                }
                // A completed puzzle changes scores, levels, streaks and
                // achievements, so back it up promptly when signed in.
                onCloudSyncRequested(true)
                // The shared completion wave normally advances the screen
                // sooner. This is only a safety net for a paused/recreated
                // collector and does not act as the startup/completion timer.
                viewModelScope.launch {
                    delay(6500)
                    finishBoardAnimation(stored.entity.sessionKey)
                }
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
    private fun syncBoard(boardLoadId: Int? = null, initial: GameUiState? = null, manualEntry: Int? = null) {
        val game = session ?: return
        val snapshot = game.snapshot()
        val errors = game.incorrectIndices()
        val conflicts = game.conflictIndices()
        val cells = geometry.indices.map { snapshot.cell(it) }
        val completed = completedSymbols(geometry, snapshot.grid, errors)
        _state.update {
            (initial ?: it).copy(
                cells = cells,
                selectedIndex = game.selectedIndex,
                mistakes = snapshot.mistakes,
                hintsUsed = snapshot.hintsUsed,
                hintAllowance = rewardedHintAllowance.snapshot(snapshot.hintsUsed),
                status = snapshot.status,
                errorIndices = errors,
                conflictIndices = conflicts,
                completedNumbers = completed,
                manualEntry = manualEntry,
                restoredBoard = if (boardLoadId == null) it.restoredBoard else baseElapsed > 0 ||
                    cells.any { cell -> (!cell.given && cell.value != 0) || cell.notes.isNotEmpty() },
                canUndo = game.canUndo,
                currentScore = game.currentScore,
                boardLoadId = boardLoadId ?: it.boardLoadId
            )
        }
    }

    private suspend fun persistNow() {
        if (_state.value.pencilBusy) return
        if (boardRepository != null) return saveBoard()
        val stored = storedGame ?: return
        val game = session as? SudokuGameSession ?: return
        if (game.currentStatus != GameStatus.IN_PROGRESS &&
            game.currentStatus != GameStatus.FAILED
        ) {
            return
        }
        saveMutex.withLock {
            try {
                val snapshot = game.snapshot()
                val elapsed = currentElapsed()
                val latest = storedGame?.takeIf { session === game && it.entity.id == stored.entity.id } ?: return@withLock
                val entity = games.saveProgress(latest, snapshot, elapsed)
                storedGame = latest.copy(entity = entity, snapshot = snapshot, elapsedMillis = elapsed)
                noteSaveSuccess()
                // Unfinished progress is backed up in the background. The merge
                // is coalesced, so periodic autosaves never flood Firestore.
                onCloudSyncRequested(false)
            } catch (_: Exception) {
                // A transient save failure should never interrupt play. The next
                // save/stop will retry with the latest board; consecutive failures
                // are tracked so the player is warned once persistence keeps
                // failing.
                noteSaveFailure()
            }
        }
    }

    /**
     * Records a failed persistence attempt. Both [persistNow] and the exit save
     * run under [saveMutex], so the streak can never be corrupted by
     * concurrent save requests.
     */
    private fun noteSaveFailure() {
        consecutiveSaveFailures++
        if (consecutiveSaveFailures >= SAVE_FAILURE_WARNING_THRESHOLD && !saveFailureWarningShown) {
            saveFailureWarningShown = true
            _state.update { it.copy(saveFailureWarning = SAVE_FAILURE_WARNING_TEXT) }
        }
    }

    /**
     * Records a successful persistence attempt: the streak resets and any
     * visible warning clears automatically. Skipped when nothing is visible,
     * so routine saves never trigger an extra recomposition.
     */
    private fun noteSaveSuccess() {
        consecutiveSaveFailures = 0
        if (saveFailureWarningShown) {
            saveFailureWarningShown = false
            _state.update { it.copy(saveFailureWarning = null) }
        }
    }

    private fun startTimer() {
        if (running) return
        if (studioVisible.value) {
            resumeAfterStudio = true
            return
        }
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

    companion object {
        /** Consecutive failed saves before the warning banner appears. */
        private const val SAVE_FAILURE_WARNING_THRESHOLD = 3
        private const val SAVE_FAILURE_WARNING_TEXT =
            "Your progress may not be saving. Please check your device storage and try again."
    }
}
