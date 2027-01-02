package com.paper.sudoku.presentation.game

import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.PaperDialogShape
import android.animation.ValueAnimator
import android.graphics.Paint
import android.os.SystemClock
import android.view.Window
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import com.paper.sudoku.presentation.game.studio.LocalBoardShape
import com.paper.sudoku.presentation.game.studio.LocalBoardPalette
import com.paper.sudoku.presentation.game.studio.regionGrid
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
internal fun sightAction(vm: GameViewModel, state: GameUiState, uid: String?, onReveal: () -> Unit,
    login: () -> Unit): SightAction? {
    if (!vm.sightAvailable(state)) return null
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val host = LocalActivity.current?.window
    var confirm by remember(uid, state.boardLoadId) { mutableStateOf(false) }
    var reveal by remember(host, uid, state.boardLoadId) { mutableStateOf<SightReveal?>(null) }
    var failed by remember(uid) { mutableStateOf(false) }
    val wallet by vm.sightBalances.collectAsStateWithLifecycle()
    val current = wallet?.takeIf { it.uid == uid }
    val balance = current?.count
    DisposableEffect(host, lifecycle, uid, state.boardLoadId) {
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
        AlertDialog(shape = PaperDialogShape, onDismissRequest = ::close, title = { Text("Future Sight") },
            text = { Text(when {
                failed -> "The reveal was interrupted. Check your balance before trying again. An authorized use may already have been counted."
                current == null -> "Checking your Future Sight balance…"
                balance == null -> "Your balance is unavailable. Check your connection and retry."
                !canSpend -> "You’ve used all your Future Sight credits. You can keep solving as usual."
                else -> "Reveal the entire solution for 3 seconds? This uses 1 of $balance credits and counts as assistance. The timer keeps running."
            }) },
            confirmButton = {
                if (current != null && balance == null && uid != null) {
                    TextButton(shape = SmallActionShape, onClick = { vm.refreshSight(uid); close() }) { Text("Retry") }
                } else if (canSpend) TextButton(shape = SmallActionShape, onClick = {
                    if (confirm && reveal == null && uid != null && lifecycle.currentState == Lifecycle.State.RESUMED) {
                        confirm = false
                        reveal = if (host != null) vm.prepareSight(uid) else null
                        failed = reveal == null
                    }
                }) { Text("Reveal") }
            },
            dismissButton = { TextButton(shape = SmallActionShape, onClick = ::close) { Text(if (canSpend) "Cancel" else "Close") } })
    }
    if (host != null) reveal?.let { active ->
        SightDialog(host, active, state, lifecycle, onReveal) { error ->
            active.finish()
            reveal = null
            failed = error
        }
    }
    val viewed = com.paper.sudoku.presentation.components.LocalViewed.current
    return SightAction(if (uid == null) "🔒" else balance?.toString() ?: if (current == null) "…" else "—") {
        if (uid == null) login() else if (reveal == null && !failed) { confirm = true; viewed("eye") }
    }
}

/** A separate modal surface keeps touch, keyboard, accessibility and Back off
 * the live game. No solved cells enter SudokuBoard or the gameplay event stream. */
