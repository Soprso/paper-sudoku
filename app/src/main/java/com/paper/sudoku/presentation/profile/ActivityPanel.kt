package com.paper.sudoku.presentation.profile

import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.UpdateDot
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.domain.model.StatisticsOverview
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.formatDuration
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

internal fun monthCells(month: YearMonth): List<LocalDate?> {
    val offset = month.atDay(1).dayOfWeek.value - 1
    val end = offset + month.lengthOfMonth()
    return List((end + 6) / 7 * 7) { if (it in offset until end) month.atDay(it - offset + 1) else null }
}

@Composable
internal fun ActivityPanel(overview: StatisticsOverview, history: ProfileHistory?) {
    val c = LocalSudokuColors.current
    val today = LocalDate.now()
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(today).plusMonths(offset.toLong())
    Panel {
        Row(Modifier.readOnView("daily"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.LocalFireDepartment, null, tint = c.hint)
            Heading("Daily Challenge")
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, days) in listOf("Current streak" to overview.currentStreak, "Longest streak" to overview.longestStreak)) {
                Column(Modifier.weight(1f)) {
                    Text(if (days == 1) "1 day" else "$days days", style = PaperTypography.headlineSmall)
                    Caption(label)
                }
            }
        }
        HorizontalDivider(color = c.border)
        if (history == null) {
            Caption("Activity history unavailable.")
            return@Panel
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton({ offset-- }) { Icon(Icons.Outlined.ChevronLeft, "Previous month") }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(month.format(DateTimeFormatter.ofPattern("MMMM yyyy")), style = PaperTypography.titleMedium)
            }
            IconButton({ offset++ }, enabled = offset < 0) { Icon(Icons.Outlined.ChevronRight, "Next month") }
        }
        Crossfade(month, animationSpec = tween(180), label = "Activity month") { page ->
            CalendarGrid(page, today, history)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for ((label, mark) in listOf("1" to Modifier.background(c.accent.copy(.13f), CircleShape),
                "2" to Modifier.background(c.accent.copy(.28f), CircleShape), "3+" to Modifier.background(c.accent, CircleShape),
                "Daily" to Modifier.border(2.dp, c.correct, CircleShape), "Today" to Modifier.background(c.ink, CircleShape))) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.size(if (label == "Today") 5.dp else 12.dp).then(mark))
                    Caption(label)
                }
            }
        }
        Caption("Shading counts solves by finish date. Only circled Daily Challenges count toward the streak.")
    }
    if (overview.totalGamesPlayed > 0) Panel {
        Heading("9×9 performance")
        Metric("Win rate", "${overview.winRatePercent}%")
        Track(overview.totalCompleted.toFloat() / overview.totalGamesPlayed, c.correct)
        Caption("${overview.totalCompleted.figure()} solved of ${overview.totalGamesPlayed.figure()} finished games, including failures")
        if (overview.totalCompleted > 0) {
            Metric("Average score", "${overview.averageScore.figure()} pts")
            Metric("Solving time", formatDuration(overview.totalSolvingTimeMillis))
            Metric("Hints used", overview.totalHintsUsed.figure())
        }
    }
}

@Composable
private fun CalendarGrid(month: YearMonth, today: LocalDate, history: ProfileHistory) {
    val cells = remember(month) { monthCells(month) }
    val c = LocalSudokuColors.current
    val total = cells.sumOf { history.frequency[it] ?: 0 }
    val active = cells.count { it in history.frequency }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxWidth / 7
        val font = with(LocalDensity.current) { minOf(14f * fontScale, cell.value * .48f).dp.toSp() }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row {
                "MTWTFSS".forEach { day ->
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(day.toString(), fontSize = font, lineHeight = font * 1.4f, color = c.inkSecondary)
                    }
                }
            }
            cells.chunked(7).forEach { week ->
                Row {
                    for (day in week) {
                        Box(Modifier.weight(1f).height(cell.coerceIn(34.dp, 50.dp)), contentAlignment = Alignment.Center) {
                            if (day == null) return@Box
                            val n = history.frequency[day] ?: 0
                            val daily = day in history.daily
                            val label = "$day, $n recorded solves" + (if (daily) ", Daily Challenge completed" else "") +
                                (if (day == today) ", today" else "")
                            val shade = when (n) {
                                0 -> Color.Transparent
                                1 -> c.accent.copy(alpha = .13f)
                                2 -> c.accent.copy(alpha = .28f)
                                else -> c.accent
                            }
                            val ink = if (n >= 3) c.onAccent else c.ink
                            Box(Modifier.size((cell - 2.dp).coerceIn(26.dp, 44.dp)).clearAndSetSemantics { contentDescription = label }
                                .background(shade, CircleShape).then(if (daily) Modifier.border(2.dp, c.correct, CircleShape) else Modifier),
                                contentAlignment = Alignment.Center) {
                                Text(day.dayOfMonth.toString(), fontSize = font, lineHeight = font * 1.1f, color = ink)
                                if (day == today) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                                    .size(4.dp).background(ink, CircleShape))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Metric(when (total) { 0 -> "No recorded solves"; 1 -> "1 solve"; else -> "${total.figure()} solves" },
                if (active == 1) "1 active day" else "$active active days")
        }
    }
}
