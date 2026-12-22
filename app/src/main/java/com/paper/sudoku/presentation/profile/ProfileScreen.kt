package com.paper.sudoku.presentation.profile

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.util.formatDuration
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.data.cloud.CloudAccount
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.DifficultyStatistics
import com.paper.sudoku.domain.model.ModeStatistics
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.domain.model.ProfileStatistics
import com.paper.sudoku.domain.model.StatisticsOverview
import com.paper.sudoku.presentation.components.DifficultyMark
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.util.formatDifficultyTime
import java.text.NumberFormat
import java.time.format.DateTimeFormatter

private val TabLabels = listOf(
    "Classic Mode",
    "Daily Challenge",
    "Achievements",
    "Mini Sudoku",
    "16×16 Sudoku",
    "Puzzle Shop"
)

@Composable
fun ProfileScreen(
    modifier: Modifier = Modifier,
    state: ProfileUiState,
    onRetry: () -> Unit,
    onUpdateName: (String) -> Unit,
    onUpdateAvatar: (String) -> Unit,
    onDismissAchievement: (String) -> Unit,
    onSignIn: (android.content.Context) -> Unit,
    onSignOut: (android.content.Context) -> Unit,
    onRetrySync: () -> Unit,
    onImportGuestProgress: () -> Unit,
    onKeepGuestSeparate: () -> Unit,
    onDismissGuestClaimNotice: () -> Unit,
    onOpenChallengeVault: () -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    val context = LocalContext.current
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
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    PaperCard(Modifier.fillMaxWidth()) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Your profile is still blank.",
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
                ProfileContent(
                    overview = state.overview,
                    stats = state.stats ?: ProfileStatistics(),
                    profile = state.profile,
                    achievements = state.achievements,
                    account = state.account,
                    syncState = state.syncState,
                    authError = state.authError,
                    onUpdateName = onUpdateName,
                    onUpdateAvatar = onUpdateAvatar,
                    onDismissAchievement = onDismissAchievement,
                    onSignIn = { onSignIn(context) },
                    onSignOut = { onSignOut(context) },
                    onRetrySync = onRetrySync,
                    vaultPurchased = state.challengeVaultPurchased,
                    onOpenChallengeVault = onOpenChallengeVault
                )
            }
        }

        state.guestImportPrompt?.let {
            GuestImportDialog(
                onImport = onImportGuestProgress,
                onKeepSeparate = onKeepGuestSeparate
            )
        }

        state.guestClaimNotice?.let {
            GuestClaimOwnedDialog(onDismiss = onDismissGuestClaimNotice)
        }
    }
}

@Composable
private fun ProfileContent(
    overview: StatisticsOverview,
    stats: ProfileStatistics,
    profile: PlayerProfile,
    achievements: AchievementUiState?,
    account: CloudAccount?,
    syncState: CloudSyncState,
    authError: String?,
    onUpdateName: (String) -> Unit,
    onUpdateAvatar: (String) -> Unit,
    onDismissAchievement: (String) -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onRetrySync: () -> Unit,
    vaultPurchased: Boolean,
    onOpenChallengeVault: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showAvatarPicker by remember { mutableStateOf(false) }
    var showNameEditor by remember { mutableStateOf(false) }
    val rankScrollState = rememberScrollState()
    var positionedRankOrdinal by rememberSaveable { mutableIntStateOf(-1) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            ProfileHeader(
                profile = profile,
                account = account,
                syncState = syncState,
                authError = authError,
                totalPoints = overview.totalScore,
                badgesEarned = achievements?.achievements?.count { it.unlocked } ?: 0,
                onAvatarClick = { showAvatarPicker = true },
                onEditName = { showNameEditor = true },
                onSignIn = onSignIn,
                onSignOut = onSignOut,
                onRetrySync = onRetrySync
            )
        }

        item {
            StreakCard(
                currentStreak = overview.currentStreak,
                longestStreak = overview.longestStreak,
                activity = overview.lastSevenDays
            )
        }

        item {
            ProfileTabs(
                selected = selectedTab,
                onSelect = { selectedTab = it }
            )
        }

        item {
            Crossfade(
                targetState = selectedTab,
                animationSpec = tween(durationMillis = 220),
                label = "profile-tab-content"
            ) { tab ->
                when (tab) {
                    1 -> DailyTab(stats.daily)
                    2 -> AchievementsTab(
                        owner = account?.uid,
                        state = achievements,
                        fallbackScore = overview.totalScore,
                        rankScrollState = rankScrollState,
                        positionedRankOrdinal = positionedRankOrdinal,
                        onRankPositioned = { positionedRankOrdinal = it }
                    )
                    3 -> NumberedBoardTab(stats.mini, achievements)
                    4 -> NumberedBoardTab(stats.hex, achievements, hex = true)
                    5 -> ShopTab(
                        stats = stats.shop,
                        vaultPurchased = vaultPurchased,
                        onOpenChallengeVault = onOpenChallengeVault
                    )
                    else -> ClassicTab(stats.classic)
                }
            }
        }

        item { Spacer(Modifier.height(6.dp)) }
    }

    if (showAvatarPicker) {
        AvatarPickerDialog(
            currentAvatarId = profile.avatarId,
            onSelect = onUpdateAvatar,
            onDismiss = { showAvatarPicker = false }
        )
    }

    if (showNameEditor) {
        NameEditorDialog(
            initialName = profile.name,
            onSave = { name ->
                onUpdateName(name)
                showNameEditor = false
            },
            onDismiss = { showNameEditor = false }
        )
    }

    achievements?.pendingNotifications?.firstOrNull()?.let { unlocked ->
        AchievementUnlockedDialog(
            progress = unlocked,
            onDismiss = { onDismissAchievement(unlocked.definition.id) }
        )
    }
}

