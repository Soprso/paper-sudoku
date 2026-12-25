package com.paper.sudoku.presentation.profile

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.paper.sudoku.presentation.components.ChampionshipMedalArtwork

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
                ChampionshipMedalArtwork(medal, earned)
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
