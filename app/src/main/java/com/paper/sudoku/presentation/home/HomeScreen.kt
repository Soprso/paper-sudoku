package com.paper.sudoku.presentation.home

import androidx.compose.foundation.layout.safeDrawingPadding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.School
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paper.sudoku.data.repository.BoardEntry
import com.paper.sudoku.data.repository.BoardHistory
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.BoardGeometry.MINI
import com.paper.sudoku.domain.model.ContinueInfo
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.components.MiniSudokuIllustration
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.paperEntrance
import com.paper.sudoku.presentation.components.paperPress
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.util.formatDate
import com.paper.sudoku.util.formatDuration
import com.paper.sudoku.util.rememberFeedbackController
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun HomeScreen(
    modifier: Modifier = Modifier,
    state: HomeUiState,
    settings: AppSettings,
    onPlayDaily: () -> Unit,
    onBattle: (() -> Unit)? = null,
    dailyRewards: (@Composable () -> Unit)? = null,
    onPractice: () -> Unit,
    hexHistory: BoardHistory?,
    onChooseHexBoard: (BoardEntry) -> Unit,
    onAcknowledgeHex: () -> Unit,
    miniHistory: BoardHistory?,
    onPlayMini: () -> Unit,
    onChooseMiniBoard: (BoardEntry) -> Unit,
    onAcknowledgeMini: () -> Unit,
    onPlayLevel: (Difficulty, Int, Boolean) -> Unit,
    onContinue: (ContinueInfo) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onDismissDailyPrompt: () -> Unit,
    onDismissInterruptionNotice: () -> Unit,
    onResumeInterrupted: (ContinueInfo) -> Unit
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    fun tap() {
        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
    }
    fun soft() {
        feedback.soft(settings.soundEnabled, settings.hapticsEnabled)
    }
    var levelPickerDifficulty by remember { mutableStateOf<Difficulty?>(null) }

    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("studio_intro", 0) }
    val firstVisit = remember { !prefs.contains("welcomed") }
    val debut = firstVisit && state.activeGames.isEmpty() && state.levels.values.all { it.completedLevels.isEmpty() }
    androidx.compose.runtime.LaunchedEffect(state.isLoading) {
        if (!state.isLoading && !prefs.contains("welcomed")) {
            prefs.edit().putBoolean("welcomed", true).apply()
            if (debut) {
                kotlinx.coroutines.delay(240)
                feedback.ui(com.paper.sudoku.util.Cue.Welcome, settings.soundEnabled)
            }
        }
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalDebut provides debut) {
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = modifier
                .fillMaxSize()
                .background(colors.ink.copy(if (colors.isDark) .018f else .045f)).paperTexture(colors)
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 740.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, top = 10.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "heading") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BoxWithConstraints(Modifier.weight(1f).padding(end = 4.dp)) {
                            val space = maxWidth.value / LocalDensity.current.fontScale
                            Text(
                                text = if (space < 135) "Play" else "Ready to play?",
                                style = when {
                                    space >= 200 -> PaperTypography.headlineMedium
                                    space >= 162 -> PaperTypography.headlineSmall
                                    else -> PaperTypography.titleLarge
                                },
                                color = colors.ink
                            )
                        }
                        TextButton(shape = SmallActionShape, onClick = { tap(); onPractice() },
                            modifier = Modifier.widthIn(max = 165.dp).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp)) {
                            if (LocalDensity.current.fontScale <= 1.25f) {
                                Icon(Icons.Outlined.School, null, Modifier.size(18.dp), tint = HomeTone.Blue.foreground())
                                Spacer(Modifier.width(4.dp))
                            }
                            Text("How to Play", style = PaperTypography.labelMedium, color = HomeTone.Blue.foreground())
                        }
                        IconButton(
                            enabled = !state.isRefreshing && !state.isLoading,
                            onClick = { soft(); onRefresh() },
                            modifier = Modifier.size(48.dp)
                        ) {
                            if (state.isRefreshing || state.isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = colors.accent
                                )
                            } else {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = "Refresh puzzles",
                                    tint = colors.accent
                                )
                            }
                        }
                    }
                }

                if (state.showInterruptionNotice && state.continueGame != null) {
                    item {
                        InterruptionNoticeCard(
                            visible = true,
                            onContinue = { onResumeInterrupted(state.continueGame) },
                            onDismiss = {
                                soft()
                                onDismissInterruptionNotice()
                            }
                        )
                    }
                }

                // Show database error card when a classified DB error is present,
                // regardless of whether stale daily/level data exists.
                val dbError = state.dbError
                if (dbError != null) {
                    item {
                        ErrorCard(
                            title = dbError.title,
                            message = dbError.message,
                            isTransient = dbError.isTransient,
                            onRetry = {
                                soft()
                                onRetry()
                            }
                        )
                    }
                } else {
                    if (state.activeGames.isNotEmpty()) {
                        item(key = "resume") {
                            CollapsibleResumeSection(
                                activeGames = state.activeGames.values.sortedByDescending { it.lastPlayedAt },
                                onToggle = { soft() },
                                onContinue = { info -> tap(); onContinue(info) }
                            )
                        }
                    }
                    if (dailyRewards != null) item(key = "login-rewards") { dailyRewards() }
                    item(key = "classic-heading") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Classic Sudoku", style = PaperTypography.titleLarge, color = colors.ink)
                            Box(Modifier.weight(1f).padding(horizontal = 12.dp).height(1.dp).background(colors.border))
                            Text("9 × 9", style = PaperTypography.labelSmall, color = homeSupportingInk())
                        }
                    }
                    item(key = "difficulties") {
                        DifficultyGrid(
                            state = state,
                            expanded = levelPickerDifficulty,
                            onContinue = { info -> tap(); onContinue(info) },
                            onPlayLevel = { difficulty, level, replay ->
                                tap()
                                onPlayLevel(difficulty, level, replay)
                            },
                            onChooseLevel = { difficulty ->
                                soft()
                                levelPickerDifficulty = difficulty
                            }
                        )
                    }

                    item(key = "daily") {
                        if (onBattle != null) {
                            BattlePair(state.daily, state.date, { tap(); onPlayDaily() }, { tap(); onBattle() })
                        } else if (state.daily == null) {
                            LoadingDailyCard()
                        } else {
                            DailyCard(
                                daily = state.daily,
                                date = state.date,
                                onPlay = {
                                    tap()
                                    onPlayDaily()
                                }
                            )
                        }
                    }

                    item(key = "game-modes") {
                        NumberedModesSection(
                            hexHistory = hexHistory,
                            onChooseHex = { board -> tap(); onChooseHexBoard(board) },
                            onExpandHex = { soft(); onAcknowledgeHex() },
                            history = miniHistory,
                            onPlay = { onAcknowledgeMini(); tap(); onPlayMini() },
                            onChooseBoard = { board -> tap(); onChooseMiniBoard(board) },
                            onAcknowledge = { soft(); onAcknowledgeMini() }
                        )
                    }

                }
            }
        }
    }
    val pickerDifficulty = levelPickerDifficulty
    val pickerLevel = pickerDifficulty?.let { state.levels[it] }
    if (pickerDifficulty != null && pickerLevel != null) {
        LevelPickerDialog(
            difficulty = pickerDifficulty,
            levelUi = pickerLevel,
            activeGame = state.activeGames[pickerDifficulty],
            onDismiss = {
                levelPickerDifficulty = null
                soft()
            },
            onSelect = { level, replay ->
                levelPickerDifficulty = null
                tap()
                onPlayLevel(pickerDifficulty, level, replay)
            }
        )
    }

    val daily = state.daily
    if (daily != null && state.showDailyPrompt) {
        DailyPromptDialog(
            visible = state.showDailyPrompt,
            difficulty = daily.difficulty,
            date = state.date,
            onPlay = {
                tap()
                onPlayDaily()
            },
            onDismiss = {
                onDismissDailyPrompt()
                soft()
            }
        )
    }
}

