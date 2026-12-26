package com.paper.sudoku.presentation.settings

import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.SmallActionShape
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.content.Intent
import android.net.Uri
import android.app.TimePickerDialog
import java.text.DateFormat
import java.util.Locale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.paper.sudoku.R
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.retention.ReminderNotificationStatus
import com.paper.sudoku.domain.model.AppFont
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.domain.retention.ReminderFrequency
import com.paper.sudoku.domain.retention.EngagementCategory
import com.paper.sudoku.presentation.components.HandDrawnDivider
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.store.openPaperSudokuListing
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.util.rememberFeedbackController
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.presentation.theme.paperTypography
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel,
    signedIn: Boolean,
    onBackToGame: (() -> Unit)? = null,
    navController: NavController
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val isResetting by viewModel.isResetting.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val colors = LocalSudokuColors.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val feedback = rememberFeedbackController()
    val snackbarHostState = remember { SnackbarHostState() }
    var showResetDialog by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val notificationStatus by viewModel.notificationStatus.collectAsStateWithLifecycle()
    val nextReminderAt by viewModel.nextReminderAt.collectAsStateWithLifecycle()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> viewModel.handleNotificationPermissionResult(granted) }
    val privacyUrl = "https://shadow-studio-labs.netlify.app/privacy/paper-sudoku"

    LaunchedEffect(Unit) {
        viewModel.refreshNotificationStatus()
    }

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
                SettingsGroup(title = "Sudoku reminders") {
                    ToggleRow(
                        title = "Sudoku reminders",
                        description = if (settings.remindersEnabled)
                            "A friendly nudge after a quiet stretch. You can change this anytime."
                        else "Reminders are paused; your puzzles and progress are unchanged.",
                        checked = settings.remindersEnabled,
                        onCheckedChange = { value ->
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            if (!value) {
                                viewModel.setRemindersEnabled(false)
                            } else if (Build.VERSION.SDK_INT >= 33 &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                viewModel.markNotificationPermissionAsked()
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                viewModel.setRemindersEnabled(true)
                            }
                        }
                    )
                    val statusText = when (notificationStatus) {
                        ReminderNotificationStatus.AVAILABLE ->
                            "Notifications are available. Reminders use inactivity, not a fixed daily time."
                        ReminderNotificationStatus.PERMISSION_REQUIRED ->
                            "Android notification permission is required."
                        ReminderNotificationStatus.APP_BLOCKED ->
                            "Notifications are blocked for Paper Sudoku in Android settings."
                        ReminderNotificationStatus.CHANNEL_BLOCKED ->
                            "The Sudoku reminders channel is disabled in Android settings."
                    }
                    Text(statusText, style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    if (settings.remindersEnabled && nextReminderAt != null) {
                        Text(
                            "Estimated eligible time: ${
                                DateFormat.getDateTimeInstance(
                                    DateFormat.MEDIUM,
                                    DateFormat.SHORT
                                ).format(java.util.Date(nextReminderAt!!))
                            }. Android may deliver later.",
                            style = PaperTypography.labelSmall,
                            color = colors.inkFaint
                        )
                    }
                    if (notificationStatus != ReminderNotificationStatus.AVAILABLE) {
                        ActionRow(
                            icon = Icons.Outlined.Settings,
                            title = "Open notification settings",
                            description = "Allow Paper Sudoku reminders in Android settings.",
                            onClick = { viewModel.openNotificationSettings(context) }
                        )
                    }
                    if (settings.remindersEnabled) {
                        HandDrawnDivider()
                        Text("Engagement reminders", style = PaperTypography.bodyMedium, color = colors.ink)
                        ToggleRow(
                            title = "Daily Challenge",
                            description = "A local-time reminder for today's unsolved challenge.",
                            checked = settings.dailyChallengeRemindersEnabled,
                            onCheckedChange = { viewModel.setEngagementCategory("daily", it) }
                        )
                        ActionRow(
                            icon = Icons.Outlined.Settings,
                            title = "Daily reminder time",
                            description = String.format(
                                Locale.getDefault(),
                                "%02d:%02d local time",
                                settings.dailyReminderMinutes / 60,
                                settings.dailyReminderMinutes % 60
                            ),
                            onClick = {
                                val current = settings.dailyReminderMinutes
                                TimePickerDialog(
                                    context,
                                    { _, hour, minute ->
                                        viewModel.setDailyReminderMinutes(hour * 60 + minute)
                                    },
                                    current / 60,
                                    current % 60,
                                    android.text.format.DateFormat.is24HourFormat(context)
                                ).show()
                            }
                        )
                        ToggleRow(
                            title = "Streak protection",
                            description = "Only appears when an existing daily streak can be continued.",
                            checked = settings.streakProtectionEnabled,
                            onCheckedChange = { viewModel.setEngagementCategory("streak", it) }
                        )
                        ToggleRow(
                            title = "Comeback reminders",
                            description = "Friendly nudges after a quiet stretch.",
                            checked = settings.comebackRemindersEnabled,
                            onCheckedChange = { viewModel.setEngagementCategory("comeback", it) }
                        )
                        ToggleRow(
                            title = "Unfinished puzzles",
                            description = "Remind me about a saved puzzle after six quiet hours.",
                            checked = settings.unfinishedPuzzleRemindersEnabled,
                            onCheckedChange = { viewModel.setEngagementCategory("unfinished", it) }
                        )
                        ToggleRow(
                            title = "Saturday Championship",
                            description = "Registration, event and published-result notifications.",
                            checked = settings.championshipNotificationsEnabled,
                            onCheckedChange = { viewModel.setChampionshipNotifications(it) }
                        )
                        ToggleRow(
                            title = "Quiet hours",
                            description = "Defer reminders from 10:00 PM to 8:00 AM.",
                            checked = settings.quietHoursEnabled,
                            onCheckedChange = {
                                viewModel.setQuietHours(it, settings.quietHoursStartMinutes, settings.quietHoursEndMinutes)
                            }
                        )
                        if (settings.quietHoursEnabled) {
                            ActionRow(
                                icon = Icons.Outlined.Settings,
                                title = "Quiet hours start",
                                description = String.format(
                                    Locale.getDefault(),
                                    "%02d:%02d",
                                    settings.quietHoursStartMinutes / 60,
                                    settings.quietHoursStartMinutes % 60
                                ),
                                onClick = {
                                    val current = settings.quietHoursStartMinutes
                                    TimePickerDialog(
                                        context,
                                        { _, hour, minute ->
                                            viewModel.setQuietHours(
                                                true, hour * 60 + minute, settings.quietHoursEndMinutes
                                            )
                                        },
                                        current / 60, current % 60,
                                        android.text.format.DateFormat.is24HourFormat(context)
                                    ).show()
                                }
                            )
                            ActionRow(
                                icon = Icons.Outlined.Settings,
                                title = "Quiet hours end",
                                description = String.format(
                                    Locale.getDefault(),
                                    "%02d:%02d",
                                    settings.quietHoursEndMinutes / 60,
                                    settings.quietHoursEndMinutes % 60
                                ),
                                onClick = {
                                    val current = settings.quietHoursEndMinutes
                                    TimePickerDialog(
                                        context,
                                        { _, hour, minute ->
                                            viewModel.setQuietHours(
                                                true, settings.quietHoursStartMinutes, hour * 60 + minute
                                            )
                                        },
                                        current / 60, current % 60,
                                        android.text.format.DateFormat.is24HourFormat(context)
                                    ).show()
                                }
                            )
                        }
                        HandDrawnDivider()
                        Text("Reminder frequency", style = PaperTypography.bodyMedium, color = colors.ink)
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReminderFrequency.entries.forEach { frequency ->
                                LimitChoice(
                                    modifier = Modifier.weight(1f),
                                    label = frequency.label,
                                    selected = settings.reminderFrequency == frequency,
                                    onClick = {
                                        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                        viewModel.setReminderFrequency(frequency)
                                    }
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Gentle: 24 hours, 72 hours • Balanced: 12 hours, 48 hours, 7 days • Occasional: 72 hours, 7 days",
                            style = PaperTypography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                    if (BuildConfig.DEBUG) {
                        HandDrawnDivider()
                        Text("Developer notification checks", style = PaperTypography.bodyMedium, color = colors.ink)
                        listOf(
                            EngagementCategory.DAILY to "Daily Challenge",
                            EngagementCategory.STREAK to "Streak protection",
                            EngagementCategory.UNFINISHED to "Unfinished puzzle",
                            EngagementCategory.COMEBACK to "Comeback"
                        ).forEach { (category, label) ->
                            ActionRow(
                                icon = Icons.Outlined.Refresh,
                                title = "Preview $label",
                                description = "Post a category-specific appearance preview.",
                                onClick = { viewModel.previewDebugCategory(category) }
                            )
                            ActionRow(
                                icon = Icons.Outlined.Refresh,
                                title = "Background $label test",
                                description = "Run an isolated delayed category preview.",
                                onClick = { viewModel.scheduleDebugCategory(category) }
                            )
                            ActionRow(
                                icon = Icons.Outlined.Refresh,
                                title = "Evaluate $label eligibility",
                                description = "Run the real decision logic without changing reminder history.",
                                onClick = { viewModel.scheduleDebugEligibility(category) }
                            )
                        }
                        ActionRow(
                            icon = Icons.Outlined.Refresh,
                            title = "Send test notification",
                            description = "Posts immediately using the production notification component.",
                            onClick = { viewModel.sendDebugNotification() }
                        )
                        ActionRow(
                            icon = Icons.Outlined.Refresh,
                            title = "Test background reminder",
                            description = "Runs ReminderWorker after 30 seconds without changing reminder state.",
                            onClick = { viewModel.scheduleDebugBackgroundTest() }
                        )
                    }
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
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LimitChoice(
                            modifier = Modifier.weight(1f),
                            label = "3",
                            selected = settings.mistakeLimit == 3,
                            onClick = {
                                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                viewModel.setMistakeLimit(3)
                            }
                        )
                        LimitChoice(
                            modifier = Modifier.weight(1f),
                            label = "5",
                            selected = settings.mistakeLimit == 5,
                            onClick = {
                                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                viewModel.setMistakeLimit(5)
                            }
                        )
                        LimitChoice(
                            modifier = Modifier.weight(1f),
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
                SettingsGroup(title = "Appearance & Typography") {
                    Text("Theme", style = PaperTypography.titleSmall, color = colors.ink)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            ThemeMode.LIGHT to "Light",
                            ThemeMode.DARK to "Dark",
                            ThemeMode.SYSTEM to "System Default"
                        ).forEach { (mode, label) ->
                            LimitChoice(
                                label = label,
                                selected = settings.themeMode == mode,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                    viewModel.setThemeMode(mode)
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Dark uses Midnight Paper. System Default follows your device.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Warm paper, your kind of type. This choice stays on this device across accounts.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                    Spacer(Modifier.height(12.dp))
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppFont.entries.forEach { font ->
                            FontChoice(
                                font = font,
                                selected = settings.fontStyle == font,
                                onClick = {
                                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                    viewModel.setFontStyle(font)
                                }
                            )
                        }
                    }
                }
            }

            if (signedIn) item {
                SettingsGroup(title = "Account") {
                    if (com.paper.sudoku.BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED) {
                        ActionRow(Icons.Outlined.Lock, "Restore Challenge Vault",
                            "Verify a permanent purchase after account deletion.",
                            onClick = { navController.navigate(Routes.RESTORE_VAULT) })
                    }
                    ActionRow(Icons.Outlined.DeleteOutline, "Delete Account",
                        "Permanently remove your Paper Sudoku account and progress.",
                        tint = colors.error, onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            navController.navigate(Routes.DELETE_ACCOUNT)
                        })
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
                            text = "Play offline, or sign in for cloud backup.",
                            style = PaperTypography.bodySmall,
                            color = colors.inkFaint
                        )
                    }
                }
            }

            item {
                SettingsGroup(title = "Support Paper Sudoku") {
                    ActionRow(
                        icon = Icons.Outlined.Star,
                        title = "Rate & Review",
                        description = "Enjoying Paper Sudoku? Share your experience on Google Play.",
                        onClick = {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            if (!openPaperSudokuListing(context)) {
                                coroutineScope.launch {
                                    snackbarHostState.showSnackbar("Google Play is unavailable. Please try again later.")
                                }
                            }
                        }
                    )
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
                        description = "Local saves, optional accounts and online services.",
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
                "Sudoku puzzles can be played offline.",
                "No account is required to play. Signing in with Google enables optional cloud backup of your account's progress and settings.",
                "Games are saved locally. If you sign in, account data can also be synchronized with Firebase. Your font choice stays on this device.",
                "Online features include Google sign-in, cloud synchronization and optional rewarded ads for hints. These services may make network requests.",
                "Clearing app data or uninstalling removes local saves and preferences. Account data already backed up to the cloud may be restored after sign-in."
            ),
            onDismiss = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                showPrivacy = false
            },
            actionLabel = "Read full policy online",
            onAction = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(privacyUrl)))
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
                "Typography: Patrick Hand, Manrope, Nunito and Lora, licensed under the SIL Open Font License. License copies are bundled with the app.",
                "Set the pencil down whenever you like. Your page will be waiting."
            ),
            showMark = true,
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
            Column(Modifier.animateContentSize()) { content() }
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
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp)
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
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (colors.isDark) colors.paper else Color(0xFFFFFDF8),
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
private fun LimitChoice(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = modifier
            .clip(SmallActionShape)
            .background(if (selected) colors.accent else colors.paperSecondary)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = PaperTypography.labelMedium,
            color = if (selected) {
                if (colors.isDark) colors.onAccent else Color(0xFFFFFDF8)
            } else colors.inkSecondary
        )
    }
}

