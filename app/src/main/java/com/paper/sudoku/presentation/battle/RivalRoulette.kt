package com.paper.sudoku.presentation.battle

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.battle.Rival
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

internal const val REEL_STOP = 1_550L

/** Distance in portrait slots to the saved opponent. No selection state lives in the reel. */
internal fun reelDistance(ms: Long): Float {
    val left = (1f - ms / REEL_STOP.toFloat()).coerceIn(0f, 1f)
    return 12f * left * left
}

internal fun Rival.reelSlot(selected: Rival, distance: Float): Float {
    val count = Rival.entries.size
    return (ordinal - selected.ordinal + count + distance + count / 2f) % count - count / 2f
}

@Composable
internal fun RivalRoulette(selected: Rival, elapsed: Long, diameter: Dp, spacing: Dp, ink: Color) {
    val landed = elapsed >= REEL_STOP
    val distance = reelDistance(elapsed)
    val pulse = sin(((elapsed - REEL_STOP) / 420f).coerceIn(0f, 1f) * 3.14159f)
    // Only the portrait and two name lines move. The ticket label and balance stay outside the clip.
    Box(Modifier.fillMaxWidth().clipToBounds().clearAndSetSemantics {
        liveRegion = LiveRegionMode.Polite
        contentDescription = if (landed) "Computer opponent: ${selected.name}, ${selected.skill.name}"
            else "Drawing a computer opponent"
    }, contentAlignment = Alignment.Center) {
        for (rival in Rival.entries) {
            val slot = rival.reelSlot(selected, distance)
            if (abs(slot) >= 1f) continue
            key(rival) {
                // Measure with the active font scale before translating. At rest the same slot
                // remains in the card, so revealing the name and skill never resizes the row.
                Column(Modifier.fillMaxWidth().layout { measurable, constraints ->
                    val item = measurable.measure(constraints)
                    layout(item.width, item.height) {
                        item.placeRelative(0, (slot * item.height).roundToInt())
                    }
                }.graphicsLayer { alpha = 1f - .54f * abs(slot) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing)) {
                    BattleAvatar(rival.person.avatarId, Modifier.size(diameter)
                        .border(2.dp, lerp(ink, Color(0xFFFFBF49), pulse), CircleShape)
                        .padding(5.dp).graphicsLayer {
                            scaleX = 1f + .08f * pulse
                            scaleY = scaleX
                        })
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                        Text(rival.name, style = PaperTypography.titleMedium, color = LocalSudokuColors.current.ink,
                            textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (landed) Text(rival.skill.name, Modifier.align(Alignment.BottomCenter),
                            style = PaperTypography.labelMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
