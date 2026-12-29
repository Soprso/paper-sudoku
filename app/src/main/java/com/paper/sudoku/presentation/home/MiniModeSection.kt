package com.paper.sudoku.presentation.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.paper.sudoku.data.repository.BoardEntry
import com.paper.sudoku.data.repository.BoardHistory
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor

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
    JournalGrid(2) { index, modifier ->
        if (index == 0) {
            NumberedModeCard(history, expanded, onPlay, {
                expanded = true
                onAcknowledge()
            }, modifier)
        } else {
            NumberedModeCard(hexHistory, hexExpanded, { hexHistory?.current?.let(onChooseHex) }, {
                hexExpanded = true
                onExpandHex()
            }, modifier, hex = true)
        }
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
    val tone = if (hex) HomeTone.Violet else HomeTone.Blue
    val current = history?.current
    val detail = if (hex) "4 × 4 boxes · 1–9, A–G" else "6 × 6 · Digits 1–6"
    JournalBoardCard(
        modifier = modifier.testTag(if (hex) "hex-mode-card" else "mini-mode-card"),
        title = if (hex) "16×16 Sudoku" else "Mini Sudoku",
        tone = tone, completed = history?.completed, chapter = history?.chapter,
        percent = history?.chapterPercent, board = current?.number,
        action = when (current?.status) {
            GameStatus.IN_PROGRESS -> "Resume"
            GameStatus.FAILED -> "Retry"
            else -> "Play"
        },
        detail = if (history?.showNew == true) "New · $detail" else detail,
        previousChapterComplete = history != null && history.chapter > 1 &&
            ((history.chapter - 2) * 10 + 1..(history.chapter - 1) * 10).all { number ->
                number <= history.legacyCompleted ||
                    history.boards.any { it.number == number && it.status == GameStatus.COMPLETED }
            },
        expanded = expanded, onPlay = onPlay, onExpand = onExpand
    ) { preview ->
        if (hex) HexPreview(preview, tone.foreground()) else MiniPreview(preview, tone.foreground())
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
        PaperDialogCard(Modifier.fillMaxWidth().safeDrawingPadding().padding(horizontal = 20.dp), contentPadding = PaddingValues(20.dp)) {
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
        Modifier.fillMaxWidth().clip(SmallActionShape)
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
