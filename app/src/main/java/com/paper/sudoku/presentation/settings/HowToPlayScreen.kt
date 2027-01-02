package com.paper.sudoku.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Help
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Score
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.components.DifficultyMark
import com.paper.sudoku.presentation.components.HandDrawnDivider
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.util.rememberFeedbackController

@Composable
fun HowToPlayScreen(
    settings: com.paper.sudoku.domain.model.AppSettings,
    modifier: Modifier = Modifier,
    onBack: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()

    val innerPadding = PaddingValues(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 32.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .paperTexture(colors)
    ) {
        HowToPlayContent(
            modifier = Modifier.padding(innerPadding),
            onBack = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                onBack()
            }
        )
    }
}

@Composable
private fun HowToPlayContent(
    modifier: Modifier = Modifier,
    onBack: () -> Unit
) {
    val colors = LocalSudokuColors.current

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 0.dp, top = 0.dp, end = 0.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            // Back button + Title
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.paperSecondary)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ArrowBack,
                        contentDescription = "Back",
                        tint = colors.ink,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "How to Play",
                        style = PaperTypography.headlineLarge,
                        color = colors.ink
                    )
                    Text(
                        text = "Rules, controls, scoring & tips",
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary
                    )
                }
            }
        }

        item {
            // Table of Contents
            PaperCard(modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SectionLabel("Contents")
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        TableOfContentsItem("1", "Welcome to Sudoku")
                        TableOfContentsItem("2", "Three Golden Rules")
                        TableOfContentsItem("3", "Understanding the Board")
                        TableOfContentsItem("4", "Gameplay Controls")
                        TableOfContentsItem("5", "Difficulty Levels")
                        TableOfContentsItem("6", "Scoring System")
                        TableOfContentsItem("7", "Completing a Board")
                        TableOfContentsItem("8", "Daily Sudoku")
                        TableOfContentsItem("9", "Saving & Continuing")
                        TableOfContentsItem("10", "Beginner Tips")
                    }
                }
            }
        }

        // Section 1: Welcome to Sudoku
        item {
            SectionWithCards(
                title = "Welcome to Sudoku",
                icon = Icons.Outlined.GridOn,
                iconColor = colors.accent
            ) {
                SectionBody {
                    Paragraph(
                        "Sudoku is a logic puzzle played on a 9×9 grid. The grid is divided into nine 3×3 boxes (also called subgrids or regions)."
                    )
                    Paragraph(
                        "Objective: Fill every cell so that each row, each column, and each 3×3 box contains the digits 1 through 9 exactly once."
                    )
                    Paragraph(
                        "Some cells start with given numbers (clues). These are fixed and cannot be changed. Your task is to deduce the remaining numbers using logic alone — no guessing required."
                    )
                    Spacer(Modifier.height(12.dp))
                    MiniSudokuIllustration()
                }
            }
        }

        // Section 2: Three Golden Rules
        item {
            SectionWithCards(
                title = "Three Golden Rules",
                icon = Icons.Outlined.Check,
                iconColor = colors.sageAccent
            ) {
                SectionBody {
                    RuleItem("1", "Every row contains 1–9 exactly once.")
                    RuleItem("2", "Every column contains 1–9 exactly once.")
                    RuleItem("3", "Every 3×3 box contains 1–9 exactly once.")
                    Paragraph(
                        "These three constraints are the only rules. A valid puzzle has exactly one solution reachable through logical deduction."
                    )
                }
            }
        }

        // Section 3: Understanding the Board
        item {
            SectionWithCards(
                title = "Understanding the Board",
                icon = Icons.Outlined.Help,
                iconColor = colors.hint
            ) {
                SectionBody {
                    Paragraph("Cell states and colors you will see:")
                    Spacer(Modifier.height(8.dp))
                    CellStateRow(
                        color = colors.fixedClue,
                        label = "Given clue",
                        description = "Fixed starting numbers (dark navy). Cannot be edited."
                    )
                    CellStateRow(
                        color = colors.userNumber,
                        label = "Your entry",
                        description = "Numbers you have written (blue). Tap to select."
                    )
                    CellStateRow(
                        color = colors.hint,
                        label = "Hint fill",
                        description = "Numbers filled by the hint button (gold). Locked in place."
                    )
                    CellStateRow(
                        color = colors.error,
                        label = "Mistake",
                        description = "Incorrect entries highlighted in soft red when enabled."
                    )
                    CellStateRow(
                        color = colors.pencil,
                        label = "Pencil notes",
                        description = "Small candidate numbers (muted blue-gray). Toggle with the pencil button."
                    )
                    CellStateRow(
                        color = colors.matchingNumberCell,
                        label = "Matching highlight",
                        description = "Sage-green wash on all cells sharing the selected number."
                    )
                    CellStateRow(
                        color = colors.relatedCell,
                        label = "Related cells",
                        description = "Pale wash on the selected cell's row, column, and box."
                    )
                    CellStateRow(
                        color = colors.pinkAccentSoft,
                        label = "Selected cell",
                        description = "Pink outline and soft fill on the active cell."
                    )
                    CellStateRow(
                        color = colors.completionHighlight,
                        label = "Completion wave",
                        description = "Sage-green wave animation when a row, column, box, or puzzle finishes."
                    )
                }
            }
        }

        // Section 4: Gameplay Controls
        item {
            SectionWithCards(
                title = "Gameplay Controls",
                icon = Icons.Outlined.Edit,
                iconColor = colors.pinkAccent
            ) {
                SectionBody {
                    ControlItem(
                        icon = Icons.Outlined.GridOn,
                        title = "Number Pad (1–9)",
                        description = "Tap a cell, then tap a digit to write it. Tap the same digit again to erase."
                    )
                    ControlItem(
                        icon = Icons.Outlined.Edit,
                        title = "Pencil / Notes Mode",
                        description = "Toggle the pencil button to add or remove small candidate numbers in empty cells. Notes do not score points and are auto-removed from peers when you write a number (if enabled in Settings)."
                    )
                    ControlItem(
                        icon = Icons.Outlined.Remove,
                        title = "Erase",
                        description = "Clears the selected cell's value or notes. Locked cells (correct entries, given clues, hints) cannot be erased."
                    )
                    ControlItem(
                        icon = Icons.Outlined.Refresh,
                        title = "Undo",
                        description = "Reverts your last action (value placement, note change, or erase). Undo cannot unlock a cell you have already locked in with a correct entry. Keyboard shortcut: Ctrl+Z on desktop."
                    )
                    ControlItem(
                        icon = Icons.Outlined.Lightbulb,
                        title = "Hint",
                        description = "Opens a step-by-step hint. It names the technique, highlights the relevant cells, and explains the logic before revealing anything. A placement hint places the correct number when you confirm. An elimination hint rules out candidates for the hint's own working state; it never changes your board or pencil notes. Hint-filled cells are gold, locked, and never award entry points. Row, column and 3×3 box completion bonuses are still awarded unless the completed unit depends on a hint-filled cell. The puzzle completion bonus is always awarded."
                    )
                    ControlItem(
                        icon = Icons.Outlined.Close,
                        title = "Mistakes & Game Over",
                        description = "Each wrong entry increments the mistake counter (top-right). The limit is configurable in Settings: 3, 5, or No limit. Reaching the limit ends the game. Mistakes are tracked per session and shown on the completion screen."
                    )
                }
            }
        }

        // Section 5: Difficulty Levels
        item {
            SectionWithCards(
                title = "Difficulty Levels",
                icon = Icons.Outlined.Settings,
                iconColor = colors.accent
            ) {
                SectionBody {
                    Paragraph(
                        "Paper Sudoku offers four difficulties, classified by the logical techniques required to solve them — not by clue count."
                    )
                    Spacer(Modifier.height(8.dp))
                    DifficultyRow(
                        difficulty = Difficulty.EASY,
                        description = "A gentle start. Singles and basic elimination.",
                        chapterInfo = "Boards 1–10: Chapter 1, 11–20: Chapter 2, etc."
                    )
                    DifficultyRow(
                        difficulty = Difficulty.MEDIUM,
                        description = "A little more thinking. Pairs, triples, pointing.",
                        chapterInfo = "Boards 1–10: Chapter 1, 11–20: Chapter 2, etc."
                    )
                    DifficultyRow(
                        difficulty = Difficulty.HARD,
                        description = "Put your logic to work. Advanced patterns (X-Wing, Y-Wing, etc.).",
                        chapterInfo = "Boards 1–10: Chapter 1, 11–20: Chapter 2, etc."
                    )
                    DifficultyRow(
                        difficulty = Difficulty.DIABOLICAL,
                        description = "Only for the determined. Complex chains and forcing nets.",
                        chapterInfo = "Boards 1–10: Chapter 1, 11–20: Chapter 2, etc."
                    )
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "Normal puzzles are organised as \"Easy Board 1, Easy Board 2…\" up to Diabolical. Each difficulty tracks its own level progress independently. Completing a board unlocks the next level in that difficulty. Your progress is shown on the Home screen and in Statistics. Daily Sudoku uses its own rotation (Easy/Medium/Hard) and does not affect level progress."
                    )
                }
            }
        }

        // Section 6: Scoring System
        item {
            SectionWithCards(
                title = "Scoring System",
                icon = Icons.Outlined.Score,
                iconColor = colors.sageAccent
            ) {
                SectionBody {
                    Paragraph("Points are earned as you play. Only correct manual entries and structural completions count.")
                    Spacer(Modifier.height(12.dp))
                    ScoreRow("+10", "Correct manual entry", "First time you write the right number in a cell. Re-entering after erase gives no extra points.")
                    ScoreRow("+50", "Row completed", "Awarded once per row when you finish it. Excluded if the row's completion depends on a hint-filled cell.")
                    ScoreRow("+50", "Column completed", "Awarded once per column. Excluded if the column's completion depends on a hint-filled cell.")
                    ScoreRow("+50", "Box (3×3) completed", "Awarded once per 3×3 subgrid. Excluded if the box's completion depends on a hint-filled cell.")
                    ScoreRow("+200", "Puzzle completed", "Awarded when the entire board is solved. Always granted, even if hints were used.")
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "No points for: incorrect entries, pencil notes, hint-filled cells, erasing, or undoing. The locked-cell system prevents duplicate farming: once a cell earns its +10, undoing and re-entering cannot score again."
                    )
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "At board completion, the eligible base total is multiplied by the difficulty multiplier:"
                    )
                    Spacer(Modifier.height(8.dp))
                    MultiplierRow("Easy", "×1.0")
                    MultiplierRow("Medium", "×1.25")
                    MultiplierRow("Hard", "×1.5")
                    MultiplierRow("Diabolical", "×2.0")
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "Example: A Medium board with 100 eligible base points → 100 × 1.25 = 125 final score. The completion screen shows the base score, multiplier, and final score."
                    )
                }
            }
        }

        // Section 7: Completing a Board
        item {
            SectionWithCards(
                title = "Completing a Board",
                icon = Icons.Outlined.Check,
                iconColor = colors.sageAccent
            ) {
                SectionBody {
                    Paragraph(
                        "When the last cell is filled correctly, the completion overlay appears with:"
                    )
                    Spacer(Modifier.height(8.dp))
                    BulletItem("Final score (base × difficulty multiplier)")
                    BulletItem("Score breakdown: manual entries, row/column/box bonuses, puzzle bonus")
                    BulletItem("Time taken")
                    BulletItem("Mistakes made")
                    BulletItem("Hints used")
                    BulletItem("Personal-best time for this difficulty (if beaten)")
                    BulletItem("Next level unlocked in this difficulty (for normal puzzles)")
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "The result is saved to Statistics: total score, completions by difficulty, best times, streaks (Daily only), and level progress. Daily Sudoku completions also advance the daily streak. No achievements or badges are invented — only the statistics shown in the Statistics screen."
                    )
                }
            }
        }

        // Section 8: Daily Sudoku
        item {
            SectionWithCards(
                title = "Daily Sudoku",
                icon = Icons.Outlined.Timer,
                iconColor = colors.hint
            ) {
                SectionBody {
                    Paragraph(
                        "One new puzzle every calendar day, drawn from a fixed rotation of Easy, Medium, and Hard (Diabolical is not used for dailies)."
                    )
                    Spacer(Modifier.height(8.dp))
                    BulletItem("Same puzzle for everyone on a given date.")
                    BulletItem("Progress is saved automatically — you can leave and resume later.")
                    BulletItem("Completing a Daily awards score, updates your daily streak, and appears in Statistics under \"Daily Sudoku\".")
                    BulletItem("Daily puzzles do not affect normal level progress (Easy Board 1, 2…).")
                    BulletItem("You can replay past dailies from the Home screen (they appear in the continue section).")
                    BulletItem("No special scoring rules — the same +10 / +50 / +200 system applies with the day's difficulty multiplier.")
                }
            }
        }

        // Section 9: Saving & Continuing
        item {
            SectionWithCards(
                title = "Saving & Continuing",
                icon = Icons.Outlined.Refresh,
                iconColor = colors.accent
            ) {
                SectionBody {
                    Paragraph(
                        "Your game is saved automatically at several moments:"
                    )
                    Spacer(Modifier.height(8.dp))
                    BulletItem("After every move (with a brief debounce).")
                    BulletItem("When you pause, background the app, or exit from the game screen.")
                    BulletItem("Every 10 seconds during active play.")
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "When you reopen the app, unfinished games appear on the Home screen under \"Continue\". Tap to resume exactly where you left off — board, notes, timer, mistakes, and hints are all restored."
                    )
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "If a saved session cannot be restored (rare data corruption), the app preserves the damaged data safely, shows a one-time notice, and lets you start a fresh board. No data is silently deleted."
                    )
                    Spacer(Modifier.height(12.dp))
                    Paragraph(
                        "After three consecutive save failures, a dismissible warning banner appears. It clears automatically once a save succeeds. This is a visibility aid only — your play is never interrupted."
                    )
                }
            }
        }

        // Section 10: Beginner Tips
        item {
            SectionWithCards(
                title = "Beginner Tips",
                icon = Icons.Outlined.Lightbulb,
                iconColor = colors.hint
            ) {
                SectionBody {
                    Paragraph("A few habits that make solving smoother:")
                    Spacer(Modifier.height(8.dp))
                    TipItem("1", "Scan for singles: Look for rows, columns, or boxes where only one cell can take a certain number.")
                    TipItem("2", "Use pencil notes: Mark candidates in empty cells, then eliminate them as numbers are placed.")
                    TipItem("3", "Enable \"Highlight matching numbers\" in Settings — it lights up every copy of the selected digit.")
                    TipItem("4", "Enable \"Auto-remove conflicting notes\" — when you write a number, that candidate disappears from its row, column, and box automatically.")
                    TipItem("5", "Don't guess. Every puzzle has a unique logical solution. If stuck, try the hint button — it teaches the next logical step.")
                    TipItem("6", "Start with Easy boards to learn the patterns. Medium introduces pairs and pointing; Hard adds X-Wing and chains; Diabolical demands advanced nets.")
                    TipItem("7", "The mistake limit is a safety net, not a challenge. Set it to \"No limit\" in Settings if you prefer a relaxed solve.")
                    TipItem("8", "Your progress is always saved. Close the app anytime — your page will be waiting.")
                }
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Enjoy the quiet logic.\nOne page at a time.",
                    fontFamily = HandwrittenFamily,
                    fontSize = opticalSp(19f, OpticalTier.Body),
                    lineHeight = opticalSp(24f, OpticalTier.Body),
                    color = colors.inkFaint,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "PAPER SUDOKU",
                    style = PaperTypography.labelSmall,
                    color = colors.inkFaint
                )
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Reusable composables for the How to Play content
// ─────────────────────────────────────────────────────────────────────────────

@Composable
private fun SectionWithCards(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconColor: Color,
    content: @Composable () -> Unit
) {
    val colors = LocalSudokuColors.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(title, modifier = Modifier.padding(start = 4.dp))
        PaperCard(modifier = Modifier.fillMaxWidth()) {
            Column {
                content()
            }
        }
    }
}

