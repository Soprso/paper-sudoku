package com.paper.sudoku.presentation.battle

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.achievements.RankProgress
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.profile.*
import com.paper.sudoku.presentation.theme.*
import java.text.NumberFormat

// All formatted Battle values are rendered on the UI thread, including the animated balances.
private val scoreFormat = ThreadLocal.withInitial { NumberFormat.getIntegerInstance() }
internal fun Number.scoreText(): String = checkNotNull(scoreFormat.get()).format(this)
internal val BattleViewModel.rivalRank get() = (rivalCard["lifetime"] as? Number)?.let { RankProgress.from(it.toInt()) }

@Composable
private fun Identity(person: PlayerProfile, rank: RankProgress?) {
    val c = LocalSudokuColors.current
    val tint = violet(c.isDark)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box {
            BattleAvatar(person.avatarId, Modifier.size(60.dp).border(2.dp, tint, CircleShape).padding(4.dp), person.name)
            if (rank != null) Box(Modifier.align(Alignment.BottomEnd).sizeIn(minWidth = 23.dp, minHeight = 23.dp)
                .background(tint, CircleShape), contentAlignment = Alignment.Center) {
                Text(rank.rank.letter, color = c.onAccent, style = PaperTypography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(person.name, style = PaperTypography.titleLarge, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(when {
                rank != null -> "${rank.rank.title}  ·  ${rank.score.scoreText()} lifetime pts"
                else -> "Rank unavailable"
            }, style = PaperTypography.labelLarge, color = tint)
        }
    }
}

@Composable
internal fun RankTrack(rank: RankProgress) {
    val tint = violet(LocalSudokuColors.current.isDark)
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    Track(if (entered) rank.progress else 0f, tint)
    Text(rank.nextRank?.let { "${rank.pointsToNext.scoreText()} pts to ${it.title}" } ?: "Grandmaster · Highest rank",
        style = PaperTypography.labelMedium, color = LocalSudokuColors.current.ink.copy(alpha = .82f))
}

@Composable
internal fun PlayerSheet(vm: BattleViewModel, rival: Boolean, dismiss: () -> Unit) {
    val level = vm.skill.takeIf { rival }
    val rank = if (rival) vm.rivalRank else vm.rank
    val record = if (rival) vm.rivalCard else if (vm.skill == null) vm.online else vm.computer
    val c = LocalSudokuColors.current
    val person = if (rival) vm.opponent else vm.profile
    val portrait = vm.character?.takeIf { rival }
    val tint = if (rival) c.accent else violet(c.isDark)
    val role = when {
        !rival -> "You"
        level != null -> "Computer opponent · ${level.name}"
        else -> "Online player"
    }
    Dialog(onDismissRequest = dismiss) {
        Surface(shape = RoundedCornerShape(26.dp), color = c.paperElevated, contentColor = c.ink) {
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(tint.copy(.13f), Color.Transparent)))
                .padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BattleAvatar(person.avatarId, Modifier.size(88.dp).border(2.dp, tint, CircleShape).padding(5.dp), person.name)
                    Text(person.name, style = PaperTypography.headlineSmall, fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(role, Modifier.background(tint.copy(.1f), CircleShape).padding(horizontal = 12.dp, vertical = 4.dp),
                        style = PaperTypography.labelMedium, color = tint, textAlign = TextAlign.Center)
                    if (portrait != null) {
                        val bio = portrait.portrait
                        Text(bio.style, style = PaperTypography.titleMedium)
                        Text(bio.approach ?: "“${bio.greeting}”", style = PaperTypography.bodyMedium,
                            color = c.inkSecondary, textAlign = TextAlign.Center)
                    } else rank?.let {
                        Text("${it.rank.title} · ${it.score.scoreText()} pts", style = PaperTypography.titleMedium)
                        RankTrack(it)
                    }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = c.border)
                    SectionLabel(when {
                        portrait != null -> "You vs ${person.name}"
                        vm.skill != null -> "Your record vs computers"
                        else -> "Online record"
                    })
                    RecordStrip(if (portrait != null) vm.computer.against(portrait) else record)
                    if (portrait == null) {
                        Metric("Best streak", "${record.countOf("best")}")
                        Metric("Best score", record["high"]?.toString() ?: "—")
                    }
                }
                val seconds = (vm.remaining + 999) / 1000
                Spacer(Modifier.height(14.dp))
                FilledTonalButton(dismiss, Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = tint.copy(.12f), contentColor = tint)) {
                    Text("Back to battle")
                }
                Text("${battleTime(seconds)} left · Clock running", style = PaperTypography.labelMedium,
                    color = if (seconds <= 20) c.error else c.inkSecondary)
            }
        }
    }
}

