package com.paper.sudoku.presentation.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.paper.sudoku.data.preferences.Updates
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.theme.*
import kotlinx.coroutines.delay

internal val LocalUpdates = compositionLocalOf { Updates("") }
internal val LocalViewed = compositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun UpdateDot(show: Boolean, label: String, modifier: Modifier = Modifier) {
    if (!show) return
    val scale = remember { Animatable(.55f) }
    LaunchedEffect(Unit) { scale.animateTo(1f, tween(170)) }
    Box(modifier.size(10.dp).scale(scale.value).background(Color(0xFFD72C44), CircleShape)
        .border(1.dp, LocalSudokuColors.current.paperElevated, CircleShape)
        .semantics { contentDescription = "Unread: $label"; liveRegion = LiveRegionMode.Polite })
}

/** A composed but offscreen panel, outgoing crossfade or paused screen isn't a view. */
@Composable
internal fun Modifier.readOnView(topic: String): Modifier {
    val updates = LocalUpdates.current
    if (!updates.unread(topic)) return this
    val audio = com.paper.sudoku.util.LocalUiAudio.current
    val viewed by rememberUpdatedState(LocalViewed.current)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var visible by remember(topic) { mutableStateOf(false) }
    LaunchedEffect(visible, lifecycle, updates.owner, topic, updates.value(topic)) {
        if (visible && lifecycle == Lifecycle.State.RESUMED) {
            delay(550)
            if (topic == "rank") audio?.play(com.paper.sudoku.util.Cue.Promotion)
            viewed(topic)
        }
    }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 60.dp.toPx() }
    return onGloballyPositioned { visible = it.size.height > 0 && it.boundsInWindow().height >= minOf(it.size.height * .6f, threshold) }
}

@Composable
internal fun WelcomeGift(allowed: Boolean, modifier: Modifier) {
    val updates = LocalUpdates.current
    val viewed = LocalViewed.current
    var showing by remember(updates.owner) { mutableStateOf(false) }
    val audio = com.paper.sudoku.util.LocalUiAudio.current
    val pending = updates.unread("gift")
    LaunchedEffect(allowed, updates.owner, pending || showing) {
        if (!allowed) { showing = false; return@LaunchedEffect }
        if (!updates.unread("gift")) return@LaunchedEffect
        delay(500)
        audio?.play(com.paper.sudoku.util.Cue.Notice)
        showing = true
        withFrameNanos { }
        viewed("gift")
        delay(3600)
        showing = false
    }
    if (!showing || !allowed) return
    val c = LocalSudokuColors.current
    val accent = violet(c.isDark)
    val sweep = remember { Animatable(-1f) }
    LaunchedEffect(Unit) { sweep.animateTo(1.5f, tween(1050)) }
    PaperCard(modifier.paperEntrance().widthIn(max = 420.dp), cornerRadius = 10.dp,
        borderColor = accent, contentPadding = PaddingValues(0.dp)) {
        BoxWithConstraints {
            val x = with(androidx.compose.ui.platform.LocalDensity.current) { maxWidth.toPx() } * sweep.value
            Column(Modifier.background(Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(.16f), Color.Transparent),
                startX = x, endX = x + 220f)).padding(16.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
                Text("Your gift is here!", style = PaperTypography.titleMedium, color = accent)
                Text("Enjoy 3 complimentary Future Sight uses.", style = PaperTypography.bodyMedium, color = c.ink)
            }
        }
    }
}
