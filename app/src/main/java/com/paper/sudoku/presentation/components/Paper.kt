package com.paper.sudoku.presentation.components

import com.paper.sudoku.util.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.graphics.Bitmap
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.random.Random
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.opticalSp

/** One small, deterministic grain tile at physical pixel scale, shared across screens. */
private val matteGrain by lazy {
    val side = 128
    val random = Random(42)
    val pixels = IntArray(side * side) { random.nextInt(256) shl 24 or 0xFFFFFF }
    val tile = Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

fun Modifier.paperTexture(colors: com.paper.sudoku.presentation.theme.SudokuColors): Modifier =
    drawWithCache {
        val tint = ColorFilter.tint(colors.ink)
        val alpha = if (colors.isDark) .016f else .024f
        onDrawBehind { drawRect(matteGrain, alpha = alpha, colorFilter = tint) }
    }

@Composable
fun PaperDialogCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    containerColor: Color = LocalSudokuColors.current.paperElevated,
    borderColor: Color = LocalSudokuColors.current.border,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    ModalCue()
    PaperCard(modifier.paperEntrance(), contentPadding, containerColor, borderColor, 14.dp, content)
}

internal val SmallActionShape = RoundedCornerShape(6.dp)
internal val PaperDialogShape = RoundedCornerShape(14.dp)

@Composable
fun PaperCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(20.dp),
    containerColor: Color = LocalSudokuColors.current.paperElevated,
    borderColor: Color = LocalSudokuColors.current.border,
    cornerRadius: Dp = 22.dp,
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit
) {
    val colors = LocalSudokuColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = colors.ink,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 3.dp
    ) {
        Box(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalSudokuColors.current.inkSecondary
) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        style = PaperTypography.labelSmall.copy(
            letterSpacing = 1.8.sp,
            fontWeight = FontWeight.Bold,
            fontSize = opticalSp(11f, OpticalTier.Label)
        ),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun PaperPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = contentColor
                )
            }
            Text(
                text = text,
                style = PaperTypography.labelMedium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun DifficultyMark(
    difficulty: Difficulty,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    val tint = difficultyColor(difficulty)
    val filled = 2 + difficulty.ordinal * 2
    Box(
        modifier = modifier
            .size(size)
            .background(tint.copy(alpha = 0.09f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(size * 0.52f)) {
            val cell = this.size.width / 3f
            val radius = cell * 0.14f
            var index = 0
            for (row in 0 until 3) {
                for (col in 0 until 3) {
                    val center = Offset(cell * (col + 0.5f), cell * (row + 0.5f))
                    if (index < filled) {
                        drawCircle(color = tint, radius = radius, center = center)
                    } else {
                        drawCircle(
                            color = tint.copy(alpha = 0.28f),
                            radius = radius,
                            center = center,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                    index++
                }
            }
        }
    }
}

@Composable
fun HandDrawnDivider(
    modifier: Modifier = Modifier,
    color: Color = LocalSudokuColors.current.border
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
    ) {
        val path = Path().apply {
            moveTo(0f, size.height * 0.55f)
            quadraticBezierTo(
                size.width * 0.25f,
                size.height * 0.25f,
                size.width * 0.5f,
                size.height * 0.5f
            )
            quadraticBezierTo(
                size.width * 0.75f,
                size.height * 0.78f,
                size.width,
                size.height * 0.45f
            )
        }
        drawPath(path, color, style = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    textStyle: TextStyle = PaperTypography.labelLarge
) {
    val colors = LocalSudokuColors.current
    val audio = LocalUiAudio.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = tween(110),
        label = "primary-button-press"
    )
    Button(
        onClick = { audio?.play(Cue.Tap); onClick() },
        modifier = modifier.heightIn(min = 52.dp).scale(pressScale),
        enabled = enabled,
        interactionSource = interaction,
        shape = SmallActionShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.accent,
            contentColor = colors.onAccent,
            disabledContainerColor = colors.inkFaint.copy(alpha = 0.25f),
            disabledContentColor = if (colors.isDark) colors.inkFaint else colors.paper
        ),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp)
    ) {
        if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = textStyle,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
fun QuietActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    textStyle: TextStyle = PaperTypography.labelLarge
) {
    val colors = LocalSudokuColors.current
    val audio = LocalUiAudio.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = tween(110),
        label = "quiet-button-press"
    )
    TextButton(
        shape = SmallActionShape,
        onClick = { audio?.play(Cue.Tap); onClick() },
        modifier = modifier.heightIn(min = 52.dp).scale(pressScale),
        enabled = enabled,
        interactionSource = interaction
    ) {
        Text(
            text = text,
            style = textStyle,
            color = if (enabled) colors.inkSecondary else colors.inkFaint
        )
    }
}

@Composable
fun HandwrittenNumber(
    value: Int,
    modifier: Modifier = Modifier,
    fontSize: Int = 32,
    color: Color = LocalSudokuColors.current.ink
) {
    Text(
        text = value.toString(),
        modifier = modifier,
        fontFamily = HandwrittenFamily,
        fontSize = opticalSp(fontSize.toFloat(), OpticalTier.Display),
        lineHeight = opticalSp(fontSize + 2f, OpticalTier.Display),
        color = color
    )
}
