package com.paper.sudoku.presentation.profile

import com.paper.sudoku.data.retention.observeAwards
import com.paper.sudoku.SudokuApplication
import androidx.compose.ui.platform.LocalContext
import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.UpdateDot
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.presentation.components.PaperDialogCard
import com.paper.sudoku.presentation.components.QuietActionButton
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
import com.paper.sudoku.presentation.components.paperEntrance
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
    PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, contentPadding = PaddingValues(14.dp)) {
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

internal data class MedalShelf(val awards: List<MedalRecord> = emptyList(), val notice: String? = null)

/** One request on first opening Awards. Switching categories or sections reuses the result. */
@Composable
internal fun rememberMedals(owner: String?, visible: Boolean): MedalShelf = key(owner) {
    val app = LocalContext.current.applicationContext as? SudokuApplication
    var requested by remember { mutableStateOf(false) }
    var shelf by remember { mutableStateOf(MedalShelf(notice = if (owner == null)
        "Sign in to see your official awards." else "Loading awards…")) }
    if (visible) SideEffect { requested = true }
    LaunchedEffect(requested) {
        if (requested && owner != null) shelf = try {
            val awards = readChampionshipMedals(owner, public = false)
            app?.observeAwards(owner, awards.maxOfOrNull { it.week.id }, null)
            MedalShelf(awards)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            MedalShelf(notice = "Award history unavailable.")
        }
    }
    shelf
}

@Composable
internal fun MedalCollection(shelf: MedalShelf) {
    val gallery = remember(shelf) { medalGallery(shelf.awards, public = false) }
    var detail by remember { mutableStateOf<ChampionshipMedal?>(null) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Heading("Championship medals")
            UpdateDot(LocalUpdates.current.unread("medal"), "New medal")
        }
        shelf.notice?.let { Caption(it) }
        val latest = LocalUpdates.current.value("medal")
        val loaded = shelf.awards.any { it.week.id == latest }
        FlowRow(if (loaded) Modifier.fillMaxWidth().readOnView("medal") else Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly) {
            gallery.forEach { (medal, wins) ->
                Column(Modifier.width(86.dp * LocalDensity.current.fontScale.coerceAtLeast(1f))
                    .clickable { detail = medal }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ChampionshipMedalArtwork(medal, wins.isNotEmpty(), showLock = shelf.notice == null && wins.isEmpty())
                    Text(medal.placement, style = PaperTypography.titleMedium)
                    Caption(when { shelf.notice != null -> "—"; wins.isEmpty() -> "Locked"; else -> "× ${wins.size}" })
                }
            }
        }
    }
    detail?.let { medal ->
        val close = { detail = null }
        Dialog(onDismissRequest = close) {
            PaperDialogCard {
                Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val wins = gallery[medal].orEmpty()
                    ChampionshipMedalArtwork(medal, wins.isNotEmpty(), Modifier.size(108.dp), shelf.notice == null && wins.isEmpty())
                    Heading(medal.title)
                    Caption("Finish ${medal.placement} in an official Saturday Championship.")
                    shelf.notice?.let { Caption(it) }
                    val stamp = DateTimeFormatter.ofPattern("MMM d, yyyy HH:mm z").withZone(ZoneId.systemDefault())
                    wins.forEach { Caption("${it.week.saturday} · Awarded ${stamp.format(it.awardedAt)}") }
                    QuietActionButton("Close", close)
                }
            }
        }
    }
}
