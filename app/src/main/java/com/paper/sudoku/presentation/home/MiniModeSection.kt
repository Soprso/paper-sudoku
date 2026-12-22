package com.paper.sudoku.presentation.home

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paper.sudoku.data.repository.BoardEntry
import com.paper.sudoku.data.repository.BoardHistory
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor

/** Exactly the Classic grid's two weights, 12dp gutter and intrinsic sizing.
 */
@Composable
internal fun NumberedModesSection(
    hexHistory: BoardHistory?,
    onChooseHex: (BoardEntry) -> Unit,
    onExpandHex: () -> Unit,
    history: BoardHistory?,
    onPlay: () -> Unit,
    onChooseBoard: (BoardEntry) -> Unit,
    onAcknowledge: () -> Unit
) {
    var hexExpanded by rememberSaveable(hexHistory?.owner) { mutableStateOf(false) }
    var expanded by rememberSaveable(history?.owner) { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        NumberedModeCard(history, expanded, onPlay, {
            expanded = true
            onAcknowledge()
        }, Modifier.weight(1f).fillMaxHeight())
        NumberedModeCard(hexHistory, hexExpanded, { hexHistory?.current?.let(onChooseHex) }, {
            hexExpanded = true
            onExpandHex()
        }, Modifier.weight(1f).fillMaxHeight(), hex = true)
    }
    if (hexExpanded && hexHistory != null) {
        BoardPicker(hexHistory, onDismiss = { hexExpanded = false }, onSelect = {
            hexExpanded = false
            onChooseHex(it)
        }, hex = true)
    }
    if (expanded && history != null) {
        BoardPicker(history, onDismiss = { expanded = false }, onSelect = {
            expanded = false
            onChooseBoard(it)
        })
    }
}

@Composable
private fun NumberedModeCard(
    history: BoardHistory?,
    expanded: Boolean,
    onPlay: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier,
    hex: Boolean = false
) {
    val title = if (hex) "16×16 Sudoku" else "Mini Sudoku"
    val colors = LocalSudokuColors.current
    val tone = if (hex) HomeTone.Violet else HomeTone.Blue
    val tint = tone.foreground()
    val supportingInk = homeSupportingInk()
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.985f else 1f, tween(120), label = "mini-card-scale")
    HomeCard(
        tone = tone,
        modifier = modifier.testTag(if (hex) "hex-mode-card" else "mini-mode-card").scale(scale)
            .clickable(enabled = history != null, interactionSource = source, indication = null,
                role = Role.Button, onClick = onPlay),
        contentPadding = PaddingValues(0.dp)
    ) {
        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (hex) HexPreview(accent = tint)
                    else MiniPreview(accent = tint)
                    Text(title, style = PaperTypography.titleMedium, color = tint)
                    Text(if (hex) "4 × 4 boxes · 1–9, A–G" else "6 × 6 · Digits 1–6", style = PaperTypography.bodySmall, color = supportingInk)
                    Text(history?.let { "${it.completed} completed" } ?: "Loading progress…",
                         style = PaperTypography.bodySmall, color = supportingInk)
                }
                LinearProgressIndicator(
                    progress = { (history?.chapterPercent ?: 0) / 100f },
                    modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape),
                    color = tint, trackColor = colors.paperSecondary,
                    strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {}
                )
                Text("Chapter ${history?.chapter ?: 1} · ${history?.chapterPercent ?: 0}%",
                    style = PaperTypography.labelSmall, color = supportingInk)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val current = history?.current
                    Column(Modifier.weight(1f)) {
                        Text("${when (current?.status) {
                            GameStatus.IN_PROGRESS -> "Resume"
                            GameStatus.FAILED -> "Retry"
                            else -> "Play"
                        }}\nBoard ${current?.number ?: "…"}",
                            style = PaperTypography.labelMedium,
                            color = tint,
                            minLines = 2)
                    }
                    IconButton(
                        onClick = onExpand, enabled = history != null,
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                            .background(tint.copy(alpha = 0.12f))
                            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                    ) {
                        Icon(Icons.Outlined.KeyboardArrowDown, "Expand $title board progress",
                            tint = tint, modifier = Modifier.size(26.dp))
                    }
                }
            }
            if (history?.showNew == true) NewRibbon(Modifier.align(Alignment.TopEnd))
        }
    }
}

/** The rotated strip extends past both corner edges and is clipped by the card.
 * It lives in the empty space to the right of the 48dp illustration. */
@Composable
private fun NewRibbon(modifier: Modifier) {
    val colors = LocalSudokuColors.current
    val tint = colors.sageAccent
    Box(modifier.size(68.dp)) {
        Box(
            Modifier.align(Alignment.TopEnd).offset(x = 23.dp, y = 17.dp)
                .graphicsLayer { rotationZ = 45f }
                .requiredWidth(104.dp).height(22.dp).shadow(2.dp)
                .background(tint),
            contentAlignment = Alignment.Center
        ) {
            Text("NEW", color = if (colors.isDark) colors.paper else Color.White,
                style = PaperTypography.labelSmall.copy(fontWeight = FontWeight.Bold))
        }
    }
}

