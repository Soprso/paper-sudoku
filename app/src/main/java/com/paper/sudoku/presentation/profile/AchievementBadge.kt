package com.paper.sudoku.presentation.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.paper.sudoku.data.play.playTargets
import com.paper.sudoku.presentation.theme.LocalSudokuColors

/** The same circular safe area as Play's toast. Tint in place; no second bitmap for locked art. */
@Composable
internal fun AchievementBadge(id: String, unlocked: Boolean, modifier: Modifier, fraction: Float = 0f) {
    val art = playTargets[id]?.artwork ?: return
    val colors = LocalSudokuColors.current
    val started = fraction > 0f
    val filter = remember(started) {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(if (started) .4f else 0f) })
    }
    Image(
        painter = painterResource(art),
        contentDescription = null,
        modifier = modifier.shadow(if (unlocked) 3.dp else 0.dp, CircleShape)
            .clip(CircleShape).border(1.dp, colors.ink.copy(alpha = if (colors.isDark) .36f else .13f), CircleShape),
        alpha = when {
            unlocked -> 1f
            started -> .85f
            colors.isDark -> .55f
            else -> .64f
        },
        colorFilter = if (unlocked) null else filter
    )
}