@Composable
private fun ProfileHeader(
    profile: PlayerProfile,
    account: CloudAccount?,
    syncState: CloudSyncState,
    authError: String?,
    totalPoints: Int,
    badgesEarned: Int,
    onAvatarClick: () -> Unit,
    onEditName: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onRetrySync: () -> Unit
) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = maxWidth < 300.dp * LocalDensity.current.fontScale
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ProfileAvatar(profile, onAvatarClick)
                        ProfileIdentity(profile, account, onEditName)
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ProfileAvatar(profile, onAvatarClick)
                        ProfileIdentity(profile, account, onEditName, Modifier.weight(1f))
                    }
                }
            }

            // Actions use their natural width and flow onto another row, never
            // sharing the small space beside the avatar with numeric totals.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HeaderAction("Edit name", Icons.Outlined.Edit, onEditName)
                HeaderAction("Change avatar", Icons.Outlined.Person, onAvatarClick)
            }
            HeaderStats(totalPoints, badgesEarned)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.border)
            )
            ProfileCloudSection(
                state = syncState,
                account = account,
                authError = authError,
                onSignIn = onSignIn,
                onSignOut = onSignOut,
                onRetrySync = onRetrySync
            )
        }
    }
}

@Composable
private fun ProfileAvatar(profile: PlayerProfile, onClick: () -> Unit) {
    val colors = LocalSudokuColors.current
    Box(Modifier.size(84.dp)) {
        PlayerAvatar(
            avatarId = profile.avatarId,
            photoUrl = profile.photoUrl,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .clickable(
                    onClickLabel = "Change avatar",
                    role = Role.Button,
                    onClick = onClick
                )
                .semantics { contentDescription = "Profile avatar" }
        )
        Box(
            modifier = Modifier.align(Alignment.BottomEnd)
                .size(26.dp)
                .background(colors.accent, CircleShape)
                .border(2.dp, colors.paperElevated, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Person, null, tint = colors.paperElevated, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun ProfileIdentity(
    profile: PlayerProfile,
    account: CloudAccount?,
    onEditName: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = profile.name,
            style = PaperTypography.headlineMedium,
            color = colors.ink,
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClickLabel = "Edit name", role = Role.Button, onClick = onEditName)
                .heightIn(min = 48.dp)
        )
        account?.email?.let { email ->
            Text(email, style = PaperTypography.bodySmall, color = colors.inkSecondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // A separate line keeps the badge visible even for a long profile name.
        if (account != null) GoogleSignedInBadge()
    }
}

@Composable
private fun HeaderAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(colors.sageAccentSoft)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = PaperTypography.labelLarge,
            color = colors.accent,
            softWrap = true
        )
    }
}

