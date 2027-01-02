package com.paper.sudoku.presentation.battle

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.UpdateDot
import com.paper.sudoku.presentation.components.readOnView
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.profile.*
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.FeedbackController
import com.paper.sudoku.R
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.sp
import com.paper.sudoku.presentation.components.paperEntrance
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.roundToLong

@Composable
internal fun ProfileBattle() {
    val app = LocalContext.current.applicationContext as? SudokuApplication ?: return
    val data by app.settingsRepository.battleData.collectAsStateWithLifecycle(null)
    val uid by app.accountOwner.collectAsStateWithLifecycle()
    val owner = PartitionIds.normalize(uid)
    val saved = data?.takeIf { it.first == owner } ?: return
    val json = remember(saved) { JSONObject(saved.second) }
    var cached by remember(owner) { mutableStateOf(false) }
    LaunchedEffect(owner) {
        if (uid != null) try {
            val response = app.battleApi().request("/battle/state", owner)
            app.settingsRepository.cacheOnline(owner, response.json.stats("stats"))
        } catch (e: CancellationException) { throw e } catch (_: Exception) { cached = true }
    }
    if (cached) Caption("Online statistics unavailable · Showing last saved results")
    BattleStats(json.stats("online"), json.stats("computer"), uid == null)
}

@Composable
internal fun BattleStats(online: Data, computer: Data, guest: Boolean, practiceFirst: Boolean = false) {
    var mode by rememberSaveable(guest, practiceFirst) {
        mutableIntStateOf(if (guest || practiceFirst || (online.countOf("played") == 0L && computer.countOf("played") > 0)) 1 else 0)
    }
    val updates = LocalUpdates.current
    val topic = if (mode == 0) "battle:online" else "battle:computer"
    Segments(listOf("Online", "Computer"), mode, buildSet {
        if (updates.any("battle:online:")) add(0)
        if (updates.any("battle:computer:")) add(1)
    }) { mode = it }
    if (mode == 0 && guest) { Caption("Sign in to see online results."); return }
    val data = if (mode == 0) online else computer
    val games = data.countOf("played")
    val tint = violet(LocalSudokuColors.current.isDark)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${games.scoreText()} matches", Modifier.weight(1f), style = PaperTypography.titleMedium)
            Text(if (games == 0L) "—" else "${data.countOf("WIN")*100/games}% wins", color = tint)
        }
        RecordStrip(data)
        Metric("Win streak · Best", "${data.countOf("streak")} · ${data.countOf("best")}")
        Row(Modifier.fillMaxWidth().readOnView("$topic:best"), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Metric("Highest score", data["high"]?.toString() ?: "—") }
            UpdateDot(updates.unread("$topic:best"), "Personal best")
        }
        Metric("Correct entries", data.countOf("correct").scoreText())
        Metric("Mistakes", data.countOf("mistakes").scoreText())
    }
    if (mode == 1) RivalRecords(data)
    SectionLabel("Match journal", color = tint)
    if (games == 0L) Caption("Your first result will appear here.")
    else {
        var filter by remember(mode) { mutableIntStateOf(0) }
        Segments(listOf("All", "Wins", "Losses", "Draws"), filter) { filter = it }
        Caption("Last 30 matches · Tap a result for details")
        val rows = data.history().filter { filter == 0 || it["outcome"] == Outcome.entries[filter - 1].name }
        if (rows.isEmpty()) Caption("No matching results yet.")
        rows.forEach { row -> key(row["id"]) {
            JournalEntry(row, unreadTopic = "$topic:result".takeIf { updates.value(it) == row["id"] && updates.unread(it) })
        } }
    }
}

private fun Long.asTime() = if (this < 0) "—" else "${this / 60000}:${(this / 1000 % 60).toString().padStart(2, '0')}"

