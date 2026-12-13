package com.paper.sudoku.presentation.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.presentation.components.HandDrawnDivider
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.util.rememberFeedbackController
import com.paper.sudoku.presentation.theme.PaperTypography

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel,
    onBackToGame: (() -> Unit)? = null,
    navController: NavController
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isResetting by viewModel.isResetting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    val snackbarHostState = remember { SnackbarHostState() }
    var showResetDialog by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        val text = message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(text)
        viewModel.clearMessage()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .paperTexture(colors)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, top = 18.dp, end = 24.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (onBackToGame != null) {
                item {
                    // Secondary back-navigation action: reuses the shared quiet
                    // button so it matches the app's other back buttons
                    // (height, corners, typography, and pressed treatment).
                    QuietActionButton(
                        text = "← Back to puzzle",
                        onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            onBackToGame()
                        }
                    )
                }
            }
            item {
                Column {
                    Text(
                        text = "Make it yours.",
                        style = PaperTypography.headlineLarge,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Small choices for a comfortable solve.",
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary
                    )
                }
            }

            item {
                SettingsGroup(title = "Play") {
                    ToggleRow(
                        title = "Sound effects",
                        description = "A soft click with each number.",
                        checked = settings.soundEnabled,
                        onCheckedChange = { value ->
                            feedback.tap(value, settings.hapticsEnabled)
                            viewModel.setSound(value)
                        }
                    )
                    HandDrawnDivider()
                    ToggleRow(
                        title = "Haptic feedback",
                        description = "A gentle tap you can feel.",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = { value ->
                            feedback.tap(settings.soundEnabled, value)
                            viewModel.setHaptics(value)
                        }
                    )
                    HandDrawnDivider()
                    ToggleRow(
                        title = "Highlight matching numbers",
                        description = "Show every copy of the selected number.",
                        checked = settings.highlightMatchingNumbers,
                        onCheckedChange = { value ->
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            viewModel.setHighlightMatching(value)
                        }
                    )
                    HandDrawnDivider()
                    ToggleRow(
                        title = "Highlight mistakes",
                        description = "Wash incorrect numbers in soft red.",
                        checked = settings.highlightMistakes,
                        onCheckedChange = { value ->
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            viewModel.setHighlightMistakes(value)
                        }
                    )
                    HandDrawnDivider()
                    ToggleRow(
                        title = "Immediate conflict warnings",
                        description = "Mark repeated numbers in a row, column, or box.",
                        checked = settings.immediateConflictWarnings,
                        onCheckedChange = { value ->
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            viewModel.setConflictWarnings(value)
                        }
                    )
                    HandDrawnDivider()
                    ToggleRow(
                        title = "Auto-remove conflicting notes",
                        description = "Clear a candidate from its row, column, and box when a number is written.",
                        checked = settings.autoRemoveConflictingNotes,
                        onCheckedChange = { value ->
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            viewModel.setAutoRemoveNotes(value)
                        }
                    )
                }
            }

            item {
                SettingsGroup(title = "Mistakes allowed") {
                    Text(
                        text = "The game gently ends when this many wrong numbers are written.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LimitChoice(
                            label = "3",
                            selected = settings.mistakeLimit == 3,
                            onClick = {
                                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                viewModel.setMistakeLimit(3)
                            }
                        )
                        LimitChoice(
                            label = "5",
                            selected = settings.mistakeLimit == 5,
                            onClick = {
                                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                viewModel.setMistakeLimit(5)
                            }
                        )
                        LimitChoice(
                            label = "No limit",
                            selected = settings.mistakeLimit == 0,
                            onClick = {
                                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                viewModel.setMistakeLimit(0)
                            }
                        )
                    }
                }
            }

            item {
                SettingsGroup(title = "Appearance") {
                    Text(
                        text = "The paper theme restores a warm, off-white page.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeChoice(
                            label = "Light",
                            selected = settings.themeMode == ThemeMode.LIGHT,
                            onClick = {
                                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                viewModel.setThemeMode(ThemeMode.LIGHT)
                            }
                        )
                    }
                }
            }

            item {
                SettingsGroup(title = "Your data") {
                    ActionRow(
                        icon = Icons.Outlined.DeleteOutline,
                        title = "Reset statistics",
                        description = "Clear completed games, best times, streaks, and level progress.",
                        tint = colors.error,
                        onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            showResetDialog = true
                        }
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = colors.inkFaint,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = "Everything stays on this device.",
                            style = PaperTypography.bodySmall,
                            color = colors.inkFaint
                        )
                    }
                }
            }

            item {
                SettingsGroup(title = "About") {
                    ActionRow(
                        icon = Icons.Outlined.MenuBook,
                        title = "How to Play",
                        subtitle = "Learn the rules, controls and scoring system.",
                        onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            navController.navigate(Routes.HOW_TO_PLAY)
                        }
                    )
                    HandDrawnDivider()
                    ActionRow(
                        icon = Icons.Outlined.Shield,
                        title = "Privacy policy",
                        description = "How this quiet, offline app treats your data.",
                        onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            showPrivacy = true
                        }
                    )
                    HandDrawnDivider()
                    ActionRow(
                        icon = Icons.Outlined.Info,
                        title = "About Paper Sudoku",
                        description = "Version 1.0.0",
                        onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            showAbout = true
                        }
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Made for the joy of a pencil,\na quiet room, and one more page.",
                        fontFamily = HandwrittenFamily,
                        fontSize = 19.sp,
                        lineHeight = 24.sp,
                        color = colors.inkFaint,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "PAPER SUDOKU",
                        style = PaperTypography.labelSmall,
                        color = colors.inkFaint
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        )
    }

    if (showResetDialog) {
        ConfirmDialog(
            title = "Reset statistics?",
            message = "This clears completed games, best times, streaks, and level progress. Unfinished games will stay exactly where they are.",
            confirmLabel = if (isResetting) "Resetting…" else "Reset",
            confirmColor = colors.error,
            onConfirm = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                showResetDialog = false
                viewModel.resetStatistics()
            },
            onDismiss = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                showResetDialog = false
            }
        )
    }

    if (showPrivacy) {
        InfoDialog(
            title = "Privacy policy",
            lines = listOf(
                "Paper Sudoku is designed to work entirely offline.",
                "No account is required. No personal information is collected, sold, or shared.",
                "Your puzzles, progress, streaks, and settings are stored only in the app's local database and preferences on this device.",
                "This release contains no advertising SDK and makes no network requests.",
                "If you clear the app's data or uninstall it, the saved games and statistics are removed with it."
            ),
            onDismiss = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                showPrivacy = false
            }
        )
    }

    if (showAbout) {
        InfoDialog(
            title = "About Paper Sudoku",
            lines = listOf(
                "Version 1.0.0",
                "A small, offline Sudoku notebook built with Kotlin and Jetpack Compose.",
                "Every puzzle is generated on device, verified to have exactly one solution, and classified by the logic it asks of you.",
                "Typography: Patrick Hand and Manrope, both licensed under the SIL Open Font License.",
                "Set the pencil down whenever you like. Your page will be waiting."
            ),
            onDismiss = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                showAbout = false
            }
        )
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable () -> Unit
) {
    Column {
        SectionLabel(title, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
        ) {
            Column { content() }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = PaperTypography.titleSmall,
                color = colors.ink
            )
            Text(
                text = description,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFFFFFDF8),
                checkedTrackColor = colors.accent,
                checkedBorderColor = colors.accent,
                uncheckedThumbColor = colors.paperElevated,
                uncheckedTrackColor = colors.paperSecondary,
                uncheckedBorderColor = colors.lineThick
            )
        )
    }
}

