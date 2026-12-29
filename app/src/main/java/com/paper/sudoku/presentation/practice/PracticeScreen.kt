package com.paper.sudoku.presentation.practice

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.game.GameUiState
import com.paper.sudoku.presentation.game.NumberPad
import com.paper.sudoku.presentation.game.ToolButton
import com.paper.sudoku.presentation.game.gameplaySizing
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.util.rememberFeedbackController

@Composable
internal fun PracticeScreen(
    settings: AppSettings,
    onExit: () -> Unit,
    opening: Boolean,
    failed: Boolean,
    onEasy: () -> Unit,
    modifier: Modifier = Modifier,
    onMilestone: (String) -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    fun tap() = feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
    var index by rememberSaveable { mutableIntStateOf(0) }
    var step by rememberSaveable { mutableIntStateOf(0) }
    var retry by remember(index, step) { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    fun go(to: Int) {
        tap()
        step = 0
        index = to
    }
    LaunchedEffect(index) { scroll.scrollTo(0) }
    BoxWithConstraints(modifier.fillMaxSize().paperTexture(colors), contentAlignment = Alignment.TopCenter) {
        val sizing = gameplaySizing(maxWidth, maxHeight)
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("How to Play", Modifier.weight(1f), style = PaperTypography.titleLarge, color = colors.ink)
                QuietActionButton("Exit", { tap(); onExit() })
            }
            if (index == lessons.size) {
                Text("You solved it!", style = PaperTypography.headlineLarge, color = colors.correct)
                Text("Practice used no hints or Fast Pencils. If you have an unfinished Easy board, you’ll resume it.",
                    style = PaperTypography.bodyLarge, color = colors.ink)
                if (failed) Text("Couldn’t load your progress. Please try again.", color = colors.error)
                PrimaryActionButton("Start an Easy Game",
                    { tap(); onEasy() }, Modifier.fillMaxWidth(), enabled = !opening)
                QuietActionButton("Replay tutorial", { go(0) }, enabled = !opening)
                QuietActionButton("Back to Home", { tap(); onExit() })
                return@Column
            }
            val practice = remember(index, step) { Practice(index, step) }
            val complete = practice.current == null
            fun attempt(next: Practice, message: String) {
                if (complete) return
                if (next == practice) {
                    retry = message
                    feedback.soft(settings.soundEnabled, settings.hapticsEnabled)
                } else {
                    step = next.step
                    next.milestone()?.let(onMilestone)
                    if (next.current == null) feedback.success(settings.soundEnabled, settings.hapticsEnabled)
                    else tap()
                }
            }
            Text("Lesson ${index + 1} of ${lessons.size}", style = PaperTypography.labelLarge, color = colors.accent)
            LinearProgressIndicator(progress = (index + 1f) / lessons.size, modifier = Modifier.fillMaxWidth(),
                color = colors.accent, trackColor = colors.border)
            Text(practice.lesson.title, style = PaperTypography.headlineLarge, color = colors.ink)
            Text(
                listOfNotNull(retry, practice.current?.prompt ?: practice.lesson.success).joinToString(" "),
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                style = PaperTypography.bodyLarge, color = if (complete) colors.correct else colors.ink
            )
            SudokuBoard(
                cells = practice.cells, selectedIndex = practice.selected, highlightedNumber = 0,
                highlightMatchingNumbers = false, highlightMistakes = true, showConflictWarnings = false,
                errorIndices = if (practice.mistake) setOf(0) else emptySet(), conflictIndices = emptySet(),
                hintFocusIndices = practice.lesson.focus.toSet(),
                onCellClick = {
                    attempt(practice.advance(Task.Select(it)),
                        if (practice.task is Task.Select) "That’s a fixed clue." else "Use the controls below.")
                }
            )
            if (practice.tools.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                    for (tool in practice.tools) {
                        val (icon, label) = when (tool) {
                            Tool.NOTES -> Icons.Outlined.Edit to "Notes"
                            Tool.FAST -> Icons.Outlined.AutoFixHigh to "Fast Pencil"
                            Tool.ERASE -> Icons.Outlined.Backspace to "Erase"
                            Tool.UNDO -> Icons.Outlined.Undo to "Undo"
                            Tool.HINT -> Icons.Outlined.Lightbulb to "Hint"
                        }
                        ToolButton(icon, label, enabled = practice.task == Task.Use(tool),
                            onClick = { attempt(practice.advance(Task.Use(tool)), "Try again.") },
                            modifier = Modifier.width(100.dp), active = tool == Tool.NOTES && practice.used(tool),
                            tint = when (tool) {
                                Tool.HINT -> colors.hint
                                Tool.ERASE -> colors.error
                                else -> colors.correct
                            },
                            badge = if (tool == Tool.HINT) practice.hints.toString() else null,
                            badgeDescription = "Practice hints remaining: ${practice.hints}")
                    }
                }
            }
            if (practice.task is Task.Place || practice.task is Task.Mark || practice.task is Task.TryRepeat) {
                NumberPad(
                    GameUiState(isLoading = false, cells = practice.cells, selectedIndex = practice.selected),
                    { attempt(practice.number(it), practice.explain(it)) }, sizing
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                QuietActionButton("Previous", { go(index - 1) }, Modifier.weight(1f), enabled = index > 0)
                PrimaryActionButton(if (index == lessons.lastIndex) "Finish" else "Continue",
                    {
                        practice.milestone(finish = true)?.let(onMilestone)
                        go(index + 1)
                    }, Modifier.weight(1f), enabled = complete)
            }
        }
    }
}
