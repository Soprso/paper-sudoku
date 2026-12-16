package com.paper.sudoku.presentation.global

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.championship.ChampionshipStatus
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ChampionshipInformation(
    modifier: Modifier,
    onBack: () -> Unit,
    extra: @Composable () -> Unit = {},
    connected: Boolean = false,
    registration: (@Composable () -> Unit)? = null
) {
    val colors = LocalSudokuColors.current
    val zone = ZoneId.systemDefault()
    val week = ChampionshipWeek.preview(Instant.now())
    val format = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm z").withZone(zone)
    LazyColumn(
        modifier.fillMaxSize().paperTexture(colors),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            QuietActionButton(if (connected || registration == null) "← Back to Global" else "← Back to panel", onClick = onBack)
            Text("Saturday Championship", style = PaperTypography.headlineLarge, color = colors.ink)
            Text("Four Classic grids. Choose your own order.", style = PaperTypography.bodyMedium,
                color = colors.inkSecondary)
            extra()
        }
        if (!connected && registration == null) item {
            PaperCard(Modifier.fillMaxWidth(), containerColor = colors.sageAccentSoft,
                contentPadding = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${ChampionshipStatus.UPCOMING.title} · Schedule preview", style = PaperTypography.titleMedium)
                    Text(zone.id, style = PaperTypography.bodySmall)
                    Text("Opening   ${format.format(week.opens)}\nClosing   ${format.format(week.closeIn(zone))}\nResults   ${format.format(week.resultsAt)}",
                        style = PaperTypography.bodyMedium)
                    Text("Official registration isn’t connected yet. This preview uses your device’s time zone. Past results will appear after publication.",
                        style = PaperTypography.bodySmall, color = colors.inkSecondary)
                }
            }
        }
        item { SectionLabel("60 minutes · 100 base points") }
        Round.entries.forEachIndexed { index, round ->
            item(key = round.name) {
                PaperCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp),
                    borderColor = difficultyColor(round.difficulty)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}. ${round.label}", Modifier.weight(1f), style = PaperTypography.titleMedium)
                        Text("${round.minutes} min  ·  ${round.base} points", style = PaperTypography.bodyMedium)
                    }
                }
            }
        }
        item { RuleCard("Before you play",
            "Sign in, join Global and register once per week. You can still register after opening, until Saturday at 22:00 in your registered time zone.",
            "Registration locks your public name, zone and closing time. Joining late won’t add time. Withdrawing or leaving Global ends your entry for the week.",
            "Start and submit online. Each grid has its own timer. It keeps running when you leave, and spare time can’t move to another puzzle.",
            "Manual pencil notes are welcome. No hints, automatic notes or solving assistance.") }
        item { RuleCard("One final answer per puzzle",
            "Fill all 81 cells, then confirm your submission. The timer keeps running until the server receives your grid.",
            "Your answer locks permanently. You’ll see your score immediately. An incorrect answer earns zero; you can still play the other puzzles.") }
        item { RuleCard("How you earn points",
            "Submit a correct grid in time to earn its base points. The faster you solve, the larger your bonus. Save half the time and you get half the base points again.",
            "Speed bonus = base points × (time left ÷ time allowed)",
            "Puzzle score = base points + speed bonus",
            "With no whole seconds left, there’s no bonus. At the deadline, an expired or unfinished grid earns zero points.") }
        item { RuleCard("Base + bonus = puzzle score",
            "Easy · 1 min 12 sec left\n15 + 1.80 = 16.80 points",
            "Medium · 3 min left\n30 + 6.00 = 36.00 points",
            "Hard · 5 min left\n40 + 8.00 = 48.00 points") }
        item {
            PaperCard(Modifier.fillMaxWidth(), containerColor = colors.sageAccentSoft) {
                Column {
                    Text("200 points maximum", style = PaperTypography.headlineMedium)
                    Text("100 base + 100 maximum speed bonus. Solving all four instantly earns 200 championship points, not lifetime points.",
                        style = PaperTypography.bodyMedium)
                }
            }
        }
        item { RuleCard("How places are decided",
            "1. Highest championship score wins.",
            "2. Same score? Less combined solving time wins.",
            "3. Still tied? The earlier final submission wins.",
            "After every time zone closes, we check entries on Sunday. Official results are published Monday at 08:00 India time.") }
        item { RuleCard("Lifetime score rewards",
            "🥇 First place  +10,000\n🥈 Second place  +5,000\n🥉 Third place  +2,500",
            "Complete all four puzzles and pass final validation to qualify. Only the top three receive lifetime points, after results are published.") }
        if (registration != null) item { registration() }
    }
}

@Composable
private fun RuleCard(title: String, vararg lines: String) {
    val colors = LocalSudokuColors.current
    PaperCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = PaperTypography.titleLarge)
            lines.forEach { Text(it, style = PaperTypography.bodyMedium, color = colors.inkSecondary) }
        }
    }
}