@Composable
private fun HeaderStats(
    totalPoints: Int,
    badgesEarned: Int
) {
    val colors = LocalSudokuColors.current
    val items = listOf(
        "Total points" to formatHeaderPoints(totalPoints),
        "Badges earned" to formatHeaderPoints(badgesEarned)
    )
    ProfileMetricGrid(items) { label, value, modifier ->
        Box(
            modifier.clip(RoundedCornerShape(14.dp))
                .background(colors.paperSecondary).padding(12.dp)
        ) {
            CompactStat(
                icon = if (label == "Total points") Icons.Outlined.Star else Icons.Outlined.MilitaryTech,
                iconTint = if (label == "Total points") colors.hint else colors.correct,
                label = label,
                value = value
            )
        }
    }
}

@Composable
private fun CompactStat(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(5.dp))
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(22f, OpticalTier.Display),
                lineHeight = opticalSp(29f, OpticalTier.Display),
                fontWeight = FontWeight.Bold,
                color = colors.ink
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = PaperTypography.labelMedium,
                color = colors.inkSecondary
            )
        }
    }
}

private fun formatHeaderPoints(value: Int): String =
    NumberFormat.getIntegerInstance().format(value.coerceAtLeast(0))

@Composable
private fun StreakCard(
    currentStreak: Int,
    longestStreak: Int,
    activity: List<StatisticsOverview.DayCount>
) {
    val colors = LocalSudokuColors.current
    PaperCard(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.LocalFireDepartment, null,
                    tint = colors.hint, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(10.dp))
                Text("Daily streak", style = PaperTypography.titleMedium, color = colors.ink)
            }
            ProfileMetricGrid(listOf(
                (if (currentStreak == 1) "Day in a row" else "Days in a row") to currentStreak.toString(),
                "Longest streak" to longestStreak.toString()
            )) { label, value, modifier ->
                Column(modifier) {
                    Text(value, style = PaperTypography.headlineLarge, color = colors.accent)
                    Text(label, style = PaperTypography.bodySmall, color = colors.inkSecondary)
                }
            }
            Text(
                text = if (currentStreak > 0) "Keep it going with a Daily Challenge."
                    else "A Daily Challenge starts your next streak.",
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
            if (activity.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(colors.border))
                Text(
                    "Last seven days · all puzzles",
                    style = PaperTypography.labelMedium,
                    color = colors.inkSecondary
                )
                // Scroll rather than squeeze seven columns at large font scales.
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    activity.forEach { day ->
                        Column(
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {
                                    contentDescription = "${day.date}: ${day.count} puzzles completed"
                                }
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (day.count > 0) colors.sageAccentSoft else colors.paperSecondary)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(day.date.format(DateTimeFormatter.ofPattern("EE")),
                                style = PaperTypography.labelSmall, color = colors.inkSecondary)
                            Text(day.date.dayOfMonth.toString(),
                                style = PaperTypography.titleMedium, color = colors.ink)
                            Box(Modifier.size(5.dp).background(
                                if (day.count > 0) colors.correct else colors.border, CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileTabs(selected: Int, onSelect: (Int) -> Unit) {
    val colors = LocalSudokuColors.current
    val scrollState = rememberScrollState()
    val bringIntoViewRequesters = remember {
        List(TabLabels.size) { BringIntoViewRequester() }
    }
    LaunchedEffect(selected) {
        bringIntoViewRequesters.getOrNull(selected)?.bringIntoView()
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TabLabels.forEachIndexed { index, label ->
                val isSelected = index == selected
                val indicatorWidth by animateDpAsState(
                    targetValue = if (isSelected) 30.dp else 0.dp,
                    animationSpec = tween(durationMillis = 220),
                    label = "profile-tab-underline"
                )
                Column(
                    modifier = Modifier
                        .bringIntoViewRequester(bringIntoViewRequesters[index])
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                        .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(index) })
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (label == "Puzzle Shop") {
                            PremiumTabCrown()
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            text = label,
                            style = PaperTypography.labelLarge.copy(
                                fontSize = opticalSp(17f, OpticalTier.Body),
                                lineHeight = opticalSp(23f, OpticalTier.Body)
                            ),
                            color = if (isSelected) colors.accent else colors.inkSecondary,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(indicatorWidth)
                            .height(2.dp)
                            .background(
                                if (isSelected) colors.accent else Color.Transparent,
                                RoundedCornerShape(1.dp)
                            )
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border)
        )
    }
}

/**
 * A tiny antique-gold crown that marks the Puzzle Shop tab as a premium
 * collection. Purely decorative, and deliberately smaller than the label's
 * line height so the tab row keeps its exact height.
 */
@Composable
private fun PremiumTabCrown(modifier: Modifier = Modifier) {
    val goldBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFFD9AE52), Color(0xFFA97A22))
    )
    Canvas(modifier.size(13.dp)) {
        val w = size.width
        val h = size.height
        val crown = Path().apply {
            moveTo(w * 0.08f, h * 0.72f)
            lineTo(w * 0.04f, h * 0.26f)
            lineTo(w * 0.32f, h * 0.50f)
            lineTo(w * 0.50f, h * 0.14f)
            lineTo(w * 0.68f, h * 0.50f)
            lineTo(w * 0.96f, h * 0.26f)
            lineTo(w * 0.92f, h * 0.72f)
            close()
        }
        drawPath(path = crown, brush = goldBrush)
        drawRoundRect(
            brush = goldBrush,
            topLeft = Offset(w * 0.08f, h * 0.70f),
            size = Size(w * 0.84f, h * 0.18f),
            cornerRadius = CornerRadius(w * 0.05f)
        )
    }
}

