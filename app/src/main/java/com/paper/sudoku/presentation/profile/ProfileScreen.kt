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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.util.formatDifficultyTime
import java.text.NumberFormat

private val TabLabels = listOf(
    "Classic Mode",
    "Daily Challenge",
    "Achievements",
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
    onDismissGuestClaimNotice: () -> Unit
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
                    onRetrySync = onRetrySync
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
    onRetrySync: () -> Unit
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
                longestStreak = overview.longestStreak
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
                        state = achievements,
                        fallbackScore = overview.totalScore,
                        rankScrollState = rankScrollState,
                        positionedRankOrdinal = positionedRankOrdinal,
                        onRankPositioned = { positionedRankOrdinal = it }
                    )
                    3 -> ShopTab(stats.shop)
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
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .clickable(onClick = onAvatarClick)
                    ) {
                        PlayerAvatar(
                            avatarId = profile.avatarId,
                            photoUrl = profile.photoUrl,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(26.dp)
                            .background(colors.accent, CircleShape)
                            .border(2.dp, colors.paperElevated, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = colors.paperElevated,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column(Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = profile.name,
                            style = PaperTypography.headlineMedium,
                            color = colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(onClick = onEditName)
                        )
                        if (account != null) {
                            Spacer(Modifier.width(7.dp))
                            GoogleSignedInBadge()
                        }
                    }
                    account?.email?.let { email ->
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = email,
                            style = PaperTypography.bodySmall,
                            color = colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            HeaderAction(
                                label = "Edit name",
                                icon = Icons.Outlined.Edit,
                                onClick = onEditName
                            )
                            HeaderAction(
                                label = "Change avatar",
                                icon = Icons.Outlined.Person,
                                onClick = onAvatarClick
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(44.dp)
                                .background(
                                    colors.sageAccent.copy(alpha = 0.8f),
                                    RoundedCornerShape(1.dp)
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(Modifier.weight(0.9f)) {
                            HeaderStats(
                                totalPoints = totalPoints,
                                badgesEarned = badgesEarned
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.border)
            )
            Spacer(Modifier.height(10.dp))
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
private fun HeaderAction(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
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
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun HeaderStats(
    totalPoints: Int,
    badgesEarned: Int
) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        CompactStat(
            icon = Icons.Outlined.Star,
            iconTint = colors.hint,
            label = "Total Points",
            value = formatHeaderPoints(totalPoints)
        )
        CompactStat(
            icon = Icons.Outlined.MilitaryTech,
            iconTint = colors.correct,
            label = "Badges Earned",
            value = formatHeaderPoints(badgesEarned)
        )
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
                text = label,
                style = PaperTypography.labelMedium.copy(
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
                    letterSpacing = 0.3.sp
                ),
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = value,
                fontFamily = HandwrittenFamily,
                fontSize = 22.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatHeaderPoints(value: Int): String =
    NumberFormat.getIntegerInstance().format(value.coerceAtLeast(0))

@Composable
private fun StreakCard(currentStreak: Int, longestStreak: Int) {
    val colors = LocalSudokuColors.current
    PaperCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .background(colors.hint.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocalFireDepartment,
                    contentDescription = null,
                    tint = colors.hint,
                    modifier = Modifier.size(27.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                SectionLabel("Daily streak")
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = currentStreak.toString(),
                        fontFamily = HandwrittenFamily,
                        fontSize = 36.sp,
                        lineHeight = 38.sp,
                        color = colors.ink
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (currentStreak == 1) "day" else "days",
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Longest",
                    style = PaperTypography.labelSmall,
                    color = colors.inkSecondary
                )
                Text(
                    text = longestStreak.toString(),
                    fontFamily = HandwrittenFamily,
                    fontSize = 25.sp,
                    lineHeight = 28.sp,
                    color = colors.accent
                )
                Text(
                    text = if (currentStreak > 0) "Keep it going" else "Start today",
                    style = PaperTypography.bodySmall,
                    color = colors.inkFaint
                )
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
                        .clickable { onSelect(index) }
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
                                fontSize = 17.sp,
                                lineHeight = 23.sp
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
private fun ShopTab(stats: ModeStatistics) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SummaryGrid(stats)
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
                "Diabolical remains a Classic-only difficulty, so no Daily history is invented for it.",
            style = PaperTypography.bodySmall,
            color = LocalSudokuColors.current.inkFaint
        )
    }
}

@Composable
private fun SummaryGrid(stats: ModeStatistics) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileStatTile(
                label = "Puzzles completed",
                value = stats.totalPuzzles.toString(),
                modifier = Modifier.weight(1f)
            )
            ProfileStatTile(
                label = "Lifetime score",
                value = stats.lifetimeScore.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileStatTile(
                label = "Highest score",
                value = stats.highestScore.toString(),
                modifier = Modifier.weight(1f)
            )
            ProfileStatTile(
                label = "Average score",
                value = stats.averageScore.toString(),
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ProfileStatTile(
                label = "Perfect wins",
                value = stats.perfectWins.toString(),
                modifier = Modifier.weight(1f)
            )
            ProfileStatTile(
                label = "Best time",
                value = formatDifficultyTime(stats.bestTimeMillis),
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ProfileStatTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalSudokuColors.current
    PaperCard(
        modifier = modifier,
        containerColor = colors.sageAccentSoft,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
        cornerRadius = 18.dp
    ) {
        Column {
            Text(
                text = value,
                fontFamily = HandwrittenFamily,
                fontSize = 26.sp,
                lineHeight = 29.sp,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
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
                    Column(
                        modifier = Modifier.animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DifficultyMetric(
                                label = "Puzzles",
                                value = stats.puzzles.toString(),
                                accent = accent,
                                modifier = Modifier.weight(1f)
                            )
                            DifficultyMetric(
                                label = "Total points",
                                value = stats.totalScore.toString(),
                                accent = accent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DifficultyMetric(
                                label = "Average",
                                value = stats.averageScore.toString(),
                                accent = accent,
                                modifier = Modifier.weight(1f)
                            )
                            DifficultyMetric(
                                label = "Highest",
                                value = stats.highestScore.toString(),
                                accent = accent,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DifficultyMetric(
                                label = "Best time",
                                value = formatDifficultyTime(stats.bestTimeMillis),
                                accent = accent,
                                modifier = Modifier.weight(1f)
                            )
                            DifficultyMetric(
                                label = "Perfect wins",
                                value = stats.perfectWins.toString(),
                                accent = accent,
                                modifier = Modifier.weight(1f)
                            )
                        }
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
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Column {
            Text(
                text = value,
                fontFamily = HandwrittenFamily,
                fontSize = 22.sp,
                lineHeight = 25.sp,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = label,
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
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
