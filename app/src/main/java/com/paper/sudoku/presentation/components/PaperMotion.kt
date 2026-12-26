package com.paper.sudoku.presentation.components

import androidx.compose.animation.core.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

// Read animated values in the layer, not the parent layout. Compose applies the
// platform duration scale, including zero, to these finite animations.
@Composable
internal fun Modifier.paperEntrance(delay: Int = 0, lift: Float = 5f): Modifier {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(215, delay)) }
    return graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * lift.dp.toPx()
        scaleX = .985f + .015f * p
        scaleY = scaleX
    }
}

@Composable
internal fun Modifier.paperPress(pressed: Boolean, depth: Float = .955f): Modifier {
    val scale = animateFloatAsState(
        if (pressed) depth else 1f,
        if (pressed) tween(65) else spring(dampingRatio = .64f, stiffness = 650f),
        label = "paper press"
    )
    return graphicsLayer { scaleX = scale.value; scaleY = scaleX }
}

@Composable
internal fun Modifier.paperSelection(selected: Boolean): Modifier {
    val focus = animateFloatAsState(if (selected) 1f else 0f, spring(.73f, 520f), label = "paper focus")
    return graphicsLayer {
        scaleX = .965f + .035f * focus.value
        scaleY = scaleX
        translationY = -1.5.dp.toPx() * focus.value
    }
}