@Composable
private fun ClassicTab(stats: ModeStatistics) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SummaryGrid(stats)
        if (stats.totalPuzzles == 0) {
            EmptyNote("No Classic puzzles yet. Finish a page and your numbers will appear here.")
        }
        SectionLabel("Classic stats by difficulty")
        DifficultySections(
            stats = stats,
            difficulties = Difficulty.entries,
            dailyMode = false
        )
    }
}

@Composable
private fun NumberedBoardTab(stats: BoardStatistics, achievements: AchievementUiState?, hex: Boolean = false) {
    val mode = if (hex) "16×16" else "Mini"
    val colors = LocalSudokuColors.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val tracked = stats.results.size
        val finished = stats.completed - stats.legacyCompleted
        val legacy = stats.legacyCompleted > 0
        ProfileMetricGrid(buildList {
            add("Puzzles completed" to formatHeaderPoints(stats.completed))
            add("Lifetime score" to formatHeaderPoints(stats.points))
            add("Best time" to formatDifficultyTime(stats.best))
            if (tracked > 0 || !legacy) {
                add((if (legacy) "Tracked puzzles" else "Puzzles played") to formatHeaderPoints(tracked))
                add("Time played" to formatDuration(stats.timePlayed))
                add("Average finish" to formatDifficultyTime(stats.average))
                add("Current streak" to "${stats.currentStreak} days")
                add("Longest streak" to "${stats.longestStreak} days")
            }
        }) { label, value, modifier -> ProfileStatTile(label, value, modifier) }
        if (legacy) {
            EmptyNote("Includes ${stats.legacyCompleted} earlier solves in completed puzzles, points and best time. " +
                "Other figures cover puzzles tracked since the update.")
        }
        if (tracked == 0) {
            EmptyNote("Play a $mode Sudoku to see your progress by difficulty.")
        } else {
            SectionLabel("$mode progress by difficulty")
            PaperCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${finished * 100 / tracked}% complete · $finished of $tracked",
                        style = PaperTypography.titleMedium, color = colors.ink)
                    Text("Completed / Played", style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    for (difficulty in Difficulty.entries) {
                        val played = stats.playedByDifficulty[difficulty] ?: 0
                        val completed = stats.completedByDifficulty[difficulty] ?: 0
                        val tint = difficultyColor(difficulty)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(difficulty.displayName, Modifier.weight(1f),
                                style = PaperTypography.labelLarge, color = tint)
                            val points = if (hex) " · ${formatHeaderPoints(stats.pointsByDifficulty[difficulty] ?: 0)} pts" else ""
                            Text("$completed / $played$points", style = PaperTypography.bodyMedium, color = colors.ink)
                        }
                        LinearProgressIndicator(
                            progress = { completed.toFloat() / maxOf(1, played) },
                            modifier = Modifier.fillMaxWidth(),
                            color = tint, trackColor = colors.paperSecondary
                        )
                    }
                }
            }
        }
        BoardBadges(achievements, hex)
    }
}

