package com.paper.sudoku.presentation.global

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.championship.*
import com.paper.sudoku.domain.championship.ContestCountdown
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.profile.MedalCard
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun scoreText(value: Int) = "%d.%02d".format(Locale.ROOT, value / 100, value % 100)
private fun date(value: Instant, zone: ZoneId = ZoneId.systemDefault()) =
    DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm z").withZone(zone).format(value)

@Composable
private fun remaining(timer: ContestCountdown): Long {
    var elapsed by remember(timer) { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(timer) {
        while (timer.remainingMs(elapsed) > 0) {
            delay(250)
            elapsed = SystemClock.elapsedRealtime()
        }
    }
    return (timer.remainingMs(elapsed) + 999) / 1000
}

@Composable
internal fun ChampionshipDestination(modifier: Modifier, onBack: () -> Unit, extra: @Composable () -> Unit = {}) {
    if (!BuildConfig.CHAMPIONSHIP_ENABLED || BuildConfig.CHAMPIONSHIP_ORIGIN.isEmpty()) {
        ChampionshipInformation(modifier, onBack, extra)
        return
    }
    val vm: ChampionshipViewModel = viewModel()
    val account by vm.accounts.collectAsStateWithLifecycle()
    if (account?.uid != vm.owner) return
    val colors = LocalSudokuColors.current
    BackHandler(vm.page != ContestPage.GUIDE) { vm.back() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (vm.page == ContestPage.PENDING) vm.selected?.let { vm.checkSubmission(it) }
        else if (vm.event != null && vm.page in listOf(ContestPage.GUIDE, ContestPage.PAPER, ContestPage.PLAY)) vm.refresh()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.playing?.let(vm::save) }
    when (vm.page) {
        ContestPage.GUIDE -> ChampionshipInformation(modifier, onBack, connected = true, extra = {
            extra()
            EventHeader(vm)
        }, registration = {
            if (vm.owner != null && vm.entry == null &&
                vm.event?.phase in listOf(Phase.REGISTRATION, Phase.PLAYING)) RegistrationCard(vm)
        })
        ContestPage.PLAY -> vm.playing?.let { board ->
            val left = remaining(board.timer)
            LaunchedEffect(board) {
                while (true) {
                    delay(45_000)
                    vm.save(board)
                }
            }
            LaunchedEffect(board, left == 0L) {
                if (left == 0L && !vm.busy) vm.refresh()
            }
            ContestPlay(modifier, board.round, left, board.board.draft,
                vm.error.ifEmpty { board.saveError }, enabled = !vm.busy && !board.conflict,
                expiredText = "Countdown ended. Refresh to confirm the official status.",
                stateFor = board::keypad, input = board::input, undo = board::undo,
                confirm = { vm.confirm(board) }, back = vm::back) {
                when {
                    vm.busy -> Progress(vm)
                    left == 0L -> QuietActionButton("Refresh status", { vm.refresh() })
                    board.conflict -> QuietActionButton("Discard local edits & reload server draft", { vm.reloadBoard(board) })
                    else -> QuietActionButton(if (board.saving) "Saving…" else "Save checkpoint",
                        { vm.save(board) }, enabled = !board.saving)
                }
            }
        }
        else -> key(vm.page) {
            Column(modifier.fillMaxSize().paperTexture(colors).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Progress(vm)
                when (vm.page) {
                    ContestPage.PAPER -> QuestionPaper(vm)
                    ContestPage.PENDING -> PendingResult(vm)
                    ContestPage.RECEIPT -> vm.receipt?.let { ResultCard(it) }
                    ContestPage.HISTORY -> History(vm)
                    ContestPage.RESULTS -> PublishedResults(vm)
                    else -> Unit
                }
                QuietActionButton(when (vm.page) {
                    ContestPage.RECEIPT, ContestPage.PENDING -> "← Return to championship"
                    ContestPage.RESULTS -> "← History"
                    else -> "← Championship guide"
                }, vm::back, enabled = !vm.busy)
            }
        }
    }
}

@Composable
private fun Progress(vm: ChampionshipViewModel) {
    if (vm.busy) {
        var slow by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { delay(4000); slow = true }
        Text(if (slow) "Waiting for the service to wake up. Started timers keep running." else "Checking with the server…",
            style = PaperTypography.bodyMedium)
    }
    if (vm.error.isNotEmpty()) Text(vm.error, color = LocalSudokuColors.current.error)
}

@Composable
private fun EventHeader(vm: ChampionshipViewModel) {
    Progress(vm)
    val event = vm.event
    if (event != null) {
        PaperCard(Modifier.fillMaxWidth(), containerColor = LocalSudokuColors.current.sageAccentSoft) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(event.phase.title, style = PaperTypography.titleLarge)
                Text("Opens ${date(event.opens)}\nResults from ${date(event.publishedAt)}", style = PaperTypography.bodyMedium)
                val player = vm.entry?.registration
                if (player != null) {
                    Text("${player.name} · ${player.zone.id}\nCloses ${date(player.closes, player.zone)}")
                    if (player.inactive) Text("This entry is no longer active.")
                    else PrimaryActionButton("Question paper", { vm.page = ContestPage.PAPER }, enabled = !vm.busy)
                } else if (vm.owner == null) Text("Sign in through Profile and join Global to register.")
                else if (event.phase == Phase.REGISTRATION || event.phase == Phase.PLAYING)
                    Text("Read the rules below, then confirm registration at the end.")
                if (event.phase == Phase.VALIDATION) Text("We’re checking entries. Places appear only after publication.")
                if (event.phase == Phase.PUBLISHED && vm.owner != null)
                    QuietActionButton("View official results", { vm.standings(event.id) }, enabled = !vm.busy)
            }
        }
    }
    QuietActionButton("Refresh event", { vm.refresh() }, enabled = !vm.busy)
    QuietActionButton("Latest championship", { vm.refresh(current = true) }, enabled = !vm.busy)
    if (vm.owner != null) {
        vm.journal.forEach { saved ->
            QuietActionButton("Check submission · ${saved.id.event} · ${saved.id.round.label}",
                { vm.checkSubmission(saved.id) }, enabled = !vm.busy)
        }
        QuietActionButton("Official history & awards", vm::loadHistory, enabled = !vm.busy)
    }
}

