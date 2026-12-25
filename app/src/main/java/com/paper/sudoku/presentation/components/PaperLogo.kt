package com.paper.sudoku.presentation.components

import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PatrickHandFamily
import com.paper.sudoku.presentation.theme.SudokuColors
import com.paper.sudoku.R
import kotlin.math.PI
import kotlin.math.sin

/**
 * The hand-drawn Paper Sudoku mark. The launcher artwork is generated from the
 * same composition; this native drawing lets the launch screen animate the grid,
 * digits and pencil independently without a GIF or video.
 *
 * [progress] is 0..1. The default of 1 draws the settled mark.
 */
@Composable
fun PaperLogoMark(
    modifier: Modifier = Modifier,
    progress: Float = 1f
) {
    Image(
        painter = painterResource(R.drawable.paper_logo_mark),
        contentDescription = "Paper Sudoku logo",
        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
        modifier = modifier
    )
}

/**
 * One-shot cold-start animation. The Home screen is already composed
 * underneath; this is a visual overlay and never blocks data loading.
 */
@Composable
fun PaperLaunchScreen(
    visible: Boolean,
    appReady: Boolean,
    onDismiss: () -> Unit,
    onExited: () -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    val context = LocalContext.current
    val motion = remember(context) { animationsEnabled(context) }
    val view = LocalView.current

    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        if (window == null) {
            onDispose { }
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
            onDispose {
                window.statusBarColor = Color.Transparent.toArgb()
                window.navigationBarColor = Color.Transparent.toArgb()
                controller.isAppearanceLightStatusBars = true
                controller.isAppearanceLightNavigationBars = true
            }
        }
    }

    val visibility = remember { androidx.compose.animation.core.MutableTransitionState(visible) }
    visibility.targetState = visible
    LaunchedEffect(visible, visibility.isIdle, visibility.currentState) {
        if (!visible && visibility.isIdle && !visibility.currentState) onExited()
    }
    AnimatedVisibility(
        visibleState = visibility,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(260))
    ) {
        val progress = remember { Animatable(0f) }
        var entranceComplete by remember { mutableStateOf(false) }
        var animationComplete by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            if (motion) {
                progress.animateTo(
                    targetValue = 0.86f,
                    animationSpec = tween(durationMillis = 1200, easing = LinearEasing)
                )
            } else {
                progress.snapTo(0.86f)
            }
            entranceComplete = true
        }
        LaunchedEffect(appReady, entranceComplete) {
            if (appReady && entranceComplete) {
                progress.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
                animationComplete = true
            }
        }
        LaunchedEffect(animationComplete) {
            if (animationComplete) {
                onDismiss()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.paper)
                .paperTexture(colors)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent().changes.forEach { it.consume() }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            ChristmasLaunchBackground()
            LaunchLockup(progress = progress.value, motion = motion)
        }
    }
}