@Composable
private fun ShopTab(
    stats: ModeStatistics,
    vaultPurchased: Boolean,
    onOpenChallengeVault: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SummaryGrid(stats)
        PaperCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenChallengeVault),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            borderColor = if (vaultPurchased) {
                LocalSudokuColors.current.correct.copy(alpha = 0.5f)
            } else {
                Color(0xFFD9A62E).copy(alpha = 0.7f)
            }
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "The Challenge Vault",
                        style = PaperTypography.titleMedium,
                        color = LocalSudokuColors.current.ink
                    )
                    Text(
                        if (vaultPurchased) {
                            "Lifetime access · available offline"
                        } else {
                            "Premium collection · open Shop to unlock"
                        },
                        style = PaperTypography.bodySmall,
                        color = LocalSudokuColors.current.inkSecondary
                    )
                }
                Icon(
                    imageVector = if (vaultPurchased) Icons.Outlined.CheckCircle else Icons.Outlined.Lock,
                    contentDescription = if (vaultPurchased) "Challenge Vault unlocked" else "Challenge Vault locked",
                    tint = if (vaultPurchased) {
                        LocalSudokuColors.current.correct
                    } else {
                        Color(0xFFD9A62E)
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        if (stats.totalPuzzles == 0) {
            EmptyNote("No Puzzle Shop challenges yet. Open The Challenge Vault to start one.")
        }
        SectionLabel("Shop stats by difficulty")
        DifficultySections(
            stats = stats,
            difficulties = Difficulty.entries,
            dailyMode = false
        )
        Text(
            text = "Challenge Vault pages count towards your lifetime score, " +
                "but never towards Daily Challenges or Classic level progression.",
            style = PaperTypography.bodySmall,
            color = LocalSudokuColors.current.inkFaint
        )
    }
}

@Composable
private fun DailyTab(stats: ModeStatistics) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SummaryGrid(stats)
        if (stats.totalPuzzles == 0) {
            EmptyNote("Your first Daily Challenge is waiting on the Home page.")
        }
        SectionLabel("Daily stats by difficulty")
        DifficultySections(
            stats = stats,
            difficulties = Difficulty.entries,
            dailyMode = true
        )
        Text(
            text = "Daily Challenges rotate through Easy, Medium and Hard. " +
                "Diabolical is available in Classic, Mini and 16×16 Sudoku.",
            style = PaperTypography.bodySmall,
            color = LocalSudokuColors.current.inkFaint
        )
    }
}

@Composable
private fun SummaryGrid(stats: ModeStatistics) {
    ProfileMetricGrid(listOf(
        "Puzzles completed" to formatHeaderPoints(stats.totalPuzzles),
        "Lifetime score" to formatHeaderPoints(stats.lifetimeScore),
        "Highest score" to formatHeaderPoints(stats.highestScore),
        "Average score" to formatHeaderPoints(stats.averageScore),
        "Perfect wins" to formatHeaderPoints(stats.perfectWins),
        "Best time" to formatDifficultyTime(stats.bestTimeMillis)
    )) { label, value, modifier ->
        ProfileStatTile(label, value, modifier)
    }
}

/**
 * Two columns only when the selected font, font scale and longest number fit.
 * Intrinsic row height aligns the numbers without imposing a fixed card height.
 */
@Composable
private fun ProfileMetricGrid(
    items: List<Pair<String, String>>,
    content: @Composable (String, String, Modifier) -> Unit
) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    // Match the largest numeric style, including bold header totals. Both the
    // measurement and the tile below read this style, so the scaled size for the
    // selected font stays in sync.
    val numberStyle = profileMetricNumberStyle(PaperTypography, HandwrittenFamily)
    val numberWidth = items.maxOfOrNull {
        measurer.measure(it.second, numberStyle, softWrap = false).size.width
    } ?: 0
    val cellWidth = maxOf(132.dp * density.fontScale,
        with(density) { numberWidth.toDp() } + 56.dp)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = profileGridColumns(maxWidth, cellWidth)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(columns).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { (label, value) ->
                        content(label, value, Modifier.weight(1f).fillMaxHeight())
                    }
                    if (row.size < columns) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

