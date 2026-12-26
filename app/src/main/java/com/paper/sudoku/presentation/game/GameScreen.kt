package com.paper.sudoku.presentation.game

import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.PaperDialogShape
import com.paper.sudoku.presentation.components.paperEntrance
import android.os.SystemClock
import android.animation.ValueAnimator
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.material.icons.outlined.EmojiEvents
import com.paper.sudoku.presentation.components.paperEntrance
import com.paper.sudoku.presentation.components.paperPress
import com.paper.sudoku.R as PaperRes
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.animation.core.LinearEasing
import com.paper.sudoku.presentation.components.BoardOpening
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.game.RewardedHintAllowance
import com.paper.sudoku.domain.hints.HintResult
import com.paper.sudoku.domain.hints.SudokuHint
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.components.HandDrawnDivider
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PaperLightbulb
import com.paper.sudoku.presentation.components.PaperPill
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.SudokuBoard
import com.paper.sudoku.presentation.components.FloatingScorePopup
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.data.repository.PencilStage
import com.paper.sudoku.presentation.profile.AchievementUnlockedDialog
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.game.studio.LocalBoardPalette
import com.paper.sudoku.presentation.game.studio.GameplayBackground
import com.paper.sudoku.presentation.game.studio.LocalBoardWallpaper
import com.paper.sudoku.presentation.game.studio.wallpaperContrast
import com.paper.sudoku.domain.model.BoardWallpaper
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.util.formatDuration
import com.paper.sudoku.util.rememberFeedbackController
import kotlin.math.PI
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.first
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun GameUiState.openingFor(lastOpening: Int): BoardOpening? =
    if (boardLoadId > 0 && boardLoadId != lastOpening && status == GameStatus.IN_PROGRESS &&
        !isLoading && !paused && !isReview && !isFinishing && cells.isNotEmpty()) BoardOpening(cells) else null