@Composable
private fun JournalActionRow(
    content: @Composable (Modifier) -> Unit,
    action: @Composable (Modifier) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth.value < 278 * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                content(Modifier.fillMaxWidth())
                action(Modifier.fillMaxWidth())
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                content(Modifier.weight(1f))
                action(Modifier)
            }
        }
    }
}

@Composable
private fun CollapsibleResumeSection(
    activeGames: List<ContinueInfo>,
    onToggle: () -> Unit,
    onContinue: (ContinueInfo) -> Unit
) {
    if (activeGames.isEmpty()) return
    val colors = LocalSudokuColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val latest = activeGames.first()
    val ink = HomeTone.Sage.foreground()
    val angle = animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "saved puzzles")
    Column(Modifier.fillMaxWidth()) {
        HomeCard(HomeTone.Sage, Modifier.fillMaxWidth(), PaddingValues(0.dp)) {
            JournalActionRow(content = { slot ->
                Row(slot.semantics {
                    stateDescription = if (expanded) "Expanded" else "Collapsed"
                }.clickable(role = Role.Button, onClickLabel = if (expanded)
                    "Collapse unfinished puzzles" else "Expand unfinished puzzles") {
                    expanded = !expanded
                    onToggle()
                }.heightIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Bookmark, null, Modifier.size(23.dp), tint = ink)
                    Spacer(Modifier.width(7.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Continue Playing · ${activeGames.size}", style = PaperTypography.labelMedium, color = ink)
                        Text(listOfNotNull(latest.difficulty.displayName, latest.level?.let { "Board $it" },
                            formatDuration(latest.elapsedMillis)).joinToString(" · "),
                            style = PaperTypography.bodySmall, color = colors.ink)
                    }
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(20.dp)
                        .graphicsLayer { rotationZ = angle.value }, ink)
                }
            }) { slot ->
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                Row(slot.padding(end = 10.dp, start = 8.dp, top = 8.dp, bottom = 8.dp).clip(SmallActionShape)
                    .clickable(interactionSource = source, indication = null, role = Role.Button,
                        onClickLabel = "Resume ${latest.difficulty.displayName} board ${latest.level ?: ""}") {
                        onContinue(latest)
                    }.heightIn(min = 48.dp).paperPress(pressed).enamel(ink)
                    .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    val text = if (colors.isDark) colors.paper else Color.White
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp), text)
                    Text("Resume", style = PaperTypography.labelMedium, color = text)
                }
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(260)) + fadeIn(tween(180)),
            exit = shrinkVertically(tween(260)) + fadeOut(tween(180))
        ) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                activeGames.forEach { info ->
                    androidx.compose.runtime.key(info.sessionKey) {
                        ContinueCard(
                            title = "Resume board",
                            difficulty = info.difficulty,
                            level = info.level,
                            elapsedMillis = info.elapsedMillis,
                            filledCells = info.filledCells,
                            onClick = { onContinue(info) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyCard(
    daily: DailyUi,
    date: LocalDate,
    onPlay: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val gold = HomeTone.Gold.foreground()
    val action = when {
        daily.completed -> "Review"
        daily.inProgress -> "Continue"
        else -> "Play"
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val progress = animateFloatAsState(if (daily.completed) 1f else daily.progress.coerceIn(0f, 1f),
        tween(340), label = "daily progress")
    HomeCard(HomeTone.Gold, Modifier.fillMaxWidth().then(homeLight(false).frame).clickable(
        interactionSource = source, indication = null, role = Role.Button,
        onClickLabel = "$action today's puzzle", onClick = onPlay
    ).paperPress(pressed, .983f), PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        JournalActionRow(content = { slot ->
            Row(slot.padding(end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CalendarTile(date)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Daily Challenge", style = PaperTypography.titleMedium, color = colors.ink)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (daily.completed) {
                            Icon(Icons.Outlined.Check, null, Modifier.size(17.dp).paperEntrance(90, 9f),
                                tint = HomeTone.Sage.foreground())
                            Spacer(Modifier.width(3.dp))
                        }
                        val status = when {
                            daily.completed -> " · Solved in ${formatDuration(daily.elapsedMillis)}"
                            daily.inProgress -> " · ${formatDuration(daily.elapsedMillis)} · ${(daily.progress * 100).toInt()}%"
                            else -> ""
                        }
                        Text(daily.difficulty.displayName + status, style = PaperTypography.bodySmall,
                            color = if (daily.completed) HomeTone.Sage.foreground() else homeSupportingInk())
                    }
                    if (daily.inProgress) {
                        Spacer(Modifier.height(5.dp))
                        LinearProgressIndicator(progress = { progress.value },
                            modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                            color = gold, trackColor = gold.copy(alpha = .14f),
                            strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {})
                    }
                }
            }
        }) { slot ->
            Row(slot.background(gold.copy(alpha = .11f), SmallActionShape).heightIn(min = 48.dp)
                .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center) {
                Text(action, style = PaperTypography.labelMedium, color = gold)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.Outlined.ArrowForward, null, Modifier.size(16.dp), tint = gold)
            }
        }
    }
}

@Composable
internal fun CalendarTile(date: LocalDate, compact: Boolean = false) {
    val gold = HomeTone.Gold.foreground()
    val colors = LocalSudokuColors.current
    // A tear-off date leaf with two short binding loops.
    Box(Modifier.width(if (compact) 42.dp else 50.dp).background(gold.copy(.23f), SmallActionShape).padding(bottom = 3.dp)) {
        Column(Modifier.padding(top = 4.dp).fillMaxWidth().clip(SmallActionShape)
            .background(colors.paperElevated).border(1.dp, gold.copy(alpha = .36f), SmallActionShape),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(Locale.getDefault()),
                modifier = Modifier.fillMaxWidth().background(gold).padding(top = 3.dp, bottom = 1.dp),
                style = PaperTypography.labelSmall.copy(letterSpacing = .4.sp), maxLines = 1, textAlign = TextAlign.Center,
                color = if (colors.isDark) colors.paper else Color.White)
            Text(date.dayOfMonth.toString(), style = if (compact) PaperTypography.titleMedium else PaperTypography.headlineSmall,
                fontWeight = FontWeight.Bold, color = gold)
        }
        Canvas(Modifier.fillMaxWidth().height(8.dp)) {
            for (position in listOf(.23f, .77f)) {
                val x = size.width * position
                drawLine(colors.ink, Offset(x, 2.dp.toPx()), Offset(x, size.height), 4.dp.toPx(), StrokeCap.Round)
                drawLine(Color(0xFFFFDC8E), Offset(x, 1.dp.toPx()), Offset(x, size.height), 2.dp.toPx(), StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun ContinueCard(
    title: String,
    difficulty: Difficulty,
    level: Int?,
    elapsedMillis: Long,
    filledCells: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    val difficultyText = buildAnnotatedString {
        withStyle(SpanStyle(color = difficultyColor(difficulty))) {
            append(difficulty.displayName)
        }
        level?.let {
            withStyle(SpanStyle(color = colors.ink)) {
                append(" · Level $it")
            }
        }
    }
    PaperCard(
        cornerRadius = 10.dp,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(colors.accentSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                SectionLabel(title)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = difficultyText,
                    style = PaperTypography.titleMedium,
                    color = colors.ink
                )
                Text(
                    text = "${formatDuration(elapsedMillis)} · $filledCells of 81 filled",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
            }
            Icon(
                Icons.Outlined.ArrowForward,
                contentDescription = "Continue",
                tint = colors.inkSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun LoadingDailyCard() {
    val colors = LocalSudokuColors.current
    PaperCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = colors.accent
            )
            Spacer(Modifier.width(14.dp))
            Column {
                SectionLabel("Today's puzzle")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Preparing today's page…",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
        }
    }
}

@Composable
private fun ErrorCard(
    title: String,
    message: String,
    isTransient: Boolean,
    onRetry: () -> Unit
) {
    val colors = LocalSudokuColors.current
    PaperCard(modifier = Modifier.fillMaxWidth(), cornerRadius = 10.dp) {
        Column {
            Text(
                text = title,
                style = PaperTypography.titleLarge,
                color = colors.ink
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = PaperTypography.bodyMedium,
                color = colors.inkSecondary
            )
            if (isTransient) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "This may clear on its own. You can try again now.",
                    style = PaperTypography.bodySmall,
                    color = colors.inkFaint
                )
            }
            Spacer(Modifier.height(14.dp))
            PrimaryActionButton(text = "Try again", onClick = onRetry)
        }
    }
}

@Composable
fun LevelPickerDialog(
    difficulty: Difficulty,
    levelUi: LevelUi,
    activeGame: ContinueInfo?,
    onDismiss: () -> Unit,
    onSelect: (Int, Boolean) -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val colors = LocalSudokuColors.current
        PaperDialogCard(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MiniSudokuIllustration(difficulty, Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "${difficulty.displayName} boards",
                            style = PaperTypography.titleLarge,
                            color = difficultyColor(difficulty),
                            maxLines = 2
                        )
                        Text(
                            text = "${levelUi.completedLevels.size} boards completed · Board ${levelUi.currentLevel} is next",
                            style = PaperTypography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = "Close board progress",
                            tint = colors.inkSecondary
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SmallActionShape)
                        .background(colors.paperSecondary.copy(alpha = 0.65f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${levelUi.completedLevels.size} completed",
                        style = PaperTypography.labelMedium,
                        color = colors.correct,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (activeGame != null) "1 in progress" else "No board in progress",
                        style = PaperTypography.labelMedium,
                        color = if (activeGame != null) difficultyColor(difficulty) else colors.inkSecondary
                    )
                }
                Spacer(Modifier.height(12.dp))
                val lastBoard = maxOf(levelUi.currentLevel, levelUi.completedLevels.maxOrNull() ?: 0)
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 390.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(lastBoard) { index ->
                        val level = lastBoard - index
                        val completed = level in levelUi.completedLevels
                        val inProgress = level == activeGame?.level && !completed
                        val current = level == levelUi.currentLevel && !completed
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(SmallActionShape)
                                .background(
                                    when {
                                        inProgress -> difficultyColor(difficulty).copy(alpha = 0.12f)
                                        completed -> colors.sageAccentSoft
                                        current -> colors.paperSecondary.copy(alpha = 0.65f)
                                        else -> colors.paper
                                    }
                                )
                                .then(
                                    if (inProgress) Modifier.border(
                                        1.dp,
                                        difficultyColor(difficulty).copy(alpha = 0.45f),
                                        SmallActionShape
                                    ) else Modifier
                                )
                                .clickable { onSelect(level, completed) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Board $level",
                                fontFamily = HandwrittenFamily,
                                fontSize = opticalSp(21f, OpticalTier.Body),
                                color = if (completed) colors.inkSecondary else colors.ink,
                                modifier = Modifier.weight(1f).padding(start = 14.dp, top = 10.dp, bottom = 10.dp)
                            )
                            Text(
                                text = when {
                                    inProgress -> "In Progress"
                                    completed -> "Completed"
                                    current -> "Not Started · Next"
                                    else -> "Not Started"
                                },
                                style = PaperTypography.labelMedium,
                                color = when {
                                    inProgress -> difficultyColor(difficulty)
                                    completed -> colors.correct
                                    else -> colors.inkSecondary
                                }
                            )
                            Spacer(Modifier.width(10.dp))
                            if (completed) {
                                Icon(
                                    Icons.Outlined.Check,
                                    contentDescription = "Completed",
                                    tint = colors.correct,
                                    modifier = Modifier
                                        .padding(end = 12.dp)
                                        .size(18.dp)
                                )
                            } else if (inProgress) {
                                Icon(
                                    Icons.Outlined.PlayArrow,
                                    contentDescription = "Resume board",
                                    tint = difficultyColor(difficulty),
                                    modifier = Modifier.padding(end = 12.dp).size(20.dp)
                                )
                            } else {
                                Spacer(Modifier.width(12.dp))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                PrimaryActionButton(
                    text = if (activeGame != null) "Resume Board ${activeGame.level}" else "Start Board ${levelUi.currentLevel}",
                    onClick = { onSelect(activeGame?.level ?: levelUi.currentLevel, false) },
                    modifier = Modifier.fillMaxWidth(),
                    leadingIcon = Icons.Outlined.PlayArrow
                )
            }
        }
    }
}

/**
 * A gentle notice that the previous app session may have been interrupted
 * while a classic game was in progress, inviting the user to continue.
 *
 * Paper aesthetic: a soft sage card that fades in and scales up from 95%
 * over about 300 ms. It is deliberately calm and neutral (a sage wash, not
 * the red tone of the quarantine/save-failure warnings) and is dismissible
 * for the duration of the current app run.
 */
@Composable
private fun InterruptionNoticeCard(
    visible: Boolean,
    onContinue: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(300, easing = FastOutSlowInEasing)) +
            scaleIn(tween(300, easing = FastOutSlowInEasing), initialScale = 0.95f),
        exit = fadeOut(tween(220, easing = FastOutSlowInEasing))
    ) {
        PaperCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    role = Role.Button,
                    onClickLabel = "Resume interrupted game",
                    onClick = onContinue
                ),
            contentPadding = PaddingValues(start = 18.dp, top = 16.dp, end = 8.dp, bottom = 16.dp),
            containerColor = colors.sageAccentSoft,
            borderColor = colors.sageAccent.copy(alpha = 0.35f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.sageAccent.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = colors.ink
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Your previous game was interrupted",
                        style = PaperTypography.titleMedium,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "You can continue where you left off.",
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss",
                        modifier = Modifier.size(18.dp),
                        tint = colors.inkSecondary
                    )
                }
            }
        }
    }
}

