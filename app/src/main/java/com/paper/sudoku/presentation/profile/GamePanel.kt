package com.paper.sudoku.presentation.profile

import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.UpdateDot
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.achievements.AchievementCategory
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.formatDifficultyTime
import com.paper.sudoku.util.formatDuration
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun GamePanel(stats: ProfileStatistics, history: ProfileHistory?, mode: ProfileMode,
                       select: (ProfileMode) -> Unit, purchased: Boolean, shop: () -> Unit,
                       badges: (AchievementCategory) -> Unit) {
    Panel {
        Heading("Game performance")
        val updates = LocalUpdates.current
        Selector(ProfileMode.entries.map { it.title }, mode.ordinal, ProfileMode.entries.filter {
            updates.unread("game:${it.name}")
        }.map { it.ordinal }.toSet()) { select(ProfileMode.entries[it]) }
        Crossfade(mode, animationSpec = tween(200), label = "Game mode") { page ->
            Column(Modifier.readOnView("game:${page.name}"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (page) {
                    ProfileMode.MINI -> BoardMetrics(stats.mini) { badges(AchievementCategory.MINI) }
                    ProfileMode.HEX -> BoardMetrics(stats.hex) { badges(AchievementCategory.HEX) }
                    ProfileMode.CLASSIC -> StandardMetrics(stats.classic, false)
                    ProfileMode.DAILY -> StandardMetrics(stats.daily, true)
                    ProfileMode.VAULT -> {
                        Row(Modifier.fillMaxWidth().clickable(onClick = shop).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(if (purchased) "Lifetime access · Available offline" else "Open Shop to unlock",
                                Modifier.weight(1f), style = PaperTypography.titleSmall)
                            Icon(if (purchased) Icons.Outlined.CheckCircle else Icons.Outlined.Lock, "Challenge Vault")
                        }
                        StandardMetrics(stats.shop, false)
                        Caption("Vault points count toward lifetime score, not Daily streaks or Classic levels.")
                    }
                }
            }
        }
    }
    if (history != null) SolveHistory(history.byMode[mode].orEmpty(), mode)
    val scores = listOf(stats.classic.lifetimeScore, stats.daily.lifetimeScore, stats.mini.points,
        stats.hex.points, stats.shop.lifetimeScore)
    val max = scores.max()
    if (max > 0) Panel {
        Heading("Puzzle points by mode")
        ProfileMode.entries.forEach { entry ->
            val score = scores[entry.ordinal]
            Metric(entry.title, "${score.figure()} pts")
            Track(score.toFloat() / max, if (entry == mode) LocalSudokuColors.current.correct else LocalSudokuColors.current.accent)
        }
        Caption("Lifetime puzzle scores only. Championship credits are separate.")
    }
}

@Composable
private fun StandardMetrics(stats: ModeStatistics, daily: Boolean) {
    val c = LocalSudokuColors.current
    var expanded by rememberSaveable { mutableStateOf<Difficulty?>(null) }
    Metric("Solved", stats.totalPuzzles.figure())
    Metric("Lifetime score", "${stats.lifetimeScore.figure()} pts")
    if (stats.totalPuzzles == 0) {
        Caption("Finish a puzzle in this mode to see your records.")
        return
    }
    Metric("Highest score", stats.highestScore.figure())
    Metric("Average score", stats.averageScore.figure())
    Metric("Best time", formatDifficultyTime(stats.bestTimeMillis))
    Metric("Perfect wins", "${stats.perfectWins.figure()} / ${stats.totalPuzzles.figure()}")
    Track(stats.perfectWins.toFloat() / stats.totalPuzzles, c.correct)
    HorizontalDivider(color = c.border)
    Text("Solves by difficulty", style = PaperTypography.titleMedium)
    for (difficulty in Difficulty.entries) {
        val d = stats.difficultyStats[difficulty] ?: DifficultyStatistics()
        val open = expanded == difficulty
        Column(Modifier.fillMaxWidth().clickable { expanded = if (open) null else difficulty }) {
            Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(difficulty.displayName, style = PaperTypography.titleSmall)
                    Caption("${d.puzzles.figure()} solved  ·  ${d.totalScore.figure()} pts")
                }
                Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    if (open) "Collapse" else "Records", tint = c.accent)
            }
            Track(d.puzzles.toFloat() / stats.totalPuzzles, difficultyColor(difficulty))
            AnimatedVisibility(open) {
                Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (d.puzzles == 0) Caption(if (daily && !difficulty.dailyEligible) "Not used in Daily Challenges." else "No solves yet.")
                    else {
                        Metric("Average score", d.averageScore.figure())
                        Metric("Highest score", d.highestScore.figure())
                        Metric("Best time", formatDifficultyTime(d.bestTimeMillis))
                        Metric("Perfect wins", d.perfectWins.figure())
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardMetrics(stats: BoardStatistics, badges: () -> Unit) {
    val tracked = stats.results.size
    val wins = stats.completed - stats.legacyCompleted
    Metric("Completed", stats.completed.figure())
    Metric("Lifetime score", "${stats.points.figure()} pts")
    Metric("Best time", formatDifficultyTime(stats.best))
    if (stats.legacyCompleted > 0) Caption("Includes ${stats.legacyCompleted} earlier solves in completed puzzles, points and best time only.")
    if (tracked == 0) Caption("Play a puzzle to see tracked results.") else {
        Metric("Time played", formatDuration(stats.timePlayed))
        Metric("Average finish", formatDifficultyTime(stats.average))
        Metric("Current streak", if (stats.currentStreak == 1) "1 day" else "${stats.currentStreak} days")
        Metric("Longest streak", if (stats.longestStreak == 1) "1 day" else "${stats.longestStreak} days")
        HorizontalDivider(color = LocalSudokuColors.current.border)
        Text("${wins * 100 / tracked}% complete · $wins of $tracked", style = PaperTypography.titleMedium)
        Caption("Completed / played · Tracked puzzles only")
        for (difficulty in Difficulty.entries) {
            val played = stats.playedByDifficulty[difficulty] ?: 0
            val completed = stats.completedByDifficulty[difficulty] ?: 0
            val points = stats.pointsByDifficulty[difficulty] ?: 0
            Metric(difficulty.displayName, "$completed / $played · ${points.figure()} pts")
            Track(completed.toFloat() / maxOf(1, played), difficultyColor(difficulty))
        }
    }
    TextButton(badges, shape = panelShape) { Text("View mode badges") }
}

@Composable
private fun SolveHistory(rows: List<Solve>, mode: ProfileMode) {
    if (rows.isEmpty()) return
    var period by rememberSaveable { mutableIntStateOf(1) }
    var timed by rememberSaveable { mutableStateOf(false) }
    val today = LocalDate.now()
    val recent = remember(rows, period, today) {
        val start = when (period) { 0 -> today.minusDays(6); 1 -> today.minusDays(29); else -> LocalDate.MIN }
        rows.filter { it.day in start..today }
    }
    Panel {
        Heading("Solve history")
        Caption("${mode.title} · Dated results only")
        Segments(listOf("7 days", "30 days", "Lifetime"), period) { period = it }
        if (recent.isEmpty()) {
            Caption("No recorded solves in this period.")
            return@Panel
        }
        Segments(listOf("Score", "Solve time"), if (timed) 1 else 0) { timed = it == 1 }
        val series = remember(recent, timed) {
            recent.filter { !timed || it.millis > 0 }.groupBy { it.day }.entries.reversed().map { (day, games) ->
                day to games.sumOf { if (timed) it.millis else it.score.toLong() } / games.size
            }
        }
        if (series.size >= 3) DailyTrend(series, timed)
        else Caption("A trend appears after three days with recorded ${if (timed) "times" else "scores"}.")
        Text("Recent solves", style = PaperTypography.titleMedium)
        val date = DateTimeFormatter.ofPattern("MMM d, yyyy")
        recent.take(5).forEach { solve ->
            Metric("${date.format(solve.day)} · ${solve.difficulty.displayName}",
                "${solve.score.figure()} pts · ${formatDifficultyTime(solve.millis.takeIf { it > 0 })}")
        }
    }
}

@Composable
private fun DailyTrend(series: List<Pair<LocalDate, Long>>, timed: Boolean) {
    val c = LocalSudokuColors.current
    val date = DateTimeFormatter.ofPattern("MMM d, yy")
    val low = series.minOf { it.second }
    val high = series.maxOf { it.second }
    fun label(n: Long) = if (timed) formatDuration(n) else "${n.toInt().figure()} pts"
    val start = series.first().first.toEpochDay()
    val span = series.last().first.toEpochDay() - start
    Caption("Daily averages · ${series.size} active days · ${label(low)} – ${label(high)}")
    Canvas(Modifier.fillMaxWidth().height(96.dp).semantics {
        contentDescription = "First average ${label(series.first().second)}, latest ${label(series.last().second)}"
    }) {
        val pad = 5.dp.toPx()
        for (i in 0..2) {
            val y = pad + (size.height - 2 * pad) * i / 2
            drawLine(c.border, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        var last: Offset? = null
        for ((day, value) in series) {
            val x = pad + (size.width - 2 * pad) * (day.toEpochDay() - start) / span
            val y = if (high == low) center.y else pad + (size.height - 2 * pad) * (high - value) / (high - low)
            val point = Offset(x, y)
            last?.let { drawLine(c.accent, it, point, 2.dp.toPx(), StrokeCap.Round) }
            if (series.size < 32) drawCircle(c.accent, 3.dp.toPx(), point)
            last = point
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Caption(date.format(series.first().first))
        Caption(date.format(series.last().first))
    }
}