@Composable
fun GameScreen(
    viewModel: GameViewModel,
    rewardedHintAdManager: RewardedHintAdManager,
    inventory: com.paper.sudoku.data.repository.PencilInventory,
    signIn: suspend () -> Boolean,
    onItems: () -> Unit,
    onBack: () -> Unit,
    onNextLevel: (Difficulty, Int) -> Unit,
    onHome: () -> Unit,
    onSettings: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val account by inventory.owner.collectAsStateWithLifecycle()
    val wallet by inventory.balance.collectAsStateWithLifecycle()
    val progress by inventory.progress.collectAsStateWithLifecycle()
    val activation = progress?.takeIf { it.uid == account }
    var visibleProgress by remember(activation) { mutableStateOf(true) }
    LaunchedEffect(activation) {
        if (activation?.stage in listOf(PencilStage.CONFIRMED, PencilStage.FAILED, PencilStage.RECOVERY)) {
            delay(4500)
            visibleProgress = false
        }
    }
    val receipt = activation?.receipt
    LaunchedEffect(inventory, state.boardLoadId) { inventory.refresh() }
    var showReceipt by remember(receipt?.id) { mutableStateOf(false) }
    var showFastPencilNotice by remember { mutableStateOf(false) }
    if (receipt != null && showReceipt) {
        val rows = remember(receipt) { receipt.rows() }
        androidx.compose.material3.AlertDialog(shape = PaperDialogShape,
            onDismissRequest = { showReceipt = false },
            title = { Text("Saved Fast Pencil result") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("Original board · 0 means empty. Notes are listed by column. Marking this viewed leaves your current game unchanged.")
                    rows.forEach { Text(it, modifier = Modifier.padding(vertical = 6.dp)) }
                }
            },
            confirmButton = {
                TextButton(shape = SmallActionShape, onClick = { viewModel.acceptReceipt(receipt); showReceipt = false }) { Text("Mark viewed") }
            },
            dismissButton = { TextButton(shape = SmallActionShape, onClick = { showReceipt = false }) { Text("Close") } }
        )
    }
    var login by remember { mutableStateOf(false) }
    var sightLogin by remember { mutableStateOf(false) }
    if (login || sightLogin) {
        androidx.compose.material3.AlertDialog(shape = PaperDialogShape,
            onDismissRequest = { login = false; sightLogin = false },
            title = { Text(if (sightLogin) "Future Sight requires an account" else "Fast Pencil requires an account") },
            text = { Text(if (sightLogin) "Sign in to use your own Future Sight credits. This puzzle stays in guest progress." else "Sign in to receive 5 free Fast Pencils and keep your inventory synchronized. This puzzle will stay in your guest progress.") },
            confirmButton = { androidx.compose.material3.TextButton(shape = SmallActionShape, onClick = {
                login = false; sightLogin = false
                viewModel.signInFromGame(signIn)
            }) { Text("Sign In") } },
            dismissButton = { androidx.compose.material3.TextButton(shape = SmallActionShape, onClick = { login = false; sightLogin = false }) { Text("Cancel") } }
        )
    }
    val elapsed by viewModel.elapsedMillis.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    val lifecycleOwner = LocalLifecycleOwner.current
    val hostActivity = LocalActivity.current
    val latestSettings by rememberUpdatedState(settings)

    // Make sure a fresh ad is ready before the player even opts in, and replace
    // a creative that has reached the end of its usable life.
    LaunchedEffect(state.rewardedOffer) {
        if (state.rewardedOffer != null) {
            rewardedHintAdManager.prepareForOffer()
        }
    }
    if (showFastPencilNotice) {
        FastPencilNoticeDialog(
            onContinue = {
                showFastPencilNotice = false
                viewModel.onFastPencil({ login = true }, onItems)
            },
            onDismiss = { showFastPencilNotice = false }
        )
    }

    var pencilMessage by remember(state.boardLoadId) { mutableStateOf<String?>(null) }
    LaunchedEffect(viewModel, state.boardLoadId) {
        viewModel.pencilMessages.collectLatest {
            pencilMessage = it
            delay(2200)
            pencilMessage = null
        }
    }

    // The hint conversation is modal: back closes it before leaving the game.
    BackHandler(enabled = state.hintDialog != null) {
        viewModel.dismissHint()
    }

    // --- Contextual idle hint-bulb reminder ----------------------------------------
    // A single-slot, presentation-only request for the glowing bulb near the
    // selected cell. Each reminder is a new event id, so the bulb refreshes
    // (never stacks) and dismisses itself when its animation finishes.
    var hintBulbEvent by remember { mutableStateOf<HintBulbEvent?>(null) }
    // Plain, non-observable marker of the last meaningful gameplay
    // interaction. Marking it must never trigger a recomposition.
    val idleTracker = remember { IdleTracker() }
    // The reminder loop only runs while the screen is actually in the
    // foreground, so a pending idle job is cancelled the moment the gameplay
    // screen leaves the foreground.
    val foregroundState = remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED)
    }

    // Transient, presentation-only highlight/scale values for the completion
    // wave. They never feed back into the puzzle or scoring state.
    val lineGlow = remember { mutableStateMapOf<Int, Float>() }
    val lineScale = remember { mutableStateMapOf<Int, Float>() }
    val seenLineWaves = remember(state.boardLoadId) { mutableSetOf<String>() }
    var flourish by remember(state.boardLoadId) { mutableStateOf<Flourish?>(null) }
    var lastFlourish by remember { mutableStateOf<String?>(null) }
    val studioOpen by viewModel.boardStudioOpen.collectAsStateWithLifecycle()
    val canPlay = foregroundState.value && settings.soundEnabled && !state.paused && !studioOpen
    val audible by rememberUpdatedState(canPlay)
    LaunchedEffect(canPlay) {
        if (canPlay) feedback.prepareAccents() else feedback.silenceAccent()
    }
    LaunchedEffect(flourish) {
        if (flourish != null) {
            delay(1250)
            flourish = null
        }
    }
    val scorePopups = remember { mutableStateListOf<ScoreEvent>() }
    val seenScorePopupIds = remember { mutableSetOf<String>() }

    LaunchedEffect(viewModel, state.boardLoadId, foregroundState.value, state.paused, studioOpen) {
        if (!foregroundState.value || state.paused || studioOpen) {
            flourish = null
            return@LaunchedEffect
        }
        viewModel.lineCompletionEvents.collect { event ->
            event.takeUnseen(seenLineWaves)?.let { accepted ->
                if (ValueAnimator.areAnimatorsEnabled()) {
                    flourish = Flourish(accepted, lastFlourish).also { lastFlourish = it.text }
                } else {
                    accepted.scoreEvents.forEach { if (seenScorePopupIds.add(it.id)) scorePopups.add(it) }
                    if (accepted.celebrateBoard) {
                        // With no wave delay, the Classic result may still be saving.
                        viewModel.state.first { it.completion != null || !it.isFinishing }
                        viewModel.finishBoardAnimation(accepted.puzzleKey)
                    }
                    return@collect
                }
                // The triggering correct-entry pop already played at input
                // time. Skip only that cell's wave pop to avoid an
                // unnecessarily loud double-pop; all other cells play at
                // their exact scale-up start frame.
                val triggeringCell = accepted.sourceCell ?: accepted.scoreEvents
                    .firstOrNull { it.type == ScoreEventType.CORRECT_ENTRY }
                    ?.sourceCell
                playCompletionWave(
                    event = accepted,
                    glow = lineGlow,
                    scale = lineScale,
                    onScorePopup = { popup ->
                        if (seenScorePopupIds.add(popup.id)) scorePopups.add(popup)
                    },
                    onCellStart = { cell ->
                        if (cell != triggeringCell) {
                            feedback.correctEntry(audible)
                        }
                    }
                )
                if (accepted.units > 1 || accepted.celebrateBoard) {
                    feedback.accent(if (accepted.celebrateBoard || accepted.units == 3)
                        PaperRes.raw.paper_trio else PaperRes.raw.paper_pair, audible)
                }
                if (accepted.celebrateBoard) viewModel.finishBoardAnimation(accepted.puzzleKey)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.scorePopupEvents.collect { popup ->
            if (seenScorePopupIds.add(popup.id)) scorePopups.add(popup)
        }
    }

    // Single bubble slot: a new event replaces (never stacks) the current bubble.
    var lockBubbleEvent by remember { mutableStateOf<LockBubbleEvent?>(null) }
    LaunchedEffect(viewModel) {
        viewModel.lockBubbleEvents.collect { event ->
            lockBubbleEvent = event
        }
    }

    LaunchedEffect(Unit) {
        viewModel.feedback.collect { event ->
            val current = latestSettings
            when (event) {
                FeedbackEvent.TAP -> feedback.tap(current.soundEnabled, current.hapticsEnabled)
                FeedbackEvent.SOFT -> feedback.soft(current.soundEnabled, current.hapticsEnabled)
                FeedbackEvent.ERROR -> feedback.error(current.soundEnabled, current.hapticsEnabled)
                FeedbackEvent.SUCCESS -> feedback.success(current.soundEnabled, current.hapticsEnabled)
                FeedbackEvent.CORRECT_ENTRY -> feedback.correctEntry(current.soundEnabled)
            }
        }
    }

    // Explicit Resume re-arms this guard. A layout change, modal or recomposition
    // does not count as entering a puzzle.
    var lastOpening by rememberSaveable { mutableStateOf(-1) }
    LaunchedEffect(settings.soundEnabled) {
        if (!settings.soundEnabled) feedback.stopReveal()
    }

    // --- Contextual idle hint-bulb reminder ------------------------------------------
    // While a player has a selected, editable cell and sits idle, a small
    // glowing bulb floats near that cell: first after ~8 s of inactivity,
    // then ~every 15 s while they stay idle. Any meaningful interaction
    // (which marks the idle tracker) restarts the 8 s window and cancels a
    // bulb on screen; a changed selection repositions the reminder to the
    // new cell. A lightweight poll keeps the loop simple and it cancels
    // cleanly on recomposition or when the screen leaves the foreground
    // (keyed on both the viewModel and foregroundState), so an old
    // session's timer can't leak into a newly opened one. The reminder is
    // purely presentational: it never triggers or consumes a hint.
    LaunchedEffect(viewModel, foregroundState.value, studioOpen) {
        if (!foregroundState.value || studioOpen) return@LaunchedEffect
        // (Re)starting the loop happens on entry and whenever the screen
        // returns to the foreground; reset the idle window so a bulb can't
        // fire instantly from time accumulated while the screen was hidden.
        idleTracker.mark()
        var bulbSequence = 0
        var lastCell: Int? = null
        var reminded = false
        var lastReminderTime = 0L
        var lastSeenInteraction = idleTracker.lastInteractionMillis
        while (isActive) {
            delay(250)
            val ui = viewModel.state.value
            // Remind only while a hint is genuinely available: an active,
            // unpaused game with no completion, game-over, or review screen
            // up. (This app has no hint limit, so "no hints remaining" is
            // covered by the button being disabled or unavailable.)
            val hintAvailable =
                ui.status == GameStatus.IN_PROGRESS &&
                    !ui.paused &&
                    !ui.isLoading &&
                    !ui.showCompletionOverlay &&
                    !ui.showGameOverOverlay &&
                    !ui.isReview
            // The reminder needs a selected, editable cell (not a fixed
            // clue, and not a hint-filled or locked cell) to anchor the
            // bulb to.
            val targetCell = if (hintAvailable) ui.selectedIndex else null
            val targetValid = targetCell?.let { ui.cells.getOrNull(it)?.isEditable == true } == true
            if (!hintAvailable || !targetValid) {
                // No valid target: dismiss any active bulb and reset the
                // clock so the first 8 s window starts fresh when a cell
                // becomes selectable again.
                if (hintBulbEvent != null) hintBulbEvent = null
                lastCell = null
                reminded = false
                lastSeenInteraction = idleTracker.lastInteractionMillis
                continue
            }
            val cell = targetCell!!
            // A new meaningful interaction restarts the 8 s window and
            // cancels any bulb currently on screen.
            val currentInteraction = idleTracker.lastInteractionMillis
            if (currentInteraction != lastSeenInteraction) {
                lastSeenInteraction = currentInteraction
                reminded = false
                if (hintBulbEvent != null) hintBulbEvent = null
            }
            if (cell != lastCell) {
                // Selection changed: reposition the reminder to the new cell
                // and restart its timer. (Selecting is itself a marked
                // interaction, so the 8 s window just reset.)
                lastCell = cell
                reminded = false
            }
            val now = SystemClock.elapsedRealtime()
            val due = when {
                !reminded -> lastSeenInteraction + 8_000L
                else -> lastReminderTime + 15_000L
            }
            if (now >= due) {
                // Refresh (never stack) the bulb for this cell.
                bulbSequence += 1
                hintBulbEvent = HintBulbEvent(id = bulbSequence.toString(), index = cell)
                reminded = true
                lastReminderTime = now
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) feedback.stopReveal()
            if (event == Lifecycle.Event.ON_STOP &&
                hostActivity?.isChangingConfigurations != true
            ) {
                viewModel.onAppBackgrounded()
            }
            foregroundState.value =
                lifecycleOwner.lifecycle.currentState == Lifecycle.State.RESUMED
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    BackHandler {
        when {
            state.pencilBusy -> Unit
            state.geometry != BoardGeometry.CLASSIC && state.hintDialog != null -> viewModel.dismissHint()
            state.showCompletionOverlay -> viewModel.dismissCompletionOverlay()
            state.paused -> {
                viewModel.onExit()
                onBack()
            }
            else -> {
                viewModel.onExit()
                onBack()
            }
        }
    }

    // Show completed screen when game is done (completion overlay is active)
    val showCompletedScreen = state.status == GameStatus.COMPLETED && 
        state.showCompletionOverlay
    
    // Show gameplay UI when viewing solved board after completion
    val showSolvedBoard = state.status == GameStatus.COMPLETED && 
        !state.showCompletionOverlay && 
        state.completion != null && 
        state.isReview

    // Only show gameplay UI when not completed and not in completion overlay state
    val showGameplay = (state.status == GameStatus.IN_PROGRESS || state.isFinishing) &&
        !state.paused && 
        !state.showCompletionOverlay &&
        !state.showGameOverOverlay

    Box(Modifier.fillMaxSize()) {
        GameplayBackground()
        if (state.isLoading) {
            LoadingGame(onBack)
        } else if (state.error != null && state.cells.isEmpty()) {
            GameError(state.error ?: "Something went wrong.", viewModel::load, onBack)
        } else if (showCompletedScreen && state.completion != null) {
            val completion = state.completion!!
            GameCompletedScreen(
                summary = completion,
                onNext = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    val next = completion.nextLevel
                    if (completion.geometry != BoardGeometry.CLASSIC) viewModel.load()
                    else if (next != null) onNextLevel(completion.difficulty, next) else onHome()
                },
                onHome = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    onHome()
                },
                onViewBoard = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.dismissCompletionOverlay()
                }
            )
        } else if (showSolvedBoard) {
            GameplayLayout(
                state = state,
                elapsedMillis = elapsed,
                settings = settings,
                review = true,
                lineGlow = lineGlow,
                lineScale = lineScale,
                scorePopups = emptyList(),
                onScorePopupFinished = { id -> scorePopups.removeAll { it.id == id } },
                lockBubble = null,
                onLockBubbleFinished = {},
                hintBulb = null,
                onBack = {
                    if (state.pencilBusy) return@GameplayLayout
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.onExit()
                    onBack()
                },
                onPause = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.pauseGame()
                },
                onSettings = onSettings,
                onStudio = viewModel::openBoardStudio,
                onUndo = {},
                onErase = {},
                onNotes = {},
                onHint = {},
                onNumber = {},
                onCellClick = {},
                sessionNotice = null,
                onDismissSessionNotice = {},
                saveFailureWarning = null,
                onDismissSaveFailureWarning = {}
            )
        } else if (showGameplay) {
            var opening by remember(state.boardLoadId) {
                mutableStateOf(state.openingFor(lastOpening))
            }
            DisposableEffect(state.boardLoadId) { onDispose { feedback.stopReveal() } }
            LaunchedEffect(state.boardLoadId) {
                val entry = opening ?: return@LaunchedEffect
                lastOpening = state.boardLoadId
                // A newly pushed destination is STARTED during its navigation fade.
                // Allow a cold SoundPool a few frames, never queue a late sound.
                val deadline = SystemClock.elapsedRealtime() + 100
                while (latestSettings.soundEnabled && !feedback.isRevealReady() &&
                    SystemClock.elapsedRealtime() < deadline) delay(8)
                feedback.reveal(latestSettings.soundEnabled &&
                    lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                entry.progress.animateTo(1f, tween(420, easing = LinearEasing))
                opening = null
            }
            val sight = sightAction(viewModel, state, account,
                onReveal = { feedback.accent(PaperRes.raw.paper_glint, audible) }) { sightLogin = true }
            val activeWallet = wallet?.takeIf { it.uid == account }
            GameplayLayout(
                sight = sight,
                flourish = flourish,
                state = state.copy(pencilBadge = when {
                    account == null -> LOCK_BADGE
                    state.pencilBusy || activeWallet?.busy == true -> "…"
                    else -> activeWallet?.total?.toString() ?: "–"
                }),
                elapsedMillis = elapsed,
                settings = settings,
                review = false,
                lineGlow = lineGlow,
                lineScale = lineScale,
                scorePopups = if (state.geometry != BoardGeometry.CLASSIC)
                    scorePopups.filterNot { it.type == com.paper.sudoku.domain.game.ScoreEventType.PUZZLE_COMPLETION }
                else scorePopups,
                onScorePopupFinished = { id -> scorePopups.removeAll { it.id == id } },
                hintDialog = state.hintDialog,
                onAdvanceHint = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.advanceHint()
                },
                onApplyElimination = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.applyEliminationHint()
                },
                onDismissHint = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.dismissHint()
                },
                lockBubble = lockBubbleEvent,
                onLockBubbleFinished = { lockBubbleEvent = null },
                onBack = {
                    if (state.pencilBusy) return@GameplayLayout
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.onExit()
                    onBack()
                },
                onPause = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.pauseGame()
                },
                onSettings = onSettings,
                onStudio = viewModel::openBoardStudio,
                hintBulb = hintBulbEvent,
                onHintBulbFinished = { hintBulbEvent = null },
                opening = opening,
                onUndo = {
                    idleTracker.mark()
                    viewModel.onUndo()
                },
                onErase = {
                    idleTracker.mark()
                    viewModel.onErase()
                },
                onNotes = {
                    idleTracker.mark()
                    viewModel.togglePencilMode()
                },
                onFastPencil = {
                    idleTracker.mark()
                    val available = wallet?.takeIf { it.uid == account }?.total ?: 0L
                    if (available > 0L) {
                        showFastPencilNotice = true
                    } else {
                        viewModel.onFastPencil({ login = true }, onItems)
                    }
                },
                onHint = {
                    idleTracker.mark()
                    viewModel.onHint()
                },
                onNumber = { digit ->
                    idleTracker.mark()
                    viewModel.onNumberPressed(digit)
                },
                onCellClick = { index ->
                    idleTracker.mark()
                    viewModel.onCellSelected(index)
                },
                sessionNotice = state.sessionNotice,
                onDismissSessionNotice = { viewModel.dismissSessionNotice() },
                saveFailureWarning = state.saveFailureWarning,
                onDismissSaveFailureWarning = { viewModel.dismissSaveFailureWarning() }
            )
        }

        if (state.showGameOverOverlay) {
            GameOverOverlay(
                mistakes = state.mistakes,
                limit = settings.mistakeLimit,
                onRetry = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.restart()
                },
                onHome = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.onExit()
                    onHome()
                }
            )
        }

        if (state.paused && state.status == GameStatus.IN_PROGRESS &&
            !state.showGameOverOverlay
        ) {
            PauseOverlay(
                elapsedMillis = elapsed,
                onResume = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    lastOpening = -1
                    viewModel.resumeGame()
                },
                onHome = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.onExit()
                    onHome()
                }
            )
        }

        scorePopups.firstOrNull { it.type == com.paper.sudoku.domain.game.ScoreEventType.PUZZLE_COMPLETION }
            ?.let { finalPopup ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FloatingScorePopup(finalPopup) { id ->
                        scorePopups.removeAll { it.id == id }
                    }
                }
            }

        state.achievementUnlock?.takeUnless { state.geometry != BoardGeometry.CLASSIC && state.isFinishing }?.let { unlocked ->
            AchievementUnlockedDialog(
                progress = unlocked,
                onDismiss = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.dismissAchievementUnlock()
                }
            )
        }

        val progressText = activation?.message?.takeIf { visibleProgress || receipt != null }
        if (showGameplay) (progressText ?: pencilMessage)?.let { message ->
            PaperCard(
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Column {
                    Text(message, style = PaperTypography.bodyMedium, color = colors.ink)
                    if (receipt != null && !state.pencilBusy) {
                        if (!state.paused && viewModel.canRecover(receipt)) {
                            TextButton(shape = SmallActionShape, onClick = { viewModel.onFastPencil(recovery = receipt) }) {
                                Text("Restore notes · No new charge")
                            }
                        }
                        TextButton(shape = SmallActionShape, onClick = { showReceipt = true }) { Text("View saved result") }
                    }
                }
            }
        }

        state.rewardedOffer?.let { offer ->
            RewardedOfferDialog(
                offer = offer,
                onWatchAd = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.beginRewardedAd()?.let { callbacks ->
                        rewardedHintAdManager.show(hostActivity, callbacks)
                    }
                },
                onDismiss = {
                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                    viewModel.dismissRewardedOffer()
                }
            )
        }
    }
}

