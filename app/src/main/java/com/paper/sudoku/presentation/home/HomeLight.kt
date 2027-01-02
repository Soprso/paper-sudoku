package com.paper.sudoku.presentation.home

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paper.sudoku.presentation.theme.*
import kotlinx.coroutines.delay
import kotlin.math.sin

/** A short pass of light with long idle intervals, not an always-running frame clock. */
@Composable
internal fun homeLight(battle: Boolean, fresh: Boolean = false, enabled: Boolean = true, tint: Color? = null): HomeLight {
    val phase = remember { Animatable(0f) }
    var visible by remember { mutableStateOf(false) }
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val running = enabled && visible && life == Lifecycle.State.RESUMED &&
        LocalWindowInfo.current.isWindowFocused && ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(running, fresh) {
        phase.snapTo(0f)
        if (!running) return@LaunchedEffect
        delay(if (battle) 1450 else if (fresh) 350 else 2400)
        while (ValueAnimator.areAnimatorsEnabled()) {
            phase.animateTo(1f, tween(2250, easing = LinearEasing))
            phase.snapTo(0f)
            delay(if (battle) 9200 else if (fresh) 5500 else 15000)
        }
    }
    val dark = LocalSudokuColors.current.isDark
    val ink = tint ?: if (battle) Color(0xFF9C65FF) else Color(0xFFF5A527)
    val strength = if (battle) .85f else if (fresh) 1.1f else .46f
    val frame = Modifier.onVisibilityChanged(minFractionVisible = .2f) { visible = it }.drawWithCache {
        val radius = 16.dp.toPx()
        val halo = Brush.horizontalGradient(listOf(ink.copy(.4f), ink, ink.copy(.65f)))
        val beam = Brush.linearGradient(listOf(Color.Transparent, Color.White, Color.Transparent),
            Offset.Zero, Offset(size.width * .28f, size.height * .24f))
        val clip = Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(radius))) }
        val edge = Stroke(1.dp.toPx())
        onDrawWithContent {
            val p = phase.value
            val pulse = sin(p * Math.PI).toFloat()
            val intensity = strength * (1f + .38f * pulse)
            // Feather the corners with progressively wider, translucent vector fills.
            for (i in 1..5) {
                val d = i * 1.4.dp.toPx()
                drawRoundRect(halo, Offset(-d, -d), Size(size.width + d * 2, size.height + d * 2),
                    CornerRadius(radius + d), alpha = intensity * (6 - i) * if (dark) .021f else .015f)
            }
            drawContent()
            drawRoundRect(ink.copy(.38f * intensity), cornerRadius = CornerRadius(radius), style = edge)
            if (p > 0f && p < 1f) clipPath(clip) {
                if (fresh || battle) repeat(if (fresh) 5 else 3) { i ->
                    val x = size.width * (.06f + .86f * ((i * .37f) % 1f))
                    val y = size.height * (if (i % 2 == 0) .24f else .92f) - p * 12.dp.toPx()
                    val r = (2 + i % 3).dp.toPx() * pulse
                    drawLine(ink.copy(pulse * .84f), Offset(x-r,y), Offset(x+r,y), 1.dp.toPx())
                    drawLine(ink.copy(pulse * .84f), Offset(x,y-r*1.4f), Offset(x,y+r*1.4f), 1.dp.toPx())
                }
                drawRoundRect(beam, cornerRadius = CornerRadius(radius), style = edge, alpha = pulse * .7f)

                translate(size.width * (1.65f * p - .42f)) {
                    drawRect(beam, Offset(-size.width, 0f), Size(size.width * 3, size.height),
                        alpha = pulse * intensity * if (dark) .09f else .18f)
                }
            }
        }
    }
    return HomeLight(frame) { sin(phase.value * Math.PI).toFloat() }
}

internal class HomeLight(val frame: Modifier, val pulse: () -> Float)

@Composable
internal fun NewRibbon(pulse: () -> Float) {
    Text("NEW", color = Color.White, style = PaperTypography.labelSmall.copy(
        fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = .6.sp),
        modifier = Modifier.graphicsLayer {
            scaleX = 1f + .055f * pulse()
            scaleY = scaleX
            rotationZ = -4f
        }.drawWithCache {
            val notch = 4.dp.toPx()
            val ribbon = Path().apply {
                lineTo(size.width, 0f)
                lineTo(size.width - notch, size.height / 2)
                lineTo(size.width, size.height)
                lineTo(0f, size.height)
                lineTo(notch, size.height / 2)
                close()
            }
            val dye = Brush.linearGradient(listOf(Color(0xFF60429B), Color(0xFF8B49B7)))
            onDrawBehind { drawPath(ribbon, dye) }
        }.padding(horizontal = 8.dp, vertical = 2.dp))
}