@Composable
private fun BoardPicker(
    history: BoardHistory,
    onDismiss: () -> Unit,
    onSelect: (BoardEntry) -> Unit,
    hex: Boolean = false
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PaperCard(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentPadding = PaddingValues(20.dp)) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (hex) HexPreview() else MiniPreview(Modifier.size(46.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (hex) "16×16 Sudoku boards" else "Mini Sudoku boards", style = PaperTypography.titleLarge, color = colors.sageAccent)
                        Text("${history.completed} completed · One collection",
                            style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Outlined.Close, if (hex) "Close 16×16 board progress" else "Close Mini board progress", tint = colors.inkSecondary)
                    }
                }
                if (history.legacyCompleted > 0) {
                    Spacer(Modifier.height(10.dp))
                    Text("${history.legacyCompleted} earlier completions are included in your totals. " +
                        "Their original boards were not saved and cannot be replayed.",
                        style = PaperTypography.bodySmall, color = colors.inkSecondary)
                }
                Spacer(Modifier.height(12.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 390.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items((history.boards + history.next).asReversed(), key = { it.key }) { board ->
                        BoardRow(board) { onSelect(board) }
                    }
                }
            }
        }
    }
}

@Composable
private fun BoardRow(board: BoardEntry, onSelect: () -> Unit) {
    val colors = LocalSudokuColors.current
    val tint = difficultyColor(board.difficulty)
    val completed = board.status == GameStatus.COMPLETED
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (completed) colors.sageAccentSoft else colors.paperSecondary.copy(alpha = 0.65f))
            .clickable(role = Role.Button, onClickLabel = when {
                completed -> "Replay Board ${board.number}"
                board.status != null -> "Resume Board ${board.number}"
                else -> "Start Board ${board.number}"
            }, onClick = onSelect).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Board ${board.number}", Modifier.weight(1f), style = PaperTypography.titleMedium, color = colors.ink)
            Text(board.difficulty.displayName, style = PaperTypography.labelMedium, color = tint)
        }
        Text(when (board.status) {
            GameStatus.COMPLETED -> "Completed · Replay"
            GameStatus.IN_PROGRESS -> "In progress · ${board.progress}% · Resume"
            GameStatus.FAILED -> "Mistake limit reached · Retry"
            else -> "Not started · Play next"
        }, style = PaperTypography.bodySmall, color = colors.inkSecondary)
        if (board.status != null && !completed) {
            LinearProgressIndicator(progress = { board.progress / 100f },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(CircleShape),
                color = tint, trackColor = colors.paper, gapSize = 0.dp, drawStopIndicator = {})
        }
        board.score?.let {
            Text("$it points${if (completed) " · Replay does not add points" else " so far"}",
                style = PaperTypography.labelSmall, color = colors.inkSecondary)
        }
    }
}

@Composable
private fun HexPreview(
    modifier: Modifier = Modifier,
    accent: Color = LocalSudokuColors.current.sageAccent
) {
    val measurer = rememberTextMeasurer()
    val symbolStyle = PaperTypography.labelSmall.copy(color = accent)
    Box(modifier.size(48.dp).clip(RoundedCornerShape(6.dp)).background(accent.copy(alpha = 0.12f))) {
        Canvas(Modifier.matchParentSize()) {
            val edge = size.width / 16f
            for (i in 0..16) {
                val pos = edge * i
                val major = i % 4 == 0
                drawLine(
                    accent.copy(alpha = if (major) 0.70f else 0.23f),
                    Offset(pos, 0f), Offset(pos, size.height),
                    if (major) 0.8.dp.toPx() else 0.3.dp.toPx()
                )
                drawLine(
                    accent.copy(alpha = if (major) 0.70f else 0.23f),
                    Offset(0f, pos), Offset(size.width, pos),
                    if (major) 0.8.dp.toPx() else 0.3.dp.toPx()
                )
            }
            // Sparse clues from a valid 4×4-box pattern; decorative, not a game.
            for (row in 0 until 16) {
                for (col in 0 until 16) {
                    if ((row * 7 + col * 3) % 11 != 0) continue
                    val value = (row * 4 + row / 4 + col) % 16
                    val symbol = "123456789ABCDEFG"[value].toString()
                    val text = measurer.measure(symbol, symbolStyle.copy(fontSize = (edge * 0.8f).toSp()))
                    drawText(text, topLeft = Offset(
                        (col + 0.5f) * edge - text.size.width / 2,
                        (row + 0.5f) * edge - text.size.height / 2
                    ))
                }
            }
        }
    }
}