@Composable
internal fun SightDialog(host: Window, active: SightReveal, state: GameUiState, lifecycle: Lifecycle,
    onReveal: () -> Unit, done: (Boolean) -> Unit) {
    var guard by remember(host, active) { mutableStateOf<SightWindowGuard?>(null) }
    DisposableEffect(host, active) {
        val protection = SightWindowGuard(host)
        guard = protection
        onDispose {
            active.finish()
            protection.close()
        }
    }
    val protection = guard ?: return
    Dialog(onDismissRequest = {}, properties = DialogProperties(
        dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false,
        securePolicy = SecureFlagPolicy.SecureOn
    )) {
        val dialog = (LocalView.current.parent as? DialogWindowProvider)?.window
        var secured by remember(protection, dialog) { mutableStateOf(false) }
        LaunchedEffect(protection, dialog) {
            if (dialog != null && protection.bind(dialog)) secured = true
            else done(true)
        }
        if (!secured) return@Dialog
        val colors = LocalSudokuColors.current
        val regions = LocalBoardPalette.current?.regions
        val accent = violet(colors.isDark)
        val focused = LocalWindowInfo.current.isWindowFocused
        val motion = remember { ValueAnimator.areAnimatorsEnabled() }
        val scan = remember(active) { Animatable(if (motion) 0f else 1f) }
        var started by remember(active) { mutableStateOf(false) }
        var authorized by remember(active) { mutableStateOf(false) }
        LaunchedEffect(focused, active) {
            if (focused) {
                started = true
                if (motion) scan.animateTo(1f, tween(330))
                if (!protection.isProtected() || lifecycle.currentState != Lifecycle.State.RESUMED ||
                    !active.authorize()) return@LaunchedEffect done(true)
                authorized = true
            } else if (started) {
                active.finish()
                done(false)
            }
        }
        var remaining by remember { mutableLongStateOf(-1L) }
        LaunchedEffect(focused, remaining < 0L) {
            if (remaining < 0) return@LaunchedEffect
            if (!focused) return@LaunchedEffect
            if (remaining == 0L) return@LaunchedEffect done(true)
            onReveal()
            while (focused && remaining > 0L) {
                withFrameNanos { remaining = active.remaining(SystemClock::elapsedRealtime) }
            }
            done(false)
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.paper.copy(alpha = .97f)).safeDrawingPadding(),
            contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth - 12.dp, maxHeight - 84.dp).coerceAtLeast(1.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (!authorized) "Checking Future Sight…" else "Future Sight  ·  ${((remaining.takeIf { it >= 0 } ?: 3000L) + 999) / 1000}s",
                    style = PaperTypography.titleMedium, color = accent)
                Spacer(Modifier.height(10.dp))
                val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
                val g = active.geometry
                val labels = remember(active) { active.digits.map(g::symbol) }
                Canvas(Modifier.size(side).then(if (regions != null) Modifier.clip(LocalBoardShape.current) else Modifier).border(4.dp, accent.copy(alpha = .16f), LocalBoardShape.current)
                    .border(1.dp, accent.copy(alpha = .58f), LocalBoardShape.current)) {
                    if (!focused || !protection.isProtected() ||
                        lifecycle.currentState != Lifecycle.State.RESUMED || remaining == 0L) return@Canvas
                    val cell = size.width / g.size
                    paint.textSize = cell * .64f
                    val baseline = (cell - paint.descent() - paint.ascent()) / 2
                    drawRect(colors.paperElevated)
                    if (regions != null) {
                        for (box in g.boxes) {
                            val i = box.first()
                            drawRect(regions[g, i].gridBackground, Offset(g.col(i)*cell, g.row(i)*cell),
                                androidx.compose.ui.geometry.Size(g.boxWidth*cell, g.boxHeight*cell))
                        }
                        regionGrid(regions, g)
                    } else for (i in 0..g.size) {
                        val pos = i * cell
                        fun weight(n: Int) = if (i % n == 0) 2.dp.toPx() else .55.dp.toPx()
                        drawLine(colors.lineThick, Offset(pos, 0f), Offset(pos, size.height), weight(g.boxWidth))
                        drawLine(colors.lineThick, Offset(0f, pos), Offset(size.width, pos), weight(g.boxHeight))
                    }
                    // No solution pixels before the authenticated receipt.
                    if (!authorized) {
                        for (i in g.indices) {
                            val value = state.cells[i].value
                            if (value == 0) continue
                            paint.color = (regions?.get(g, i)?.fixedClue ?: colors.ink).toArgb()
                            drawContext.canvas.nativeCanvas.drawText(g.symbol(value), (g.col(i) + .5f) * cell,
                                g.row(i) * cell + baseline, paint)
                        }
                        val y = scan.value * (size.height + 2 * cell) - cell
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, accent.copy(alpha = if (regions == null) .22f else .07f),
                            Color.Transparent), y - cell, y + cell))
                        return@Canvas
                    }
                    val left = runCatching { active.remaining(SystemClock::elapsedRealtime) }.getOrDefault(0L)
                    if (remaining < 0) remaining = left
                    if (left == 0L) return@Canvas
                    val alpha = if (motion) (left / 115f).coerceAtMost(1f) else 1f
                    for (i in g.indices) {
                        val tone = regions?.get(g, i)
                        paint.color = (if (state.cells[i].given) tone?.fixedClue ?: colors.ink
                            else (tone?.hint ?: accent).copy(alpha = alpha)).toArgb()
                        drawContext.canvas.nativeCanvas.drawText(labels[i], (g.col(i) + .5f) * cell,
                            g.row(i) * cell + baseline, paint)
                    }
                }
                Canvas(Modifier.width(side).height(4.dp)) {
                    drawRect(accent, size = size.copy(width = size.width * remaining.coerceAtLeast(0) / 3000f))
                }
            }
        }
    }
}
