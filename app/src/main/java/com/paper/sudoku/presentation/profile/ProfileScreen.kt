package com.paper.sudoku.presentation.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.data.cloud.CloudAccount
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.domain.model.ProfileStatistics
import com.paper.sudoku.domain.model.StatisticsOverview
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.UpdateDot
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.paperEntrance
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.opticalSp
import java.text.NumberFormat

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
    onOpenChallengeVault: () -> Unit = {},
    inventory: (@Composable () -> Unit)? = null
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
                    PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 6.dp) {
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

            else -> androidx.compose.runtime.key(state.account?.uid) {
                ProfileContent(
                    history = state.history,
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
                    inventory = inventory,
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
    history: ProfileHistory?,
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
    inventory: (@Composable () -> Unit)?,
    onOpenChallengeVault: () -> Unit
) {
    var showAvatarPicker by remember { mutableStateOf(false) }
    var showNameEditor by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ProfileHeader(
            profile = profile,
            account = account,
            syncState = syncState,
            authError = authError,
            totalPoints = overview.totalScore,
            badgesEarned = achievements?.achievements?.count { it.unlocked },
            onAvatarClick = { showAvatarPicker = true },
            onEditName = { showNameEditor = true },
            onSignIn = onSignIn,
            onSignOut = onSignOut,
            onRetrySync = onRetrySync
        )

        if (account != null) inventory?.invoke()
        Dashboard(overview, stats, history, achievements, account?.uid, vaultPurchased, onOpenChallengeVault)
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
    badgesEarned: Int?,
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
            .clip(SmallActionShape)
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
    badgesEarned: Int?
) {
    val colors = LocalSudokuColors.current
    val items = listOf(
        "Total points" to formatHeaderPoints(totalPoints),
        "Badges earned" to (badgesEarned?.let(::formatHeaderPoints) ?: "—")
    )
    ProfileMetricGrid(items) { label, value, modifier ->
        val score = label == "Total points"
        Box(
            modifier.then(if (score) Modifier.readOnView("score") else Modifier).paperEntrance().clip(RoundedCornerShape(6.dp))
                .background(colors.paperSecondary).padding(12.dp)
        ) {
            if (score) UpdateDot(LocalUpdates.current.unread("score"), "Score change", Modifier.align(Alignment.TopEnd))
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
private fun GuestImportDialog(
    onImport: () -> Unit,
    onKeepSeparate: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onKeepSeparate) {
        PaperDialogCard(Modifier.fillMaxWidth()) {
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
        PaperDialogCard(Modifier.fillMaxWidth()) {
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
        PaperDialogCard(Modifier.fillMaxWidth()) {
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
        PaperDialogCard(Modifier.fillMaxWidth()) {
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
                        .clip(SmallActionShape)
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
