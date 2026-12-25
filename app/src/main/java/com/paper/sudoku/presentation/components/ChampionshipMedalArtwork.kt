package com.paper.sudoku.presentation.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.paper.sudoku.R
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.presentation.theme.PaperTypography

/**
 * Shared native-vector championship medal. Artwork is kept in vector drawables
 * so the metallic details remain sharp at profile, podium and hero sizes.
 */
@Composable
fun ChampionshipMedalArtwork(
    medal: ChampionshipMedal,
    unlocked: Boolean,
    modifier: Modifier = Modifier.size(68.dp),
    showLock: Boolean = !unlocked
) {
    val drawable = when (medal) {
        ChampionshipMedal.GOLD -> R.drawable.championship_medal_gold
        ChampionshipMedal.SILVER -> R.drawable.championship_medal_silver
        ChampionshipMedal.BRONZE -> R.drawable.championship_medal_bronze
    }
    val roman = when (medal) {
        ChampionshipMedal.GOLD -> "I"
        ChampionshipMedal.SILVER -> "II"
        ChampionshipMedal.BRONZE -> "III"
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(drawable),
            contentDescription = "${medal.title} medal",
            modifier = Modifier.fillMaxSize(),
            colorFilter = if (unlocked) null else ColorFilter.tint(
                Color.White.copy(alpha = .72f),
                androidx.compose.ui.graphics.BlendMode.Modulate
            )
        )
        Text(roman, Modifier.offset(y = 15.dp), style = PaperTypography.labelSmall,
            color = Color.White.copy(alpha = if (unlocked) .96f else .82f))
        if (showLock) ChampionshipLockMark(
            Modifier.align(Alignment.BottomEnd).size(18.dp)
        )
    }
}

@Composable
private fun ChampionshipLockMark(modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val body = Color(0xFF18212F)
        drawRoundRect(body, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * .16f),
            topLeft = androidx.compose.ui.geometry.Offset(size.width * .12f, size.height * .42f),
            size = androidx.compose.ui.geometry.Size(size.width * .76f, size.height * .52f))
        drawArc(body, 180f, 180f, false,
            topLeft = androidx.compose.ui.geometry.Offset(size.width * .25f, size.height * .1f),
            size = androidx.compose.ui.geometry.Size(size.width * .5f, size.height * .58f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(size.width * .1f))
        drawCircle(Color(0xFFF3E5C3), size.width * .055f,
            androidx.compose.ui.geometry.Offset(size.width * .5f, size.height * .65f))
    }
}