@Composable
private fun LaunchLockup(progress: Float, motion: Boolean) {
    val colors = LocalSudokuColors.current
    val settle = smoothstep(0.50f, 0.84f, progress)
    val wordmark = smoothstep(0.50f, 0.72f, progress)
    val indicator = smoothstep(0.70f, 0.90f, progress)
    val credit = smoothstep(0.78f, 0.98f, progress)

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                val markSize = minOf(maxWidth * 0.72f, 270.dp)
                PaperLogoMark(
                    modifier = Modifier
                        .size(markSize)
                        .scale(0.965f + 0.035f * settle)
                        .offset(y = ((1f - settle) * 4f).dp),
                    progress = progress
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Paper Sudoku",
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(wordmark)
                    .offset(y = ((1f - wordmark) * 10f).dp),
                color = Color(0xFFFFF8E7),
                fontFamily = PatrickHandFamily,
                fontSize = 34.sp,
                letterSpacing = 0.3.sp,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(18.dp))
            PaperLoadingDots(alpha = indicator, motion = motion)
            Spacer(Modifier.height(18.dp))
            Text(
                text = "${(progress * 100f).toInt().coerceIn(0, 100)}%",
                color = Color.White,
                fontFamily = PatrickHandFamily,
                fontSize = 18.sp,
                modifier = Modifier.alpha(indicator)
            )
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .height(11.dp)
                    .background(colors.ink.copy(alpha = 0.12f), RoundedCornerShape(20.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .fillMaxSize()
                        .background(colors.sageAccent, RoundedCornerShape(20.dp))
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = when {
                    progress >= 0.995f -> "Your puzzle page is ready"
                    progress >= 0.70f -> "Warming up your notebook…"
                    else -> "Setting the paper…"
                },
                color = Color(0xFFE8EEF8),
                fontFamily = PatrickHandFamily,
                fontSize = 15.sp,
                modifier = Modifier.alpha(indicator)
            )
        }
        Text(
            text = "by Shadow Studio Labs",
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 14.dp)
                .alpha(credit),
            color = Color(0xFFE8EEF8),
            fontFamily = PatrickHandFamily,
            fontSize = 16.sp,
            letterSpacing = 0.7.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Seasonal artwork is intentionally drawn locally so it can be removed after
 * the holiday season without changing startup dependencies or downloading an
 * image.
 */
@Composable
private fun ChristmasLaunchBackground() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF061A35)),
        contentAlignment = Alignment.Center
    ) {
        // FillBounds deliberately covers the complete edge-to-edge window.
        // The seasonal artwork is allowed slight device-aspect distortion so
        // there is no letterboxing or empty strip.
        Image(
            painter = painterResource(R.drawable.christmas_loading_background),
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun PaperLoadingDots(alpha: Float, motion: Boolean) {
    val colors = LocalSudokuColors.current
    val dotColors = listOf(colors.sageAccent, colors.pinkAccent, colors.hint)
    if (motion) {
        val transition = rememberInfiniteTransition(label = "paper-loading-dots")
        val values = dotColors.mapIndexed { index, _ ->
            transition.animateFloat(
                initialValue = 0.32f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(820, delayMillis = index * 130,
                        easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "paper-loading-dot-$index"
            )
        }
        LoadingDotRow(alpha = alpha, colors = dotColors, values = values.map { it.value })
    } else {
        LoadingDotRow(alpha = alpha, colors = dotColors, values = listOf(0.65f, 0.65f, 0.65f))
    }
}

@Composable
private fun LoadingDotRow(alpha: Float, colors: List<Color>, values: List<Float>) {
    androidx.compose.foundation.layout.Row(
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.alpha(alpha)
    ) {
        colors.forEachIndexed { index, color ->
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .background(color.copy(alpha = values[index]), CircleShape)
            )
        }
    }
}

private fun animationsEnabled(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    ) > 0f
}.getOrDefault(true)

private fun smoothstep(edge0: Float, edge1: Float, value: Float): Float {
    if (edge1 <= edge0) return if (value >= edge1) 1f else 0f
    val t = ((value - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

private data class LogoDigit(
    val row: Int,
    val col: Int,
    val digit: Int,
    val color: Color,
    val tilt: Float
)

private val logoDigits = listOf(
    LogoDigit(0, 0, 3, Color(0xFF4F8F6B), -5f),
    LogoDigit(0, 1, 7, Color(0xFFD97A7A), 3f),
    LogoDigit(1, 0, 8, Color(0xFF4A82C5), -3f),
    LogoDigit(1, 1, 5, Color(0xFFD99A3D), 2f),
    LogoDigit(2, 0, 2, Color(0xFF303D50), 4f)
)

private val PencilBody = Color(0xFFE7C36B)
private val PencilLight = Color(0xFFF4DA91)
private val PencilShade = Color(0xFFCFA84E)
private val Wood = Color(0xFFEBCDA6)
private val Ferrule = Color(0xFFC8CDD3)
private val Eraser = Color(0xFFE8A5A0)
private val EraserLight = Color(0xFFF4C3BF)

private fun DrawScope.drawPaperLogo(
    progress: Float,
    colors: SudokuColors,
    textMeasurer: androidx.compose.ui.text.TextMeasurer
) {
    val side = size.minDimension
    // These are the normalized coordinates used by generate_logo.py. Keeping
    // them explicit prevents the animated canvas from drifting from the
    // static master artwork before the final-frame handoff.
    val gridSize = side * (680f / 1024f)
    val left = size.width * (172f / 1024f)
    val top = size.height * (166f / 1024f)
    val cell = gridSize / 3f
    val gridT = smoothstep(0f, 0.24f, progress)
    val settle = smoothstep(0.50f, 0.84f, progress)
    val centre = Offset(size.width / 2f, size.height / 2f)
    val corner = CornerRadius(gridSize * 0.05f)

    val markScale = 0.97f + 0.03f * settle
    withTransform({
        scale(markScale, markScale, pivot = centre)
    }) {
        // Soft paper shadow beneath the grid.
        drawRoundRect(
            color = colors.ink.copy(alpha = 0.035f * gridT),
            topLeft = Offset(left + 2.dp.toPx(), top + 6.dp.toPx()),
            size = Size(gridSize, gridSize),
            cornerRadius = corner
        )
        drawRoundRect(
            color = colors.ink.copy(alpha = 0.045f * gridT),
            topLeft = Offset(left + 1.dp.toPx(), top + 3.dp.toPx()),
            size = Size(gridSize, gridSize),
            cornerRadius = corner
        )

        // Grid page.
        drawRoundRect(
            color = colors.paperElevated.copy(alpha = gridT),
            topLeft = Offset(left, top),
            size = Size(gridSize, gridSize),
            cornerRadius = corner
        )

        // Subtle wash behind the centre digit.
        val washT = smoothstep(0.14f, 0.34f, progress)
        drawRoundRect(
            color = Color(0xFFFBEFD8).copy(alpha = 0.70f * washT),
            topLeft = Offset(left + cell + cell * 0.05f, top + cell + cell * 0.05f),
            size = Size(cell * 0.90f, cell * 0.90f),
            cornerRadius = CornerRadius(cell * 0.16f)
        )

        // Outer border and inner rules.
        drawRoundRect(
            color = colors.ink.copy(alpha = gridT),
            topLeft = Offset(left, top),
            size = Size(gridSize, gridSize),
            cornerRadius = corner,
            style = Stroke(width = (side * 0.010f).coerceAtLeast(1.2f),
                cap = StrokeCap.Round)
        )
        val thin = (side * 0.004f).coerceAtLeast(0.7f)
        for (i in 1..2) {
            val lineT = smoothstep(
                0.08f + (i - 1) * 0.035f,
                0.28f + (i - 1) * 0.035f,
                progress
            )
            drawLine(
                color = colors.lineThin.copy(alpha = 0.95f * lineT),
                start = Offset(left + i * cell, top + thin),
                end = Offset(left + i * cell, top + gridSize - thin),
                strokeWidth = thin,
                cap = StrokeCap.Round
            )
            drawLine(
                color = colors.lineThin.copy(alpha = 0.95f * lineT),
                start = Offset(left + thin, top + i * cell),
                end = Offset(left + gridSize - thin, top + i * cell),
                strokeWidth = thin,
                cap = StrokeCap.Round
            )
        }

        // Pencil: enters from the top-right and glides down-left across the
        // outer cells, settling beside the digits.
        val pencilIn = smoothstep(0.08f, 0.18f, progress)
        val write = smoothstep(0.10f, 0.64f, progress)
        val start = Offset(left + gridSize * 0.94f, top + gridSize * 0.04f)
        val finish = Offset(
            size.width * (700f / 1024f),
            size.height * (460f / 1024f)
        )
        val wobble = sin(write * PI.toFloat() * 2f) * gridSize * 0.008f
        val pencilCentre = Offset(
            start.x + (finish.x - start.x) * write + wobble,
            start.y + (finish.y - start.y) * write
        )
        val pencilAngle = 48f
        val pencilLength = side * (500f / 1024f)
        val pencilWidth = side * (62f / 1024f)
        drawPencil(
            centre = pencilCentre + Offset(2.dp.toPx(), 4.dp.toPx()),
            angle = pencilAngle,
            length = pencilLength,
            width = pencilWidth,
            colors = colors,
            alpha = 0.12f * pencilIn,
            shadow = true
        )
        drawPencil(
            centre = pencilCentre,
            angle = pencilAngle,
            length = pencilLength,
            width = pencilWidth,
            colors = colors,
            alpha = pencilIn,
            shadow = false
        )

        // Digits appear in writing order, then the row highlight sweeps over.
        val baseStyle = TextStyle(
            fontFamily = PatrickHandFamily,
            fontSize = (side * (285f / 1024f) / (density * fontScale)).sp,
            color = colors.ink
        )
        logoDigits.forEachIndexed { index, spec ->
            val startT = 0.15f + index * 0.065f
            val pop = smoothstep(startT, startT + 0.15f, progress)
            if (pop <= 0f) return@forEachIndexed
            val layout = textMeasurer.measure(spec.digit.toString(), baseStyle)
            val width = layout.multiParagraph.width
            val height = layout.multiParagraph.height
            val cx = left + (spec.col + 0.5f) * cell
            val cy = top + (spec.row + 0.5f) * cell
            withTransform({
                translate(cx, cy)
                rotate(spec.tilt, pivot = Offset.Zero)
                scale(0.78f + 0.22f * pop, 0.78f + 0.22f * pop, pivot = Offset.Zero)
            }) {
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(-width / 2f, -height / 2f),
                    color = spec.color.copy(alpha = pop)
                )
            }
        }

        val sweep = smoothstep(0.55f, 0.82f, progress)
        if (sweep > 0f && sweep < 1f) {
            val sweepAlpha = sin(sweep * PI.toFloat())
            val bandWidth = gridSize * 0.56f
            val bandX = left - bandWidth + (gridSize + bandWidth) * sweep
            clipRect(left, top, left + gridSize, top + gridSize) {
                drawRoundRect(
                    color = Color(0xFFE8C36A).copy(alpha = 0.16f * sweepAlpha),
                    topLeft = Offset(bandX, top + cell * 1.08f),
                    size = Size(bandWidth, cell * 0.84f),
                    cornerRadius = CornerRadius(cell * 0.24f)
                )
            }
        }
    }
}

private fun DrawScope.drawPencil(
    centre: Offset,
    angle: Float,
    length: Float,
    width: Float,
    colors: SudokuColors,
    alpha: Float,
    shadow: Boolean
) {
    if (alpha <= 0f) return
    withTransform({
        translate(centre.x, centre.y)
        rotate(angle, pivot = Offset.Zero)
    }) {
        drawPencilLocal(length, width, colors, alpha, shadow)
    }
}

private fun DrawScope.drawPencilLocal(
    length: Float,
    width: Float,
    colors: SudokuColors,
    alpha: Float,
    shadow: Boolean
) {
    val half = length / 2f
    val hw = width / 2f
    val tip = length * 0.164f
    val graphite = length * 0.048f
    val ferrule = length * 0.044f
    val eraser = length * 0.096f
    val bodyStart = -half + tip
    val bodyEnd = half - eraser - ferrule
    val outline = colors.ink.copy(alpha = alpha)
    val outlineWidth = width * 0.065f

    if (shadow) {
        val shade = colors.ink.copy(alpha = alpha)
        val cone = Path().apply {
            moveTo(-half, 0f)
            lineTo(bodyStart, -hw)
            lineTo(bodyStart, hw)
            close()
        }
        drawPath(cone, shade)
        drawRoundRect(
            color = shade,
            topLeft = Offset(bodyStart, -hw),
            size = Size(bodyEnd - bodyStart + ferrule + eraser, width),
            cornerRadius = CornerRadius(hw * 0.42f)
        )
        return
    }

    val cone = Path().apply {
        moveTo(-half, 0f)
        lineTo(bodyStart, -hw)
        lineTo(bodyStart, hw)
        close()
    }
    val point = Path().apply {
        moveTo(-half, 0f)
        lineTo(-half + graphite, -hw * 0.27f)
        lineTo(-half + graphite, hw * 0.27f)
        close()
    }
    drawPath(cone, Wood.copy(alpha = alpha))
    drawPath(point, colors.ink.copy(alpha = alpha))

    drawRoundRect(
        color = PencilBody.copy(alpha = alpha),
        topLeft = Offset(bodyStart, -hw),
        size = Size(bodyEnd - bodyStart, width),
        cornerRadius = CornerRadius(hw * 0.42f)
    )
    drawLine(
        color = PencilLight.copy(alpha = 0.82f * alpha),
        start = Offset(bodyStart + width * 0.12f, -hw * 0.38f),
        end = Offset(bodyEnd - width * 0.12f, -hw * 0.38f),
        strokeWidth = width * 0.09f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = PencilShade.copy(alpha = 0.70f * alpha),
        start = Offset(bodyStart + width * 0.12f, hw * 0.54f),
        end = Offset(bodyEnd - width * 0.12f, hw * 0.54f),
        strokeWidth = width * 0.065f,
        cap = StrokeCap.Round
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(bodyStart, -hw),
        size = Size(bodyEnd - bodyStart, width),
        cornerRadius = CornerRadius(hw * 0.42f),
        style = Stroke(width = outlineWidth, cap = StrokeCap.Round)
    )

    drawRoundRect(
        color = Ferrule.copy(alpha = alpha),
        topLeft = Offset(bodyEnd, -hw),
        size = Size(ferrule, width),
        cornerRadius = CornerRadius(hw * 0.18f)
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(bodyEnd, -hw),
        size = Size(ferrule, width),
        cornerRadius = CornerRadius(hw * 0.18f),
        style = Stroke(width = outlineWidth, cap = StrokeCap.Round)
    )
    drawLine(
        color = colors.ink.copy(alpha = 0.35f * alpha),
        start = Offset(bodyEnd + ferrule * 0.28f, -hw * 0.80f),
        end = Offset(bodyEnd + ferrule * 0.28f, hw * 0.80f),
        strokeWidth = width * 0.035f
    )

    drawRoundRect(
        color = Eraser.copy(alpha = alpha),
        topLeft = Offset(bodyEnd + ferrule, -hw),
        size = Size(eraser, width),
        cornerRadius = CornerRadius(hw * 0.42f)
    )
    drawLine(
        color = EraserLight.copy(alpha = 0.82f * alpha),
        start = Offset(bodyEnd + ferrule + width * 0.16f, -hw * 0.48f),
        end = Offset(half - width * 0.16f, -hw * 0.48f),
        strokeWidth = width * 0.085f,
        cap = StrokeCap.Round
    )
    drawRoundRect(
        color = outline,
        topLeft = Offset(bodyEnd + ferrule, -hw),
        size = Size(eraser, width),
        cornerRadius = CornerRadius(hw * 0.42f),
        style = Stroke(width = outlineWidth, cap = StrokeCap.Round)
    )

    val coneStroke = Path().apply {
        moveTo(-half, 0f)
        lineTo(bodyStart, -hw)
        lineTo(bodyStart, hw)
        close()
    }
    drawPath(
        coneStroke,
        outline,
        style = Stroke(width = outlineWidth, cap = StrokeCap.Round,
            join = StrokeJoin.Round)
    )
}