@Composable
private fun LimitChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent else colors.paperSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            style = PaperTypography.labelMedium,
            color = if (selected) Color(0xFFFFFDF8) else colors.inkSecondary
        )
    }
}

@Composable
private fun ThemeChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) colors.accent else colors.paperSecondary)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp)
    ) {
        Text(
            text = label,
            style = PaperTypography.labelMedium,
            color = if (selected) Color(0xFFFFFDF8) else colors.inkSecondary
        )
    }
}

@Composable
private fun ActionRow(
    icon: ImageVector,
    title: String,
    description: String = "",
    onClick: () -> Unit,
    tint: Color = LocalSudokuColors.current.inkSecondary,
    subtitle: String? = null
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = PaperTypography.titleSmall,
                color = if (tint == colors.error) colors.error else colors.ink
            )
            Text(
                text = description,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
            subtitle?.let {
                Text(
                    text = it,
                    style = PaperTypography.labelSmall.copy(
                        letterSpacing = 0.4.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = colors.accent
                )
            }
        }
        Icon(
            Icons.Outlined.ArrowForward,
            contentDescription = null,
            tint = colors.inkFaint,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    confirmColor: Color,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        val colors = LocalSudokuColors.current
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column {
                Text(
                    text = title,
                    style = PaperTypography.titleLarge,
                    color = colors.ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = message,
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    QuietActionButton(text = "Keep", onClick = onDismiss)
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(confirmColor)
                            .clickable(onClick = onConfirm)
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = confirmLabel,
                            style = PaperTypography.labelLarge,
                            color = Color(0xFFFFFDF8)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InfoDialog(
    title: String,
    lines: List<String>,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        val colors = LocalSudokuColors.current
        PaperCard(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = title,
                    style = PaperTypography.titleLarge,
                    color = colors.ink
                )
                Spacer(Modifier.height(10.dp))
                lines.forEachIndexed { index, line ->
                    Text(
                        text = line,
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary
                    )
                    if (index != lines.lastIndex) Spacer(Modifier.height(10.dp))
                }
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
