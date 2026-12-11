package com.paper.sudoku.presentation.statistics

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.StatisticsOverview
import com.paper.sudoku.presentation.components.DifficultyMark
import com.paper.sudoku.presentation.components.HandDrawnDivider
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.statsPalette
import com.paper.sudoku.util.formatDayLetter
import com.paper.sudoku.util.formatDifficultyTime
import com.paper.sudoku.util.formatDurationLong
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun StatisticsScreen(
    modifier: Modifier = Modifier,
    state: StatisticsUiState,
    onRetry: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Box(
        modifier
            .fillMaxSize()
            .paperTexture(colors)
    ) {
        when {
            state.isLoading && state.overview == null -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = colors.accent, strokeWidth = 2.dp)
                }
            }

            state.overview == null -> {
                Box(Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                    PaperCard(modifier = Modifier.fillMaxWidth()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "No numbers to count yet.",
                                style = PaperTypography.titleLarge,
                                color = colors.ink
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = state.error ?: "Finish a page and your little wins will appear here.",
                                style = PaperTypography.bodyMedium,
                                color = colors.inkSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(16.dp))
                            PrimaryActionButton(
                                text = "Try again",
                                onClick = onRetry,
                                leadingIcon = Icons.Outlined.Refresh
                            )
                        }
                    }
                }
            }

            else -> {
                StatisticsContent(state.overview, state.recentCompletions)
            }
        }
    }
}

