package com.paper.sudoku.presentation.battle

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import com.paper.sudoku.R
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.profile.*
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.rememberFeedbackController

@Composable
internal fun Swords(modifier: Modifier = Modifier) {
    val ink = violet(LocalSudokuColors.current.isDark)
    Canvas(modifier) {
        val s = size.minDimension
        for (angle in listOf(-44f, 44f)) rotate(angle) {
            val x = center.x
            drawPath(Path().apply {
                moveTo(x, .015f*s); lineTo(x+.065f*s, .16f*s); lineTo(x+.05f*s, .67f*s)
                lineTo(x-.05f*s, .67f*s); lineTo(x-.065f*s, .16f*s); close()
            }, ink)
            drawLine(ink, Offset(x-.16f*s, .69f*s), Offset(x+.16f*s, .69f*s), .08f*s, StrokeCap.Round)
            drawLine(ink, Offset(x,.69f*s), Offset(x,.89f*s), .09f*s, StrokeCap.Round)
            drawCircle(ink, .075f*s, Offset(x, .91f*s))
        }
    }
}

@Composable
internal fun BattleScreen(vm: BattleViewModel, settings: AppSettings, modifier: Modifier, signIn: () -> Unit, home: () -> Unit) {
    val colors = LocalSudokuColors.current
    val accent = violet(colors.isDark)
    val feedback = rememberFeedbackController()
    var foreground by remember { mutableStateOf(false) }
    var finalSweep by remember { mutableStateOf(false) }
    LaunchedEffect(settings.soundEnabled, foreground) {
        if (settings.soundEnabled && foreground) feedback.prepareAccents() else feedback.silenceAccent()
    }
    val seconds = (vm.remaining + 999) / 1000
    val beat = if (vm.stage == Stage.COUNTDOWN && vm.remaining <= COUNTDOWN) seconds.coerceIn(1, 3) else 0L
    LaunchedEffect(vm.stage, beat, foreground) {
        if (!foreground) return@LaunchedEffect
        when (vm.stage) {
            Stage.COUNTDOWN -> if (beat > 0) {
                feedback.battleTick(settings.soundEnabled, 1.35f - beat * .15f)
                feedback.soft(false, settings.hapticsEnabled)
            }
            Stage.ACTIVE -> if (seconds >= 299) feedback.accent(R.raw.paper_glint, settings.soundEnabled)
            Stage.READY -> if (vm.kind != "quick") feedback.accent(R.raw.paper_pair, settings.soundEnabled)
            else -> Unit
        }
    }
    var page by rememberSaveable { mutableStateOf("") }
    var exit by remember { mutableStateOf(false) }
    var confirmCancel by remember(vm.stage) { mutableStateOf(false) }
    val guest = vm.owner == PartitionIds.GUEST
    LifecycleResumeEffect(vm) {
        foreground = true
        vm.visibility(true)
        onPauseOrDispose {
            foreground = false
            finalSweep = false
            vm.visibility(false)
        }
    }
    fun back() {
        when (vm.stage) {
            Stage.LOBBY -> if (page.isEmpty()) home() else page = ""
            Stage.RESULT, Stage.CANCELLED, Stage.EXPIRED, Stage.PENDING -> home()
            Stage.CONNECTING -> home()
            Stage.MATCHING -> vm.cancelSearch()
            Stage.ACTIVE -> exit = true
            Stage.COUNTDOWN -> if (vm.cancellationRequiresConfirmation) confirmCancel = true else vm.exitMatch()
            else -> vm.exitMatch()
        }
    }
    BackHandler { back() }
    if (confirmCancel && vm.stage == Stage.COUNTDOWN) AlertDialog(
        onDismissRequest = { confirmCancel = false },
        title = { Text("Cancel this battle?") },
        text = { Text("Cancelling costs $CANCELLATION_FEE Profile points. You’ll get ${vm.held - CANCELLATION_FEE} of your ${vm.held} points back. The countdown continues.") },
        confirmButton = { TextButton({ confirmCancel = false; vm.confirmCancellation() }) { Text("Cancel battle") } },
        dismissButton = { TextButton({ confirmCancel = false }) { Text("Keep playing") } })
    if (exit && vm.stage == Stage.ACTIVE) AlertDialog(onDismissRequest = { exit = false },
        containerColor = colors.paperElevated, titleContentColor = colors.ink, textContentColor = colors.ink,
        title = { Text("Surrender this battle?") }, text = {
            Text(if (vm.held > 0) "You’ll lose this match and your ${vm.held} points. The clock is still running."
                else "This counts as a practice loss. Your Profile points won’t change.")
        },
        confirmButton = { TextButton({ exit = false; vm.exitMatch() }) { Text("Surrender", color = colors.error) } },
        dismissButton = { TextButton({ exit = false }) { Text("Keep playing") } })
    CompositionLocalProvider(LocalContentColor provides colors.ink) {
        Box(modifier.fillMaxSize().padding(horizontal = 12.dp), contentAlignment = Alignment.TopCenter) {
            if (vm.stage == Stage.ACTIVE || (finalSweep && vm.mine.done &&
                    (vm.stage == Stage.PENDING || vm.stage == Stage.RESULT))) {
                Arena(vm, settings, feedback, foreground, { finalSweep = it }) { exit = true }
                return@Box
            }
            val scroll = rememberScrollState()
            val faceOff = vm.finding || vm.stage == Stage.COUNTDOWN
            LaunchedEffect(page, if (faceOff) Stage.COUNTDOWN else vm.stage) { scroll.scrollTo(0) }
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(scroll).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(::back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                    Text(when (page) {
                        "statistics", "practiceRecords" -> "Battle records"
                        "rules" -> "How to play"
                        "friend" -> "Private battle"
                        else -> "Battle"
                    }, style = PaperTypography.headlineMedium, modifier = Modifier.weight(1f))
                    Swords(Modifier.size(32.dp))
                }
                if (!faceOff && vm.message.isNotBlank() && (vm.stage != Stage.LOBBY || page == "" || page == "friend")) {
                    Text(vm.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = accent)
                }
                if (faceOff) {
                    FaceOff(vm, settings, feedback, foreground, beat)
                    if (vm.disconnected) QuietActionButton("Reconnect", vm::retry, enabled = !vm.busy)
                    QuietActionButton("Cancel", ::back, Modifier.align(Alignment.CenterHorizontally), enabled = !vm.drawing)
                    return@Column
                }
                if (vm.disconnected || vm.liveUnavailable) QuietActionButton("Reconnect", vm::retry, enabled = !vm.busy)
                when (vm.stage) {
                    Stage.ACTIVE -> Unit
                    Stage.LOBBY -> {
                        fun choose(destination: String) {
                            feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                            feedback.battleTick(settings.soundEnabled, if (destination == "quick") 1.23f else .92f)
                            when {
                                guest && destination == "friend" -> signIn()
                                destination == "quick" -> vm.quickMatch()
                                else -> page = destination
                            }
                        }
                        when (page) {
                            "" -> BattleHub(vm, guest, ::choose)
                            "friend" -> {
                                var code by rememberSaveable { mutableStateOf("") }
                                Heading("Play with Friend")
                                PrimaryActionButton("Create Room", { page = ""; vm.enter("create") }, enabled = !vm.busy)
                                OutlinedTextField(code, { code = it.uppercase().filter(Char::isLetterOrDigit).take(6) },
                                    Modifier.fillMaxWidth(), singleLine = true, label = { Text("Six-character code") })
                                QuietActionButton("Join Room", { page = ""; vm.enter("join", code) }, enabled = code.length == 6 && !vm.busy)
                            }
                            "rules" -> Panel {
                                Heading("Battle Rules")
                                Text("Two players, the same Easy puzzle, five minutes. The clock never pauses. Finish first and wait for your opponent or the deadline.")
                                Text("+10 per correct cell. Correct cells lock. Wrong answers cost 20 points, even below zero. Notes are free. Undo and erase only change notes. No hints or boosters.")
                                Text("Finish a row +4  ·  Column +5  ·  Box +6", style = PaperTypography.titleMedium, color = accent)
                                Text("Each section pays once per player. Close all three with one move for +25 total. These bonuses are part of your match score.")
                                Text("Higher score wins. Ties go to more solved cells, then faster completion if both finish. Still level? It’s a draw.")
                                Text("Quick Match looks for an online player for up to six seconds, then draws a computer rival. Private rooms are for friends only.")
                                Text("Each player contributes $CONTRIBUTION Profile points. The winner receives the $PRIZE_POOL-point pool plus their final board score, never less than zero for the bonus. A loss costs $CONTRIBUTION points. A draw returns both contributions. Only winners earn the performance bonus.")
                                Text("Cancel for free before the reveal. After the reveal and before play, cancelling costs $CANCELLATION_FEE points and returns ${CONTRIBUTION - CANCELLATION_FEE}. Below $CONTRIBUTION points, Quick Match is free practice with no rewards or penalties.")
                                val portrait = if (com.paper.sudoku.BuildConfig.PUBLIC_AVATARS_ENABLED) "shared avatar (if enabled), " else ""
                                Text("Surrender after the start counts as a loss. Online opponents see your name, ${portrait}synced lifetime rank, score and online record. Online scores are provisional. Only moves received before time expires count. Computer results stay on this device.")
                            }
                            else -> BattleStats(vm.online, vm.computer, guest, practiceFirst = page == "practiceRecords")
                        }
                    }
                    Stage.MATCHING, Stage.SEARCHING, Stage.COUNTDOWN -> Unit
                    Stage.CONNECTING -> {
                        Heading("Connecting…")
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = accent)
                        QuietActionButton("Cancel", ::back)
                    }
                    Stage.WAITING, Stage.READY -> {
                        Panel {
                            Heading(if (vm.stage == Stage.WAITING) "Private room" else "Opponent found")
                            if (vm.stage == Stage.WAITING) Invitation(vm.code)
                            val people = listOf(vm.profile to vm.ready, vm.opponent to vm.rivalReady)
                            people.forEachIndexed { i, (person, ready) ->
                                Row(Modifier.fillMaxWidth().paperEntrance(70*i), verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    if (person.name.isNotEmpty()) BattleAvatar(person.avatarId, Modifier.size(40.dp), person.name)
                                    Column(Modifier.weight(1f)) {
                                        Text(person.name.ifBlank { "Waiting for a friend…" }, style = PaperTypography.titleMedium)
                                        if (person.name.isNotEmpty()) {
                                            val rank = if (i == 0) vm.rank else vm.rivalRank
                                            if (rank != null) Caption("${rank.rank.title} · ${rank.score.scoreText()} pts")
                                            else if (i == 1 && vm.skill != null) Caption("${vm.skill!!.name} · Computer")
                                        }
                                    }
                                    if (ready) Text("Ready ✓", color = colors.correct)
                                }
                            }
                            Caption("$CONTRIBUTION points each · Winner takes $PRIZE_POOL + board score")
                            Caption("Room closes in ${(vm.remaining+999)/1000}s")
                        }
                        if (vm.stage == Stage.READY && !vm.ready) PrimaryActionButton("I’m ready", vm::readyUp, enabled = !vm.busy)
                        QuietActionButton("Cancel", vm::exitMatch)
                    }
                    Stage.PENDING -> {
                        Heading(if (vm.skill == null) "Result pending" else "Saving result…")
                        Caption("You can return Home. Open Battle to check the official result.")
                        QuietActionButton("Back to Home", home, Modifier.fillMaxWidth())
                    }
                    Stage.EXPIRED, Stage.CANCELLED -> {
                        Heading(if (vm.stage == Stage.EXPIRED) "Room expired" else "Battle cancelled")
                        if (vm.message.isBlank()) Caption("No points changed.")
                        PrimaryActionButton("Back to Battle", vm::lobby)
                    }
                    Stage.RESULT -> {
                        BattleResult(vm, settings, feedback)
                        PrimaryActionButton(when {
                            vm.skill == null && vm.kind != "quick" -> "Create another room"
                            (vm.rank?.score ?: 0) < CONTRIBUTION -> "Quick Match · Free practice"
                            else -> "Quick Match · $CONTRIBUTION pts"
                        }, vm::playAgain, Modifier.fillMaxWidth())
                        QuietActionButton("Battle records", {
                            page = if (vm.skill != null) "practiceRecords" else "statistics"
                            vm.lobby()
                        }, Modifier.fillMaxWidth())
                        QuietActionButton("Back to Home", home, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun Invitation(code: String) {
    val context = LocalContext.current
    Text(code, style = PaperTypography.headlineMedium, color = violet(LocalSudokuColors.current.isDark))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuietActionButton("Copy", {
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("Battle", code))
        }, Modifier.weight(1f))
        QuietActionButton("Share", {
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
                "Play Paper Sudoku with me! Open Battle → Play with Friend and join $code.")
            context.startActivity(Intent.createChooser(share, "Share invitation"))
        }, Modifier.weight(1f))
    }
}