@Composable
private fun SectionBody(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        content()
    }
}

@Composable
private fun Paragraph(text: String) {
    val colors = LocalSudokuColors.current
    Text(
        text = text,
        style = PaperTypography.bodyMedium,
        color = colors.inkSecondary,
        lineHeight = opticalSp(22f, OpticalTier.Body)
    )
}

@Composable
private fun BulletItem(text: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "•",
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(16f, OpticalTier.Body),
            lineHeight = opticalSp(22f, OpticalTier.Body),
            color = colors.accent
        )
        Text(
            text = text,
            style = PaperTypography.bodyMedium,
            color = colors.inkSecondary,
            lineHeight = opticalSp(22f, OpticalTier.Body),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TipItem(number: String, text: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = "$number.",
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(16f, OpticalTier.Body),
            lineHeight = opticalSp(22f, OpticalTier.Body),
            fontWeight = FontWeight.SemiBold,
            color = colors.accent
        )
        Text(
            text = text,
            style = PaperTypography.bodyMedium,
            color = colors.inkSecondary,
            lineHeight = opticalSp(22f, OpticalTier.Body),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun RuleItem(number: String, text: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(colors.sageAccent, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(14f, OpticalTier.Label),
                fontWeight = FontWeight.Bold,
                color = colors.paperElevated
            )
        }
        Text(
            text = text,
            style = PaperTypography.bodyMedium,
            color = colors.ink,
            lineHeight = opticalSp(22f, OpticalTier.Body),
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ControlItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String
) {
    val colors = LocalSudokuColors.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.pinkAccent,
                modifier = Modifier.size(22.dp).padding(top = 2.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = PaperTypography.titleSmall,
                    color = colors.ink
                )
                Text(
                    text = description,
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary,
                    lineHeight = opticalSp(20f, OpticalTier.Body)
                )
            }
        }
        if (title != "Mistakes & Game Over") HandDrawnDivider()
    }
}