@Composable
private fun StatisticsContent(
    overview: StatisticsOverview,
    completions: List<CompletedGameEntity>
) {
    val colors = LocalSudokuColors.current
    val palette = statsPalette()
    val hasData = overview.totalCompleted > 0
    var showAllHistory by remember { mutableStateOf(false) }
    var selectedCompletion by remember { mutableStateOf<CompletedGameEntity?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Your little wins.",
                    style = PaperTypography.headlineLarge,
                    color = colors.ink
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "A quiet record of every page you've finished.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
        }

        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .background(colors.hint.copy(alpha = 0.13f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Outlined.LocalFireDepartment,
                            contentDescription = null,
                            tint = colors.hint,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        SectionLabel("Daily streak")
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = overview.currentStreak.toString(),
                                fontFamily = HandwrittenFamily,
                                fontSize = 40.sp,
                                lineHeight = 42.sp,
                                color = colors.ink
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (overview.currentStreak == 1) "day" else "days",
                                style = PaperTypography.bodyMedium,
                                color = colors.inkSecondary,
                                modifier = Modifier.padding(bottom = 5.dp)
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Longest",
                            style = PaperTypography.labelSmall,
                            color = colors.inkSecondary
                        )
                        Text(
                            text = overview.longestStreak.toString(),
                            fontFamily = HandwrittenFamily,
                            fontSize = 26.sp,
                            color = colors.accent
                        )
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScoreTile(
                        label = "Lifetime score",
                        value = overview.totalScore.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    ScoreTile(
                        label = "Puzzles completed",
                        value = overview.totalCompleted.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ScoreTile(
                        label = "Highest score",
                        value = overview.highestSingleScore.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    ScoreTile(
                        label = "Average score",
                        value = overview.averageScore.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item {
            PaperCard(Modifier.fillMaxWidth()) {
                Column {
                    SectionLabel("Score by difficulty")
                    Spacer(Modifier.height(8.dp))
                    Difficulty.entries.forEachIndexed { index, difficulty ->
                        val aggregate = overview.scoreByDifficulty[difficulty]
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DifficultyMark(difficulty, size = 30.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    difficulty.displayName,
                                    style = PaperTypography.bodyMedium,
                                    color = difficultyColor(difficulty)
                                )
                                if ((aggregate?.puzzles ?: 0) > 0) {
                                    Text(
                                        "avg ${aggregate?.averageScore ?: 0} · best ${aggregate?.highestScore ?: 0}",
                                        style = PaperTypography.labelSmall,
                                        color = colors.inkFaint
                                    )
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${aggregate?.score ?: 0} pts", style = PaperTypography.titleSmall, color = colors.ink)
                                Text("${aggregate?.puzzles ?: 0} puzzles", style = PaperTypography.labelSmall, color = colors.inkSecondary)
                            }
                        }
                        if (index < Difficulty.entries.lastIndex) HandDrawnDivider()
                    }
                }
            }
        }

        item {
            PaperCard(Modifier.fillMaxWidth()) {
                Column {
                    SectionLabel("Daily & normal")
                    Spacer(Modifier.height(10.dp))
                    ScoreSourceRow("Daily Sudoku", overview.dailyScore.score, overview.dailyScore.puzzles)
                    HandDrawnDivider()
                    ScoreSourceRow("Normal puzzles", overview.normalScore.score, overview.normalScore.puzzles)
                }
            }
        }

        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("This week", modifier = Modifier.weight(1f))
                        Text(
                            text = "${overview.lastSevenDays.sumOf { it.count }} solved",
                            style = PaperTypography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    WeeklyChart(overview.lastSevenDays)
                }
            }
        }

        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    SectionLabel("Best times")
                    Spacer(Modifier.height(8.dp))
                    Difficulty.entries.forEachIndexed { index, difficulty ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DifficultyMark(difficulty, size = 34.dp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = difficulty.displayName,
                                style = PaperTypography.titleSmall,
                                color = difficultyColor(difficulty),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatDifficultyTime(overview.bestTimes[difficulty]),
                                fontFamily = HandwrittenFamily,
                                fontSize = 22.sp,
                                color = if (overview.bestTimes[difficulty] != null) {
                                    colors.accent
                                } else {
                                    colors.inkFaint
                                }
                            )
                        }
                        if (index != Difficulty.entries.lastIndex) {
                            HandDrawnDivider()
                        }
                    }
                }
            }
        }

        item {
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Column {
                    SectionLabel("Pages by difficulty")
                    Spacer(Modifier.height(12.dp))
                    Difficulty.entries.forEachIndexed { index, difficulty ->
                        val count = overview.completionsByDifficulty[difficulty] ?: 0
                        val max = overview.completionsByDifficulty.values.maxOrNull()?.coerceAtLeast(1) ?: 1
                        val fraction = count.toFloat() / max
                        val barColor = palette[index % palette.size]
                        val widthAnim by animateFloatAsState(
                            targetValue = fraction,
                            animationSpec = tween(durationMillis = 650, delayMillis = index * 70),
                            label = "difficulty-bar-$index"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = difficulty.displayName,
                                style = PaperTypography.bodySmall,
                                color = difficultyColor(difficulty),
                                modifier = Modifier.width(76.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(colors.paperSecondary)
                            ) {
                                if (count > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .fillMaxWidth(widthAnim.coerceIn(0.05f, 1f))
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(
                                                Brush.horizontalGradient(
                                                    listOf(barColor, barColor.copy(alpha = 0.62f))
                                                )
                                            )
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = count.toString(),
                                style = PaperTypography.labelMedium,
                                color = colors.ink,
                                modifier = Modifier.width(20.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }
        }

        item {
            PaperCard(Modifier.fillMaxWidth()) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("Recent puzzles", Modifier.weight(1f))
                        Text(
                            "${completions.size} records",
                            style = PaperTypography.labelSmall,
                            color = colors.inkSecondary
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    val visible = if (showAllHistory) completions else completions.take(8)
                    if (visible.isEmpty()) {
                        Text(
                            "Completed pages will be kept here.",
                            style = PaperTypography.bodySmall,
                            color = colors.inkSecondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    }
                    visible.forEachIndexed { index, game ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedCompletion = game }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            DifficultyMark(Difficulty.fromStorage(game.difficulty), size = 30.dp)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${Difficulty.fromStorage(game.difficulty).displayName} · ${if (game.isDaily) "Daily" else "Normal"}",
                                    style = PaperTypography.titleSmall,
                                    color = colors.ink
                                )
                                Text(
                                    "${completedDate(game.completedAt)} · ${formatDurationLong(game.durationMillis)}",
                                    style = PaperTypography.labelSmall,
                                    color = colors.inkSecondary
                                )
                            }
                            Text(
                                "${game.score} pts",
                                fontFamily = HandwrittenFamily,
                                fontSize = 19.sp,
                                color = colors.sageAccent
                            )
                        }
                        if (index < visible.lastIndex) HandDrawnDivider()
                    }
                    if (completions.size > 8) {
                        Text(
                            if (showAllHistory) "Show recent only" else "Show older puzzles",
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { showAllHistory = !showAllHistory }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            style = PaperTypography.labelLarge,
                            color = colors.accent
                        )
                    }
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!hasData) {
                    Text(
                        text = "Your first finished page will start the story.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkFaint,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = colors.correct.copy(alpha = 0.6f),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "${overview.totalGamesPlayed} games played, all on paper.",
                            style = PaperTypography.bodySmall,
                            color = colors.inkFaint
                        )
                    }
                }
            }
        }
    }
    selectedCompletion?.let { game ->
        Dialog(onDismissRequest = { selectedCompletion = null }) {
            PaperCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Puzzle details",
                        style = PaperTypography.titleLarge,
                        color = colors.ink
                    )
                    Text(
                        "${Difficulty.fromStorage(game.difficulty).displayName} · ${if (game.isDaily) "Daily Sudoku" else "Normal puzzle"} · ${completedDate(game.completedAt)}",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                    HandDrawnDivider()
                    DetailRow("Manual entries", game.manualEntryPoints)
                    DetailRow("Row bonuses", game.rowBonusPoints)
                    DetailRow("Column bonuses", game.columnBonusPoints)
                    DetailRow("Box bonuses", game.boxBonusPoints)
                    DetailRow("Puzzle bonus", game.puzzleCompletionBonus)
                    if (game.difficultyMultiplier > 1.0) {
                        DetailRow(
                            "× ${"%.2f".format(game.difficultyMultiplier).trimEnd('0').trimEnd('.')} difficulty",
                            ""
                        )
                    }
                    HandDrawnDivider()
                    DetailRow("Hints used", game.hintsUsed)
                    DetailRow("Mistakes", game.mistakes)
                    DetailRow("Completion time", formatDurationLong(game.durationMillis))
                    DetailRow("Final score", game.score, emphasize = true)
                    Text(
                        "Close",
                        modifier = Modifier
                            .align(Alignment.End)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { selectedCompletion = null }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        style = PaperTypography.labelLarge,
                        color = colors.accent
                    )
                }
            }
        }
    }
}

