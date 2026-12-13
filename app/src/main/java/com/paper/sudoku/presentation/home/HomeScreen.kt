package com.paper.sudoku.presentation.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.ContinueInfo
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.components.DifficultyMark
import com.paper.sudoku.presentation.components.MiniSudokuIllustration
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PaperPill
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.util.FeedbackController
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
    onPlayLevel: (Difficulty, Int, Boolean) -> Unit,
    onContinue: (ContinueInfo) -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    onDismissDailyPrompt: () -> Unit,
    onDismissInterruptionNotice: () -> Unit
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

    Box(
        modifier = modifier
            .fillMaxSize()
            .paperTexture(colors)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                HomeHeader(
                    date = state.date,
                    streak = state.currentStreak,
                    isRefreshing = state.isRefreshing
                )
            }

            if (state.showInterruptionNotice) {
                item {
                    InterruptionNoticeCard(
                        visible = true,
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
                item {
                    if (state.daily == null) {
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

                val activeGames = state.activeGames
                if (activeGames.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            activeGames.entries.sortedBy { it.key.ordinal }.forEach { (difficulty, info) ->
                                ContinueCard(
                                    title = "Continue ${difficulty.displayName.lowercase()}",
                                    difficulty = info.difficulty,
                                    level = info.level,
                                    elapsedMillis = info.elapsedMillis,
                                    filledCells = info.filledCells,
                                    onClick = {
                                        tap()
                                        onContinue(info)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                item {
                    Column(Modifier.padding(top = 2.dp)) {
                        SectionLabel("Choose your challenge")
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Pick up where you left off, or start a fresh page.",
                            style = PaperTypography.bodyMedium,
                            color = colors.inkSecondary
                        )
                    }
                }

                item {
                    DifficultyGrid(
                        state = state,
                        onContinue = onContinue,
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

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "One number at a time.",
                            fontFamily = HandwrittenFamily,
                            fontSize = 20.sp,
                            color = colors.inkFaint
                        )
                        if (state.error != null) {
                            TextButton(onClick = {
                                soft()
                                onRefresh()
                            }) {
                                Icon(
                                    Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = colors.inkSecondary
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Refresh",
                                    style = PaperTypography.labelMedium,
                                    color = colors.inkSecondary
                                )
                            }
                        }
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
    if (daily != null) {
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
private fun HomeHeader(
    date: LocalDate,
    streak: Int,
    isRefreshing: Boolean
) {
    val colors = LocalSudokuColors.current
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LogoMark()
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = "PAPER SUDOKU",
                    style = PaperTypography.labelSmall.copy(letterSpacing = 2.2.sp),
                    color = colors.inkSecondary
                )
                Text(
                    text = "a quiet little puzzle",
                    fontFamily = HandwrittenFamily,
                    fontSize = 16.sp,
                    color = colors.inkSecondary.copy(alpha = 0.8f)
                )
            }
            Spacer(Modifier.weight(1f))
            StreakPill(streak)
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Ready for a little\nbrain exercise?",
            style = PaperTypography.headlineLarge,
            color = colors.ink,
            lineHeight = 37.sp
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatDate(date),
                style = PaperTypography.bodyMedium,
                color = colors.inkSecondary
            )
            if (isRefreshing) {
                Spacer(Modifier.width(8.dp))
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.5.dp,
                    color = colors.inkSecondary
                )
            }
        }
    }
}

@Composable
private fun LogoMark() {
    val colors = LocalSudokuColors.current
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(colors.paperSecondary)
            .padding(9.dp)
    ) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val cell = size.width / 3f
            for (i in 0..3) {
                val thick = i == 0 || i == 3 || i == 1 || i == 2
                drawLine(
                    color = if (thick) colors.ink else colors.inkSecondary,
                    start = androidx.compose.ui.geometry.Offset(i * cell, 0f),
                    end = androidx.compose.ui.geometry.Offset(i * cell, size.height),
                    strokeWidth = if (i == 0 || i == 3) 1.5f else 1f
                )
                drawLine(
                    color = if (thick) colors.ink else colors.inkSecondary,
                    start = androidx.compose.ui.geometry.Offset(0f, i * cell),
                    end = androidx.compose.ui.geometry.Offset(size.width, i * cell),
                    strokeWidth = if (i == 0 || i == 3) 1.5f else 1f
                )
            }
            drawCircle(
                color = colors.accent,
                radius = size.width * 0.035f,
                center = androidx.compose.ui.geometry.Offset(cell * 1.5f, cell * 1.5f)
            )
        }
    }
}

@Composable
private fun StreakPill(streak: Int) {
    val colors = LocalSudokuColors.current
    val active = streak > 0
    PaperPill(
        text = if (active) "$streak day${if (streak == 1) "" else "s"}" else "New streak",
        containerColor = if (active) colors.hint.copy(alpha = 0.14f) else colors.paperSecondary,
        contentColor = if (active) colors.hint.copy(alpha = 0.95f) else colors.inkSecondary,
        icon = Icons.Outlined.LocalFireDepartment
    )
}

@Composable
private fun DailyCard(
    daily: DailyUi,
    date: LocalDate,
    onPlay: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val difficultyTint = difficultyColor(daily.difficulty)
    Box(modifier = Modifier.fillMaxWidth()) {
        // Christmas hat decoration attached to top-left corner of the card border
        // Placed as sibling of PaperCard so it overlaps the rounded corner without clipping
        Image(
            painter = painterResource(id = R.drawable.ic_christmas_hat),
            contentDescription = "Christmas hat",
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 10.dp, y = -4.dp)
                .size(36.dp)
        )

        PaperCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Today's puzzle", modifier = Modifier.weight(1f))
                    PaperPill(
                        text = daily.difficulty.displayName,
                        containerColor = difficultyTint.copy(alpha = 0.12f),
                        contentColor = difficultyTint
                    )
                }
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CalendarTile(date)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Daily Sudoku",
                            style = PaperTypography.titleLarge,
                            color = colors.ink
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = daily.difficulty.shortDescription,
                            style = PaperTypography.bodyMedium,
                            color = colors.inkSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        when {
                            daily.completed -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Outlined.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = colors.correct
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Solved in ${formatDuration(daily.elapsedMillis)}",
                                        style = PaperTypography.labelMedium,
                                        color = colors.correct
                                    )
                                }
                            }

                            daily.inProgress -> {
                                Text(
                                    text = "${formatDuration(daily.elapsedMillis)} · ${(daily.progress * 100).toInt()}% complete",
                                    style = PaperTypography.labelMedium,
                                    color = colors.inkSecondary
                                )
                            }

                            else -> {
                                Text(
                                    text = "A fresh puzzle, just for today.",
                                    style = PaperTypography.labelMedium,
                                    color = colors.inkSecondary
                                )
                            }
                        }
                    }
                }

                if (daily.inProgress) {
                    Spacer(Modifier.height(16.dp))
                    LinearProgressIndicator(
                        progress = { daily.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(CircleShape),
                        color = colors.accent,
                        trackColor = colors.paperSecondary,
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                }

                Spacer(Modifier.height(18.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PrimaryActionButton(
                        text = when {
                            daily.completed -> "Review puzzle"
                            daily.inProgress -> "Continue"
                            else -> "Play today's puzzle"
                        },
                        onClick = onPlay,
                        modifier = Modifier.weight(1f),
                        leadingIcon = if (daily.completed) Icons.Outlined.GridView else Icons.Outlined.PlayArrow
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarTile(date: LocalDate) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = Modifier
            .size(width = 62.dp, height = 70.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.paperSecondary),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = date.dayOfMonth.toString(),
            fontFamily = HandwrittenFamily,
            fontSize = 34.sp,
            lineHeight = 36.sp,
            color = colors.accent
        )
        Text(
            text = date.month.getDisplayName(TextStyle.SHORT, Locale.getDefault()).uppercase(),
            style = PaperTypography.labelSmall,
            color = colors.inkSecondary
        )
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
        modifier = modifier
            .fillMaxWidth()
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
    PaperCard(modifier = Modifier.fillMaxWidth()) {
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
    PaperCard(modifier = Modifier.fillMaxWidth()) {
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
        PaperCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            contentPadding = PaddingValues(20.dp)
        ) {
            Column(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MiniSudokuIllustration(difficulty, Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "${difficulty.displayName.uppercase()} BOARD PROGRESS",
                            style = PaperTypography.titleLarge,
                            color = difficultyColor(difficulty),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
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
                        .clip(RoundedCornerShape(14.dp))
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
                                .clip(RoundedCornerShape(14.dp))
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
                                        RoundedCornerShape(14.dp)
                                    ) else Modifier
                                )
                                .clickable { onSelect(level, completed) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Board $level",
                                fontFamily = HandwrittenFamily,
                                fontSize = 21.sp,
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
            modifier = Modifier.fillMaxWidth(),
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
        Dialog(onDismissRequest = onDismiss) {
            val colors = LocalSudokuColors.current
            val difficultyTint = difficultyColor(difficulty)
            PaperCard(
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
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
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
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.paperSecondary.copy(alpha = 0.85f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = formatDate(date),
                                fontFamily = HandwrittenFamily,
                                fontSize = 18.sp,
                                color = colors.ink
                            )
                        }
                        // Difficulty pill
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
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

/** Arranges the four difficulty cards in a balanced 2x2 grid. Each card shows a
 *  hand-drawn miniature Sudoku, the difficulty name and description, the current
 *  level, and the progress percentage. Tapping a card plays it; tapping the
 *  percentage chip opens the level picker. */
@Composable
private fun DifficultyGrid(
    state: HomeUiState,
    onContinue: (ContinueInfo) -> Unit,
    onPlayLevel: (Difficulty, Int, Boolean) -> Unit,
    onChooseLevel: (Difficulty) -> Unit
) {
    val easy = Difficulty.EASY
    val medium = Difficulty.MEDIUM
    val hard = Difficulty.HARD
    val diabolical = Difficulty.DIABOLICAL

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DifficultyCard(
                difficulty = easy,
                levelUi = state.levels[easy],
                activeGame = state.activeGames[easy],
                onPlay = {
                    state.activeGames[easy]?.let(onContinue)
                        ?: onPlayLevel(easy, state.levels[easy]?.currentLevel ?: 1, false)
                },
                onChooseLevel = { onChooseLevel(easy) },
                modifier = Modifier.weight(1f)
            )
            DifficultyCard(
                difficulty = medium,
                levelUi = state.levels[medium],
                activeGame = state.activeGames[medium],
                onPlay = {
                    state.activeGames[medium]?.let(onContinue)
                        ?: onPlayLevel(medium, state.levels[medium]?.currentLevel ?: 1, false)
                },
                onChooseLevel = { onChooseLevel(medium) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DifficultyCard(
                difficulty = hard,
                levelUi = state.levels[hard],
                activeGame = state.activeGames[hard],
                onPlay = {
                    state.activeGames[hard]?.let(onContinue)
                        ?: onPlayLevel(hard, state.levels[hard]?.currentLevel ?: 1, false)
                },
                onChooseLevel = { onChooseLevel(hard) },
                modifier = Modifier.weight(1f)
            )
            DifficultyCard(
                difficulty = diabolical,
                levelUi = state.levels[diabolical],
                activeGame = state.activeGames[diabolical],
                onPlay = {
                    state.activeGames[diabolical]?.let(onContinue)
                        ?: onPlayLevel(diabolical, state.levels[diabolical]?.currentLevel ?: 1, false)
                },
                onChooseLevel = { onChooseLevel(diabolical) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** A difficulty card with a hand-drawn mini-Sudoku illustration. Tapping the card
 *  plays the current level; tapping the percentage chip opens the level picker. */
@Composable
private fun DifficultyCard(
    difficulty: Difficulty,
    levelUi: LevelUi?,
    activeGame: ContinueInfo?,
    onPlay: () -> Unit,
    onChooseLevel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    val tint = difficultyColor(difficulty)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.985f else 1f, tween(120), label = "difficulty-card-scale")
    PaperCard(
        modifier = modifier
            .scale(scale)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onPlay)
            .border(1.dp, tint.copy(alpha = 0.20f), RoundedCornerShape(22.dp)),
        contentPadding = PaddingValues(horizontal = 13.dp, vertical = 13.dp),
        containerColor = colors.paperElevated
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MiniSudokuIllustration(difficulty, Modifier.size(38.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = difficulty.displayName,
                        style = PaperTypography.titleMedium,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${levelUi?.completedLevels?.size ?: 0} boards completed",
                        style = PaperTypography.labelSmall,
                        color = colors.inkSecondary,
                        maxLines = 1
                    )
                }
            }
            val progress = (levelUi?.chapterPercent ?: 0) / 100f
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                color = tint,
                trackColor = colors.paperSecondary,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {}
            )
            Text(
                text = "Chapter ${levelUi?.chapter ?: 1} progress",
                style = PaperTypography.labelSmall,
                color = colors.inkSecondary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (activeGame != null) {
                        Text(
                            "Board ${activeGame.level} · In Progress",
                            style = PaperTypography.labelMedium,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Text(
                            "Next: Board ${levelUi?.currentLevel ?: 1}",
                            style = PaperTypography.labelMedium,
                            color = colors.inkSecondary,
                            maxLines = 1
                        )
                    }
                }
                IconButton(
                    onClick = onChooseLevel,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(tint.copy(alpha = 0.12f))
                ) {
                    Icon(
                        Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Expand ${difficulty.displayName} board progress",
                        tint = tint,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
    }
}

/** Shows the current level for a difficulty card. */
@Composable
private fun LevelIndicator(
    level: Int
) {
    val colors = LocalSudokuColors.current

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(colors.paperSecondary)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = "Board $level",
            style = PaperTypography.labelMedium,
            color = colors.accent
        )
    }
}
