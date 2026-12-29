package com.paper.sudoku.presentation.profile

import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.UpdateDot
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.achievements.*
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.theme.*
import java.text.NumberFormat

internal fun Int.figure() = NumberFormat.getIntegerInstance().format(this)
internal val panelShape = RoundedCornerShape(6.dp)

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val c = LocalSudokuColors.current
    Surface(Modifier.fillMaxWidth(), shape = panelShape, color = c.paperElevated,
        contentColor = c.ink, border = BorderStroke(1.dp, c.border)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
internal fun Heading(title: String) = Text(title, Modifier.semantics { heading() },
    style = PaperTypography.titleLarge, color = LocalSudokuColors.current.ink)

@Composable
internal fun Caption(text: String) = Text(text, style = PaperTypography.bodySmall,
    color = LocalSudokuColors.current.inkSecondary)

@Composable
internal fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = PaperTypography.bodyMedium, color = LocalSudokuColors.current.inkSecondary)
        Text(value, Modifier.weight(1f), textAlign = TextAlign.End, style = PaperTypography.titleSmall)
    }
}

@Composable
internal fun Track(fraction: Float, tint: Color = LocalSudokuColors.current.accent) {
    val fill by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(350), label = "Progress")
    Box(Modifier.fillMaxWidth().height(6.dp).clip(panelShape).background(LocalSudokuColors.current.paperSecondary)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fill).background(tint, panelShape))
    }
}

@Composable
internal fun Selector(labels: List<String>, index: Int, unread: Set<Int> = emptySet(), select: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val c = LocalSudokuColors.current
    Box {
        Row(Modifier.fillMaxWidth().clip(panelShape).background(c.paperSecondary)
            .clickable(role = Role.Button) { open = true }.heightIn(min = 48.dp).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(labels[index], Modifier.weight(1f), style = PaperTypography.titleMedium, color = c.ink)
            UpdateDot(unread.isNotEmpty(), "Updates in menu")
            Icon(Icons.Outlined.ExpandMore, "Choose", tint = c.accent)
        }
        DropdownMenu(open, { open = false }, shape = panelShape) {
            labels.forEachIndexed { i, title ->
                DropdownMenuItem(text = { Text(title, color = if (i == index) c.accent else c.ink) },
                    trailingIcon = { UpdateDot(i in unread, title) },
                    onClick = { select(i); open = false })
            }
        }
    }
}

@Composable
internal fun Segments(labels: List<String>, index: Int, unread: Set<Int> = emptySet(), select: (Int) -> Unit) {
    val c = LocalSudokuColors.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < (88 * labels.size).dp * LocalDensity.current.fontScale) {
            Selector(labels, index, unread, select)
        } else {
            Row(Modifier.fillMaxWidth().background(c.paperElevated, panelShape).border(1.dp, c.border, panelShape)
                .padding(4.dp).height(IntrinsicSize.Min)) {
                labels.forEachIndexed { i, title ->
                    Box(Modifier.weight(1f).fillMaxHeight().clip(panelShape)
                        .background(if (index == i) c.accent else Color.Transparent)
                        .selectable(index == i, role = Role.Tab) { select(i) }.heightIn(min = 48.dp),
                        contentAlignment = Alignment.Center) {
                        UpdateDot(i in unread, title, Modifier.align(Alignment.TopEnd).padding(4.dp))
                        Text(title, color = if (index == i) c.onAccent else c.ink,
                            textAlign = TextAlign.Center, style = PaperTypography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
internal fun Dashboard(overview: StatisticsOverview, stats: ProfileStatistics, history: ProfileHistory?,
                       achievements: AchievementUiState?, owner: String?, purchased: Boolean, shop: () -> Unit) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    var mode by rememberSaveable { mutableStateOf(ProfileMode.CLASSIC) }
    var category by rememberSaveable { mutableStateOf(AchievementCategory.SCORE) }
    RankJourney(achievements?.rank ?: RankProgress.from(overview.totalScore),
        overview.totalCompleted + stats.mini.completed + stats.hex.completed,
        overview.highestSingleScore.takeIf { overview.totalCompleted > 0 })
    val updates = LocalUpdates.current
    val sections = if (com.paper.sudoku.BuildConfig.BATTLE_ENABLED) listOf("Activity", "Games", "Awards", "Battle")
        else listOf("Activity", "Games", "Awards")
    Segments(sections, section, buildSet {
        if (updates.unread("daily")) add(0)
        if (updates.any("game:")) add(1)
        if (updates.any("award:") || updates.unread("medal")) add(2)
        if (sections.size == 4 && updates.any("battle:")) add(3)
    }) { section = it }
    val medals = rememberMedals(owner, section == 2)
    val state = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    Crossfade(section, animationSpec = tween(180), label = "Profile section") { page ->
        state.SaveableStateProvider(page) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                when (page) {
                    0 -> ActivityPanel(overview, history)
                    1 -> GamePanel(stats, history, mode, { mode = it }, purchased, shop) {
                        category = it
                        section = 2
                    }
                    3 -> com.paper.sudoku.presentation.battle.ProfileBattle()
                    2 -> {
                        PlayAchievements(owner)
                        BadgeGallery(achievements, category) { category = it }
                        MedalCollection(medals)
                    }
                }
            }
        }
    }
}
