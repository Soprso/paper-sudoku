package com.paper.sudoku.presentation.profile

import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.UpdateDot
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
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
import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.paperEntrance
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.SudokuColors
import com.paper.sudoku.util.formatDuration
import java.text.NumberFormat
import java.util.Locale

@Composable
private fun AchievementDetailDialog(
    progress: AchievementProgress,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val accent = achievementAccent(progress.definition.category, colors)

    Dialog(onDismissRequest = onDismiss) {
        PaperDialogCard(Modifier.fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                AchievementBadge(
                    id = progress.definition.id,
                    unlocked = progress.unlocked,
                    modifier = Modifier.size(92.dp),
                    fraction = progress.fraction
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
        PaperDialogCard(Modifier.fillMaxWidth()) {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Achievement unlocked!",
                    style = PaperTypography.labelLarge,
                    color = accent
                )
                Spacer(Modifier.height(10.dp))
                AchievementBadge(
                    id = progress.definition.id,
                    unlocked = true,
                    modifier = Modifier.size(96.dp).paperEntrance(70, 10f)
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

private fun achievementAccent(category: AchievementCategory, colors: SudokuColors): Color = when (category) {
    AchievementCategory.SCORE -> Color(0xFFC9971F)
    AchievementCategory.PUZZLES -> colors.accent
    AchievementCategory.STREAK -> colors.hint
    AchievementCategory.SPEED -> Color(0xFF4A82C5)
    AchievementCategory.PRECISION -> colors.sageAccent
    AchievementCategory.MASTERY -> Color(0xFF8C7BB8)
    AchievementCategory.HEX, AchievementCategory.MINI -> colors.sageAccent
}

@Composable
internal fun RankJourney(rank: RankProgress, solved: Int, best: Int?) {
    val c = LocalSudokuColors.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    Panel {
        Row(Modifier.fillMaxWidth().readOnView("rank").clickable { expanded = !expanded }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Caption("Personal rank  ·  ${rank.rank.ordinal + 1} of ${PlayerRank.entries.size}")
                Heading(rank.rank.title)
            }
            UpdateDot(LocalUpdates.current.unread("rank"), "Rank promotion")
            Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                if (expanded) "Hide thresholds" else "Show rank thresholds", tint = c.accent)
        }
        Box(contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth(5f / 6).height(2.dp).background(c.border)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((rank.rank.ordinal + rank.progress).coerceAtMost(5f) / 5f)
                    .background(c.accent))
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PlayerRank.entries.forEach { step ->
                    val current = step == rank.rank
                    val locked = step > rank.rank
                    val status = when { current -> "Current"; locked -> "Locked"; else -> "Completed" }
                    Box(Modifier.weight(1f).clearAndSetSemantics {
                        contentDescription = "${step.title}, ${step.minScore} points, $status"
                    }, contentAlignment = Alignment.Center) {
                        com.paper.sudoku.presentation.global.GradeEmblem(step,
                            Modifier.size(if (current) 52.dp else 38.dp), locked)
                        Icon(when { locked -> Icons.Outlined.Lock; current -> Icons.Outlined.ExpandLess; else -> Icons.Outlined.Check },
                            null, Modifier.align(Alignment.BottomEnd).size(16.dp).background(c.paperElevated, CircleShape),
                            tint = if (locked) c.inkSecondary else c.accent)
                    }
                }
            }
        }
        Track(rank.progress)
        Caption(rank.nextRank?.let { "${rank.pointsToNext.figure()} pts to ${it.title}  ·  ${it.minScore.figure()} pts" }
            ?: "Grandmaster reached · Highest personal rank")
        AnimatedVisibility(expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PlayerRank.entries.forEach { Metric("${it.letter}   ${it.title}", "${it.minScore.figure()} pts") }
                Caption("Lifetime points determine your personal rank. Leaderboard positions are separate.")
            }
        }
        HandDrawnDivider()
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(solved.figure(), style = PaperTypography.titleLarge)
                Caption("Puzzles solved")
            }
            Column(Modifier.weight(1f)) {
                Text(best?.figure() ?: "—", style = PaperTypography.titleLarge)
                Caption("Best 9×9 score")
            }
        }
    }
}

@Composable
internal fun BadgeGallery(state: AchievementUiState?, category: AchievementCategory, select: (AchievementCategory) -> Unit) {
    val all = state?.achievements.orEmpty()
    val c = LocalSudokuColors.current
    var detail by remember { mutableStateOf<String?>(null) }
    Panel {
        Heading("Achievements")
        if (all.isEmpty()) {
            Caption("Badge progress unavailable. Reopen Profile to refresh.")
            return@Panel
        }
        val earned = all.count { it.unlocked }
        Metric("Collection", "$earned / ${all.size} earned")
        Track(earned.toFloat() / all.size, c.correct)
        val updates = LocalUpdates.current
        Selector(AchievementCategory.entries.map { group ->
            val items = all.filter { it.definition.category == group }
            "${group.title}  ·  ${items.count { it.unlocked }}/${items.size}"
        }, category.ordinal, AchievementCategory.entries.filter { updates.unread("award:${it.name}") }
            .map { it.ordinal }.toSet()) { select(AchievementCategory.entries[it]) }
        Crossfade(category, animationSpec = tween(180), label = "Badge category") { group ->
            val badges = all.filter { it.definition.category == group }
            BoxWithConstraints(Modifier.fillMaxWidth().readOnView("award:${group.name}")) {
                val columns = profileGridColumns(maxWidth, 92.dp * LocalDensity.current.fontScale, 3)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    badges.chunked(columns).forEach { row ->
                        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { badge ->
                                val def = badge.definition
                                val tint = achievementAccent(group, c)
                                Column(Modifier.weight(1f).fillMaxHeight().clip(panelShape)
                                    .background(if (badge.unlocked) tint.copy(alpha = .10f) else c.paperSecondary)
                                    .clickable(role = Role.Button) { detail = def.id }.padding(6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    AchievementBadge(def.id, badge.unlocked, Modifier.size(64.dp), badge.fraction)
                                    Text(def.name, style = PaperTypography.labelMedium, textAlign = TextAlign.Center)
                                    Spacer(Modifier.weight(1f))
                                    Caption(when {
                                        badge.unlocked -> "Earned"
                                        badge.current > 0 -> "${formatPoints(badge.current)} / ${formatPoints(def.target)}"
                                        else -> "Locked"
                                    })
                                    Track(if (badge.unlocked) 1f else badge.fraction, tint)
                                }
                            }
                            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
    all.firstOrNull { it.definition.id == detail }?.let { AchievementDetailDialog(it) { detail = null } }
}