@Composable
private fun RegistrationCard(vm: ChampionshipViewModel) {
    PaperCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Register for this paper", style = PaperTypography.titleLarge)
            Text("One registration per account. Your zone and Saturday deadline cannot be changed.")
            OutlinedTextField(vm.zone, { vm.zone = it; vm.eligibility = null }, singleLine = true,
                enabled = !vm.busy, label = { Text("IANA time zone") })
            Progress(vm)
            val eligibility = vm.eligibility
            if (eligibility == null) PrimaryActionButton("Check eligibility", vm::review,
                enabled = !vm.busy && vm.zone in ZoneId.getAvailableZoneIds())
            else {
                Text("Global name: ${vm.alias}\nCloses ${date(eligibility.closes, ZoneId.of(vm.zone))}")
                PrimaryActionButton("Accept rules & register", vm::register, enabled = !vm.busy)
            }
        }
    }
}

@Composable
private fun QuestionPaper(vm: ChampionshipViewModel) {
    val entry = vm.entry
    val event = vm.event ?: return
    Text("${event.id} · Question paper", style = PaperTypography.titleLarge)
    QuietActionButton("Refresh timers & results", { vm.refresh() }, enabled = !vm.busy)
    if (entry == null || entry.registration.inactive || event.phase == Phase.VOID) {
        Text("This entry is unavailable.")
        return
    }
    val open = event.phase == Phase.PLAYING && remaining(entry.closing) > 0L
    if (!open) Text("No new starts available. ${event.phase.title}.")
    for (round in Round.entries) {
        val slot = entry.slots.getValue(round)
        val pending = vm.journal.firstOrNull { it.id.event == event.id && it.id.round == round }
        val action = when {
            pending != null -> "Check submission"
            slot.receipt != null -> "${if (slot.receipt.correct) "Solved" else "Incorrect"} · ${scoreText(slot.receipt.total)}"
            slot.state == RoundState.EXPIRED -> "Expired · 0.00"
            slot.timer != null -> "Resume · ${clockText(remaining(slot.timer))}"
            else -> "Start"
        }
        PrimaryActionButton("${round.label} · $action", { vm.open(round) }, Modifier.fillMaxWidth(),
            enabled = !vm.busy && (pending != null || slot.receipt != null || (open && slot.state != RoundState.EXPIRED)))
    }
    if (event.phase != Phase.PUBLISHED) {
        var confirm by remember { mutableStateOf(false) }
        QuietActionButton("Withdraw from this event", { confirm = true }, enabled = !vm.busy &&
            vm.journal.none { it.id.event == event.id && it.grid != null })
        if (confirm) Dialog(onDismissRequest = { confirm = false }) {
            PaperCard(Modifier.fillMaxWidth()) {
                Column {
                    Text("Withdraw permanently?", style = PaperTypography.titleLarge)
                    Text("You’ll forfeit this week’s entry and cannot register again.")
                    QuietActionButton("Keep my entry", { confirm = false })
                    PrimaryActionButton("Withdraw permanently", { confirm = false; vm.withdraw() })
                }
            }
        }
    }
}