@Composable
private fun ScoreRow(points: String, title: String, description: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = points,
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(18f, OpticalTier.Body),
            fontWeight = FontWeight.SemiBold,
            color = colors.sageAccent,
            modifier = Modifier.width(50.dp).padding(top = 2.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = PaperTypography.titleSmall,
                color = colors.ink
            )
            Text(
                text = description,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary,
                lineHeight = opticalSp(18f, OpticalTier.Body)
            )
        }
    }
}

@Composable
private fun MultiplierRow(difficulty: String, multiplier: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = difficulty,
            style = PaperTypography.bodyMedium,
            color = colors.ink,
            modifier = Modifier.width(80.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = multiplier,
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(18f, OpticalTier.Body),
            fontWeight = FontWeight.SemiBold,
            color = colors.accent
        )
    }
}

@Composable
private fun DifficultyRow(
    difficulty: Difficulty,
    description: String,
    chapterInfo: String
) {
    val colors = LocalSudokuColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DifficultyMark(difficulty, size = 36.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = difficulty.displayName,
                    style = PaperTypography.titleMedium,
                    color = colors.ink
                )
                Text(
                    text = description,
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
            }
        }
        Text(
            text = chapterInfo,
            style = PaperTypography.bodySmall,
            color = colors.inkFaint,
            modifier = Modifier.padding(start = 56.dp)
        )
        if (difficulty != Difficulty.DIABOLICAL) HandDrawnDivider()
    }
}