private fun completedDate(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault())
        .toLocalDate().format(DateTimeFormatter.ofPattern("d MMM yyyy"))

@Composable
private fun ScoreTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = modifier,
        containerColor = colors.sageAccentSoft,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
        cornerRadius = 18.dp
    ) {
        Column {
            Text(value, fontFamily = HandwrittenFamily, fontSize = 27.sp, lineHeight = 30.sp, color = colors.ink)
            Spacer(Modifier.height(2.dp))
            Text(label, style = PaperTypography.bodySmall, color = colors.inkSecondary)
        }
    }
}

@Composable
private fun ScoreSourceRow(label: String, score: Int, count: Int) {
    val colors = LocalSudokuColors.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = PaperTypography.bodyMedium, color = colors.ink, modifier = Modifier.weight(1f))
        Text("$score pts", fontFamily = HandwrittenFamily, fontSize = 20.sp, color = colors.ink)
        Spacer(Modifier.width(10.dp))
        Text("$count", style = PaperTypography.labelMedium, color = colors.inkSecondary)
    }
}

@Composable
private fun DetailRow(label: String, value: Any, emphasize: Boolean = false) {
    val colors = LocalSudokuColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = if (emphasize) PaperTypography.titleSmall else PaperTypography.bodySmall,
            color = if (emphasize) colors.ink else colors.inkSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            value.toString(),
            style = if (emphasize) PaperTypography.titleSmall else PaperTypography.bodySmall,
            color = if (emphasize) colors.sageAccent else colors.ink
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        cornerRadius = 18.dp
    ) {
        Column {
            Text(
                text = value,
                fontFamily = HandwrittenFamily,
                fontSize = 30.sp,
                lineHeight = 32.sp,
                color = colors.ink
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
        }
    }
}

@Composable
private fun WeeklyChart(days: List<StatisticsOverview.DayCount>) {
    val colors = LocalSudokuColors.current
    val max = days.maxOfOrNull { it.count }?.coerceAtLeast(1) ?: 1
    val today = LocalDate.now()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(118.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        days.forEachIndexed { index, day ->
            val isToday = day.date == today
            val ratio by animateFloatAsState(
                targetValue = day.count.toFloat() / max,
                animationSpec = tween(durationMillis = 650, delayMillis = index * 55),
                label = "bar-${day.date}"
            )
            val barTop = if (isToday) colors.accent else colors.accent.copy(alpha = 0.34f)
            val barBottom = if (isToday) colors.accent.copy(alpha = 0.72f) else colors.accent.copy(alpha = 0.16f)
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = if (day.count > 0) day.count.toString() else "",
                    style = PaperTypography.labelSmall.copy(fontSize = 9.sp),
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .fillMaxHeight(ratio.coerceAtLeast(0.06f))
                            .clip(RoundedCornerShape(topStart = 7.dp, topEnd = 7.dp))
                            .background(
                                Brush.verticalGradient(listOf(barTop, barBottom))
                            )
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = formatDayLetter(day.date),
                    style = PaperTypography.labelSmall.copy(fontSize = 9.sp),
                    color = if (isToday) colors.accent else colors.inkSecondary,
                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}
