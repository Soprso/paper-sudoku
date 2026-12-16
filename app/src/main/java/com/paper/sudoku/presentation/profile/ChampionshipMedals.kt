package com.paper.sudoku.presentation.profile

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import com.paper.sudoku.data.cloud.readChampionshipMedals
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.MedalRecord
import com.paper.sudoku.domain.championship.medalGallery
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import kotlinx.coroutines.CancellationException
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun ChampionshipMedals(id: String?, public: Boolean) = key(id, public) {
    var records by remember { mutableStateOf(emptyList<MedalRecord>()) }
    var unavailable by remember { mutableStateOf(false) }
    LaunchedEffect(id, public) {
        if (id != null) try {
            records = readChampionshipMedals(id, public)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            unavailable = true
        }
    }
    if (!public || records.isNotEmpty()) {
        val date = DateTimeFormatter.ofPattern("MMM d, yyyy")
        val stamp = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm z").withZone(ZoneId.systemDefault())
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("Championship medals")
            if (unavailable) Text("Award history unavailable.", style = PaperTypography.bodySmall)
            medalGallery(records, public).forEach { (medal, awards) ->
                MedalCard(medal, awards.map {
                    "${date.format(it.week.saturday)} · Awarded ${stamp.format(it.awardedAt)}"
                })
            }
        }
    }
}

@Composable
internal fun MedalCard(medal: ChampionshipMedal, history: List<String>) {
    val colors = LocalSudokuColors.current
    val earned = history.isNotEmpty()
    PaperCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MedalArtwork(medal, earned)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(medal.title, style = PaperTypography.titleMedium, color = colors.ink)
                    Text(if (earned) "${medal.placement} place · ${history.size} earned"
                        else "Locked · Finish ${medal.placement} in an official Saturday Championship.",
                        style = PaperTypography.bodySmall, color = colors.inkSecondary)
                }
            }
            history.forEach { Text(it, style = PaperTypography.bodySmall, color = colors.inkSecondary) }
        }
    }
}

@Composable
private fun MedalArtwork(medal: ChampionshipMedal, earned: Boolean) {
    val (dark, metal, shine) = when {
        !earned -> Triple(Color(0xFF878684), Color(0xFFC4C3BE), Color(0xFFF1EFE9))
        medal == ChampionshipMedal.GOLD -> Triple(Color(0xFF925306), Color(0xFFFFB521), Color(0xFFFFF5AF))
        medal == ChampionshipMedal.SILVER -> Triple(Color(0xFF405578), Color(0xFFA5BDD6), Color(0xFFF7FCFF))
        else -> Triple(Color(0xFF783716), Color(0xFFD58043), Color(0xFFFFD4A0))
    }
    Canvas(Modifier.size(68.dp)) {
        scale(size.minDimension / 100f, pivot = Offset.Zero) {
            val center = Offset(50f, 55f)
            val sheen = Brush.linearGradient(listOf(shine, metal, shine, metal, dark),
                Offset(16f, 12f), Offset(88f, 96f))
            fun star(x: Float, y: Float, radius: Float, color: Color) {
                val path = Path()
                repeat(10) { i ->
                    val angle = Math.PI * i / 5 - Math.PI / 2
                    val r = if (i % 2 == 0) radius else radius * .45f
                    val px = x + cos(angle).toFloat() * r
                    val py = y + sin(angle).toFloat() * r
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                drawPath(path, color)
            }
            for (side in listOf(-1, 1)) rotate(25f * side, center) {
                drawRect(if (earned) Color(0xFF354C69) else dark, Offset(39f, 0f), Size(22f, 36f))
                drawRect(metal, Offset(46f, 0f), Size(8f, 36f))
            }
            drawCircle(dark, 44f, center)
            drawCircle(sheen, 42f, center)
            drawCircle(dark, 36f, center)
            drawCircle(shine, 33f, center, style = Stroke(1f))
            for (side in listOf(-1, 1)) {
                repeat(8) { i ->
                    rotate(side * (10f + i * 14f), center) {
                        rotate(side * 35f, Offset(50f, 82f)) {
                            drawOval(sheen, Offset(47.7f, 77f), Size(4.6f, 10f))
                        }
                    }
                }
                drawCircle(metal, 7f, Offset(50f + side * 13f, 48f), style = Stroke(3f))
            }
            drawPath(Path().apply {
                moveTo(36f, 39f); lineTo(64f, 39f)
                quadraticTo(63f, 58f, 53f, 61f)
                lineTo(53f, 67f); lineTo(61f, 69f); lineTo(61f, 72f)
                lineTo(39f, 72f); lineTo(39f, 69f); lineTo(47f, 67f); lineTo(47f, 61f)
                quadraticTo(37f, 58f, 36f, 39f); close()
            }, sheen)
            star(50f, 49f, 7f, dark)
            star(50f, 30f, 6f, shine)
            if (medal == ChampionshipMedal.GOLD) {
                star(37f, 32f, 3.5f, shine)
                star(63f, 32f, 3.5f, shine)
            }
        }
    }
}