@Composable
private fun PendingResult(vm: ChampionshipViewModel) {
    val id = vm.selected ?: return
    Text("${id.event} · ${id.round.label}", style = PaperTypography.titleLarge)
    if (vm.recovery == Recovery.Expired) Text("Server reports expiry · 0.00. You can still check for a delayed receipt.")
    else Text("Your answer is frozen while we check the server. No points are confirmed yet.")
    PrimaryActionButton("Check saved result", { vm.checkSubmission(id) }, enabled = !vm.busy)
    if (vm.recovery == Recovery.RetryAvailable)
        QuietActionButton("Retry the same submission", { vm.checkSubmission(id, true) }, enabled = !vm.busy)
}

@Composable
private fun ResultCard(result: Receipt) {
    val colors = LocalSudokuColors.current
    PaperCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (result.correct) "Puzzle Solved! 🎉" else "Submission Incorrect",
                style = PaperTypography.headlineMedium, color = if (result.correct) colors.ink else colors.error)
            Text("${result.round.label} · ${clockText(result.remaining)} left at submission")
            if (result.correct) Text("Base points   ${scoreText(result.base)}\nSpeed bonus   +${scoreText(result.bonus)}")
            else Text("Your submitted solution is incorrect. You can continue with the remaining puzzles.")
            HandDrawnDivider()
            Text("Total earned   ${scoreText(result.total)}", style = PaperTypography.titleLarge)
            Text("Locked · Championship points only", style = PaperTypography.bodySmall)
        }
    }
}

@Composable
private fun History(vm: ChampionshipViewModel) {
    Text("Official history", style = PaperTypography.titleLarge)
    QuietActionButton("Refresh history", vm::loadHistory, enabled = !vm.busy)
    if (vm.history.isEmpty() && !vm.busy && vm.error.isEmpty()) Text("No published weeks yet.")
    vm.history.forEach { id -> QuietActionButton("Saturday · $id", { vm.standings(id) }, enabled = !vm.busy) }
    if (vm.history.size >= 10) QuietActionButton("Earlier events", vm::olderEvents, enabled = !vm.busy)
    vm.credits?.let { credits ->
        Text("${credits.total} confirmed lifetime credits", style = PaperTypography.titleMedium)
        credits.rows.forEach { Text("${it.event} · #${it.position} · +${it.points}") }
        if (credits.rows.size >= 10) QuietActionButton("Earlier credits", vm::olderCredits, enabled = !vm.busy)
    }
    vm.medals.groupBy { it.medal }.forEach { (medal, awards) ->
        MedalCard(medal, awards.map { "${it.week.id} · Awarded ${date(it.awardedAt)}" })
    }
    if (vm.medals.size >= 10) QuietActionButton("Earlier medals", vm::olderMedals, enabled = !vm.busy)
}

@Composable
private fun PublishedResults(vm: ChampionshipViewModel) {
    Text("Official results", style = PaperTypography.titleLarge)
    val mine = vm.personal
    if (mine != null) Text("Your place: #${mine.rank} · ${scoreText(mine.total)} points · +${mine.reward} lifetime")
    else Text("No qualifying placement for this account.")
    vm.results?.let { results ->
        Text("${results.id} · ${results.count} qualifying entries")
        results.rows.forEach { Text("#${it.rank}  ${it.name}  ·  ${scoreText(it.total)}") }
        if (results.rows.size < results.count)
            QuietActionButton("More places", { vm.standings(results.id, results.rows.size) }, enabled = !vm.busy)
    }
}