@Composable
internal fun JournalEntry(row: Data, unreadTopic: String? = null, open: (() -> Unit)? = null) {
    val c = LocalSudokuColors.current
    val (title, tint) = when (row["outcome"]) {
        "WIN" -> "Win" to c.correct
        "LOSS" -> "Loss" to c.error
        else -> "Draw" to c.accent
    }
    val date = remember(row["at"]) {
        row.countOf("at").takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM · HH:mm")) }
    }
    var expanded by remember { mutableStateOf(false) }
    PaperCard(Modifier.fillMaxWidth().then(if (unreadTopic != null) Modifier.readOnView(unreadTopic) else Modifier)
        .clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button) {
        if (open == null) expanded = !expanded else open()
    }, PaddingValues(12.dp), cornerRadius = 14.dp) {
        Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val portrait = if (row["mode"] == "practice") row["avatar"] as? String ?: "robot"
                    else if (com.paper.sudoku.BuildConfig.PUBLIC_AVATARS_ENABLED)
                        com.paper.sudoku.domain.model.AvatarCatalog.opponent(row["avatar"], row["avatarShared"])
                    else "private"
                BattleAvatar(portrait,
                    Modifier.size(36.dp), row["name"].toString())
                Column(Modifier.weight(1f)) {
                    Text(row["name"].toString(), style = PaperTypography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val mode = when (row["mode"]) {
                        "practice" -> if (row.countOf("held") > 0) "Computer" else "Free practice"
                        "quick" -> "Online"
                        "create", "join" -> "Private"
                        else -> "Battle"
                    }
                    Text("$mode · ${date ?: "Earlier match"}", style = PaperTypography.labelSmall, color = c.ink.copy(.8f))
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(title, style = PaperTypography.labelLarge, color = tint, fontWeight = FontWeight.Bold)
                    Text("${row["score"]} : ${row["other"]}", style = PaperTypography.titleMedium)
                }
                if (unreadTopic != null) UpdateDot(true, "Battle result")
                else Text(if (open != null) "→" else if (expanded) "−" else "+", color = c.ink)
            }
            if (!expanded && "held" in row && row.countOf("held") > 0) {
                val net = row.countOf("credit")
                Text(when {
                    net > 0 -> "+${net.scoreText()} Profile pts · ${row.countOf("performance")} performance bonus"
                    net < 0 -> "−${(-net).scoreText()} Profile pts"
                    else -> "${row["held"]} Profile points returned"
                }, style = PaperTypography.labelMedium, color = tint)
            }
            if (expanded) {
                val kind = when (row["mode"]) { "quick" -> "Quick Match"; "join", "create" -> "Private room"; "practice" -> if (row.countOf("held") > 0) "Computer" else "Practice"; else -> "Battle" }
                val reason = when (row["reason"]) { "SURRENDER" -> "Surrender"; "TIME" -> "Time up"; else -> "Both solved" }
                Caption("$kind · $reason · Your score first")
                ScoreDetails(row)
                val change = row.countOf("credit")
                if (row.countOf("held") > 0) {
                    if (row["outcome"] == "WIN") {
                        Metric("Prize pool", "${row.countOf("held") * 2} pts")
                        Metric("Performance bonus", "+${row.countOf("performance")} pts")
                        Metric("Total winnings", "${row.countOf("payout")} pts")
                    } else if (change == 0L) Caption("${row.countOf("held")} Profile points returned")
                }
                if (change != 0L) Text("${if (change > 0) "+" else ""}$change Profile pts", color = tint)
            }
        }
    }
}

@Composable
private fun ScoreDetails(row: Data) {
    Metric("Correct · +10", "${row["correct"]}  :  ${row["otherCorrect"]}")
    Metric("Mistakes · −20", "${row["mistakes"]}  :  ${row["otherMistakes"]}")
    Metric("Section bonuses", "+${row.countOf("bonus")}  :  +${row.countOf("otherBonus")}")
    if ("finish" in row) Metric("Finish time", "${row.countOf("finish").asTime()}  :  ${row.countOf("otherFinish").asTime()}")
}