/** UI sizing policy shared by the metric and achievement grids. */
internal fun profileGridColumns(
    availableWidth: Dp,
    minimumCellWidth: Dp,
    maximumColumns: Int = 2
): Int = ((availableWidth + 10.dp) / (minimumCellWidth + 10.dp))
    .toInt().coerceIn(1, maximumColumns)

/**
 * The single style for large profile numbers. Rendered and measured through the
 * same function so the font's optical size can never drift between the tile and
 * the column-width calculation. `letterSpacing` is reset because the original
 * tile did not use the headline tracking on figures.
 */
internal fun profileMetricNumberStyle(
    typography: Typography,
    family: FontFamily
): TextStyle = typography.headlineMedium.copy(
    fontFamily = family,
    letterSpacing = 0.sp,
    fontFeatureSettings = "tnum"
)

@Composable
private fun ProfileStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = modifier,
        containerColor = if (label == "Lifetime score") colors.sageAccentSoft else colors.paperElevated,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
        cornerRadius = 18.dp
    ) {
        Column {
            Text(
                text = value,
                style = profileMetricNumberStyle(PaperTypography, HandwrittenFamily),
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
private fun DifficultySections(
    stats: ModeStatistics,
    difficulties: List<Difficulty>,
    dailyMode: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        difficulties.forEach { difficulty ->
            DifficultyStatsCard(
                difficulty = difficulty,
                stats = stats.difficultyStats[difficulty] ?: DifficultyStatistics(),
                unavailableNote = if (
                    dailyMode && !difficulty.dailyEligible &&
                    (stats.difficultyStats[difficulty]?.puzzles ?: 0) == 0
                ) {
                    "Daily Challenges never use this difficulty. It is shown for completeness only."
                } else {
                    null
                }
            )
        }
    }
}

@Composable
private fun DifficultyStatsCard(
    difficulty: Difficulty,
    stats: DifficultyStatistics,
    unavailableNote: String?
) {
    val colors = LocalSudokuColors.current
    val accent = difficultyAccent(difficulty, colors)
    var expanded by rememberSaveable(difficulty.name) { mutableStateOf(true) }

    PaperCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.paperElevated,
        borderColor = accent.copy(alpha = 0.28f),
        contentPadding = PaddingValues(14.dp),
        cornerRadius = 20.dp
    ) {
        Column(Modifier.animateContentSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClickLabel = if (expanded) "Collapse" else "Expand") {
                        expanded = !expanded
                    }
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                DifficultyMark(difficulty, size = 40.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = difficulty.displayName,
                        style = PaperTypography.titleMedium,
                        color = accent
                    )
                    Text(
                        text = if (stats.puzzles > 0) {
                            "${stats.puzzles} solved · ${stats.totalScore} pts"
                        } else {
                            "No puzzles yet"
                        },
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))
                if (unavailableNote != null) {
                    Text(
                        text = unavailableNote,
                        style = PaperTypography.bodySmall,
                        color = colors.inkFaint
                    )
                } else {
                    ProfileMetricGrid(listOf(
                        "Puzzles" to formatHeaderPoints(stats.puzzles),
                        "Total points" to formatHeaderPoints(stats.totalScore),
                        "Average" to formatHeaderPoints(stats.averageScore),
                        "Highest" to formatHeaderPoints(stats.highestScore),
                        "Best time" to formatDifficultyTime(stats.bestTimeMillis),
                        "Perfect wins" to formatHeaderPoints(stats.perfectWins)
                    )) { label, value, modifier ->
                        DifficultyMetric(label, value, accent, modifier)
                    }
                }
            }
        }
    }
}

@Composable
private fun DifficultyMetric(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.10f))
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        Column {
            Text(
                text = value,
                fontFamily = HandwrittenFamily,
                fontSize = opticalSp(22f, OpticalTier.Display),
                lineHeight = opticalSp(29f, OpticalTier.Display),
                style = TextStyle(fontFeatureSettings = "tnum"),
                color = colors.ink
            )
            Text(
                text = label,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
        }
    }
}