@Composable
internal fun RecordStrip(data: Data) {
    val c = LocalSudokuColors.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(Triple("WIN", "Wins", c.correct), Triple("LOSS", "Losses", c.error),
            Triple("DRAW", "Draws", c.accent)).forEach { (key, title, tint) ->
            Column(Modifier.weight(1f).background(tint.copy(.09f), RoundedCornerShape(10.dp)).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(data.countOf(key).scoreText(), color = c.ink, style = PaperTypography.titleMedium)
                Text(title, color = c.ink, style = PaperTypography.labelMedium)
            }
        }
    }
}

@Composable
internal fun BattleHub(vm: BattleViewModel, guest: Boolean, choose: (String) -> Unit) {
    val c = LocalSudokuColors.current
    val ink = violet(c.isDark)
    val shape = RoundedCornerShape(16.dp)
    val practice = guest || (vm.online.countOf("played") == 0L && vm.computer.countOf("played") > 0)
    val record = if (practice) vm.computer else vm.online
    PaperCard(Modifier.fillMaxWidth().paperEntrance().clip(shape).clickable(role = Role.Button) { choose("statistics") },
        PaddingValues(0.dp), cornerRadius = 16.dp) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(ink.copy(.13f), Color.Transparent)))
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Identity(vm.profile, vm.rank)
            vm.rank?.let { RankTrack(it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel(if (practice) "Computer" else "Online", Modifier.weight(1f), ink)
                Text("Battle records  →", style = PaperTypography.labelLarge, color = ink)
            }
            RecordStrip(record)
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SectionLabel("Play 1v1", Modifier.weight(1f), ink)
        Text("Easy   ·   9 × 9   ·   5 min", style = PaperTypography.labelLarge)
    }
    Box(Modifier.fillMaxWidth().paperEntrance(60).clip(shape).background(ink)
        .clickable(enabled = !vm.busy && vm.rank != null, role = Role.Button) { choose("quick") }) {
        Canvas(Modifier.matchParentSize()) {
            val cell = size.height / 3
            repeat(4) {
                val x = size.width - it * cell
                drawLine(c.onAccent.copy(.14f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                drawLine(c.onAccent.copy(.14f), Offset(size.width - 3 * cell, it * cell), Offset(size.width, it * cell), 1.dp.toPx())
            }
        }
        Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.FlashOn, null, Modifier.size(32.dp), tint = c.onAccent)
            Column(Modifier.weight(1f)) {
                Text("Quick Match", style = PaperTypography.titleLarge, color = c.onAccent, fontWeight = FontWeight.Bold)
                Text(when {
                    vm.rank == null -> "Checking Profile…"
                    vm.rank!!.score < CONTRIBUTION -> "Free practice · No points at risk"
                    else -> "$CONTRIBUTION pts in · Win $PRIZE_POOL + your score"
                },
                    style = PaperTypography.bodySmall, color = c.onAccent)
            }
            Text("→", style = PaperTypography.headlineMedium, color = c.onAccent)
        }
    }
    Caption(when {
        guest -> "Play a computer rival now. Sign in to find online players."
        (vm.rank?.score ?: 0) < CONTRIBUTION -> "Practice against a computer rival until you reach $CONTRIBUTION Profile points."
        else -> "Online players first. If no one’s available, face a random computer rival."
    })
    PaperCard(Modifier.fillMaxWidth().paperEntrance(115).clip(shape)
        .clickable(enabled = !vm.busy, role = Role.Button) { choose("friend") },
        PaddingValues(18.dp), cornerRadius = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(Icons.Outlined.People, null, Modifier.size(32.dp), tint = c.accent)
            Column(Modifier.weight(1f)) {
                Text("Play with Friend", style = PaperTypography.titleMedium)
                Caption("Create or join a private room")
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = c.accent)
        }
    }
    val last = record.history().firstOrNull()
    if (last != null) {
        SectionLabel("Last battle", color = ink)
        JournalEntry(last) { choose(if (practice) "practiceRecords" else "statistics") }
    }
    QuietActionButton("Battle Rules", { choose("rules") }, Modifier.fillMaxWidth())
}
