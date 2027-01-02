package com.paper.sudoku.presentation.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.paperEntrance
import com.paper.sudoku.presentation.components.paperPress
import com.paper.sudoku.presentation.theme.PaperTypography

internal fun journalColumns(availableDp: Float, fontScale: Float) =
    if (availableDp >= 312f * fontScale.coerceAtLeast(1f)) 2 else 1

/** Keep each pair level without fixing its height or constraining accessibility text. */
@Composable
internal fun JournalGrid(count: Int, card: @Composable (Int, Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = journalColumns(maxWidth.value, LocalDensity.current.fontScale)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (first in 0 until count step columns) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for (i in first until minOf(first + columns, count)) {
                        card(i, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
internal fun JournalBoardCard(
    modifier: Modifier,
    title: String,
    tone: HomeTone,
    completed: Int?,
    chapter: Int?,
    percent: Int?,
    board: Int?,
    action: String,
    expanded: Boolean,
    previousChapterComplete: Boolean,
    onPlay: () -> Unit,
    onExpand: () -> Unit,
    detail: String? = null,
    illustration: @Composable (Modifier) -> Unit
) {
    val tint = tone.foreground()
    val onTint = if (com.paper.sudoku.presentation.theme.LocalSudokuColors.current.isDark) Color(0xFF181529) else Color.White
    val ink = homeSupportingInk()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val rotation = animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "boards")
    HomeCard(
        tone = tone,
        modifier = modifier.clickable(
            enabled = board != null, interactionSource = source, indication = null,
            role = Role.Button, onClickLabel = "$action $title board $board", onClick = onPlay
        ).paperPress(pressed, .977f),
        contentPadding = PaddingValues(12.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                illustration(Modifier.size(41.dp))
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = if (detail == null) PaperTypography.titleMedium else PaperTypography.titleSmall,
                        color = tint)
                    Text(completed?.let { "$it completed" } ?: "Loading…",
                        style = PaperTypography.bodySmall, color = ink)
                }
            }
            if (detail != null) {
                Spacer(Modifier.height(4.dp))
                Text(detail, style = PaperTypography.bodySmall, color = ink)
            }
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.height(9.dp))
            ChapterTrack(chapter, percent, tint, previousChapterComplete)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.weight(1f).heightIn(min = 48.dp).enamel(tint)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(Icons.Outlined.PlayArrow, null, Modifier.size(18.dp), tint = onTint)
                    Column {
                        Text(action, style = PaperTypography.labelMedium, color = onTint, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        Text("Board ${board ?: "…"}", style = PaperTypography.labelMedium.copy(
                            fontSize = 12.sp, letterSpacing = 0.sp), color = onTint)
                    }
                }
                Row(Modifier.size(48.dp).clip(SmallActionShape)
                    .border(1.dp, tint.copy(alpha = .3f), SmallActionShape)
                    .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    .clickable(enabled = chapter != null, role = Role.Button, onClick = onExpand),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.GridView, "Expand $title board progress", Modifier.size(19.dp), tint)
                    Icon(Icons.Outlined.KeyboardArrowDown, null,
                        Modifier.size(16.dp).graphicsLayer { rotationZ = rotation.value }, tint)
                }
            }
        }
    }
}

@Composable
private fun ChapterTrack(chapter: Int?, percent: Int?, tint: Color, previousChapterComplete: Boolean) {
    val ink = homeSupportingInk()
    val style = PaperTypography.labelMedium.copy(letterSpacing = .1.sp)
    val fill = remember { Animatable(0f) }
    var lastChapter by rememberSaveable { mutableStateOf(chapter) }
    val seal = remember { Animatable(0f) }
    LaunchedEffect(chapter, previousChapterComplete) {
        val prior = lastChapter
        if (chapter == null) return@LaunchedEffect
        lastChapter = chapter
        seal.snapTo(0f)
        if (prior != null && chapter == prior + 1 && previousChapterComplete) {
            seal.animateTo(1f, tween(175))
            seal.animateTo(0f, tween(200, delayMillis = 650))
        }
    }
    LaunchedEffect(chapter, percent) {
        fill.animateTo((percent ?: 0).coerceIn(0, 100) / 100f, tween(630))
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            Text("Chapter ${chapter ?: "…"}", Modifier.graphicsLayer { alpha = 1f - seal.value },
                style = style, color = ink)
            if (chapter != null && seal.value > 0f) {
                Row(Modifier.graphicsLayer { alpha = seal.value; scaleX = .9f + .1f * seal.value; scaleY = scaleX }
                    .clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Check, null, Modifier.size(16.dp), tint = tint)
                    Text("Chapter ${chapter - 1}", style = style, color = tint)
                }
            }
        }
        Text(percent?.let { "$it%" } ?: "–", style = style, color = tint)
    }
    Spacer(Modifier.height(5.dp))
    // Both repositories use ten boards per chapter. A dash is a board, not a score.
    Canvas(Modifier.fillMaxWidth().height(6.dp).semantics {
        if (percent != null) progressBarRangeInfo = ProgressBarRangeInfo(percent.coerceIn(0, 100) / 100f, 0f..1f)
    }) {
        val gap = 2.dp.toPx()
        val width = ((size.width - gap * 9) / 10).coerceAtLeast(0f)
        val corner = CornerRadius(3.dp.toPx())
        repeat(10) { i ->
            val origin = Offset(i * (width + gap), 0f)
            drawRoundRect(tint.copy(alpha = .18f), origin, Size(width, size.height), corner)
            val p = (fill.value * 10 - i).coerceIn(0f, 1f)
            if (p > 0) {
                drawRoundRect(tint, origin, Size(width * p, size.height), corner)
                drawRoundRect(Color.White.copy(.32f), origin, Size(width * p, size.height * .38f), corner)
            }
        }
    }
}