@Composable
internal fun BattleResult(vm: BattleViewModel, settings: AppSettings, feedback: FeedbackController) {
    val row = vm.result
    val outcome = Outcome.valueOf(row.getValue("outcome") as String)
    val difference = abs(row.countOf("score") - row.countOf("other"))
    val win = outcome == Outcome.WIN
    val surrender = row["reason"] == "SURRENDER"
    val color = violet(LocalSudokuColors.current.isDark)
    val motion = remember(row["id"]) { Animatable(0f) }
    val earned = remember(row["id"]) { Animatable(0f) }
    val held = row.countOf("held")
    val performance = row.countOf("performance")
    val paidWin = win && held > 0
    LaunchedEffect(row["id"]) {
        feedback.accent(when (outcome) {
            Outcome.WIN -> R.raw.paper_trio
            Outcome.DRAW -> R.raw.paper_pair
            Outcome.LOSS -> R.raw.paper_glint
        }, settings.soundEnabled, if (win) 1.12f else .88f)
        if (win) feedback.success(settings.soundEnabled, settings.hapticsEnabled)
        motion.animateTo(1f, tween(720))
        if (paidWin) {
            feedback.battleTick(settings.soundEnabled, 1f)
            earned.animateTo(.45f, tween(460, easing = LinearOutSlowInEasing))
            if (performance > 0) feedback.battleTick(settings.soundEnabled, 1.25f)
            earned.animateTo(1f, tween(if (performance > 0) 650 else 180, easing = LinearOutSlowInEasing))
            feedback.accent(R.raw.paper_glint, settings.soundEnabled, 1.15f)
            feedback.soft(false, settings.hapticsEnabled)
        } else earned.animateTo(1f, tween(420))
    }
    val credit = row.countOf("credit")
    Panel {
        Box(Modifier.fillMaxWidth().height(94.dp), contentAlignment = Alignment.Center) {
            if (win) Canvas(Modifier.fillMaxSize()) {
                val t = motion.value
                repeat(34) { i ->
                    val angle = i * 2.4f
                    val x = center.x + cos(angle) * t * size.width * .48f
                    val y = center.y + sin(angle) * size.height * t * .48f + t*t*18
                    drawCircle(color.copy(alpha = 1f-t), (2+i%3).dp.toPx(), Offset(x,y))
                }
            }
            Text(when { win -> "🏆"; outcome == Outcome.DRAW -> "🤝"; else -> "🌱" },
                fontSize = 48.sp, lineHeight = 60.sp, modifier = Modifier.clearAndSetSemantics { }.graphicsLayer {
                    scaleX = .8f + .2f * motion.value + .17f * sin(motion.value * 3.14f)
                    scaleY = scaleX
                })
        }
        Text(when { win -> "Victory!"; outcome == Outcome.DRAW -> "Draw · Well matched!"; surrender -> "Battle surrendered"; else -> "Defeat" },
            Modifier.align(Alignment.CenterHorizontally).paperEntrance(), color = color,
            style = PaperTypography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("${row["score"]}   :   ${row["other"]}", Modifier.align(Alignment.CenterHorizontally).paperEntrance(80),
            style = PaperTypography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(when {
            surrender && win -> "Your opponent surrendered."
            surrender -> "Every battle makes you stronger."
            outcome == Outcome.DRAW -> "Equal scores and solved cells, with no time advantage."
            difference == 0L && row["correct"] != row["otherCorrect"] -> "Solved cells decided the tie."
            difference == 0L -> "The faster finish decided the tie."
            win -> "You won by $difference points."
            difference <= 20 -> "A close battle. Ready for another?"
            row.countOf("bonus") > 0 -> "You earned ${row["bonus"]} bonus points by finishing sections. Keep building on that!"
            else -> "Try finishing the rows with the fewest empty cells first."
        })
        val rival = vm.character
        if (rival == null) Caption("You vs ${row["name"]}") else {
            Row(Modifier.fillMaxWidth().paperEntrance(140), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BattleAvatar(rival.person.avatarId, Modifier.size(54.dp))
                Column(Modifier.weight(1f)) {
                    Text("${rival.name} · ${rival.skill.name} computer", style = PaperTypography.labelLarge, color = color)
                    Text("“${rival.portrait.compliment}”", style = PaperTypography.bodyMedium)
                }
            }
            Caption("Your record vs ${rival.name} · ${vm.computer.against(rival).form()}")
        }
        val data = if (vm.skill == null) vm.online else vm.computer
        Column(Modifier.fillMaxWidth().background(color.copy(.09f), RoundedCornerShape(14.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            val streak = data.countOf("streak")
            val best = data.countOf("high")
            val pool = (held * 2 * (earned.value / .45f).coerceAtMost(1f)).roundToLong()
            val extra = (performance * ((earned.value - .45f) / .55f).coerceIn(0f, 1f)).roundToLong()
            val received = if (paidWin) pool + extra else (row.countOf("payout") * earned.value).roundToLong()
            if (paidWin) {
                Metric("Prize pool", "${pool.scoreText()} pts")
                Metric("Performance bonus", "+${extra.scoreText()} pts")
                Text("Total winnings · ${received.scoreText()} pts", Modifier.graphicsLayer {
                    scaleX = 1f + .045f * sin(((earned.value - .78f) / .22f).coerceIn(0f, 1f) * 3.14159f)
                    scaleY = scaleX
                }, style = PaperTypography.titleLarge, fontWeight = FontWeight.Bold)
            } else if ("held" in row) Text(when {
                held == 0L -> "Free practice · No prize pool"
                outcome == Outcome.DRAW -> "Contribution returned · $held pts"
                else -> "${row["name"]} won the ${held * 2}-point pool"
            }, style = PaperTypography.titleMedium, fontWeight = FontWeight.Bold)
            Text(when {
                credit > 0 -> "Net +${credit.scoreText()} Profile pts"
                credit < 0 -> "Net −${(-credit).scoreText()} Profile pts"
                else -> "Profile score unchanged"
            }, style = PaperTypography.titleMedium, color = color, fontWeight = FontWeight.Bold)
            vm.rank?.let {
                val balance = (it.score.toLong() - row.countOf("payout") + received).coerceAtLeast(0)
                Caption("Profile · ${balance.scoreText()} pts · ${it.rank.title}")
                RankTrack(it)
            }
            Text(when {
                streak > 1 -> "🔥 $streak wins in a row"
                row.countOf("score") == best && best > 0 -> "★ Personal best"
                else -> "${data.countOf("WIN")} wins  ·  ${data.countOf("LOSS")} losses  ·  ${data.countOf("DRAW")} draws"
            }, style = PaperTypography.labelLarge)
        }
        ScoreDetails(row)
    }
}
