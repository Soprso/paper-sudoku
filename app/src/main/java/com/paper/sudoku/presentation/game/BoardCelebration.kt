package com.paper.sudoku.presentation.game

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.R
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.util.FeedbackController
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

internal fun completedSymbols(geometry: BoardGeometry, grid: List<Int>, errors: Set<Int>): Set<Int> {
    val counts = IntArray(geometry.size + 1)
    for (index in geometry.indices) {
        val digit = grid[index]
        if (digit in geometry.digits && index !in errors) counts[digit]++
    }
    return geometry.digits.filterTo(mutableSetOf()) { counts[it] == geometry.size }
}

internal val LineCompletionEvent.units get() = listOfNotNull(row, column, subgrid).size

/** Presentation only. Collect events serially so a new entry never cancels a running combo. */
internal class CompletionEffects {
    val glow = mutableStateMapOf<Int, Float>()
    val scale = mutableStateMapOf<Int, Float>()
    val popups = mutableStateListOf<ScoreEvent>()
    private val popupIds = mutableSetOf<String>()
    private var lastText: String? = null
    var flourish by mutableStateOf<Flourish?>(null)

    fun show(popup: ScoreEvent) {
        if (popupIds.add(popup.id)) popups.add(popup)
    }

    suspend fun play(
        event: LineCompletionEvent,
        feedback: FeedbackController,
        audible: () -> Boolean,
        onBoardFinished: suspend (animated: Boolean) -> Unit
    ) {
        val animated = ValueAnimator.areAnimatorsEnabled()
        if (animated) {
            flourish = Flourish(event, lastText).also { lastText = it.text }
            // Input already played the triggering cell's pop.
            val trigger = event.sourceCell ?: event.scoreEvents
                .firstOrNull { it.type == ScoreEventType.CORRECT_ENTRY }?.sourceCell
            playCompletionWave(event, glow, scale, onScorePopup = { show(it) },
                onCellStart = { if (it != trigger) feedback.correctEntry(audible()) })
            if (event.units > 1 || event.celebrateBoard) {
                feedback.accent(if (event.celebrateBoard || event.units == 3)
                    R.raw.paper_trio else R.raw.paper_pair, audible())
            }
        } else event.scoreEvents.forEach(::show)
        if (event.celebrateBoard) onBoardFinished(animated)
    }
}

@Composable
internal fun rememberCompletionEffects(boardKey: Any): CompletionEffects {
    val effects = remember { CompletionEffects() }
    LaunchedEffect(boardKey) { effects.flourish = null }
    LaunchedEffect(effects.flourish) {
        if (effects.flourish != null) {
            delay(1250)
            effects.flourish = null
        }
    }
    return effects
}

internal class Flourish(val event: LineCompletionEvent, previous: String?) {
    val text = when {
        event.units == 3 -> listOf("⚡ Triple Combo!", "🔥 Incredible!", "🏆 Amazing!")
        event.units == 2 -> listOf("🔥 Awesome!", "✨ Double Combo!", "🌟 Brilliant!")
        event.row != null -> listOf("✨", "⭐", "🎉")
        event.column != null -> listOf("🔥", "⚡", "✨")
        else -> listOf("🌟", "💎", "🎊")
    }.filterNot { it == previous }.random()
}

/** Measured against the actual board, including in split screen and Hex zoom.
 * One non-interactive layer per event; clamp the entire travel, not just the anchor. */
@Composable
internal fun BoardFlourish(flourish: Flourish) = key(flourish) {
    val event = flourish.event
    val g = event.geometry
    val combo = event.units > 1
    val colors = LocalSudokuColors.current
    val time = remember { Animatable(0f) }
    val duration = if (combo) 1200 else 1000
    LaunchedEffect(Unit) { time.animateTo(duration.toFloat(), tween(duration, easing = LinearEasing)) }
    Layout(content = {
        Text(flourish.text, maxLines = 1, color = colors.ink,
            fontSize = if (combo) 15.sp else if (g.size > 9) 18.sp else 22.sp,
            modifier = Modifier.graphicsLayer {
                val t = time.value
                val peak = if (combo) 1.09f else 1.05f
                scaleX = if (t < 110f) .65f + (peak - .65f) * FastOutSlowInEasing.transform(t / 110f)
                    else 1f + (peak - 1f) * (1f - (t - 110f) / 70f).coerceAtLeast(0f)
                scaleY = scaleX
                alpha = minOf(t / 70f, 1f, (duration - t) / 500f).coerceAtLeast(0f)
                translationY = -15.dp.toPx() * ((t - 150f) / 600f).coerceIn(0f, 1f)
                if (combo) {
                    shape = CircleShape
                    shadowElevation = 5.dp.toPx()
                    ambientShadowColor = colors.hint
                    spotShadowColor = colors.hint
                }
            }.then(if (combo) Modifier.background(colors.paperElevated, CircleShape)
                .padding(horizontal = 12.dp, vertical = 4.dp) else Modifier))
    }, modifier = Modifier.fillMaxSize()) { children, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val item = children.single().measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = w * 8 / 10))
        val x = event.column?.plus(.5f) ?: event.subgrid?.let { g.boxLeft(it) + g.boxWidth / 2f } ?: g.size * .76f
        val y = event.row?.plus(.5f) ?: event.subgrid?.let { g.boxTop(it) + g.boxHeight / 2f } ?: g.size * .25f
        val margin = 6.dp.roundToPx()
        val top = margin + 15.dp.roundToPx()
        layout(w, h) {
            item.place((x * w / g.size - item.width / 2f).roundToInt()
                .coerceIn(margin, maxOf(margin, w - item.width - margin)),
                (y * h / g.size - item.height).roundToInt().coerceIn(top, maxOf(top, h - item.height - margin)))
        }
    }
}
