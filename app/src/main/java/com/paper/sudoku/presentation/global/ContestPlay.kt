package com.paper.sudoku.presentation.global

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.domain.championship.ContestDraft
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.game.GameUiState
import com.paper.sudoku.presentation.game.NumberPad
import com.paper.sudoku.presentation.game.ToolsRow
import com.paper.sudoku.presentation.game.gameplaySizing
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

internal fun clockText(seconds: Long) = "%02d:%02d".format(seconds / 60, seconds % 60)
internal fun globalClockText(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0)
    val days = safe / 86_400
    val hours = (safe % 86_400) / 3_600
    val minutes = (safe % 3_600) / 60
    val secs = safe % 60
    return if (days > 0) "%dd %02d:%02d:%02d".format(days, hours, minutes, secs)
    else "%02d:%02d:%02d".format(hours, minutes, secs)
}

@Composable
private fun ConfirmSubmission(round: Round, remaining: Long, onCancel: () -> Unit, onSubmit: () -> Unit) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onCancel) {
        PaperDialogCard(Modifier.fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Submit this puzzle permanently?", style = PaperTypography.headlineMedium)
                Text("${round.label} · ${round.base} base points · ${clockText(remaining)} left",
                    style = PaperTypography.titleMedium, color = colors.accent)
                Text("Once submitted, your answer cannot be changed.", style = PaperTypography.titleMedium,
                    color = colors.error)
                Text("We’ll check your grid immediately. A correct solution earns base points plus a speed bonus. An incorrect solution earns zero. The clock keeps running.",
                    style = PaperTypography.bodyMedium)
                PrimaryActionButton("Submit Permanently", onSubmit, Modifier.fillMaxWidth(), enabled = remaining > 0)
                QuietActionButton(if (remaining > 0) "Keep Playing" else "Time expired · Close",
                    onCancel, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
internal fun ContestPlay(
    modifier: Modifier, round: Round, remaining: Long, draft: ContestDraft, message: String,
    warning: String = "", enabled: Boolean = true, expiredText: String = "Time expired · 0 points",
    stateFor: (Int?, Boolean) -> GameUiState, input: (Int?, Int, Boolean) -> Unit, undo: () -> Int?,
    confirm: () -> Unit, back: () -> Unit, extra: @Composable () -> Unit
) {
    val colors = LocalSudokuColors.current
    var selected by remember(round) { mutableStateOf<Int?>(null) }
    var pencil by remember(round) { mutableStateOf(false) }
    var confirming by remember(round) { mutableStateOf(false) }
    if (confirming && enabled) {
        ConfirmSubmission(round, remaining, { confirming = false }) {
            if (confirming && remaining > 0) {
                confirming = false
                confirm()
            }
        }
    }
    val state = stateFor(selected, pencil)
    key(round) {
        BoxWithConstraints(modifier.fillMaxSize().paperTexture(colors), contentAlignment = Alignment.TopCenter) {
            val sizing = gameplaySizing(maxWidth, maxHeight)
            val padding = Modifier.padding(horizontal = sizing.horizontalPadding, vertical = sizing.verticalPadding)
            val board: @Composable () -> Unit = {
                SudokuBoard(cells = state.cells, selectedIndex = selected, championship = true,
                    highlightedNumber = 0, highlightMatchingNumbers = false,
                    highlightMistakes = false, showConflictWarnings = false, errorIndices = emptySet(),
                    conflictIndices = emptySet(), onCellClick = { selected = it })
            }
            val header: @Composable () -> Unit = {
                if (warning.isNotBlank()) Text(warning, color = colors.error, style = PaperTypography.labelLarge)
                PaperCard(Modifier.fillMaxWidth(), cornerRadius = 10.dp, borderColor = ChampionshipPalette.antiqueGold,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("CHAMPIONSHIP · ${round.label.uppercase()}",
                            color = ChampionshipPalette.antiqueGold, style = PaperTypography.labelSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(round.difficulty.toString(), color = colors.ink,
                                style = PaperTypography.titleMedium)
                            Text("${round.base} base points", color = colors.inkSecondary,
                                style = PaperTypography.bodySmall)
                            Text(clockText(remaining), color = if (remaining <= 30) colors.error
                            else ChampionshipPalette.antiqueGold, style = PaperTypography.titleLarge)
                        }
                        Text("Round ${round.ordinal + 1} of ${Round.entries.size}",
                            color = colors.inkSecondary, style = PaperTypography.labelSmall)
                    }
                }
            }
            val controls: @Composable () -> Unit = {
                Spacer(Modifier.height(sizing.boardGap))
                if (remaining > 0 && enabled) {
                    ToolsRow(state = state, onUndo = { selected = undo() },
                        onErase = { input(selected, 0, pencil) }, onNotes = { pencil = !pencil },
                        onHint = null, sizing = sizing)
                    Spacer(Modifier.height(sizing.controlsGap))
                    NumberPad(state, { input(selected, it, pencil) }, sizing)
                    Spacer(Modifier.height(sizing.controlsGap))
                    val full = '0' !in draft.grid
                    PrimaryActionButton("Submit completed grid", { confirming = true },
                        Modifier.fillMaxWidth(), enabled = full && !confirming)
                    if (!full) Text("${draft.grid.count { it == '0' }} empty cells · Fill every cell to submit.",
                        style = PaperTypography.bodySmall, color = colors.inkSecondary)
                } else if (remaining == 0L) Text(expiredText, color = colors.error)
                if (message.isNotBlank()) Text(message, color = colors.error)
                extra()
                QuietActionButton("← Question paper", back)
            }
            if (maxWidth > maxHeight) {
                val pane = ((maxWidth - sizing.horizontalPadding * 2 - 12.dp) * 0.5f).coerceIn(1.dp, 420.dp)
                val boardLimit = (maxHeight - sizing.verticalPadding * 2).coerceAtLeast(1.dp)
                Row(Modifier.fillMaxSize().then(padding), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Box(Modifier.widthIn(max = boardLimit)) { board() }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.width(pane).verticalScroll(rememberScrollState())) { header(); controls() }
                }
            } else {
                Column(padding.widthIn(max = sizing.maxContentWidth).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    header()
                    board()
                    controls()
                }
            }
        }
    }
}