@Composable
private fun FastPencilNoticeDialog(
    onContinue: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperDialogCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.correct.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoFixHigh,
                        contentDescription = null,
                        tint = colors.correct,
                        modifier = Modifier.size(25.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Fast Pencil Notice",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Fast Pencil automatically fills a cell with all valid candidate numbers (notes). These are possible values, not the final answer. You must still solve the cell and enter the correct number yourself.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = "Continue",
                    onClick = onContinue,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                QuietActionButton(
                    text = "Not now",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun RewardedOfferDialog(
    offer: RewardedOfferState,
    onWatchAd: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val limit = RewardedHintAllowance.DEFAULT_FREE_HINTS
    Dialog(onDismissRequest = onDismiss) {
        PaperDialogCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(colors.hintWash, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lightbulb,
                        contentDescription = null,
                        tint = colors.hint,
                        modifier = Modifier.size(25.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Need another hint?",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "You've used your $limit free hints. Watch a short ad to unlock one additional hint.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center
                )
                if (offer.adUnavailable) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "An ad isn't available right now. Please try again " +
                            "in a moment.",
                        style = PaperTypography.bodySmall,
                        color = colors.error,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = "Watch Ad – Unlock 1 Hint",
                    onClick = onWatchAd,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                QuietActionButton(
                    text = "Not Now",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun GameplayLayout(
    sight: SightAction? = null,
    flourish: Flourish? = null,
    state: GameUiState,
    elapsedMillis: Long,
    settings: AppSettings,
    review: Boolean,
    hintBulb: HintBulbEvent? = null,
    onHintBulbFinished: () -> Unit = {},
    opening: BoardOpening? = null,
    lineGlow: Map<Int, Float>,
    lineScale: Map<Int, Float>,
    scorePopups: List<ScoreEvent> = emptyList(),
    onScorePopupFinished: (String) -> Unit = {},
    hintDialog: HintDialogState? = null,
    onAdvanceHint: () -> Unit = {},
    onApplyElimination: () -> Unit = {},
    onDismissHint: () -> Unit = {},
    onBack: () -> Unit,
    onPause: () -> Unit,
    onSettings: () -> Unit,
    onStudio: () -> Unit,
    onUndo: () -> Unit,
    onErase: () -> Unit,
    onNotes: () -> Unit,
    onFastPencil: (() -> Unit)? = null,
    onHint: () -> Unit,
    onNumber: (Int) -> Unit,
    onCellClick: (Int) -> Unit,
    lockBubble: LockBubbleEvent? = null,
    onLockBubbleFinished: () -> Unit = {},
    sessionNotice: String? = null,
    onDismissSessionNotice: () -> Unit = {},
    saveFailureWarning: String? = null,
    onDismissSaveFailureWarning: () -> Unit = {}
) {
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        val landscape = maxWidth > maxHeight
        val sizing = gameplaySizing(maxWidth, maxHeight)
        if (landscape) {
            val contentWidth = maxWidth - sizing.horizontalPadding * 2
            val paneWidth = ((contentWidth - 12.dp) * 0.5f).coerceAtLeast(1.dp)
            // On tablets the controls do not need to keep growing; the board
            // takes every extra pixel instead.
            val controlsWidth = minOf(paneWidth, 420.dp)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = sizing.horizontalPadding,
                        vertical = sizing.verticalPadding
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BoardPane(
                        flourish = flourish,
                        state = state,
                        review = review,
                        settings = settings,
                        lineGlow = lineGlow,
                        lineScale = lineScale,
                        scorePopups = scorePopups,
                        onScorePopupFinished = onScorePopupFinished,
                        onCellClick = onCellClick,
                        lockBubble = lockBubble,
                        onLockBubbleFinished = onLockBubbleFinished,
                        hintBulb = hintBulb,
                        onHintBulbFinished = onHintBulbFinished,
                        opening = opening,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier
                        .width(controlsWidth)
                        .fillMaxHeight()
                        .then(if (hintDialog == null)
                            Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.Center
                ) {
                    AnimatedVisibility(
                        visible = sessionNotice != null,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(200))
                    ) {
                        sessionNotice?.let { notice ->
                            SessionNoticeCard(
                                text = notice,
                                onDismiss = onDismissSessionNotice,
                                modifier = Modifier.padding(bottom = sizing.statsGap)
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = saveFailureWarning != null,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(200))
                    ) {
                        saveFailureWarning?.let { warning ->
                            SessionNoticeCard(
                                text = warning,
                                onDismiss = onDismissSaveFailureWarning,
                                modifier = Modifier.padding(bottom = sizing.statsGap),
                                containerColor = LocalSudokuColors.current.errorWash,
                                borderColor = LocalSudokuColors.current.error
                            )
                        }
                    }
                    GameTopBar(
                        state = state,
                        onBack = onBack,
                        onPause = onPause,
                        onSettings = onSettings,
                        onStudio = onStudio,
                        compact = sizing.compact,
                        condensed = sizing.condensedHeader
                    )
                    Spacer(Modifier.height(sizing.statsGap))
                    GameStatsRow(
                        state = state,
                        elapsedMillis = elapsedMillis,
                        mistakeLimit = settings.mistakeLimit,
                        compact = sizing.compact
                    )
                    Spacer(Modifier.height(sizing.controlsGap))
                    if (review) {
                        ReviewFooter()
                    } else if (hintDialog != null) {
                        // Landscape: the hint conversation takes over the
                        // controls column, so the board keeps its exact normal
                        // size. The weighted card fills the space the tools and
                        // number pad would use and scrolls only when the
                        // explanation is taller than that space.
                        HintPanel(
                            dialog = hintDialog,
                            compact = sizing.compact,
                            fillHeight = true,
                            modifier = Modifier.weight(1f),
                            onAdvance = onAdvanceHint,
                            onApplyElimination = onApplyElimination,
                            onDismiss = onDismissHint
                        )
                    } else {
                        ToolsRow(
                            state = state,
                            onUndo = onUndo,
                            onErase = onErase,
                            onNotes = onNotes,
                            onFastPencil = onFastPencil, sight = sight,
                            onHint = onHint,
                            sizing = sizing
                        )
                        Spacer(Modifier.height(sizing.controlsGap))
                        NumberPad(
                            state = state,
                            onNumber = onNumber,
                            sizing = sizing
                        )
                        if (sizing.showInstruction && state.geometry != BoardGeometry.HEX) {
                            Spacer(Modifier.height(sizing.keypadGap))
                            GameInstruction(state = state)
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = sizing.horizontalPadding,
                        vertical = sizing.verticalPadding
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = sizing.maxContentWidth)
                        .fillMaxWidth()
                        .fillMaxHeight()
                ) {
                    GameTopBar(
                        state = state,
                        onBack = onBack,
                        onPause = onPause,
                        onSettings = onSettings,
                        onStudio = onStudio,
                        compact = sizing.compact,
                        condensed = sizing.condensedHeader
                    )
                    Spacer(Modifier.height(sizing.headerGap))
                    AnimatedVisibility(
                        visible = sessionNotice != null,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(200))
                    ) {
                        sessionNotice?.let { notice ->
                            SessionNoticeCard(
                                text = notice,
                                onDismiss = onDismissSessionNotice,
                                modifier = Modifier.padding(bottom = sizing.statsGap)
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = saveFailureWarning != null,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(200))
                    ) {
                        saveFailureWarning?.let { warning ->
                            SessionNoticeCard(
                                text = warning,
                                onDismiss = onDismissSaveFailureWarning,
                                containerColor = LocalSudokuColors.current.errorWash,
                                borderColor = LocalSudokuColors.current.error
                            )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.Top
                    ) {
                        GameStatsRow(
                            state = state,
                            elapsedMillis = elapsedMillis,
                            mistakeLimit = settings.mistakeLimit,
                            compact = sizing.compact
                        )
                        Spacer(Modifier.height(sizing.statsGap))
                        if (review) {
                            BoardPane(
                                state = state,
                                review = true,
                                settings = settings,
                                lineGlow = lineGlow,
                                lineScale = lineScale,
                                scorePopups = emptyList(),
                                onScorePopupFinished = onScorePopupFinished,
                                onCellClick = onCellClick,
                                boardLoadId = 0,
                                lockBubble = null,
                                onLockBubbleFinished = {},
                                hintBulb = null,
                                onHintBulbFinished = {},
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .fillMaxWidth()
                            )
                            Spacer(Modifier.height(sizing.controlsGap))
                            ReviewFooter()
                        } else {
                            BoardPane(
                                state = state,
                                review = false,
                                flourish = flourish,
                                settings = settings,
                                lineGlow = lineGlow,
                                lineScale = lineScale,
                                scorePopups = scorePopups,
                                onScorePopupFinished = onScorePopupFinished,
                                onCellClick = onCellClick,
                                boardLoadId = state.boardLoadId,
                                lockBubble = lockBubble,
                                onLockBubbleFinished = onLockBubbleFinished,
                                hintBulb = hintBulb,
                                onHintBulbFinished = onHintBulbFinished,
                                opening = opening,
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.TopCenter
                            )
                            Spacer(Modifier.height(sizing.controlsGap))
                            if (hintDialog != null) {
                                // Reading a hint is a focused moment: the panel
                                // takes the controls' place directly below the
                                // board, so the grid keeps its full size and is
                                // never covered. Controls return on dismissal.
                                Spacer(Modifier.height(if (sizing.compact) 4.dp else 6.dp))
                                HintPanel(
                                    dialog = hintDialog,
                                    maxPanelHeight = when {
                                        sizing.dense -> 200.dp
                                        sizing.compact -> 220.dp
                                        else -> 240.dp
                                    },
                                    compact = sizing.compact,
                                    onAdvance = onAdvanceHint,
                                    onApplyElimination = onApplyElimination,
                                    onDismiss = onDismissHint
                                )
                            } else {
                                Spacer(Modifier.height(sizing.boardGap))
                                ToolsRow(
                                    state = state,
                                    onUndo = onUndo,
                                    onErase = onErase,
                                    onNotes = onNotes,
                                    onFastPencil = onFastPencil, sight = sight,
                                    onHint = onHint,
                                    sizing = sizing
                                )
                                Spacer(Modifier.height(sizing.controlsGap))
                                NumberPad(
                                    state = state,
                                    onNumber = onNumber,
                                    sizing = sizing
                                )
                                if (sizing.showInstruction && state.geometry != BoardGeometry.HEX) {
                                    Spacer(Modifier.height(sizing.keypadGap))
                                    GameInstruction(state = state)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dismissible banner for session-level notices: the one-time
 * session-restoration notice (sage by default) and the save-failure warning
 * (soft red). Tapping the close icon dismisses the banner; the game itself is
 * unaffected.
 */
@Composable
private fun SessionNoticeCard(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = LocalSudokuColors.current.sageAccentSoft,
    borderColor: Color = LocalSudokuColors.current.sageAccent
) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = containerColor,
        borderColor = borderColor,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
        cornerRadius = 18.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = text,
                style = PaperTypography.bodySmall,
                color = colors.ink,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Dismiss notice",
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * All adaptive dimensions for the gameplay screen, derived from the actual
 * space Compose offers after system-bar insets. Keeping them in one place makes
 * the compact/normal differences explicit and testable in one glance.
 */
internal data class GameplaySizing(
    val compact: Boolean,
    val dense: Boolean,
    val condensedHeader: Boolean,
    val horizontalPadding: Dp,
    val verticalPadding: Dp,
    val headerGap: Dp,
    val statsGap: Dp,
    val boardGap: Dp,
    val controlsGap: Dp,
    val keypadGap: Dp,
    val toolsHeight: Dp,
    val toolsIconSize: Dp,
    val toolsSpacing: Dp,
    val keypadButtonHeight: Dp,
    val keypadFontSize: TextUnit,
    val keypadVerticalPadding: Dp,
    val keypadSpacing: Dp,
    val showInstruction: Boolean,
    val maxContentWidth: Dp
)

internal fun gameplaySizing(width: Dp, height: Dp): GameplaySizing {
    val narrowWidth = width < 360.dp
    val compact = height < 800.dp || narrowWidth
    val dense = height < 620.dp || width < 340.dp
    return GameplaySizing(
        compact = compact,
        dense = dense,
        condensedHeader = height < 480.dp,
        horizontalPadding = if (narrowWidth) 6.dp else 8.dp,
        verticalPadding = when {
            dense -> 3.dp
            compact -> 4.dp
            else -> 6.dp
        },
        headerGap = when {
            dense -> 3.dp
            compact -> 5.dp
            else -> 8.dp
        },
        statsGap = when {
            dense -> 4.dp
            compact -> 5.dp
            else -> 8.dp
        },
        boardGap = when {
            dense -> 4.dp
            compact -> 6.dp
            else -> 8.dp
        },
        controlsGap = when {
            dense -> 4.dp
            compact -> 6.dp
            else -> 8.dp
        },
        keypadGap = if (compact) 3.dp else 4.dp,
        toolsHeight = if (compact) 42.dp else 48.dp,
        toolsIconSize = if (compact) 20.dp else 22.dp,
        toolsSpacing = if (compact) 6.dp else 8.dp,
        keypadButtonHeight = when {
            dense -> 46.dp
            compact -> 50.dp
            else -> 56.dp
        },
        keypadFontSize = when {
            dense -> 24.sp
            compact -> 25.sp
            else -> 26.sp
        },
        keypadVerticalPadding = when {
            dense -> 5.dp
            compact -> 6.dp
            else -> 8.dp
        },
        keypadSpacing = if (compact) 3.dp else 4.dp,
        // On short screens the helper line is the first thing to go so the
        // board keeps as much vertical room as possible.
        showInstruction = !dense,
        maxContentWidth = 600.dp
    )
}

@Composable
private fun BoardPane(
    flourish: Flourish? = null,
    state: GameUiState,
    review: Boolean,
    settings: AppSettings,
    lineGlow: Map<Int, Float>,
    lineScale: Map<Int, Float>,
    scorePopups: List<ScoreEvent> = emptyList(),
    onScorePopupFinished: (String) -> Unit = {},
    onCellClick: (Int) -> Unit,
    boardLoadId: Int = 0,
    lockBubble: LockBubbleEvent? = null,
    onLockBubbleFinished: () -> Unit = {},
    hintBulb: HintBulbEvent? = null,
    onHintBulbFinished: () -> Unit = {},
    opening: BoardOpening? = null,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = contentAlignment
    ) {
        // The largest square that fits both the available width and height.
        // This is what lets the board grow to the page edges on a phone and
        // stay fully visible with the controls in landscape.
        val hex = state.geometry == BoardGeometry.HEX
        val controls = if (hex) 34.dp else 0.dp
        val viewport = minOf(maxWidth, maxHeight - controls).coerceAtLeast(1.dp)
        var enlarged by remember(boardLoadId, state.isFinishing) { mutableStateOf(false) }
        val boardSize = if (enlarged) maxOf(768.dp, viewport * 1.5f) else viewport
        val x = rememberScrollState()
        val y = rememberScrollState()
        val target = state.hintHighlight?.targetIndex ?: state.hintHighlight?.patternIndices?.firstOrNull()
        val density = LocalDensity.current
        LaunchedEffect(enlarged, viewport, target) {
            if (enlarged) {
                val anchor = target ?: state.selectedIndex ?: 119
                fun offset(index: Int) = with(density) {
                    (boardSize * ((index + 0.5f) / 16f) - viewport / 2).roundToPx()
                }
                x.scrollTo(offset(anchor % 16))
                y.scrollTo(offset(anchor / 16))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (hex) {
                val selected = state.selectedIndex?.let { "R${it / 16 + 1} C${it % 16 + 1}" } ?: "1–9, A–G"
                Text("$selected  ·  " + if (enlarged) "Drag to move · Fit board" else "Zoom in",
                    Modifier.clickable { enlarged = !enlarged }.height(controls).padding(vertical = 5.dp).wallpaperContrast(),
                    style = PaperTypography.labelMedium, color = LocalSudokuColors.current.sageAccent)
            }
            Box(Modifier.size(viewport)) {
                Box(Modifier.matchParentSize().then(if (hex) Modifier.horizontalScroll(x).verticalScroll(y) else Modifier)) {
                    SudokuBoard(
                        opening = if (review) null else opening,
                        manualEntry = state.manualEntry,
                        geometry = state.geometry,
                        cells = state.cells,
                        selectedIndex = if (review) null else state.selectedIndex,
                        highlightedNumber = if (review) 0 else state.highlightedNumber,
                        highlightMatchingNumbers = !review && settings.highlightMatchingNumbers,
                        highlightMistakes = settings.highlightMistakes,
                        showConflictWarnings = !review && settings.immediateConflictWarnings,
                        errorIndices = if (review) emptySet() else state.errorIndices,
                        conflictIndices = if (review) emptySet() else state.conflictIndices,
                        hintFocusIndices = if (review) emptySet() else state.hintHighlight?.focusIndices.orEmpty(),
                        hintTargetIndex = if (review) null else state.hintHighlight?.targetIndex,
                        hintPatternIndices = if (review) emptySet() else state.hintHighlight?.patternIndices.orEmpty(),
                        hintEliminationIndices = if (review) emptySet() else state.hintHighlight?.eliminationIndices.orEmpty(),
                        hintCandidateOverlay = if (review) emptyMap() else state.hintHighlight?.candidateOverlay.orEmpty(),
                        hintEliminatedCandidates = if (review) emptyMap() else state.hintHighlight?.eliminatedCandidates.orEmpty(),
                        lineGlow = if (review) emptyMap() else lineGlow,
                        lineScale = if (review) emptyMap() else lineScale,
                        scorePopups = if (review) emptyList() else scorePopups,
                        onScorePopupFinished = onScorePopupFinished,
                        onCellClick = if (review) ({}) else onCellClick,
                        boardLoadId = if (review) 0 else state.boardLoadId,
                        lockBubble = if (review) null else lockBubble,
                        onLockBubbleFinished = if (review) ({}) else onLockBubbleFinished,
                        hintBulb = if (review) null else hintBulb,
                        onHintBulbFinished = if (review) ({}) else onHintBulbFinished,
                        modifier = Modifier.size(boardSize).then(if (state.completion?.perfect == true)
                            Modifier.border(2.dp, Color(0xFFDCB456), com.paper.sudoku.presentation.game.studio.LocalBoardShape.current)
                        else Modifier)
                    )
                }
                if (!review && flourish != null) BoardFlourish(flourish)
            }
        }
    }
}

@Composable
private fun GameInstruction(state: GameUiState) {
    val colors = LocalSudokuColors.current
    Text(
        text = when {
            state.status == GameStatus.COMPLETED -> "This page is complete. Take a moment to admire it."
            state.pencilMode -> "Pencil mode · tap a number to add or remove a note."
            state.selectedIndex == null -> "Tap a cell, then write a number."
            state.selectedIndex?.let { state.cells.getOrNull(it) }?.given == true ->
                "Original clue · tap another cell to write."
            else -> "Take your time. The paper isn't going anywhere."
        },
        modifier = Modifier.fillMaxWidth().wrapContentWidth().wallpaperContrast(),
        style = PaperTypography.bodySmall,
        color = colors.inkSecondary,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun ReviewFooter() {
    val colors = LocalSudokuColors.current
    Text(
        text = "This page is complete. Take a moment to admire it.",
        modifier = Modifier.fillMaxWidth().wrapContentWidth().wallpaperContrast(),
        style = PaperTypography.bodySmall,
        color = colors.inkSecondary,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun GameTopBar(
    state: GameUiState,
    onBack: () -> Unit,
    onPause: () -> Unit,
    onSettings: () -> Unit,
    onStudio: () -> Unit,
    compact: Boolean = false,
    condensed: Boolean = false
) {
    val colors = LocalSudokuColors.current
    if (condensed) {
        // Very short phones: keep the same information, but sit it beside the
        // back button so the board can keep the vertical space.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PaperIconButton(
                icon = Icons.Outlined.ArrowBack,
                contentDescription = "Back",
                onClick = onBack
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
                DifficultyHeading(state, colors, compact, condensed = true)
            }
            PaperIconButton(Icons.Outlined.Palette, "Board Studio", onStudio)
            Spacer(Modifier.width(6.dp))
            PaperIconButton(
                icon = Icons.Outlined.Settings,
                contentDescription = "Open settings",
                onClick = onSettings
            )
            Spacer(Modifier.width(6.dp))
            PaperIconButton(
                icon = Icons.Outlined.Pause,
                contentDescription = "Pause game",
                onClick = onPause,
                enabled = state.status == GameStatus.IN_PROGRESS
            )
        }
    } else {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PaperIconButton(
                    icon = Icons.Outlined.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
                Spacer(Modifier.weight(1f))
                PaperIconButton(Icons.Outlined.Palette, "Board Studio", onStudio)
                Spacer(Modifier.width(8.dp))
                PaperIconButton(
                    icon = Icons.Outlined.Settings,
                    contentDescription = "Open settings",
                    onClick = onSettings
                )
                Spacer(Modifier.width(8.dp))
                PaperIconButton(
                    icon = Icons.Outlined.Pause,
                    contentDescription = "Pause game",
                    onClick = onPause,
                    enabled = state.status == GameStatus.IN_PROGRESS
                )
            }
            Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
            Column(Modifier.fillMaxWidth()) {
                DifficultyHeading(state, colors, compact)
            }
        }
    }
}

@Composable
private fun DifficultyHeading(
    state: GameUiState,
    colors: com.paper.sudoku.presentation.theme.SudokuColors,
    compact: Boolean,
    condensed: Boolean = false
) {
    Text(
        modifier = Modifier.wallpaperContrast(),
        text = when (state.geometry) {
            BoardGeometry.HEX -> "16×16 Sudoku"
            BoardGeometry.MINI -> "Mini Sudoku"
            BoardGeometry.CLASSIC -> state.difficulty.displayName
        },
        style = PaperTypography.titleLarge.copy(
            fontSize = opticalSp(21f, OpticalTier.Body),
            lineHeight = opticalSp(27f, OpticalTier.Body)
        ),
        color = if (state.geometry != BoardGeometry.CLASSIC) colors.sageAccent else difficultyColor(state.difficulty)
    )
    Spacer(Modifier.height(if (compact) 1.dp else 2.dp))
    val subtitle = when {
            state.geometry == BoardGeometry.HEX -> "4 × 4 boxes"
            state.geometry == BoardGeometry.MINI -> if (condensed) "6 × 6" else "6 × 6 · 2 × 3 boxes"
            state.isDaily && state.dailyDate != null ->
                "Daily puzzle · ${state.dailyDate.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))}"

            state.shopTitle != null -> "${state.shopTitle} · Puzzle Shop"
            state.mode == GameMode.REPLAY -> "Level ${state.level} · replay"
            else -> "Level ${state.level ?: 1} · chapter ${(((state.level ?: 1) - 1) / 10) + 1}"
        }
    val accent = difficultyColor(state.difficulty)
    Text(
        modifier = Modifier.wallpaperContrast(),
        text = buildAnnotatedString {
            append(subtitle)
            if (state.geometry != BoardGeometry.CLASSIC) {
                append(" · ")
                withStyle(SpanStyle(color = accent)) { append(state.difficulty.displayName) }
            }
        },
        style = PaperTypography.labelSmall.copy(
            fontSize = opticalSp(13f, OpticalTier.Label),
            lineHeight = opticalSp(17f, OpticalTier.Label)
        ),
        color = colors.inkSecondary
    )
}

@Composable
private fun GameStatsRow(
    state: GameUiState,
    elapsedMillis: Long,
    mistakeLimit: Int,
    compact: Boolean = false
) {
    val colors = LocalSudokuColors.current
    // One reserved row for the caption so labelled and unlabelled counters share
    // the same baseline without growing the header more than the labels need.
    // The row is derived from the caption's scaled line height so an optically
    // enlarged font (or a large system font scale) cannot clip the caption.
    val captionStyle = PaperTypography.labelSmall.copy(
        fontSize = opticalSp(if (compact) 10f else 11f, OpticalTier.Label),
        lineHeight = opticalSp(if (compact) 13f else 15f, OpticalTier.Label)
    )
    val labelRowHeight = with(LocalDensity.current) { captionStyle.lineHeight.toDp() }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(labelRowHeight))
                MetaPill(
                    icon = Icons.Outlined.Schedule,
                    text = formatDuration(elapsedMillis),
                    tint = colors.inkSecondary,
                    compact = compact
                )
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StatsLabel("MISTAKES", colors.error, captionStyle, labelRowHeight)
                MetaPill(
                    icon = Icons.Outlined.ErrorOutline,
                    text = if (mistakeLimit > 0) "${state.mistakes} / $mistakeLimit" else "${state.mistakes}",
                    tint = if (state.mistakes > 0) colors.error else colors.inkSecondary,
                    compact = compact
                )
            }
        }
        if (state.hintsUsed > 0) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(labelRowHeight))
                    MetaPill(
                        icon = Icons.Outlined.Lightbulb,
                        text = "${state.hintsUsed} hint${if (state.hintsUsed == 1) "" else "s"}",
                        tint = colors.hint,
                        compact = compact
                    )
                }
            }
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                StatsLabel("SCORES", colors.accent, captionStyle, labelRowHeight)
                MetaPill(
                    icon = Icons.Outlined.Star,
                    text = "${state.currentScore}",
                    tint = colors.accent,
                    compact = compact
                )
            }
        }
    }
}

/**
 * A small Patrick Hand caption centred above a [MetaPill]. Fixed to [height]
 * (matching the reserved spacer row) so labelled and unlabelled counters keep
 * the same baseline. Kept smaller than the number inside the pill so the value
 * stays the prominent element.
 */
@Composable
private fun StatsLabel(text: String, color: Color, style: TextStyle, height: Dp) {
    Box(
        Modifier.height(height).fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            modifier = Modifier.wallpaperContrast(),
            style = style,
            color = color
        )
    }
}

@Composable
private fun MetaPill(
    icon: ImageVector,
    text: String,
    tint: Color,
    compact: Boolean = false
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .background(colors.paperSecondary.copy(alpha = 0.8f), CircleShape)
            .padding(
                horizontal = if (compact) 5.dp else 10.dp,
                vertical = if (compact) 4.dp else 6.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(if (compact) 12.dp else 14.dp)
        )
        Spacer(Modifier.width(if (compact) 3.dp else 5.dp))
        Text(
            text = text,
            style = if (compact) {
                PaperTypography.labelMedium.copy(
                    fontSize = opticalSp(12f, OpticalTier.Label),
                    lineHeight = opticalSp(16f, OpticalTier.Label)
                )
            } else {
                PaperTypography.labelMedium
            },
            color = tint
        )
    }
}

@Composable
private fun PaperIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val colors = LocalSudokuColors.current
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(40.dp)
            .background(
                colors.paperSecondary.copy(alpha = if (enabled) 0.9f else 0.4f),
                CircleShape
            ),
        enabled = enabled
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(20.dp),
            tint = if (enabled) colors.ink else colors.inkFaint
        )
    }
}

@Composable
internal fun ToolsRow(
    state: GameUiState,
    onUndo: () -> Unit,
    onErase: () -> Unit,
    onNotes: () -> Unit,
    onHint: (() -> Unit)?,
    sizing: GameplaySizing,
    onFastPencil: (() -> Unit)? = null,
    sight: SightAction? = null
) {
    val colors = LocalSudokuColors.current
    val selected = state.selectedIndex?.let { state.cells.getOrNull(it) }
    val canEdit = state.status == GameStatus.IN_PROGRESS &&
        !state.paused && selected != null && selected.isEditable
    // Icon slots start on one baseline. The tallest label determines a shared
    // tap area, never the vertical position of an individual control.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val count = 4 + (if (sight != null) 1 else 0) + (if (onFastPencil != null) 1 else 0)
        val gap = if (sight == null) sizing.toolsSpacing else 3.dp
        val scale = LocalDensity.current.fontScale
        val minimum = maxOf(48.dp, 39.dp * scale) * count + gap * (count - 1)
        val width = maxOf(maxWidth, minimum)
        Row(Modifier.horizontalScroll(rememberScrollState()).width(width).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.Top) {
            ToolButton(
                icon = Icons.Outlined.Undo,
                label = "Undo",
                enabled = state.canUndo && state.status == GameStatus.IN_PROGRESS && !state.paused,
                tint = colors.ink,
                onClick = onUndo,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                buttonHeight = sizing.toolsHeight,
                iconSize = sizing.toolsIconSize
            )
            ToolButton(
                icon = Icons.Outlined.Backspace,
                label = "Erase",
                enabled = canEdit,
                tint = colors.error,
                onClick = onErase,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                buttonHeight = sizing.toolsHeight,
                iconSize = sizing.toolsIconSize
            )
            ToolButton(
                icon = Icons.Outlined.Edit,
                label = "Notes",
                enabled = state.status == GameStatus.IN_PROGRESS && !state.paused,
                active = state.pencilMode,
                activeColor = colors.correct,
                tint = colors.correct,
                onClick = onNotes,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                buttonHeight = sizing.toolsHeight,
                iconSize = sizing.toolsIconSize
            )
            if (onFastPencil != null) {
                ToolButton(
                    icon = Icons.Outlined.AutoFixHigh,
                    label = "Fast Pencil",
                    badge = state.pencilBadge,
                    enabled = !state.pencilBusy && !state.paused && !state.rewardedAdInProgress && !state.isFinishing,
                    tint = colors.correct,
                    onClick = onFastPencil,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    buttonHeight = sizing.toolsHeight,
                    iconSize = sizing.toolsIconSize
                )
            }
            if (sight != null) {
                ToolButton(
                    icon = sightEye, label = "Future Sight", badge = sight.badge,
                    enabled = !state.pencilBusy && !state.paused && !state.rewardedAdInProgress && !state.isFinishing,
                    tint = violet(colors.isDark), onClick = sight.open,
                    modifier = Modifier.weight(1f).fillMaxHeight(), buttonHeight = sizing.toolsHeight, iconSize = sizing.toolsIconSize
                )
            }
            if (onHint == null) {
                // Preserve Classic tool widths and placement without exposing a hint action.
                Spacer(Modifier.weight(1f))
            } else {
                ToolButton(
                    icon = Icons.Outlined.Lightbulb,
                    label = "Hint",
                    badge = state.freeHintBadge,
                    badgeDescription = state.freeHintBadge?.let { "Free hints remaining: $it" },
                    enabled = state.status == GameStatus.IN_PROGRESS && !state.paused,
                    tint = colors.hint,
                    onClick = onHint,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    buttonHeight = sizing.toolsHeight,
                    iconSize = sizing.toolsIconSize
                )
            }
        }
    }
}

private const val LOCK_BADGE = "🔒"

@Composable
internal fun ToolButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    activeColor: Color = LocalSudokuColors.current.correct,
    tint: Color = LocalSudokuColors.current.inkSecondary,
    buttonHeight: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    badge: String? = null,
    badgeDescription: String? = null
) {
    val colors = LocalSudokuColors.current
    val shape = RoundedCornerShape(6.dp)
    val rotation = animateFloatAsState(if (active) -14f else 0f, spring(.7f, 480f), label = "notes")
    val palette = LocalBoardPalette.current?.takeUnless { it.classic }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val surface = when {
        pressed && enabled && palette != null -> palette.toolPressed
        active -> palette?.toolActive ?: activeColor.copy(alpha = 0.13f)
        else -> colors.paperElevated
    }
    val border = when {
        active -> activeColor.copy(alpha = 0.8f)
        enabled && palette != null -> colors.lineThick
        enabled -> tint.copy(alpha = 0.35f)
        else -> colors.border
    }
    val content = when {
        !enabled -> colors.inkFaint
        active -> activeColor
        else -> tint
    }

    Column(
        modifier = modifier
            .clickable(enabled = enabled, interactionSource = interaction, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(maxOf(buttonHeight, 48.dp))
                .paperPress(pressed)
                .shadow(
                    elevation = if (enabled) 1.5.dp else 0.dp,
                    shape = shape,
                    ambientColor = colors.shadow,
                    spotColor = colors.shadow
                )
                .clip(shape)
                .background(surface, shape)
                .border(if (active) 1.5.dp else 1.dp, border, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = content,
                modifier = Modifier.offset(y = 6.dp).size(iconSize).graphicsLayer { rotationZ = rotation.value }
            )
            if (icon == sightEye) com.paper.sudoku.presentation.components.UpdateDot(
                badge != LOCK_BADGE && com.paper.sudoku.presentation.components.LocalUpdates.current.unread("eye"),
                "Future Sight gift", Modifier.align(Alignment.TopStart).padding(3.dp))
            if (badge != null) {
                Text(
                    text = if ((badge.toLongOrNull() ?: 0L) > 999) "999+" else badge,
                    style = PaperTypography.labelSmall.copy(fontFamily = HandwrittenFamily,
                        fontSize = with(LocalDensity.current) { 12.dp.toSp() },
                        lineHeight = with(LocalDensity.current) { 15.dp.toSp() }, letterSpacing = 0.sp),
                    maxLines = 1,
                    color = when {
                        palette == null -> colors.ink
                        badge == LOCK_BADGE -> violet(colors.isDark)
                        else -> tint
                    },
                    modifier = Modifier.align(Alignment.TopEnd).clearAndSetSemantics {
                            contentDescription = badgeDescription ?: if (badge == LOCK_BADGE) "Sign in required" else "$label: $badge"
                        }
                        .background(
                            if (palette == null) colors.paperElevated
                            else if (badgeDescription != null) palette.hintBadge else palette.pencilBadge,
                            RoundedCornerShape(8.dp)
                        )
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.wallpaperContrast(),
            style = PaperTypography.labelSmall.copy(
                letterSpacing = 0.3.sp,
                fontSize = opticalSp(10f, OpticalTier.Label)
            ),
            color = content
        )
    }
}

@Composable
internal fun NumberPad(
    state: GameUiState,
    onNumber: (Int) -> Unit,
    sizing: GameplaySizing
) {
    val colors = LocalSudokuColors.current
    val selected = state.selectedIndex?.let { state.cells.getOrNull(it) }
    // Check if a cell is selected AND it's editable (not a given clue) AND game is active
    val canEnterNumber = state.status == GameStatus.IN_PROGRESS && 
        !state.paused && selected != null && selected.isEditable
    
    val keypadFont = HandwrittenFamily

    val hex = state.geometry == BoardGeometry.HEX
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in state.geometry.digits.chunked(if (hex) 8 else state.geometry.size)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (sizing.compact) 6.dp else 8.dp,
                        vertical = if (hex) 2.dp else sizing.keypadVerticalPadding
                    ),
                horizontalArrangement = Arrangement.spacedBy(sizing.keypadSpacing)
            ) {
                for (digit in row) {
                    val isCompleted = digit in state.completedNumbers
                    val isHighlighted = state.highlightedNumber == digit

                    NumberPadButton(
                        symbol = state.geometry.symbol(digit),
                        onClick = { onNumber(digit) },
                        enabled = canEnterNumber,
                        isCompleted = isCompleted,
                        isHighlighted = isHighlighted,
                        colors = colors,
                        font = keypadFont,
                        modifier = Modifier.weight(1f),
                        buttonHeight = if (hex) 42.dp else sizing.keypadButtonHeight,
                        digitFontSize = sizing.keypadFontSize
                    )
                }
            }
        }
    }
}