@Composable
private fun difficultyAccent(
    difficulty: Difficulty,
    colors: com.paper.sudoku.presentation.theme.SudokuColors
): Color = when (difficulty) {
    Difficulty.EASY -> difficultyColor(Difficulty.EASY)
    Difficulty.MEDIUM -> difficultyColor(Difficulty.MEDIUM)
    Difficulty.HARD -> difficultyColor(Difficulty.HARD)
    Difficulty.DIABOLICAL -> colors.inkSecondary
}

@Composable
private fun EmptyNote(text: String) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = colors.paperSecondary
    ) {
        Text(
            text = text,
            style = PaperTypography.bodyMedium,
            color = colors.inkSecondary
        )
    }
}

@Composable
private fun GuestImportDialog(
    onImport: () -> Unit,
    onKeepSeparate: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onKeepSeparate) {
        PaperCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "Bring your device progress?",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "You were playing as a guest on this device. Copy that " +
                        "progress into your Google account, or keep it separate. " +
                        "Your guest progress stays on this device either way.",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(16.dp))
                PrimaryActionButton(
                    text = "Copy progress into this account",
                    onClick = onImport,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                QuietActionButton(
                    text = "Keep guest progress separate",
                    onClick = onKeepSeparate,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun GuestClaimOwnedDialog(onDismiss: () -> Unit) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "Guest progress is already linked",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "The guest progress on this device belongs to another " +
                        "Google account, so it can't be imported here. This account " +
                        "keeps its own progress and cloud backup.",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(16.dp))
                PrimaryActionButton(
                    text = "Got it",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun AvatarPickerDialog(
    currentAvatarId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(Modifier.fillMaxWidth()) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "Choose an avatar",
                        style = PaperTypography.headlineSmall,
                        color = colors.ink,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close avatar picker",
                            tint = colors.inkSecondary
                        )
                    }
                }
                Text(
                    text = "Choose a portrait from the collection.",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(16.dp))
                AvatarOptions.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        row.forEach { option ->
                            val selected = option.id == currentAvatarId
                            val scale by animateFloatAsState(
                                targetValue = if (selected) 1.06f else 1f,
                                animationSpec = tween(durationMillis = 220),
                                label = "avatar-selection"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .scale(scale)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) colors.accentSoft else colors.paperSecondary,
                                        CircleShape
                                    )
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) colors.accent else colors.border,
                                        shape = CircleShape
                                    )
                                    .clickable { onSelect(option.id) }
                                    .padding(4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                PlayerAvatar(
                                    avatarId = option.id,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .clip(CircleShape)
                                )
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .size(22.dp)
                                            .background(colors.accent, CircleShape)
                                            .border(2.dp, colors.paperElevated, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null,
                                            tint = colors.paperElevated,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                }
                            }
                        }
                        repeat(3 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                }
                Text(
                    text = "Tap an avatar to use it.",
                    style = PaperTypography.labelSmall,
                    color = colors.inkSecondary,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                QuietActionButton(
                    text = "Done",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun NameEditorDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    var name by remember { mutableStateOf(initialName) }
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(Modifier.fillMaxWidth()) {
            Column {
                Text(
                    text = "Your name",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "This is only shown on your Profile page.",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(14.dp))
                BasicTextField(
                    value = name,
                    onValueChange = { value ->
                        if (value.length <= PlayerProfile.MAX_NAME_LENGTH) {
                            name = value
                        }
                    },
                    singleLine = true,
                    textStyle = PaperTypography.titleLarge.copy(color = colors.ink),
                    cursorBrush = SolidColor(colors.accent),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.paperSecondary)
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    decorationBox = { innerTextField ->
                        Box {
                            if (name.isEmpty()) {
                                Text(
                                    text = PlayerProfile.DEFAULT_NAME,
                                    style = PaperTypography.titleLarge,
                                    color = colors.inkFaint
                                )
                            }
                            innerTextField()
                        }
                    }
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${name.length}/${PlayerProfile.MAX_NAME_LENGTH}",
                    style = PaperTypography.labelSmall,
                    color = colors.inkFaint,
                    modifier = Modifier.align(Alignment.End)
                )
                Spacer(Modifier.height(14.dp))
                PrimaryActionButton(
                    text = "Save",
                    onClick = { onSave(name) },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                QuietActionButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
