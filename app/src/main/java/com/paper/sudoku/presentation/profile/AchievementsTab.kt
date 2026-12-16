package com.paper.sudoku.presentation.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.domain.achievements.AchievementCategory
import com.paper.sudoku.domain.achievements.AchievementMetric
import com.paper.sudoku.domain.achievements.AchievementProgress
import com.paper.sudoku.domain.achievements.AchievementUiState
import com.paper.sudoku.domain.achievements.PlayerRank
import com.paper.sudoku.domain.achievements.RankProgress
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
import com.paper.sudoku.presentation.theme.SudokuColors
import com.paper.sudoku.util.formatDuration
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AchievementsTab(
    state: AchievementUiState?,
    fallbackScore: Int,
    rankScrollState: androidx.compose.foundation.ScrollState,
    positionedRankOrdinal: Int,
    onRankPositioned: (Int) -> Unit,
    owner: String? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    var selected by remember { mutableStateOf<AchievementProgress?>(null) }
    val rank = state?.rank ?: RankProgress.from(fallbackScore)

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        RankCarousel(
            rank = rank,
            scrollState = rankScrollState,
            positionedRankOrdinal = positionedRankOrdinal,
            onRankPositioned = onRankPositioned
        )

        ChampionshipMedals(owner, public = false)
        val achievements = state?.achievements.orEmpty()
        if (achievements.isEmpty()) {
            PaperCard(Modifier.fillMaxWidth()) {
                Column {
                    Text(
                        text = "Achievements are resting.",
                        style = PaperTypography.titleSmall,
                        color = colors.ink
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Finish a page or reopen Profile to refresh your badges.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                }
            }
        } else {
            AchievementCategory.entries.forEach { category ->
                val items = achievements.filter { it.definition.category == category }
                if (items.isNotEmpty()) {
                    CategorySection(
                        category = category,
                        items = items,
                        onBadgeClick = { selected = it }
                    )
                }
            }
        }
    }

    selected?.let { progress ->
        AchievementDetailDialog(progress = progress, onDismiss = { selected = null })
    }
}

@Composable
private fun RankCarousel(
    rank: RankProgress,
    scrollState: androidx.compose.foundation.ScrollState,
    positionedRankOrdinal: Int,
    onRankPositioned: (Int) -> Unit
) {
    val colors = LocalSudokuColors.current
    val density = LocalDensity.current

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardWidth = if (maxWidth < 340.dp) maxWidth else (maxWidth - 32.dp).coerceAtMost(440.dp)
        val gap = 12.dp
        val stepPx = with(density) { (cardWidth + gap).toPx() }

        // Open on the player's current rank, leaving the next card peeking in.
        // Once positioned, manual scrolling survives tab switches.
        LaunchedEffect(rank.rank, stepPx, scrollState.maxValue, positionedRankOrdinal) {
            if (scrollState.maxValue > 0 && positionedRankOrdinal != rank.rank.ordinal) {
                val target = (rank.rank.ordinal * stepPx)
                    .roundToInt()
                    .coerceIn(0, scrollState.maxValue)
                scrollState.animateScrollTo(target)
                onRankPositioned(rank.rank.ordinal)
            }
        }

        Column {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SectionLabel("Rank journey")
                Text(
                    text = "Swipe · 6 ranks",
                    style = PaperTypography.labelSmall,
                    color = colors.inkFaint
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(scrollState),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                PlayerRank.entries.forEach { candidate ->
                    when {
                        candidate == rank.rank -> CurrentRankCard(rank = rank, cardWidth = cardWidth)
                        candidate.ordinal < rank.rank.ordinal ->
                            AchievedRankCard(candidate = candidate, cardWidth = cardWidth)
                        else -> LockedRankCard(candidate = candidate, cardWidth = cardWidth)
                    }
                }
                Spacer(Modifier.width(2.dp))
            }
        }
    }
}