@Composable
private fun NumberPadButton(
    symbol: String,
    onClick: () -> Unit,
    enabled: Boolean,
    isCompleted: Boolean,
    isHighlighted: Boolean,
    colors: com.paper.sudoku.presentation.theme.SudokuColors,
    font: FontFamily,
    modifier: Modifier = Modifier,
    buttonHeight: Dp = 56.dp,
    digitFontSize: TextUnit = 26.sp
) {
    // Interaction source for pressed animation
    val interactionSource = remember { MutableInteractionSource() }
    var pressed by remember { mutableStateOf(false) }

    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            pressed = when (interaction) {
                is PressInteraction.Press -> true
                is PressInteraction.Release, is PressInteraction.Cancel -> false
                else -> pressed
            }
        }
    }

    val palette = LocalBoardPalette.current?.takeUnless { it.classic }
    val buttonBackground = when {
        pressed && enabled && (isCompleted || isHighlighted) -> colors.sageAccentSoft
        pressed && enabled -> colors.pinkAccentSoft
        isCompleted -> colors.sageAccentSoft
        isHighlighted && enabled && palette != null -> colors.selectedCell
        palette != null -> palette.key
        else -> if (colors.isDark) colors.paperElevated else colors.paper
    }

    val buttonColor = when {
        isCompleted -> colors.correct
        enabled -> colors.ink
        else -> colors.inkSecondary
    }

    val borderColor = when {
        pressed && enabled -> colors.pinkAccent
        isCompleted -> colors.sageAccent
        isHighlighted && enabled -> colors.sageAccent
        enabled -> palette?.keyBorder ?: colors.sageAccent.copy(alpha = 0.55f)
        else -> colors.border
    }
    val borderWidth = if ((isHighlighted && enabled) || (pressed && enabled)) 1.5.dp else 1.dp

    val completed = remember { mutableStateOf(isCompleted) }
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(isCompleted) {
        val newlyComplete = isCompleted && !completed.value
        completed.value = isCompleted
        pulse.snapTo(0f)
        if (newlyComplete) {
            pulse.animateTo(1f, tween(120))
            pulse.animateTo(0f, spring(.64f, 280f))
        }
    }
    val surface by animateColorAsState(buttonBackground, tween(130), label = "key surface")
    val elevation = when {
        pressed && enabled -> 0.dp
        enabled -> 1.dp
        else -> 0.dp
    }
    val shape = RoundedCornerShape(6.dp)

    Box(
        modifier = modifier
            .height(buttonHeight)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null
            ) { onClick() }
            .paperPress(pressed && enabled)
            .graphicsLayer {
                val strength = pulse.value
                scaleX = 1f + .065f * strength
                scaleY = scaleX
                translationY = -2.dp.toPx() * strength
            }
            .shadow(elevation = elevation, shape = shape)
            .clip(shape)
            .background(color = surface, shape = shape)
            .drawBehind {
                if (pulse.value > 0f) drawRect(colors.sageAccent, alpha = .22f * pulse.value)
            }
            .border(
                width = borderWidth,
                color = borderColor,
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            fontSize = opticalSp(digitFontSize.value, OpticalTier.Display),
            lineHeight = opticalSp(digitFontSize.value * 1.15f, OpticalTier.Display),
            fontWeight = FontWeight.SemiBold,
            fontFamily = font,
            color = buttonColor
        )
        
        // Completion indicator - small checkmark
        if (isCompleted) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Completed",
                    tint = colors.correct,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun InlineCompletionBanner(summary: CompletionSummary, onView: () -> Unit) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onView),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Outlined.CheckCircle,
                contentDescription = null,
                tint = colors.correct,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Solved in ${formatDuration(summary.durationMillis)}",
                    style = PaperTypography.labelLarge,
                    color = colors.correct
                )
                Text(
                    text = "${summary.mistakes} mistake${if (summary.mistakes == 1) "" else "s"} · ${summary.hintsUsed} hint${if (summary.hintsUsed == 1) "" else "s"}",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
            }
            Text(
                text = "View result",
                style = PaperTypography.labelMedium,
                color = colors.accent
            )
        }
    }
}