@Composable
private fun CellStateRow(
    color: Color,
    label: String,
    description: String
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(color, RoundedCornerShape(6.dp))
                .border(1.dp, colors.border, RoundedCornerShape(6.dp))
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = PaperTypography.bodyMedium,
                color = colors.ink
            )
            Text(
                text = description,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
        }
    }
}

@Composable
private fun TableOfContentsItem(number: String, title: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = number,
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(16f, OpticalTier.Body),
            fontWeight = FontWeight.Bold,
            color = colors.accent,
            modifier = Modifier.width(24.dp)
        )
        Text(
            text = title,
            style = PaperTypography.bodyMedium,
            color = colors.inkSecondary
        )
    }
}

@Composable
private fun MiniSudokuIllustration() {
    val colors = LocalSudokuColors.current
    val miniGrid = listOf(
        "5 3 0 0 7 0 0 0 0",
        "6 0 0 1 9 5 0 0 0",
        "0 9 8 0 0 0 0 6 0",
        "8 0 0 0 6 0 0 0 3",
        "4 0 0 8 0 3 0 0 1",
        "7 0 0 0 2 0 0 0 6",
        "0 6 0 0 0 0 2 8 0",
        "0 0 0 4 1 9 0 0 5",
        "0 0 0 0 8 0 0 7 9"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .background(colors.gridBackground, RoundedCornerShape(12.dp))
            .border(2.dp, colors.outerLine.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            for (rowIndex in 0 until 9) {
                val isThickRow = rowIndex % 3 == 0 && rowIndex != 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(top = if (isThickRow) 4.dp else 0.dp)
                ) {
                    val line = miniGrid[rowIndex].split(" ")
                    for (colIndex in 0 until 9) {
                        val isThickCol = colIndex % 3 == 0 && colIndex != 0
                        val char = line[colIndex]
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .padding(
                                    start = if (isThickCol) 4.dp else 0.dp,
                                    end = if (colIndex == 8) 0.dp else 0.dp
                                )
                                .background(
                                    if (char != "0") colors.paperSecondary else Color.Transparent,
                                    RoundedCornerShape(4.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (char != "0") {
                                Text(
                                    text = char,
                                    fontFamily = HandwrittenFamily,
                                    fontSize = opticalSp(16f, OpticalTier.Body),
                                    fontWeight = FontWeight.Medium,
                                    color = colors.fixedClue
                                )
                            }
                        }
                    }
                }
            }
        }
        // Draw thick grid lines
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val cell = size.width / 9f
            val thick = 2.dp.toPx().coerceAtLeast(1.5f)
            val thin = 0.6.dp.toPx().coerceAtLeast(0.5f)
            val outer = 2.5.dp.toPx().coerceAtLeast(2.0f)

            for (i in 0..9) {
                val isThick = i % 3 == 0
                val isOuter = i == 0 || i == 9
                val stroke = when {
                    isOuter -> outer
                    isThick -> thick
                    else -> thin
                }
                val color = when {
                    isOuter -> colors.outerLine
                    isThick -> colors.lineThick
                    else -> colors.lineThin.copy(alpha = 0.7f)
                }
                val pos = i * cell
                drawLine(
                    color = color,
                    start = Offset(pos, 0f),
                    end = Offset(pos, size.height),
                    strokeWidth = stroke
                )
                drawLine(
                    color = color,
                    start = Offset(0f, pos),
                    end = Offset(size.width, pos),
                    strokeWidth = stroke
                )
            }
        }
    }
}