@Composable
private fun FontChoice(font: AppFont, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SmallActionShape)
            .background(if (selected) colors.sageAccentSoft else colors.paperSecondary.copy(alpha = 0.5f))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(font.displayName, style = PaperTypography.titleMedium, color = colors.ink)
            Text(
                "${font.description} · 123",
                // Sample each family at its own optical size so the picker
                // compares like with like instead of borrowing the current font.
                style = remember(font) { paperTypography(font).bodyMedium },
                color = colors.ink
            )
        }
        RadioButton(selected = selected, onClick = null)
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
            .heightIn(min = 48.dp)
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
            if (description.isNotBlank()) {
                Text(
                    text = description,
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
            }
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
        PaperDialogCard(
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
                            .clip(SmallActionShape)
                            .background(confirmColor)
                            .clickable(onClick = onConfirm)
                            .padding(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = confirmLabel,
                            style = PaperTypography.labelLarge,
                            color = if (colors.isDark) colors.paper else Color(0xFFFFFDF8)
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
    onDismiss: () -> Unit,
    showMark: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Dialog(onDismissRequest = onDismiss) {
        val colors = LocalSudokuColors.current
        PaperDialogCard(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                if (showMark) {
                    Image(
                        painter = painterResource(R.drawable.paper_logo_mark),
                        contentDescription = "Paper Sudoku logo",
                        modifier = Modifier
                            .size(96.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                    Spacer(Modifier.height(4.dp))
                }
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
                if (actionLabel != null && onAction != null) {
                    PrimaryActionButton(
                        text = actionLabel,
                        onClick = onAction,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                }
                PrimaryActionButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