@Composable
private fun PauseOverlay(
    elapsedMillis: Long,
    onResume: () -> Unit,
    onHome: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (LocalBoardWallpaper.current == BoardWallpaper.ORIGINAL)
                Modifier.background((LocalBoardPalette.current?.originalPaper ?: colors).paper.copy(alpha = 0.98f))
            else Modifier)
            .clickable(enabled = false) {},
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(36.dp).wallpaperContrast(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(colors.paperSecondary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Pause,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = "A little pause",
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(42f, OpticalTier.Display),
                lineHeight = opticalSp(46f, OpticalTier.Display),
                color = colors.ink
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Your paper is waiting exactly where you left it.",
                style = PaperTypography.bodyMedium,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = formatDuration(elapsedMillis),
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(34f, OpticalTier.Display),
                color = colors.accent
            )
            Spacer(Modifier.height(28.dp))
            PrimaryActionButton(
                text = "Resume",
                onClick = onResume,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Outlined.PlayArrow
            )
            Spacer(Modifier.height(4.dp))
            QuietActionButton(
                text = "Return home",
                onClick = onHome,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun GameOverOverlay(
    mistakes: Int,
    limit: Int,
    onRetry: () -> Unit,
    onHome: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (LocalBoardWallpaper.current == BoardWallpaper.ORIGINAL)
                Modifier.paperTexture(LocalBoardPalette.current?.originalPaper ?: colors)
            else Modifier)
            .padding(30.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().wallpaperContrast(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(colors.errorWash, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = colors.error,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = "A few too many\nwrong turns.",
                style = PaperTypography.displaySmall,
                color = colors.ink,
                textAlign = TextAlign.Center,
                lineHeight = opticalSp(38f, OpticalTier.Display)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = if (limit > 0) {
                    "You reached $mistakes of $limit mistakes. Erase the page and give it another go whenever you're ready."
                } else {
                    "This page has run its course. Start fresh whenever you're ready."
                },
                style = PaperTypography.bodyMedium,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(26.dp))
            PrimaryActionButton(
                text = "Try again",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = Icons.Outlined.Refresh
            )
            Spacer(Modifier.height(4.dp))
            QuietActionButton(
                text = "Return home",
                onClick = onHome,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun CompletionStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(28f, OpticalTier.Display),
            lineHeight = opticalSp(30f, OpticalTier.Display),
            color = colors.ink
        )
        Spacer(Modifier.height(2.dp))
        SectionLabel(label)
    }
}

@Composable
private fun CompletionDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(34.dp)
            .background(LocalSudokuColors.current.border)
    )
}