@Composable
private fun CurrentRankCard(rank: RankProgress, cardWidth: androidx.compose.ui.unit.Dp) {
    val colors = LocalSudokuColors.current
    val accent = rankAccent(rank.rank, colors)
    val animatedProgress by animateFloatAsState(
        targetValue = rank.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 650),
        label = "rank-progress"
    )
    val barStart = lerp(accent, Color.White, 0.30f)
    val barEnd = lerp(accent, Color.Black, 0.10f)

    PaperCard(
        modifier = Modifier
            .width(cardWidth)
            .heightIn(min = 228.dp),
        containerColor = colors.paperElevated,
        borderColor = accent.copy(alpha = 0.34f),
        contentPadding = PaddingValues(0.dp),
        cornerRadius = 24.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .paperTexture(colors)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                RankIdentity(rank.rank, "Current rank", accent)
                Spacer(Modifier.height(6.dp))
                Text("${formatPoints(rank.score)} lifetime points",
                    style = PaperTypography.bodySmall, color = colors.inkSecondary)

                Spacer(Modifier.height(20.dp))
                if (rank.nextRank != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Next: ${rank.nextRank.title}",
                            style = PaperTypography.bodySmall,
                            color = colors.ink
                        )
                        Text(
                            text = "${formatPoints(rank.pointsToNext)} to go",
                            style = PaperTypography.labelMedium,
                            color = accent
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(11.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.ink.copy(alpha = 0.08f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animatedProgress)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    Brush.horizontalGradient(listOf(barStart, accent, barEnd))
                                )
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .padding(horizontal = 4.dp)
                                    .background(Color.White.copy(alpha = 0.35f), RoundedCornerShape(2.dp))
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = "${formatPoints(rank.bandStart)} · ${formatPoints(rank.bandEnd)}",
                        style = PaperTypography.labelSmall,
                        color = colors.inkFaint
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(accent.copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(accent, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = null,
                                tint = colors.paperElevated,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Grandmaster · highest rank",
                                style = PaperTypography.bodyMedium,
                                color = colors.ink
                            )
                            Text(
                                text = "Every point from here is a victory lap.",
                                style = PaperTypography.bodySmall,
                                color = colors.inkSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievedRankCard(candidate: PlayerRank, cardWidth: androidx.compose.ui.unit.Dp) {
    val colors = LocalSudokuColors.current
    val accent = rankAccent(candidate, colors)

    PaperCard(
        modifier = Modifier
            .width(cardWidth)
            .heightIn(min = 228.dp),
        containerColor = colors.paperElevated,
        borderColor = accent.copy(alpha = 0.22f),
        contentPadding = PaddingValues(0.dp),
        cornerRadius = 24.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .paperTexture(colors)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                RankIdentity(candidate, "Rank achieved", accent)

                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .background(accent, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            tint = colors.paperElevated,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "Already earned",
                            style = PaperTypography.bodyMedium,
                            color = colors.ink
                        )
                        Text(
                            text = "Every rank below yours stays unlocked.",
                            style = PaperTypography.bodySmall,
                            color = colors.inkSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LockedRankCard(candidate: PlayerRank, cardWidth: androidx.compose.ui.unit.Dp) {
    val colors = LocalSudokuColors.current
    val accent = lerp(rankAccent(candidate, colors), colors.inkSecondary, 0.62f)

    PaperCard(
        modifier = Modifier
            .width(cardWidth)
            .heightIn(min = 228.dp),
        containerColor = colors.paperSecondary,
        borderColor = colors.border,
        contentPadding = PaddingValues(0.dp),
        cornerRadius = 24.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .paperTexture(colors)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                RankIdentity(candidate, "Locked rank", accent, locked = true)

                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.inkFaint.copy(alpha = 0.10f))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = "Unlock at ${formatPoints(candidate.minScore)} points",
                        style = PaperTypography.bodyMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun RankIdentity(
    rank: PlayerRank,
    label: String,
    accent: Color,
    locked: Boolean = false
) {
    val colors = LocalSudokuColors.current
    val details: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = PaperTypography.labelMedium, color = accent)
            Text(rank.title, style = PaperTypography.headlineSmall,
                color = if (locked) colors.inkSecondary else colors.ink)
            Text("Required ${formatPoints(rank.minScore)} points",
                style = PaperTypography.bodySmall, color = colors.inkSecondary)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 280.dp * LocalDensity.current.fontScale) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                RankMedallion(rank.letter, accent, Modifier.size(66.dp), locked)
                details()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                RankMedallion(rank.letter, accent, Modifier.size(66.dp), locked)
                Box(Modifier.weight(1f)) { details() }
            }
        }
    }
}

@Composable
private fun RankMedallion(
    letter: String,
    accent: Color,
    modifier: Modifier = Modifier,
    locked: Boolean = false
) {
    val colors = LocalSudokuColors.current
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.46f
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(
                color = Color.Black.copy(alpha = 0.12f),
                radius = radius,
                center = center + Offset(1.5.dp.toPx(), 3.dp.toPx())
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    listOf(
                        lerp(accent, Color.White, 0.32f),
                        accent,
                        lerp(accent, Color.Black, 0.22f)
                    )
                ),
                radius = radius,
                center = center
            )
            drawCircle(
                color = if (locked) {
                    lerp(colors.paperElevated, colors.inkSecondary, 0.12f)
                } else {
                    colors.paperElevated
                },
                radius = radius * 0.79f,
                center = center
            )
            drawCircle(
                color = accent.copy(alpha = 0.55f),
                radius = radius * 0.79f,
                center = center,
                style = Stroke(width = 1.4.dp.toPx())
            )
            if (!locked) {
                drawArc(
                    color = Color.White.copy(alpha = 0.45f),
                    startAngle = 200f,
                    sweepAngle = 105f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius * 0.92f, center.y - radius * 0.92f),
                    size = androidx.compose.ui.geometry.Size(radius * 1.84f, radius * 1.84f),
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        Text(
            text = letter,
            fontFamily = HandwrittenFamily,
            fontSize = opticalSp(34f, OpticalTier.Display),
            lineHeight = opticalSp(36f, OpticalTier.Display),
            color = if (locked) accent.copy(alpha = 0.85f) else accent
        )
    }
}

@Composable
internal fun BoardBadges(state: AchievementUiState?, hex: Boolean) {
    val category = if (hex) AchievementCategory.HEX else AchievementCategory.MINI
    val items = state?.achievements.orEmpty().filter { it.definition.category == category }
    if (items.isEmpty()) return
    var selected by remember { mutableStateOf<AchievementProgress?>(null) }
    CategorySection(category, items) { selected = it }
    selected?.let { AchievementDetailDialog(progress = it, onDismiss = { selected = null }) }
}

@Composable
private fun CategorySection(
    category: AchievementCategory,
    items: List<AchievementProgress>,
    onBadgeClick: (AchievementProgress) -> Unit
) {
    val colors = LocalSudokuColors.current
    var expanded by rememberSaveable(category.name) { mutableStateOf(true) }
    Column(Modifier.animateContentSize()) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(colors.paperSecondary)
                .clickable(role = Role.Button,
                    onClickLabel = if (expanded) "Collapse category" else "Expand category") {
                    expanded = !expanded
                }
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                .heightIn(min = 48.dp)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = category.title,
                style = PaperTypography.titleMedium,
                color = colors.ink,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "${items.count { it.unlocked }} / ${items.size}",
                style = PaperTypography.labelSmall,
                color = colors.inkSecondary
            )
            Spacer(Modifier.width(8.dp))
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null, tint = colors.inkSecondary, modifier = Modifier.size(22.dp))
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = category.subtitle,
                style = PaperTypography.bodySmall,
                color = colors.inkFaint
            )
            Spacer(Modifier.height(8.dp))
            AchievementGrid(items = items, onBadgeClick = onBadgeClick)
        }
    }
}

