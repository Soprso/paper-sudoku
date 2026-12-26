package com.paper.sudoku.presentation.global

import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.UpdateDot
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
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
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.data.championship.RoundState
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
        ChampionshipInformation(modifier, onBack, extra, event = null)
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
        }, event = vm.event, registration = {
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
            if (vm.confirmLeaveRound) Dialog(onDismissRequest = { vm.confirmLeaveRound = false }) {
                PaperDialogCard(Modifier.fillMaxWidth(), borderColor = ChampionshipPalette.antiqueGold) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Leave this round?", style = PaperTypography.titleLarge)
                        Text("Your round timer will keep running. Your saved checkpoint can be resumed from the question paper.",
                            style = PaperTypography.bodyMedium)
                        QuietActionButton("Keep playing", { vm.confirmLeaveRound = false })
                        PrimaryActionButton("Leave round", vm::leaveRound, Modifier.fillMaxWidth())
                    }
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
                    ContestPage.COMPLETE -> CompletionScreen(vm)
                    ContestPage.HISTORY -> History(vm)
                    ContestPage.RESULTS -> PublishedResults(vm)
                    else -> Unit
                }
                QuietActionButton(when (vm.page) {
                    ContestPage.RECEIPT, ContestPage.PENDING -> "← Return to championship"
                    ContestPage.COMPLETE -> "Return to Global"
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
    val colors = LocalSudokuColors.current
    val event = vm.event
    if (event == null) {
        if (vm.busy) {
            Text("Confirming the official weekly event…", style = PaperTypography.bodyMedium,
                color = colors.inkSecondary)
        } else {
            PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, containerColor = colors.paperElevated,
                borderColor = ChampionshipPalette.antiqueGold,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Championship temporarily unavailable",
                        style = PaperTypography.titleMedium, color = ChampionshipPalette.antiqueGold)
                    Text(vm.error.ifBlank { "The official event could not be confirmed right now. No seat availability or countdown is being shown." },
                        style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    QuietActionButton("Retry official event", { vm.refresh() }, enabled = !vm.busy)
                }
            }
        }
        return
    }
    run {
        val updates = LocalUpdates.current
        val matching = updates.value("contest") == "${event.id}:${event.phase.name}"
        Column(if (matching) Modifier.readOnView("contest") else Modifier) {
        ChampionshipStatusCard(
            when (event.phase) {
                Phase.UPCOMING -> "The next field is taking shape"
                Phase.REGISTRATION -> "Registration is open"
                Phase.PLAYING -> "Championship live"
                Phase.VALIDATION -> "Results under review"
                Phase.PUBLISHED -> "Official results published"
                Phase.UNAVAILABLE -> "Championship unavailable"
                Phase.VOID -> "Championship cancelled"
            },
            when (event.phase) {
                Phase.UPCOMING -> "Registration opens at the official Monday time shown above."
                Phase.REGISTRATION -> "Reserve a free place before the global registration deadline."
                Phase.PLAYING -> "Your global closing time is fixed by the server. Started rounds continue to run."
                Phase.VALIDATION -> "Entries are being checked. Places and rewards appear only after publication."
                Phase.PUBLISHED -> "The official result is sealed. View the published ranking and confirmed rewards."
                Phase.UNAVAILABLE -> "The service could not establish an official event. Try again later."
                Phase.VOID -> "This event was cancelled and cannot be entered."
            }
        )
        }
        if ((event.phase == Phase.REGISTRATION || event.phase == Phase.PLAYING) &&
            vm.entry == null && vm.owner == null
        ) {
            ChampionshipSeatProgress(event)
        }
        if (vm.entry?.registration != null) {
            ChampionshipRegistrationCard(event, registered = true,
                alias = vm.entry!!.registration.name) {
                val player = vm.entry!!.registration
                if (player.inactive) {
                    Text("This registration is no longer active.",
                        color = ChampionshipPalette.silver)
                } else if (event.phase == Phase.PLAYING &&
                    remaining(vm.entry!!.closing) > 0L) {
                    ChampionshipActionButton("Enter Championship", { vm.page = ContestPage.PAPER },
                        Modifier.fillMaxWidth(), enabled = !vm.busy)
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("OFFICIAL EVENT WINDOWS · ${ZoneId.systemDefault().id}",
                    style = PaperTypography.labelSmall, color = colors.inkSecondary)
                Text("Registration ${date(event.registrationOpens)}\n" +
                    "Competition ${date(event.opens)} – ${date(event.closes)}\n" +
                    "Scheduled results ${date(event.publishedAt)}", style = PaperTypography.bodyMedium)
                if (vm.entry?.registration == null && vm.owner == null)
                    Text("Sign in through Profile and join Global to register.")
                else if (vm.entry?.registration == null &&
                    (event.phase == Phase.REGISTRATION || event.phase == Phase.PLAYING))
                    Text("Review the competition rules, then confirm your registration.")
                if (event.phase == Phase.VALIDATION) Text("We’re checking entries. Places appear only after publication.")
                if (event.phase == Phase.PUBLISHED && vm.owner != null)
                    QuietActionButton("View official results", { vm.standings(event.id) }, enabled = !vm.busy)
        }
    }
    QuietActionButton("Refresh event", { vm.refresh() }, enabled = !vm.busy)
    if (vm.owner != null) {
        vm.journal.forEach { saved ->
            QuietActionButton("Check submission · ${saved.id.event} · ${saved.id.round.label}",
                { vm.checkSubmission(saved.id) }, enabled = !vm.busy)
        }
        UpdateDot(LocalUpdates.current.unread("reward"), "Official awards")
        QuietActionButton("Official history & awards", vm::loadHistory, enabled = !vm.busy)
    }
}

@Composable
private fun RegistrationCard(vm: ChampionshipViewModel) {
    val event = vm.event ?: return
    ChampionshipRegistrationCard(event) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!event.soldOut) {
            OutlinedTextField(vm.zone, { vm.zone = it; vm.eligibility = null }, singleLine = true,
                enabled = !vm.busy && !event.soldOut,
                label = { Text("IANA time zone", color = ChampionshipPalette.silver) })
            Progress(vm)
            val eligibility = vm.eligibility
            if (eligibility == null) PrimaryActionButton("Check eligibility", vm::review,
                enabled = !vm.busy && !event.soldOut && vm.zone in ZoneId.getAvailableZoneIds())
            else {
                Text("Global name: ${vm.alias}\nGlobal close ${date(eligibility.closes)}",
                    color = ChampionshipPalette.silver)
                ChampionshipActionButton("Reserve your seat", vm::register,
                    enabled = !vm.busy && !event.soldOut)
            }
            }
        }
    }
}