@Composable
private fun VictorySeal() {
    val gold = if (LocalSudokuColors.current.isDark) Color(0xFFFFD582) else Color(0xFFA47019)
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(780)) }
    Box(Modifier.size(104.dp)) {
        Canvas(Modifier.fillMaxSize()) {
            val p = progress.value
            if (p > 0f && p < 1f) repeat(10) { i ->
                val a = Math.PI * i / 5
                val radius = size.width * (.38f + .24f * p)
                val offset = Offset(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat()) * radius
                drawCircle(gold, (if (i % 2 == 0) 2.3.dp else 1.4.dp).toPx(), center + offset,
                    alpha = kotlin.math.sin(Math.PI * p).toFloat())
            }
        }
        Icon(Icons.Outlined.EmojiEvents, null,
            Modifier.align(Alignment.BottomEnd).size(34.dp).graphicsLayer {
                val p = progress.value
                alpha = (p * 2).coerceAtMost(1f)
                scaleX = .64f + .36f * p + .21f * kotlin.math.sin(p * Math.PI).toFloat()
                scaleY = scaleX
                rotationZ = -12f * (1f - p)
            }.background(LocalSudokuColors.current.paperElevated, CircleShape).padding(4.dp), tint = gold)
    }
}

@Composable
private fun SuccessMark() {
    val colors = LocalSudokuColors.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, animationSpec = tween(950, easing = FastOutSlowInEasing))
    }
    AnimatedVisibility(
        visible = true,
        enter = fadeIn(tween(400)) + scaleIn(tween(500), initialScale = 0.85f)
    ) {
        Canvas(Modifier.size(104.dp)) {
            val stroke = 2.5.dp.toPx()
            val p = progress.value
            drawCircle(
                color = colors.correct.copy(alpha = 0.10f),
                radius = size.minDimension * 0.44f
            )
            drawArc(
                color = colors.correct,
                startAngle = -90f,
                sweepAngle = 360f * p,
                useCenter = false,
                topLeft = Offset(stroke, stroke),
                size = Size(size.width - stroke * 2, size.height - stroke * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            if (p > 0.45f) {
                val checkProgress = ((p - 0.45f) / 0.55f).coerceIn(0f, 1f)
                val path = Path().apply {
                    moveTo(size.width * 0.31f, size.height * 0.53f)
                    lineTo(
                        size.width * (0.31f + 0.14f * checkProgress),
                        size.height * (0.53f + 0.14f * checkProgress)
                    )
                    if (checkProgress > 0.45f) {
                        val second = (checkProgress - 0.45f) / 0.55f
                        lineTo(
                            size.width * (0.45f + 0.25f * second),
                            size.height * (0.67f - 0.28f * second)
                        )
                    }
                }
                drawPath(
                    path = path,
                    color = colors.correct,
                    style = Stroke(width = stroke * 1.15f, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun GameCompletedScreen(
    summary: CompletionSummary,
    onNext: () -> Unit,
    onHome: () -> Unit,
    onViewBoard: () -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (LocalBoardWallpaper.current == BoardWallpaper.ORIGINAL)
                Modifier.background((LocalBoardPalette.current?.originalPaper ?: colors).paper)
            else Modifier)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 30.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .wallpaperContrast()
                .padding(horizontal = 28.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))
            Box(contentAlignment = Alignment.Center) {
                SuccessMark()
                VictorySeal()
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = when {
                    summary.perfect -> "Perfect solve!"
                    summary.isPersonalBest -> "Brilliant work!"
                    else -> "Beautifully solved!"
                },
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(44f, OpticalTier.Display),
                lineHeight = opticalSp(48f, OpticalTier.Display),
                color = colors.ink,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Every number found its place.",
                style = PaperTypography.bodyMedium,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(18.dp))
            PaperPill(
                text = when (summary.geometry) {
                    BoardGeometry.HEX -> "16×16 · ${summary.difficulty.displayName}"
                    BoardGeometry.MINI -> "Mini Sudoku"
                    BoardGeometry.CLASSIC -> summary.difficulty.displayName + if (summary.isDaily) " · Daily" else ""
                },
                containerColor = (if (summary.geometry != BoardGeometry.CLASSIC) colors.sageAccent else difficultyColor(summary.difficulty)).copy(alpha = 0.12f),
                contentColor = if (summary.geometry != BoardGeometry.CLASSIC) colors.sageAccent else difficultyColor(summary.difficulty)
            )
            Spacer(Modifier.height(24.dp))

            PaperCard(modifier = Modifier.fillMaxWidth().paperEntrance(85), cornerRadius = 6.dp) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompletionStat(
                            label = "Time",
                            value = formatDuration(summary.durationMillis),
                            modifier = Modifier.weight(1f)
                        )
                        CompletionDivider()
                        CompletionStat(
                            label = "Mistakes",
                            value = summary.mistakes.toString(),
                            modifier = Modifier.weight(1f)
                        )
                        CompletionDivider()
                        CompletionStat(
                            label = "Hints",
                            value = summary.hintsUsed.toString(),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (summary.difficultyMultiplier > 1.0) {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Score",
                                style = PaperTypography.labelMedium,
                                color = colors.inkSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "×${"%.2f".format(summary.difficultyMultiplier).trimEnd('0').trimEnd('.')}",
                                style = PaperTypography.labelMedium,
                                color = difficultyColor(summary.difficulty),
                                modifier = Modifier.weight(0.4f)
                            )
                            Text(
                                text = summary.finalScore.toString(),
                                fontFamily = HandwrittenFamily,
                                fontSize = opticalSp(32f, OpticalTier.Display),
                                lineHeight = opticalSp(34f, OpticalTier.Display),
                                color = colors.ink,
                                modifier = Modifier.weight(0.8f)
                                    .align(Alignment.CenterVertically)
                            )
                        }
                    } else {
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Score",
                                style = PaperTypography.labelMedium,
                                color = colors.inkSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = summary.finalScore.toString(),
                                fontFamily = HandwrittenFamily,
                                fontSize = opticalSp(32f, OpticalTier.Display),
                                lineHeight = opticalSp(34f, OpticalTier.Display),
                                color = colors.ink,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                    }
                }
            }

            if (summary.isPersonalBest) {
                Spacer(Modifier.height(14.dp))
                PaperPill(
                    text = "New personal best",
                    containerColor = Color(0xFFE4AB3F).copy(alpha = 0.16f),
                    contentColor = if (colors.isDark) Color(0xFFFFD582) else Color(0xFF895907),
                    icon = Icons.Outlined.EmojiEvents
                )
            } else if (summary.bestMillis != null) {
                Spacer(Modifier.height(14.dp))
                Text(
                    text = "Personal best: ${formatDuration(summary.bestMillis)}",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
            } else {
                // No personal best record yet
            }

            Spacer(Modifier.height(28.dp))
            PrimaryActionButton(
                text = if (summary.geometry != BoardGeometry.CLASSIC || summary.nextLevel != null) "Next puzzle" else "Back to puzzles",
                onClick = onNext,
                modifier = Modifier.fillMaxWidth(),
                leadingIcon = if (summary.geometry != BoardGeometry.CLASSIC || summary.nextLevel != null) Icons.Outlined.ArrowForward else Icons.Outlined.Home
            )
            Spacer(Modifier.height(4.dp))
            QuietActionButton(
                text = "Return home",
                onClick = onHome,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(4.dp))
            TextButton(shape = SmallActionShape, onClick = onViewBoard) {
                Text(
                    text = "View solved board",
                    style = PaperTypography.labelMedium,
                    color = colors.inkSecondary
                )
            }
            Spacer(Modifier.height(12.dp))
            HandDrawnDivider(modifier = Modifier.widthIn(max = 160.dp))
            Spacer(Modifier.height(10.dp))
            Text(
                text = "A small victory, beautifully written.",
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(19f, OpticalTier.Body),
                color = colors.inkFaint,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * A lightweight, non-observable tracker for the last user interaction timestamp.
 * Updates do not trigger Compose recompositions.
 */
private class IdleTracker {
    var lastInteractionMillis: Long = SystemClock.elapsedRealtime()
        private set

    fun mark() {
        lastInteractionMillis = SystemClock.elapsedRealtime()
    }
}

@Composable
private fun LoadingGame(onBack: () -> Unit) {
    val colors = LocalSudokuColors.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.wallpaperContrast(), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Sharpening a fresh pencil…",
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(24f, OpticalTier.Display),
                color = colors.inkSecondary
            )
            Text(
                text = "Building a puzzle with exactly one solution.",
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            QuietActionButton(text = "Back", onClick = onBack)
        }
    }
}

@Composable
private fun GameError(message: String, onRetry: () -> Unit, onBack: () -> Unit) {
    val colors = LocalSudokuColors.current
    Box(
        Modifier
            .fillMaxSize()
            .padding(28.dp),
        contentAlignment = Alignment.Center
    ) {
        PaperCard(modifier = Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "The pencil slipped.",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(18.dp))
                PrimaryActionButton(
                    text = "Try again",
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = Icons.Outlined.Refresh
                )
                QuietActionButton(
                    text = "Back",
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * The progressive hint conversation. In portrait it renders inline directly
 * beneath the board, so the grid is never covered and keeps its full size. In
 * landscape the same card fills the controls column to the right of the board,
 * while the controls are temporarily hidden, so the board keeps its normal
 * dimensions there too.
 *
 * The panel scrolls internally only when its content genuinely exceeds the
 * space available; the action row stays reachable.
 */
@Composable
private fun HintPanel(
    dialog: HintDialogState,
    compact: Boolean,
    maxPanelHeight: Dp? = null,
    fillHeight: Boolean = false,
    modifier: Modifier = Modifier,
    onAdvance: () -> Unit,
    onApplyElimination: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val available = dialog.result as? HintResult.HintAvailable

    // Calm bulb that gently warms up, then settles - no scaling or flashing.
    val illumination = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        illumination.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
        illumination.animateTo(0.9f, tween(300, easing = FastOutSlowInEasing))
    }

    val headingStyle = PaperTypography.titleSmall.copy(
        fontSize = opticalSp(if (compact) 18f else 20f, OpticalTier.Body),
        lineHeight = opticalSp(if (compact) 23f else 25f, OpticalTier.Body)
    )
    val techniqueStyle = PaperTypography.labelSmall.copy(
        fontSize = opticalSp(13f, OpticalTier.Label),
        lineHeight = opticalSp(17f, OpticalTier.Label),
        letterSpacing = 0.3.sp
    )
    val targetStyle = PaperTypography.titleSmall.copy(
        fontSize = opticalSp(16f, OpticalTier.Body),
        lineHeight = opticalSp(21f, OpticalTier.Body)
    )
    val explanationStyle = PaperTypography.bodyMedium.copy(
        fontSize = opticalSp(if (compact) 16f else 17f, OpticalTier.Body),
        lineHeight = opticalSp(if (compact) 22f else 23f, OpticalTier.Body)
    )
    val answerStyle = PaperTypography.bodyMedium.copy(
        fontSize = opticalSp(if (compact) 17f else 18f, OpticalTier.Body),
        lineHeight = opticalSp(if (compact) 23f else 24f, OpticalTier.Body)
    )
    val supportStyle = PaperTypography.bodySmall.copy(
        fontSize = opticalSp(14f, OpticalTier.Body),
        lineHeight = opticalSp(19f, OpticalTier.Body)
    )
    val actionTextStyle = PaperTypography.labelLarge.copy(
        fontSize = opticalSp(15f, OpticalTier.Label),
        lineHeight = opticalSp(20f, OpticalTier.Label)
    )
    val quietTextStyle = PaperTypography.labelMedium.copy(
        fontSize = opticalSp(14f, OpticalTier.Label),
        lineHeight = opticalSp(19f, OpticalTier.Label)
    )

    PaperCard(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (fillHeight || maxPanelHeight == null) Modifier
                else Modifier.heightIn(max = maxPanelHeight)
            ),
        contentPadding = PaddingValues(
            horizontal = if (compact) 14.dp else 16.dp,
            vertical = if (compact) 10.dp else 12.dp
        ),
        cornerRadius = 18.dp
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(colors.sageAccentSoft, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    PaperLightbulb(
                        modifier = Modifier.size(18.dp),
                        illumination = { illumination.value }
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Need a little help?",
                        style = headingStyle,
                        color = colors.ink
                    )
                    val subtitle = when {
                        available?.hint is SudokuHint.Elimination &&
                            dialog.level >= 4 && dialog.eliminationApplied ->
                            "Elimination applied"
                        available?.hint is SudokuHint.Elimination && dialog.level >= 4 ->
                            "Elimination revealed"
                        available != null && dialog.level >= 4 -> "Answer revealed"
                        available != null && dialog.level == 1 -> "Where to look"
                        available != null -> available.hint.technique.displayName
                        else -> "No supported step right now"
                    }
                    Text(
                        text = if (dialog.level > 0) "Step ${dialog.level} of 4 · $subtitle" else subtitle,
                        style = techniqueStyle,
                        color = colors.inkSecondary
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Close hint",
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (available == null) {
                val message = (dialog.result as? HintResult.Unavailable)?.message
                    ?: "I can't find a supported logical step on this board yet."
                Text(
                    text = message,
                    style = explanationStyle,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(10.dp))
                PrimaryActionButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = actionTextStyle
                )
            } else {
                val hint = available.hint
                val presentation = hint.presentation
                val isElimination = hint is SudokuHint.Elimination

                // Only the explanation scrolls; the action row stays pinned at
                // the bottom so the next step is always reachable on short screens.
                Column(
                    modifier = Modifier
                        .then(
                            if (fillHeight) Modifier.weight(1f)
                            else Modifier.weight(1f, fill = false)
                        )
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    if (dialog.level >= 3) {
                        Text(
                            text = hint.targetLabel,
                            style = targetStyle,
                            color = colors.accent
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    Text(
                        text = presentation.textAt(dialog.level),
                        style = if (dialog.level >= 4) answerStyle else explanationStyle,
                        color = colors.ink
                    )
                    if (isElimination && dialog.level == 3) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = (hint as SudokuHint.Elimination).eliminationSummary,
                            style = supportStyle,
                            color = colors.inkSecondary
                        )
                    }
                    if (isElimination && dialog.level >= 4 && !dialog.eliminationApplied) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "This rules out candidates for the hint. " +
                                "Your board and pencil notes will remain unchanged.",
                            style = supportStyle,
                            color = colors.inkSecondary
                        )
                    }
                    if (isElimination && dialog.eliminationApplied) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "These candidates are now ruled out for the rest of this hint " +
                                "session. Your board and pencil notes are unchanged.",
                            style = supportStyle,
                            color = colors.inkSecondary
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                val nextLabel = when (dialog.level) {
                    1 -> "Show the technique"
                    2 -> if (isElimination) "Explain the pattern" else "Explain the cell"
                    3 -> if (isElimination) "Show the elimination" else "Reveal answer"
                    else -> null
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isElimination && dialog.level >= 4 && !dialog.eliminationApplied) {
                        PrimaryActionButton(
                            text = "Apply elimination",
                            onClick = onApplyElimination,
                            modifier = Modifier.weight(1f),
                            leadingIcon = Icons.Outlined.Check,
                            textStyle = actionTextStyle
                        )
                    } else if (nextLabel != null) {
                        PrimaryActionButton(
                            text = nextLabel,
                            onClick = onAdvance,
                            modifier = Modifier.weight(1f),
                            leadingIcon = Icons.Outlined.Lightbulb,
                            textStyle = actionTextStyle
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(shape = SmallActionShape,
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(
                            text = if (dialog.level >= 4) "Done" else "Not now",
                            style = quietTextStyle,
                            color = colors.inkSecondary
                        )
                    }
                }
            }
        }
    }
}
