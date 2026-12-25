package com.paper.sudoku.presentation.global

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.profile.MedalCard
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import java.util.UUID

internal data class PendingGrid(val eventId: String, val round: Round, val grid: String,
                                val id: String = UUID.randomUUID().toString())
internal enum class Delivery(val label: String) {
    NORMAL("Normal"), BEFORE("Drop before delivery"), AFTER("Lose reply after acceptance")
}

private fun time(seconds: Long) = "%02d:%02d".format(seconds / 60, seconds % 60)

@Composable
internal fun SubmissionPanel(model: ChampionshipPanelModel, modifier: Modifier) {
    val colors = LocalSudokuColors.current
    val receipt = model.result
    Column(modifier.fillMaxSize().paperTexture(colors).verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(WARNING, style = PaperTypography.labelLarge, color = colors.error)
        PaperCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (receipt == null) {
                    Text("Connection interrupted", style = PaperTypography.headlineMedium)
                    Text("Your grid is frozen. Check for a saved result first. If nothing arrived and time remains, the same request will be sent again.",
                        style = PaperTypography.bodyMedium)
                    PrimaryActionButton("Check result & retry safely", model::reconcile)
                    QuietActionButton("Simulate reopening after interruption", {
                        model.pending?.let { model.reopen(requireNotNull(model.event), it.round, it) }
                    })
                } else {
                    Text(if (receipt.correct) "Puzzle Solved! 🎉" else "Submission Incorrect",
                        style = PaperTypography.headlineMedium, color = if (receipt.correct) colors.ink else colors.error)
                    Text("${receipt.round.label} · ${time(receipt.remainingSeconds)} left at submission",
                        style = PaperTypography.titleMedium)
                    if (receipt.correct) {
                        Text("Excellent work! Your solution is correct.", style = PaperTypography.bodyMedium)
                        Text("Base points   ${points(receipt.score.baseCents)}\nSpeed bonus   +${points(receipt.score.bonusCents)}",
                            style = PaperTypography.bodyMedium)
                    } else {
                        Text("Your submitted solution is incorrect. This attempt is locked and earns zero points. You can continue with the remaining championship puzzles.",
                            style = PaperTypography.bodyMedium)
                    }
                    HandDrawnDivider()
                    Text("Total earned   ${points(receipt.cents)}", style = PaperTypography.titleLarge)
                    Text("Locked · Championship points only", style = PaperTypography.bodySmall)
                    PrimaryActionButton("Return to question paper", model::back, Modifier.fillMaxWidth())
                    QuietActionButton("Simulate reopening saved result", {
                        model.reopen(requireNotNull(model.event), receipt.round)
                    })
                }
            }
        }
    }
}

@Composable
internal fun MedalPreview(modifier: Modifier, onBack: () -> Unit) {
    val colors = LocalSudokuColors.current
    var wins by remember { mutableStateOf(emptyList<ChampionshipMedal>()) }
    val credits = mapOf(
        ChampionshipMedal.GOLD to 10_000,
        ChampionshipMedal.SILVER to 5_000,
        ChampionshipMedal.BRONZE to 2_500
    )
    Column(modifier.fillMaxSize().paperTexture(colors).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        QuietActionButton("← Back to panel", onBack)
        Text(WARNING, color = colors.error, style = PaperTypography.titleMedium)
        Text("Preview only · Each tap adds a separate test week. No Firebase, profile score, or official reward is changed.",
            color = colors.ink)
        ChampionshipMedal.entries.forEach { medal ->
            MedalCard(medal, wins.mapIndexedNotNull { i, win ->
                if (win == medal) "Test week ${i + 1} · Preview only" else null
            })
            Text("${medal.placement} place · ${credits.getValue(medal)} championship credits",
                style = PaperTypography.bodySmall, color = colors.inkSecondary)
            QuietActionButton("Simulate ${medal.placement} place", { wins = wins + medal })
        }
        Text("Non-podium / incomplete · unranked · 0 championship credits",
            style = PaperTypography.bodySmall, color = colors.inkSecondary)
        QuietActionButton("Show all locked", { wins = emptyList() })
    }
}