/**
 * Once-a-day invitation to play today's puzzle.
 *
 * Paper aesthetic: an ivory card with rounded corners and a subtle shadow,
 * fading in from 95% scale over about 300 ms. Shown at most once per
 * calendar day — the decision lives in [HomeViewModel.showDailyPrompt].
 */
@Composable
private fun DailyPromptDialog(
    visible: Boolean,
    difficulty: Difficulty,
    date: LocalDate,
    onPlay: () -> Unit,
    onDismiss: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(350, easing = FastOutSlowInEasing)) +
            scaleIn(tween(350, easing = FastOutSlowInEasing), initialScale = 0.92f),
        exit = fadeOut(tween(250, easing = FastOutSlowInEasing))
    ) {
        com.paper.sudoku.util.ModalCue()
        Dialog(onDismissRequest = onDismiss) {
            val colors = LocalSudokuColors.current
            val difficultyTint = difficultyColor(difficulty)
            PaperCard(
                cornerRadius = 14.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                contentPadding = PaddingValues(26.dp, 20.dp),
                containerColor = colors.paper
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    // Handwritten greeting header
                    Text(
                        text = "A little puzzle for today",
                        fontFamily = HandwrittenFamily,
                        fontSize = opticalSp(28f, OpticalTier.Display),
                        lineHeight = opticalSp(32f, OpticalTier.Display),
                        color = colors.ink,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(22.dp))
                    // Mini Sudoku illustration
                    MiniSudokuIllustration(
                        difficulty = difficulty,
                        modifier = Modifier.size(60.dp)
                    )
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = "Today's Sudoku",
                        style = PaperTypography.titleLarge,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = difficulty.shortDescription,
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary
                    )
                    Spacer(Modifier.height(14.dp))
                    // Date and difficulty pills
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Date pill with handwritten touch
                        Box(
                            modifier = Modifier
                                .clip(SmallActionShape)
                                .background(colors.paperSecondary.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = formatDate(date),
                                fontFamily = HandwrittenFamily,
                                fontSize = opticalSp(18f, OpticalTier.Body),
                                color = colors.ink
                            )
                        }
                        // Difficulty pill
                        Box(
                            modifier = Modifier
                                .clip(SmallActionShape)
                                .background(difficultyTint.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = difficulty.displayName,
                                style = PaperTypography.labelMedium,
                                color = difficultyTint
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        QuietActionButton(
                            text = "Not now",
                            onClick = {
                                onDismiss()
                            },
                            modifier = Modifier.weight(1f)
                        )
                        PrimaryActionButton(
                            text = "Play",
                            onClick = onPlay,
                            modifier = Modifier.weight(1f),
                            leadingIcon = Icons.Outlined.PlayArrow
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultyGrid(
    state: HomeUiState,
    expanded: Difficulty?,
    onContinue: (ContinueInfo) -> Unit,
    onPlayLevel: (Difficulty, Int, Boolean) -> Unit,
    onChooseLevel: (Difficulty) -> Unit
) {
    JournalGrid(Difficulty.entries.size) { index, modifier ->
        val difficulty = Difficulty.entries[index]
        val level = state.levels[difficulty]
        val active = state.activeGames[difficulty]
        JournalBoardCard(
            modifier = modifier, title = difficulty.displayName, tone = homeTone(difficulty),
            completed = level?.completedLevels?.size, chapter = level?.chapter, percent = level?.chapterPercent,
            board = active?.level ?: level?.currentLevel, action = if (active != null) "Resume" else "Play",
            expanded = expanded == difficulty,
            previousChapterComplete = level != null && level.chapter > 1 &&
                ((level.chapter - 2) * 10 + 1..(level.chapter - 1) * 10).all { it in level.completedLevels },
            onPlay = {
                if (active != null) onContinue(active)
                else if (level != null) onPlayLevel(difficulty, level.currentLevel, false)
            },
            onExpand = { onChooseLevel(difficulty) }
        ) { BoardArt(homeTone(difficulty), it) }
    }
}

@Composable
internal fun MiniPreview(
    modifier: Modifier = Modifier.size(48.dp),
    accent: Color = LocalSudokuColors.current.sageAccent
) {
    val colors = LocalSudokuColors.current
    val measurer = rememberTextMeasurer()
    val style = PaperTypography.labelSmall.copy(color = accent)
    Canvas(modifier.clip(RoundedCornerShape(6.dp)).background(accent.copy(alpha = 0.12f))) {
        val edge = size.width / MINI.size
        fun stroke(major: Boolean) = if (major) 1.4.dp.toPx() else 0.5.dp.toPx()
        for (i in 0..MINI.size) {
            val x = edge * i
            drawLine(colors.lineThick, Offset(x, 0f), Offset(x, size.height), stroke(i % MINI.boxWidth == 0))
            drawLine(colors.lineThick, Offset(0f, x), Offset(size.width, x), stroke(i % MINI.boxHeight == 0))
        }
        for ((i, d) in mapOf(0 to 1, 4 to 5, 8 to 6, 13 to 3, 17 to 1, 21 to 2, 24 to 3, 34 to 4)) {
            val text = measurer.measure(d.toString(), style.copy(fontSize = (edge * 0.83f).toSp()))
            drawText(text, topLeft = Offset(
                (MINI.col(i) + 0.5f) * edge - text.size.width / 2f,
                (MINI.row(i) + 0.5f) * edge - text.size.height / 2f
            ))
        }
    }
}
