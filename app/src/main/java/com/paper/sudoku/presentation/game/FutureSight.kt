package com.paper.sudoku.presentation.game

import android.animation.ValueAnimator
import android.graphics.Paint
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paper.sudoku.data.repository.SightReveal
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

internal val sightEye by lazy {
    ImageVector.Builder("Future Sight", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f,
            strokeLineJoin = StrokeJoin.Round, strokeLineCap = StrokeCap.Round) {
            moveTo(1.5f, 13f); quadTo(12f, -1f, 22.5f, 13f)
            quadTo(12f, 27f, 1.5f, 13f); close()
            moveTo(12f, 9f); lineTo(14.8f, 13f); lineTo(12f, 17f); lineTo(9.2f, 13f); close()
            moveTo(12f, 1f); verticalLineTo(3.5f)
            moveTo(5f, 3f); lineTo(6.3f, 5f); moveTo(19f, 3f); lineTo(17.7f, 5f)
        }
    }.build()
}

internal class SightAction(val badge: String, val open: () -> Unit)
internal fun violet(dark: Boolean) = if (dark) Color(0xFFD0B2FF) else Color(0xFF7144AE)

@Composable
internal fun sightAction(vm: GameViewModel, state: GameUiState, uid: String?, login: () -> Unit): SightAction? {
    if (!vm.sightAvailable(state)) return null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var confirm by remember(uid, state.boardLoadId) { mutableStateOf(false) }
    var reveal by remember(uid, state.boardLoadId) { mutableStateOf<SightReveal?>(null) }
    var failed by remember(uid) { mutableStateOf(false) }
    val balance = remember(uid, reveal, confirm) { uid?.let(vm::sightBalance) }
    DisposableEffect(lifecycle, uid, state.boardLoadId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                reveal?.finish()
                reveal = null
                confirm = false
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); reveal?.finish() }
    }
    if (confirm || failed) {
        val canSpend = !failed && balance != null && balance > 0
        fun close() { confirm = false; failed = false }
        AlertDialog(onDismissRequest = ::close, title = { Text("Future Sight") },
            text = { Text(when {
                failed -> "Unable to start. Check your account and try again."
                !canSpend -> "No Future Sight uses available."
                else -> "Reveal the entire solution for 3 seconds? This uses 1 of $balance credits and counts as assistance. The timer keeps running."
            }) },
            confirmButton = {
                if (canSpend) TextButton(onClick = {
                    if (confirm && reveal == null && uid != null && lifecycle.currentState == Lifecycle.State.RESUMED) {
                        confirm = false
                        reveal = vm.prepareSight(uid)
                        failed = reveal == null
                    }
                }) { Text("Reveal") }
            },
            dismissButton = { TextButton(onClick = ::close) { Text(if (canSpend) "Cancel" else "Close") } })
    }
    reveal?.let { active ->
        SightDialog(active, state, lifecycle) { error ->
            active.finish()
            reveal = null
            failed = error
        }
    }
    return SightAction(balance?.toString() ?: "🔒") {
        if (uid == null) login() else if (reveal == null && !failed) confirm = true
    }
}

/** A separate modal surface keeps touch, keyboard, accessibility and Back off
 * the live game. No solved cells enter SudokuBoard or the gameplay event stream. */
@Composable
private fun SightDialog(active: SightReveal, state: GameUiState, lifecycle: Lifecycle, done: (Boolean) -> Unit) {
    Dialog(onDismissRequest = {}, properties = DialogProperties(
        dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false,
        securePolicy = SecureFlagPolicy.SecureOn
    )) {
        val colors = LocalSudokuColors.current
        val accent = violet(colors.isDark)
        val focused = LocalWindowInfo.current.isWindowFocused
        val motion = remember { ValueAnimator.areAnimatorsEnabled() }
        var remaining by remember { mutableLongStateOf(-1L) }
        LaunchedEffect(focused, remaining < 0L) {
            if (remaining < 0) return@LaunchedEffect
            if (remaining == 0L) return@LaunchedEffect done(true)
            while (focused && remaining > 0L) {
                withFrameNanos { remaining = active.remaining(SystemClock::elapsedRealtime) }
            }
            done(false)
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.paper.copy(alpha = .97f)),
            contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth - 12.dp, maxHeight - 84.dp).coerceAtLeast(1.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Future Sight  ·  ${((remaining.takeIf { it >= 0 } ?: 3000L) + 999) / 1000}s",
                    style = PaperTypography.titleMedium, color = accent)
                Spacer(Modifier.height(10.dp))
                val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
                val g = active.geometry
                val labels = remember(active) { active.digits.map(g::symbol) }
                Canvas(Modifier.size(side)) {
                    if (!focused || lifecycle.currentState != Lifecycle.State.RESUMED || remaining == 0L) return@Canvas
                    val cell = size.width / g.size
                    paint.textSize = cell * .64f
                    val baseline = (cell - paint.descent() - paint.ascent()) / 2
                    drawRect(colors.paperElevated)
                    for (i in 0..g.size) {
                        val pos = i * cell
                        fun weight(n: Int) = if (i % n == 0) 2.dp.toPx() else .55.dp.toPx()
                        drawLine(colors.lineThick, Offset(pos, 0f), Offset(pos, size.height), weight(g.boxWidth))
                        drawLine(colors.lineThick, Offset(0f, pos), Offset(size.width, pos), weight(g.boxHeight))
                    }
                    // No debit until the secure window is focused and the whole board is laid out.
                    val left = runCatching { active.remaining(SystemClock::elapsedRealtime) }.getOrDefault(0L)
                    if (remaining < 0) remaining = left
                    if (left == 0L) return@Canvas
                    val alpha = if (motion) (left / 180f).coerceAtMost(1f) else 1f
                    for (i in g.indices) {
                        paint.color = (if (state.cells[i].given) colors.ink else accent.copy(alpha = alpha)).toArgb()
                        drawContext.canvas.nativeCanvas.drawText(labels[i], (g.col(i) + .5f) * cell,
                            g.row(i) * cell + baseline, paint)
                    }
                    if (motion && left > 2200) {
                        val y = (3000 - left) / 800f * (size.height + 4 * cell) - 2 * cell
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = .16f),
                            Color.Transparent), y - cell, y + cell))
                    }
                }
                Canvas(Modifier.width(side).height(4.dp)) {
                    drawRect(accent, size = size.copy(width = size.width * remaining.coerceAtLeast(0) / 3000f))
                }
            }
        }
    }
}