@Composable
private fun AchievementGrid(
    items: List<AchievementProgress>,
    onBadgeClick: (AchievementProgress) -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val minimumWidth = 144.dp * LocalDensity.current.fontScale
        val columns = profileGridColumns(maxWidth, minimumWidth, maximumColumns = 3)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(columns).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    rowItems.forEach { progress ->
                        AchievementBadgeCard(
                            progress = progress,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onClick = { onBadgeClick(progress) }
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementBadgeCard(
    progress: AchievementProgress,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val accent = achievementAccent(progress.definition.category, colors)
    PaperCard(
        modifier = modifier
            .heightIn(min = 158.dp)
            .clickable(role = Role.Button, onClick = onClick),
        containerColor = if (progress.unlocked) colors.paperElevated else colors.paperSecondary,
        borderColor = if (progress.unlocked) accent.copy(alpha = 0.4f) else colors.border,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
        cornerRadius = 18.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(modifier = Modifier.size(58.dp)) {
                AchievementBadge(
                    icon = progress.definition.icon,
                    tint = accent,
                    unlocked = progress.unlocked,
                    modifier = Modifier.fillMaxSize(),
                    tier = achievementTier(progress.definition)
                )
                if (!progress.unlocked) {
                    // Reuses the app's existing lock glyph (the same outlined
                    // lock used on locked ranks and in Settings) so locked
                    // achievement cards read consistently everywhere.
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(20.dp)
                            .background(colors.paperElevated, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Locked achievement",
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = progress.definition.name,
                style = PaperTypography.labelLarge,
                color = if (progress.unlocked) colors.ink else colors.inkSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (progress.unlocked) "Unlocked" else shortProgress(progress),
                style = PaperTypography.bodySmall,
                color = if (progress.unlocked) accent else colors.inkFaint,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun AchievementDetailDialog(
    progress: AchievementProgress,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val accent = achievementAccent(progress.definition.category, colors)

    Dialog(onDismissRequest = onDismiss) {
        PaperCard(Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AchievementBadge(
                    icon = progress.definition.icon,
                    tint = accent,
                    unlocked = progress.unlocked,
                    modifier = Modifier.size(92.dp),
                    tier = achievementTier(progress.definition)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = progress.definition.category.title.uppercase(),
                    style = PaperTypography.labelSmall,
                    color = accent
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = progress.definition.name,
                    style = PaperTypography.headlineSmall,
                    color = colors.ink,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = progress.definition.description,
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(12.dp))
                HandDrawnDivider()
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = "Requirement",
                        style = PaperTypography.labelSmall,
                        color = colors.inkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = progress.definition.requirement,
                        style = PaperTypography.bodySmall,
                        color = colors.ink,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1.5f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.Top) {
                    Text(
                        text = "Progress",
                        style = PaperTypography.labelSmall,
                        color = colors.inkSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = detailProgress(progress),
                        style = PaperTypography.bodySmall,
                        color = if (progress.unlocked) accent else colors.ink,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1.5f)
                    )
                }
                if (!progress.unlocked && progress.definition.metric != AchievementMetric.BEST_TIME) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(7.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(accent.copy(alpha = 0.16f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progress.fraction.coerceIn(0f, 1f))
                                .clip(RoundedCornerShape(4.dp))
                                .background(accent)
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (progress.unlocked) {
                    Box(
                        modifier = Modifier
                            .background(accent.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Unlocked",
                            style = PaperTypography.labelMedium,
                            color = accent
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                }
                QuietActionButton(
                    text = "Close",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun AchievementUnlockedDialog(
    progress: AchievementProgress,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val accent = achievementAccent(progress.definition.category, colors)

    Dialog(onDismissRequest = onDismiss) {
        PaperCard(Modifier.fillMaxWidth()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Achievement unlocked!",
                    style = PaperTypography.labelLarge,
                    color = accent
                )
                Spacer(Modifier.height(10.dp))
                AchievementBadge(
                    icon = progress.definition.icon,
                    tint = accent,
                    unlocked = true,
                    modifier = Modifier.size(96.dp),
                    tier = achievementTier(progress.definition)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = progress.definition.name,
                    style = PaperTypography.headlineSmall,
                    color = colors.ink,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = progress.definition.description,
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                PrimaryActionButton(
                    text = "Dismiss",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

private fun shortProgress(progress: AchievementProgress): String {
    val definition = progress.definition
    return when (definition.metric) {
        AchievementMetric.BEST_TIME -> definition.requirement
        AchievementMetric.STREAK -> "${progress.current} / ${definition.target} days"
        AchievementMetric.LIFETIME_SCORE ->
            "${formatPoints(progress.current)} / ${formatPoints(definition.target)}"
        else -> "${progress.current} / ${definition.target} ${definition.unit}"
    }
}

private fun detailProgress(progress: AchievementProgress): String {
    val definition = progress.definition
    return when (definition.metric) {
        AchievementMetric.BEST_TIME -> {
            val best = progress.bestTimeMillis
            if (progress.unlocked && best != null) {
                "Best time ${formatDuration(best)}"
            } else {
                definition.requirement
            }
        }
        AchievementMetric.STREAK -> {
            if (progress.unlocked && progress.current < definition.target) {
                "Unlocked with a best streak of ${progress.bestValue} days"
            } else {
                "${progress.current} / ${definition.target} consecutive days"
            }
        }
        AchievementMetric.LIFETIME_SCORE ->
            "${formatPoints(progress.current)} / ${formatPoints(definition.target)} points"
        else -> "${progress.current} / ${definition.target} ${definition.unit}"
    }
}

private fun formatPoints(value: Int): String =
    NumberFormat.getIntegerInstance(Locale.getDefault()).format(value.coerceAtLeast(0))

private fun rankAccent(rank: PlayerRank, colors: SudokuColors): Color = when (rank) {
    PlayerRank.E -> colors.inkSecondary
    PlayerRank.D -> Color(0xFFB0794A)
    PlayerRank.C -> colors.sageAccent
    PlayerRank.B -> colors.accent
    PlayerRank.A -> Color(0xFF8C7BB8)
    PlayerRank.S -> Color(0xFFC9971F)
}

private fun achievementAccent(category: AchievementCategory, colors: SudokuColors): Color = when (category) {
    AchievementCategory.SCORE -> Color(0xFFC9971F)
    AchievementCategory.PUZZLES -> colors.accent
    AchievementCategory.STREAK -> colors.hint
    AchievementCategory.SPEED -> Color(0xFF4A82C5)
    AchievementCategory.PRECISION -> colors.sageAccent
    AchievementCategory.MASTERY -> Color(0xFF8C7BB8)
    AchievementCategory.HEX, AchievementCategory.MINI -> colors.sageAccent
}