@Composable
private fun QuestionPaper(vm: ChampionshipViewModel) {
    val entry = vm.entry
    val event = vm.event ?: return
    if (entry == null || entry.registration.inactive || event.phase == Phase.VOID) {
        ChampionshipStatusCard("Championship entry unavailable",
            "Refresh to check the authoritative registration and round status.")
        QuietActionButton("Refresh status", { vm.refresh() }, enabled = !vm.busy)
        return
    }
    val closing = remaining(entry.closing)
    val open = event.phase == Phase.PLAYING && closing > 0L
    val confirmed = Round.entries.count { entry.slots[it]?.receipt != null }
    ChampionshipPaperHeader(
        eventDate = event.opens.atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
        participant = "${entry.registration.name} · REGISTERED",
        closing = if (closing > 0) globalClockText(closing) else "CLOSED",
        confirmed = confirmed
    )
    QuietActionButton("Refresh timers & results", { vm.refresh() }, enabled = !vm.busy)
    if (!open) ChampionshipStatusCard(
        "No new rounds can start",
        "The global competition is ${event.phase.title.lowercase()}. Any round already in progress keeps its server-authoritative timer."
    )
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Round.entries.forEach { round ->
            val slot = entry.slots.getValue(round)
            val pending = vm.journal.firstOrNull { it.id.event == event.id && it.id.round == round }
            val action = when {
                pending != null -> "Check submission"
                slot.receipt != null -> "${if (slot.receipt.correct) "Solved" else "Incorrect"} · ${scoreText(slot.receipt.total)}"
                slot.state == RoundState.EXPIRED -> "Expired · 0.00"
                slot.timer != null -> "Resume · ${clockText(remaining(slot.timer))}"
                else -> "Start question"
            }
            val stateLabel = when {
                pending != null -> "Submission pending"
                slot.state == RoundState.COMPLETED -> "Completed · ${scoreText(slot.receipt?.total ?: 0)}"
                slot.state == RoundState.INCORRECT -> "Incorrect · 0.00"
                slot.state == RoundState.EXPIRED -> "Expired · 0.00"
                slot.state == RoundState.IN_PROGRESS -> "In progress · ${clockText(remaining(slot.timer!!))}"
                else -> "Ready to start"
            }
            ChampionshipRoundCard(
                number = round.ordinal + 1,
                round = round,
                status = stateLabel,
                action = action,
                enabled = !vm.busy && (pending != null || slot.receipt != null ||
                    slot.state == RoundState.IN_PROGRESS ||
                    (open && slot.state == RoundState.NOT_STARTED)),
                onClick = { vm.open(round) },
                prominent = slot.state == RoundState.IN_PROGRESS || slot.state == RoundState.COMPLETED
            )
        }
    }
    if (confirmed == Round.entries.size) {
        PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, containerColor = ChampionshipPalette.midnight,
            borderColor = ChampionshipPalette.gold, contentPadding = PaddingValues(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("All four submissions are confirmed.", color = Color.White,
                    style = PaperTypography.titleMedium)
                Text("Finish is a confirmation only. It does not submit or change any answer.",
                    color = ChampionshipPalette.silver, style = PaperTypography.bodySmall)
                PrimaryActionButton("Finish Championship", vm::finishChampionship,
                    Modifier.fillMaxWidth())
            }
        }
    } else if (Round.entries.any { entry.slots[it]?.state == RoundState.EXPIRED }) {
        ChampionshipStatusCard("Attempt incomplete",
            "An expired or incomplete round cannot be restored by finishing. Any already confirmed submissions remain on your entry.")
    }
    if (event.phase != Phase.PUBLISHED) {
        var confirm by remember { mutableStateOf(false) }
        QuietActionButton("Withdraw from this event", { confirm = true }, enabled = !vm.busy &&
            vm.journal.none { it.id.event == event.id && it.grid != null })
        if (confirm) Dialog(onDismissRequest = { confirm = false }) {
            PaperDialogCard(Modifier.fillMaxWidth()) {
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
private fun CompletionScreen(vm: ChampionshipViewModel) {
    val event = vm.event ?: return
    val colors = LocalSudokuColors.current
    PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, containerColor = ChampionshipPalette.midnight,
        borderColor = ChampionshipPalette.gold, contentPadding = PaddingValues(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            ChampionshipTrophyArtwork(Modifier.fillMaxWidth().height(136.dp))
            Text("Championship completed", style = PaperTypography.headlineMedium,
                color = ChampionshipPalette.champagne)
            Text("Your four submissions have been received. Official results will be available after validation.",
                style = PaperTypography.titleMedium, color = Color.White)
            Text("Scheduled publication · ${date(event.publishedAt)}",
                style = PaperTypography.bodyMedium, color = ChampionshipPalette.silver)
            Text("Completion confirms receipt only; it does not imply correctness, qualification or rewards.",
                style = PaperTypography.bodySmall, color = colors.inkFaint)
            PrimaryActionButton("Return to Global", { vm.page = ContestPage.GUIDE },
                Modifier.fillMaxWidth())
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
    PaperCard(Modifier.fillMaxWidth(), cornerRadius = 10.dp) {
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
    val latest = LocalUpdates.current.value("reward")
    Text("Official history", style = PaperTypography.titleLarge)
    QuietActionButton("Refresh history", vm::loadHistory, enabled = !vm.busy)
    if (vm.history.isEmpty() && !vm.busy && vm.error.isEmpty()) Text("No published weeks yet.")
    vm.history.forEach { id -> QuietActionButton("Saturday · $id", { vm.standings(id) }, enabled = !vm.busy) }
    if (vm.history.size >= 10) QuietActionButton("Earlier events", vm::olderEvents, enabled = !vm.busy)
    vm.credits?.let { credits ->
        Text("${credits.total} confirmed lifetime credits", style = PaperTypography.titleMedium)
        credits.rows.forEach {
            Text("${it.event} · #${it.position} · +${it.points}",
                if (it.event == latest) Modifier.readOnView("reward") else Modifier)
        }
        if (credits.rows.size >= 10) QuietActionButton("Earlier credits", vm::olderCredits, enabled = !vm.busy)
    }
    vm.medals.groupBy { it.medal }.forEach { (medal, awards) ->
        Column(if (awards.any { it.week.id == latest }) Modifier.readOnView("reward") else Modifier) {
            MedalCard(medal, awards.map { "${it.week.id} · Awarded ${date(it.awardedAt)}" })
        }
    }
    if (vm.medals.size >= 10) QuietActionButton("Earlier medals", vm::olderMedals, enabled = !vm.busy)
}

@Composable
private fun PublishedResults(vm: ChampionshipViewModel) {
    Text("Official results", style = PaperTypography.headlineMedium)
    ChampionshipStatusCard("Results sealed by the Championship server",
        "This ranking is official. Scores and rewards are not calculated on the device.")
    val mine = vm.personal
    if (mine != null) {
        PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, containerColor = ChampionshipPalette.midnight,
            contentPadding = PaddingValues(14.dp)) {
            Text("YOUR OFFICIAL RESULT", style = PaperTypography.labelLarge,
                color = ChampionshipPalette.champagne)
            Text("#${mine.rank}  ·  ${scoreText(mine.total)} championship points",
                style = PaperTypography.titleLarge, color = Color.White)
            Text(if (mine.reward > 0) "+${mine.reward} confirmed lifetime credits"
                else "No podium credits for this result",
                color = ChampionshipPalette.silver)
        }
    } else Text("No qualifying placement for this account.",
        color = LocalSudokuColors.current.inkSecondary)
    vm.results?.let { results ->
        if (results.rows.isNotEmpty()) ChampionshipPodium(results.rows.take(3))
        Text("${results.id} · ${results.count} qualifying entries", style = PaperTypography.titleMedium)
        results.rows.forEach { Text("#${it.rank}  ${it.name}  ·  ${scoreText(it.total)}") }
        if (results.rows.size < results.count)
            QuietActionButton("More places", { vm.standings(results.id, results.rows.size) }, enabled = !vm.busy)
    }
}

@Composable
internal fun ChampionshipPodium(rows: List<Position>) {
    val order = rows.sortedBy { it.rank }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("THE PODIUM", style = PaperTypography.labelLarge,
            color = ChampionshipPalette.antiqueGold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom) {
            order.sortedByDescending { it.rank }.forEach { row ->
                val medal = when (row.rank) {
                    1 -> ChampionshipMedal.GOLD
                    2 -> ChampionshipMedal.SILVER
                    3 -> ChampionshipMedal.BRONZE
                    else -> null
                }
                PaperCard(Modifier.weight(1f), cornerRadius = 6.dp, contentPadding = PaddingValues(8.dp),
                    borderColor = if (row.rank == 1) ChampionshipPalette.gold
                    else LocalSudokuColors.current.border) {
                    if (medal != null) ChampionshipMedalArtwork(medal, true, Modifier.size(42.dp))
                    Text("#${row.rank}", style = PaperTypography.titleMedium)
                    Text(row.name, maxLines = 2, style = PaperTypography.bodySmall)
                    Text(scoreText(row.total), style = PaperTypography.labelLarge)
                    if (row.reward > 0) Text("+${row.reward} credits",
                        style = PaperTypography.labelSmall,
                        color = ChampionshipPalette.antiqueGold)
                }
            }
        }
    }
}
