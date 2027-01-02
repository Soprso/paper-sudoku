package com.paper.sudoku.presentation.home

import androidx.compose.foundation.layout.*
import androidx.compose.ui.res.imageResource
import com.paper.sudoku.R
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.paper.sudoku.presentation.game.sightEye
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import kotlin.math.*

internal fun Float.between(start: Float, end: Float) = ((this - start) / (end - start)).coerceIn(0f, 1f)
private fun Float.ease() = this * this * (3 - 2 * this)

/** Normalized 100-unit artwork. Only transforms, opacity and particle locations change per frame. */
@Composable
internal fun GiftChest(modifier: Modifier, golden: Boolean = false, progress: () -> Float = { 0f }) {
    val base = ImageBitmap.imageResource(if (golden) R.drawable.royal_chest_base else R.drawable.silk_gift_base)
    val lid = ImageBitmap.imageResource(if (golden) R.drawable.royal_chest_lid else R.drawable.silk_gift_lid)
    val lightLayer = ImageBitmap.imageResource(if (golden) R.drawable.royal_chest_light else R.drawable.silk_gift_light)
    Spacer(modifier.drawWithCache {
        val outline = Color(0xFF532341)
        val gold = if (golden) Color(0xFFFFAE20) else Color(0xFFFFCE68)
        val shine = Color(0xFFFFF1B6)
        val bounds = androidx.compose.ui.unit.IntSize(100, 100)
        val glow = Brush.radialGradient(listOf(shine, gold.copy(.55f), Color.Transparent), Offset(50f, 45f), 64f)
        val star = Path().apply {
            moveTo(0f,-1f); quadraticTo(.1f,-.12f,.82f,0f); quadraticTo(.1f,.12f,0f,1f)
            quadraticTo(-.1f,.12f,-.82f,0f); quadraticTo(-.1f,-.12f,0f,-1f)
        }
        val count = if (golden) 27 else 12
        val directions = List(count) { i -> Offset(cos(i * 2.4f), sin(i * 2.4f)) }
        fun DrawScope.spark(point: Offset, radius: Float, color: Color) {
            translate(point.x, point.y) { scale(radius, pivot = Offset.Zero) { drawPath(star, color) } }
        }
        onDrawBehind {
            val p = progress()
            val wind = p.between(0f,.19f)
            val shake = sin(PI * wind).toFloat()
            val open = p.between(.18f,.37f).ease()
            val burst = p.between(.2f,.63f)
            val light = sin(PI * burst).toFloat().coerceAtLeast(0f)
            scale(size.minDimension / 100f, pivot = Offset.Zero) {
                drawOval(outline.copy(.16f), Offset(9f,86f), Size(82f,10f))
                drawCircle(glow, 64f, Offset(50f,45f), alpha = .27f + light * .7f)
                withTransform({
                    rotate(8f * sin(wind * 16f) * shake, Offset(50f,82f))
                    if (!golden) scale(1f - .15f * open, 1f - .15f * open, Offset(50f,95f))
                }) {
                    translate(0f, -6f * shake + 5f * sin(wind * 9f) * shake) {
                        val bounce = sin(PI * open).toFloat()
                        drawImage(base, dstSize = bounds)
                        if (open > 0f) {
                            drawImage(lightLayer, dstSize = bounds, alpha = open)
                            if (golden) repeat(9) { i ->
                                rotate(i * 18f - 72f, Offset(50f,50f)) {
                                    drawLine(shine.copy(.65f * light), Offset(50f,40f),
                                        Offset(50f, 25f - 40f * burst), 2f, StrokeCap.Round)
                                }
                            }
                        }
                        translate(if (golden) 0f else -8f * open, -24f * open - 9f * bounce) {
                            rotate(if (golden) 0f else -14f * open, Offset(50f,40f)) {
                                scale(1f + .05f * bounce, 1f - (if (golden) .42f else .14f) * open,
                                    Offset(50f,60f)) { drawImage(lid, dstSize = bounds) }
                            }
                        }
                    }
                }
                spark(Offset(92f,18f), 9f, gold)
                spark(Offset(9f,69f), 6f, shine)
                if (light > .001f) {
                    drawCircle(glow, 64f, Offset(50f,45f), alpha = light)
                    for ((i, dir) in directions.withIndex()) {
                        val t = 1f - (1f - burst).pow(2)
                        val point = Offset(50f,45f) + dir * (t * (39f + i % 5 * 7f)) - Offset(0f, 32f*t)
                        val color = (if (i % 3 == 0) Color.White else gold).copy(alpha = light)
                        if (i % 2 == 0) spark(point, 7f * light, color)
                        else drawCircle(color, 2.2f * light, point)
                    }
                }
            }
        }
    })
}

internal class GiftAnchors {
    var origin by mutableStateOf(Offset.Unspecified)
    var chest by mutableStateOf(Offset.Unspecified)
    var pencil by mutableStateOf(Offset.Unspecified)
    var eye by mutableStateOf(Offset.Unspecified)

    fun target(pencil: Boolean) = Modifier.onGloballyPositioned {
        val center = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
        if (pencil) this.pencil = center else eye = center
    }
}

@Composable
internal fun FlyingTool(anchors: GiftAnchors, pencil: Boolean, progress: () -> Float) {
    val c = LocalSudokuColors.current
    val ink = if (pencil) c.correct else violet(c.isDark)
    val halo = remember(ink) { Brush.radialGradient(listOf(ink.copy(.45f), Color.Transparent)) }
    Box(Modifier.size(50.dp).graphicsLayer {
        val p = progress() - if (pencil) 0f else .055f
        val rise = p.between(.28f,.43f)
        val travel = p.between(.44f,.72f).ease()
        val fade = p.between(.70f,.765f)
        val target = if (pencil) anchors.pencil else anchors.eye
        alpha = 0f
        if (rise > 0f && fade < 1f && target.isSpecified && anchors.chest.isSpecified && anchors.origin.isSpecified) {
            val from = anchors.chest - anchors.origin
            val dest = target - anchors.origin
            val arc = sin(PI * travel).toFloat()
            val direction = if (pencil) -1 else 1
            val lift = 1f - (1f - rise).pow(3)
            translationX = from.x + (dest.x - from.x) * travel + direction *
                (lift * (1 - travel) * 17.dp.toPx() + arc * 37.dp.toPx()) - size.width/2
            translationY = from.y + (dest.y - from.y) * travel - lift * (1 - travel) * 43.dp.toPx() - size.height/2
            rotationZ = direction * (1 - travel) * 12f
            scaleX = lift * (1.05f - travel * .4f)
            scaleY = scaleX
            alpha = rise.coerceAtMost(1f) * (1 - fade)
        }
    }.drawWithCache {
        onDrawBehind {
            drawCircle(halo)
            drawCircle(c.paperElevated, 16.dp.toPx())
            drawCircle(ink, 16.dp.toPx(), style = Stroke(1.dp.toPx()))
        }
    }, contentAlignment = androidx.compose.ui.Alignment.Center) {
        Icon(if (pencil) Icons.Outlined.AutoFixHigh else sightEye, null, Modifier.size(22.dp), tint = ink)
    }
}
