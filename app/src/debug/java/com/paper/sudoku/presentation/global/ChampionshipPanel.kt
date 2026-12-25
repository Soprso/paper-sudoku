package com.paper.sudoku.presentation.global

import android.os.SystemClock
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paper.sudoku.championship.PuzzleStatus
import com.paper.sudoku.championship.SubmissionResult
import com.paper.sudoku.domain.championship.*
import com.paper.sudoku.data.championship.Event
import com.paper.sudoku.data.championship.Phase
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.game.GameUiState
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.data.retention.ReminderNotificationManager
import com.paper.sudoku.domain.retention.ReminderMessages
import kotlinx.coroutines.*
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val WARNING = "DEVELOPER TESTING — NOT AN OFFICIAL EVENT"
internal fun points(cents: Int) = "%d.%02d".format(Locale.ROOT, cents / 100, cents % 100)

internal enum class SeatPreviewMode { AVAILABLE, SOLD_OUT, REGISTERED }
internal enum class LandingPreviewMode {
    UPCOMING, AVAILABLE, NEARLY_FULL, SOLD_OUT, REGISTERED, ACTIVE, VALIDATION, PUBLISHED, UNAVAILABLE
}

internal class ChampionshipPanelModel : ViewModel() {
    var event by mutableStateOf<ChampionshipSandbox?>(null)
    var generating by mutableStateOf(false)
    var message by mutableStateOf("")
    var panel by mutableStateOf(false)
    var registering by mutableStateOf(false)
    var round by mutableStateOf<Round?>(null)
    var result by mutableStateOf<SubmissionResult?>(null)
    var pending by mutableStateOf<PendingGrid?>(null)
        private set
    var delivery by mutableStateOf(Delivery.NORMAL)
    var preview by mutableStateOf(false)
    var seconds by mutableIntStateOf(0)
    var zone by mutableStateOf(ZoneId.systemDefault().id)
    var seatPreview by mutableStateOf(SeatPreviewMode.AVAILABLE)
    var landingPreview by mutableStateOf<LandingPreviewMode?>(null)
    var localCompleted by mutableStateOf(false)
    val drafts = mutableStateMapOf<Round, ContestDraft>()
    val notes = mutableStateMapOf<Pair<Round, Int>, Set<Int>>()
    private data class Edit(val index: Int, val digit: Int, val notes: Set<Int>)
    private val undo = Round.entries.associateWith { mutableStateListOf<Edit>() }

    fun keypadState(round: Round, selected: Int?, pencil: Boolean): GameUiState {
        val draft = drafts.getValue(round)
        return GameUiState(
            isLoading = false,
            cells = draft.cells().map { it.copy(notes = notes[round to it.index].orEmpty()) },
            selectedIndex = selected,
            highlightedNumber = selected?.let { draft.grid[it].digitToInt() } ?: 0,
            completedNumbers = (1..9).filterTo(mutableSetOf()) { digit ->
                draft.grid.count { it == digit.digitToChar() } == 9
            },
            pencilMode = pencil,
            canUndo = undo.getValue(round).isNotEmpty()
        )
    }

    fun input(round: Round, index: Int?, digit: Int, pencil: Boolean) {
        if (locked(round)) return
        val draft = drafts.getValue(round)
        if (index == null || draft.clues[index] != '0') return
        val key = round to index
        val old = Edit(index, draft.grid[index].digitToInt(), notes[key].orEmpty())
        if (pencil && digit != 0) {
            if (old.digit != 0) return
            notes[key] = if (digit in old.notes) old.notes - digit else old.notes + digit
        } else {
            if (old.digit == digit && old.notes.isEmpty()) return
            notes.remove(key)
            drafts[round] = draft.edit(index, digit)
        }
        undo.getValue(round).add(old)
    }

    fun undoInput(round: Round): Int? {
        if (locked(round)) return null
        val old = undo.getValue(round).removeLastOrNull() ?: return null
        drafts[round] = drafts.getValue(round).edit(old.index, old.digit)
        notes[round to old.index] = old.notes
        return old.index
    }
    val history = mutableStateMapOf<String, String>()
    var revision by mutableIntStateOf(0)

    private fun locked(slot: Round) = pending?.round == slot ||
        event?.attempt?.rounds?.get(slot)?.solve != null

    fun confirm(slot: Round) {
        if (round != slot || pending != null || locked(slot)) return
        val grid = drafts.getValue(slot).grid
        if (grid.length != 81 || grid.any { it !in '1'..'9' }) return
        val request = PendingGrid(requireNotNull(event).paper.eventId, slot, grid)
        pending = request
        round = null
        val mode = delivery
        delivery = Delivery.NORMAL
        if (mode != Delivery.BEFORE) send(request, mode == Delivery.AFTER)
    }

    private fun send(request: PendingGrid, loseResponse: Boolean) {
        val sandbox = requireNotNull(event)
        require(request.eventId == sandbox.paper.eventId)
        try {
            val receipt = sandbox.submit(request.round, request.grid, request.id)
            if (!loseResponse) showReceipt(receipt)
        } catch (_: IllegalArgumentException) {
            val stored = sandbox.recover(request.round)
            if (stored != null) showReceipt(stored) else {
                pending = null
                message = if (sandbox.attempt?.status(request.round, sandbox.now) == PuzzleStatus.EXPIRED)
                    "Time expired · 0.00 points." else "Submission rejected. No points awarded."
            }
        }
        revision++
    }

    /** Rebuild the client from the isolated store, never from a cached result. */
    fun reopen(sandbox: ChampionshipSandbox, slot: Round, outstanding: PendingGrid? = null) {
        require(outstanding == null || (outstanding.eventId == sandbox.paper.eventId && outstanding.round == slot))
        event = sandbox
        round = null
        result = null
        pending = outstanding
        sandbox.recover(slot)?.let(::showReceipt)
    }

    fun reconcile() {
        val request = pending ?: return
        val sandbox = event ?: return
        val receipt = sandbox.recover(request.round)
        when {
            receipt != null -> showReceipt(receipt)
            sandbox.attempt?.status(request.round, sandbox.now) == PuzzleStatus.IN_PROGRESS ->
                send(request, false)
            else -> {
                pending = null
                message = "Time expired. No submission was accepted · 0.00 points."
            }
        }
    }

    fun showReceipt(receipt: SubmissionResult) {
        result = receipt
        pending = null
        drafts.remove(receipt.round)
        undo.getValue(receipt.round).clear()
        notes.keys.filter { it.first == receipt.round }.forEach { notes.remove(it) }
    }

    fun create() {
        if (generating) return
        generating = true
        message = ""
        viewModelScope.launch {
            try {
                val next = withContext(Dispatchers.Default) {
                    ChampionshipSandbox(ChampionshipWeek.preview(Instant.now()), SystemClock::elapsedRealtime)
                }
                drafts.clear()
                notes.clear()
                undo.values.forEach { it.clear() }
                event = next
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Couldn’t generate a verified paper. Try again."
            } finally {
                generating = false
            }
        }
    }

    fun reset() {
        pending = null
        result = null
        delivery = Delivery.NORMAL
        preview = false
        event = null
        drafts.clear()
        notes.clear()
        undo.values.forEach { it.clear() }
        history.clear()
        seconds = 0
        message = ""
        registering = false
        round = null
        zone = ZoneId.systemDefault().id
        seatPreview = SeatPreviewMode.AVAILABLE
        localCompleted = false
    }

    fun action(block: () -> Unit) {
        message = ""
        try {
            block()
        } catch (_: IllegalArgumentException) {
            message = "Not accepted. Check the registration, deadline or completed grid."
        } catch (_: IllegalStateException) {
            message = "This action isn’t available at this stage."
        }
        revision++
    }

    fun seedPendingSubmission() {
        val sandbox = event ?: return
        val slot = Round.EASY_1
        val playing = sandbox.start(slot, seconds)
        val solution = SudokuSolver.solve(SudokuBoard.fromGridString(playing.clues))
            ?.toGridString() ?: return
        drafts[slot] = ContestDraft(playing.clues, solution)
        round = slot
        delivery = Delivery.BEFORE
        confirm(slot)
    }

    fun seedConfirmedSubmissions() {
        val sandbox = event ?: return
        if (pending != null) return
        Round.entries.forEach { slot ->
            if (sandbox.attempt?.rounds?.get(slot)?.solve == null) {
                val playing = sandbox.start(slot, seconds)
                val solution = SudokuSolver.solve(SudokuBoard.fromGridString(playing.clues))
                    ?.toGridString() ?: return@forEach
                sandbox.submit(slot, solution, "local-confirmed-${slot.name}")
            }
        }
        revision++
    }

    fun back() {
        message = ""
        when {
            pending != null -> return
            result != null -> result = null
            preview -> preview = false
            landingPreview != null -> landingPreview = null
            registering -> registering = false
            round != null -> round = null
            else -> panel = false
        }
    }
}

@Composable
internal fun ChampionshipGuide(modifier: Modifier, onBack: () -> Unit) {
    val model: ChampionshipPanelModel = viewModel()
    if (!model.panel) {
        ChampionshipDestination(modifier, onBack, extra = {
            QuietActionButton("Developer testing", { model.panel = true })
        })
        return
    }
    BackHandler { model.back() }
    val event = model.event
    val colors = LocalSudokuColors.current
    val round = model.round
    var tick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(event, model.revision) {
        while (isActive && event?.status == ChampionshipStatus.PLAYING) {
            delay(250)
            tick++
        }
    }
    val now = remember(event, tick, model.revision) { event?.now }
    val stage = event?.status
    val player = event?.registration
    val validated = event?.validationDone == true
    val context = LocalContext.current
    val notifications = remember(context) { ReminderNotificationManager(context) }
    model.landingPreview?.let { scenario ->
        ChampionshipLandingPreview(modifier, scenario) { model.landingPreview = null }
        return
    }
    if (model.preview) {
        MedalPreview(modifier, model::back)
        return
    }
    if (model.pending != null || model.result != null) {
        SubmissionPanel(model, modifier)
        return
    }
    if (model.localCompleted) {
        LocalCompletionPreview(model, modifier)
        return
    }
    if (model.registering && event != null) {
        ChampionshipInformation(modifier, model::back,
            extra = { Text(WARNING, color = colors.error, style = PaperTypography.labelLarge) },
            registration = {
                PaperCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(WARNING, color = colors.error)
                        Text("Register Test Solver", style = PaperTypography.titleLarge)
                        OutlinedTextField(model.zone, { model.zone = it }, singleLine = true,
                            label = { Text("IANA time zone") })
                        val zone = model.zone.takeIf { it in ZoneId.getAvailableZoneIds() }?.let(ZoneId::of)
                        Text(if (zone == null) "Enter a zone such as Asia/Kolkata."
                            else "Global registration closes ${event.paper.week.closes.atZone(ZoneId.systemDefault())}. " +
                                "Your timezone only changes how this is displayed.")
                        Text("No sign-in or real rewards. Only this local test participant is registered.")
                        if (model.message.isNotBlank()) Text(model.message, color = colors.error)
                        PrimaryActionButton("Accept rules & register", {
                            model.action {
                                event.register(model.zone)
                                model.registering = false
                            }
                        }, enabled = zone != null)
                    }
                }
            })
        return
    }
    if (round != null && event != null && now != null) {
        TestGrid(model, event, round, now, modifier)
        return
    }
    LazyColumn(modifier.fillMaxSize().paperTexture(colors), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            QuietActionButton("← Championship guide", model::back)
            Text(WARNING, color = colors.error, style = PaperTypography.titleMedium)
            Text("Local simulation · No Firebase, account or lifetime credits.", color = colors.inkSecondary)
            Text("Local notification preview · respects Android permission and channel settings.",
                style = PaperTypography.bodySmall, color = colors.inkSecondary)
            ReminderMessages.ChampionshipKind.entries.forEach { kind ->
                QuietActionButton("Preview ${kind.name.lowercase().replace('_', ' ')} notification", {
                    notifications.post(ReminderMessages.championship(kind, "debug-2026-12-26"))
                })
            }
            SeatAvailabilityPreview(model)
            SectionLabel("Production landing · isolated scenario previews")
            LandingPreviewMode.entries.forEach { scenario ->
                QuietActionButton("Preview ${scenario.name.lowercase().replace('_', ' ')}", {
                    model.landingPreview = scenario
                })
            }
            QuietActionButton("Preview championship medals", { model.preview = true })
            ScenarioRunner()
            if (model.message.isNotBlank()) Text(model.message, color = colors.ink)
        }
        if (event == null || event.published != null) item {
            PrimaryActionButton(if (model.generating) "Generating paper…" else "Create test championship",
                model::create, enabled = !model.generating)
        }
        if (event != null && now != null) {
            item {
                PaperCard(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(requireNotNull(stage).title, style = PaperTypography.titleLarge)
                        Text("Test clock · ${now.atZone(ZoneId.of(player?.zone ?: "Asia/Kolkata"))
                            .format(DateTimeFormatter.ofPattern("EEE HH:mm:ss z"))}")
                        if (player != null) {
                            Text("${player.publicName} · ${player.zone} · ${points(event.total)} points")
                            if (now >= player.closes) Text("Your local entry window is closed.")
                        }
                        if (stage == ChampionshipStatus.VALIDATION) {
                            Text("Thanks for playing! We’re checking entries. Results arrive Monday at 08:00 India time.")
                        }
                    }
                }
            }
            if (player == null && stage in listOf(ChampionshipStatus.REGISTRATION, ChampionshipStatus.PLAYING)) item {
                PrimaryActionButton("Review rules & register", { model.registering = true })
            }
            if (stage == ChampionshipStatus.UPCOMING) item {
                Text("Registration is not open yet. The event opens Monday at 08:00 IST.")
                QuietActionButton("Open registration · Monday 08:00 IST", {
                    model.action { event.beginRegistration() }
                })
            }
            if (stage == ChampionshipStatus.REGISTRATION) item {
                QuietActionButton("Start test championship", { model.action { event.open() } })
            }
            if (stage == ChampionshipStatus.PLAYING && player != null && now < player.closes) {
                item {
                    Text("Timer speed · applies to the whole test clock", color = colors.ink)
                    Row {
                        for (seconds in listOf(0, 30, 60)) {
                            QuietActionButton(if (seconds == 0) "Normal" else "${seconds}s",
                                { model.seconds = seconds }, enabled = model.seconds != seconds)
                        }
                    }
                    Text("On start, ${if (model.seconds == 0) "normal time" else "${model.seconds}s per full puzzle"}. Other started timers also advance.", color = colors.inkSecondary)
                }
                item { LocalQuestionPaper(model, event, now) }
                item {
                    SectionLabel("Deterministic local examination fixtures")
                    QuietActionButton("Show pending submission · Easy 1", model::seedPendingSubmission)
                    ChampionshipActionButton("Seed four confirmed submissions", model::seedConfirmedSubmissions)
                    Text("These controls use only the in-memory sandbox and never write Firebase or rewards.",
                        color = colors.inkSecondary, style = PaperTypography.bodySmall)
                }
            }
            event.attempt?.rounds?.forEach { (slot, timer) ->
                if (timer.receipt != null) item {
                    QuietActionButton("View locked result · ${slot.label}", {
                        model.showReceipt(requireNotNull(event.recover(slot)))
                    })
                }
            }
            if (stage == ChampionshipStatus.PLAYING) item {
                QuietActionButton("Close worldwide · skip to Sunday", { model.action { event.close() } })
            }
            if (stage == ChampionshipStatus.VALIDATION) item {
                if (!validated) PrimaryActionButton("Validate submissions", { model.action { event.validate() } })
                else PrimaryActionButton("Publish test results · Monday", {
                    model.action {
                        val released = event.publish()
                        val result = released.results.singleOrNull()
                        model.history[released.eventId] = "Test Solver · ${points(event.total)} points\n" +
                            (result?.let { "Rank #${it.position} · simulated reward +${it.reward?.points ?: 0}" }
                                ?: "Incomplete · unranked · no reward")
                    }
                })
            }
        }
        if (model.history.isNotEmpty()) item {
            SectionLabel("Published test history")
            model.history.forEach { (id, summary) ->
                Text("${id.take(13)}\n$summary", color = colors.ink, modifier = Modifier.padding(vertical = 8.dp))
            }
        }
        if (event != null) item {
            QuietActionButton("Reset test event & test history", model::reset, enabled = !model.generating)
        }
    }
}

@Composable
private fun SeatAvailabilityPreview(model: ChampionshipPanelModel) {
    val capacity = 50
    val reserved = when (model.seatPreview) {
        SeatPreviewMode.AVAILABLE -> 18
        SeatPreviewMode.SOLD_OUT -> capacity
        SeatPreviewMode.REGISTERED -> capacity
    }
    val remaining = capacity - reserved
    val now = Instant.now()
    val previewEvent = Event(
        id = "preview-saturday",
        phase = if (model.seatPreview == SeatPreviewMode.SOLD_OUT) Phase.REGISTRATION else Phase.REGISTRATION,
        serverNow = now,
        registrationOpens = now.minusSeconds(3600),
        opens = now.plusSeconds(86400),
        closes = now.plusSeconds(172800),
        publishedAt = now.plusSeconds(259200),
        version = "preview",
        capacity = capacity,
        reservedSeats = reserved,
        remainingSeats = remaining,
        soldOut = remaining == 0
    )
    PaperCard(Modifier.fillMaxWidth(), containerColor = ChampionshipPalette.midnight,
        borderColor = ChampionshipPalette.antiqueGold) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChampionshipTrophyArtwork(Modifier.size(58.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("SATURDAY CHAMPIONSHIP", style = PaperTypography.labelLarge,
                        color = ChampionshipPalette.champagne)
                    Text("Four puzzles. One champion.", style = PaperTypography.titleMedium,
                        color = Color.White)
                    Text("LOCAL-ONLY VISUAL PREVIEW", style = PaperTypography.labelSmall,
                        color = ChampionshipPalette.silver)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuietActionButton("Available", { model.seatPreview = SeatPreviewMode.AVAILABLE },
                    enabled = model.seatPreview != SeatPreviewMode.AVAILABLE)
                QuietActionButton("Sold out", { model.seatPreview = SeatPreviewMode.SOLD_OUT },
                    enabled = model.seatPreview != SeatPreviewMode.SOLD_OUT)
                QuietActionButton("Registered", { model.seatPreview = SeatPreviewMode.REGISTERED },
                    enabled = model.seatPreview != SeatPreviewMode.REGISTERED)
            }
            ChampionshipSeatProgress(previewEvent, onDark = true)
            when (model.seatPreview) {
                SeatPreviewMode.AVAILABLE -> Text("Reserve your free seat · First come, first served.",
                    color = Color.White)
                SeatPreviewMode.SOLD_OUT -> {
                    Text("Registration full", style = PaperTypography.titleMedium,
                        color = ChampionshipPalette.gold)
                    Text("All seats have been reserved. The next championship opens soon.",
                        color = ChampionshipPalette.silver)
                }
                SeatPreviewMode.REGISTERED -> {
                    Text("SEAT RESERVED", style = PaperTypography.titleMedium,
                        color = ChampionshipPalette.gold)
                    Text("Already registered participants retain access after sellout.",
                        color = ChampionshipPalette.silver)
                    ChampionshipCountdown(previewEvent.opens, previewEvent.serverNow, "Competition opens")
                }
            }
        }
    }
}

@Composable
private fun ChampionshipLandingPreview(
    modifier: Modifier,
    scenario: LandingPreviewMode,
    onBack: () -> Unit
) {
    val now = when (scenario) {
        LandingPreviewMode.UPCOMING -> Instant.parse("2026-12-20T09:00:00Z")
        LandingPreviewMode.ACTIVE -> Instant.parse("2026-12-26T10:00:00Z")
        LandingPreviewMode.VALIDATION -> Instant.parse("2026-12-27T10:00:00Z")
        LandingPreviewMode.PUBLISHED -> Instant.parse("2026-12-28T10:00:00Z")
        else -> Instant.parse("2026-12-24T09:00:00Z")
    }
    val phase = when (scenario) {
        LandingPreviewMode.UPCOMING -> Phase.UPCOMING
        LandingPreviewMode.AVAILABLE, LandingPreviewMode.NEARLY_FULL,
        LandingPreviewMode.SOLD_OUT, LandingPreviewMode.REGISTERED -> Phase.REGISTRATION
        LandingPreviewMode.ACTIVE -> Phase.PLAYING
        LandingPreviewMode.VALIDATION -> Phase.VALIDATION
        LandingPreviewMode.PUBLISHED -> Phase.PUBLISHED
        LandingPreviewMode.UNAVAILABLE -> Phase.UNAVAILABLE
    }
    val reserved = when (scenario) {
        LandingPreviewMode.NEARLY_FULL -> 47
        LandingPreviewMode.SOLD_OUT -> 50
        LandingPreviewMode.REGISTERED -> 50
        else -> 18
    }
    val capacityEvent = Event(
        id = "2026-12-26",
        phase = phase,
        serverNow = now,
        registrationOpens = ChampionshipWeek(LocalDate.of(2026, 12, 26)).registrationOpens,
        opens = ChampionshipWeek(LocalDate.of(2026, 12, 26)).opens,
        closes = ChampionshipWeek(LocalDate.of(2026, 12, 26)).closes,
        publishedAt = ChampionshipWeek(LocalDate.of(2026, 12, 26)).resultsAt,
        version = "local-visual-preview",
        capacity = 50,
        reservedSeats = reserved,
        remainingSeats = 50 - reserved,
        soldOut = reserved == 50
    )
    val previewEvent = capacityEvent.takeUnless { scenario == LandingPreviewMode.UNAVAILABLE }
    ChampionshipInformation(
        modifier = modifier,
        onBack = onBack,
        connected = true,
        event = previewEvent,
        extra = {
            Text("LOCAL VISUAL PREVIEW · NO OFFICIAL EVENT OR REWARD",
                color = ChampionshipPalette.antiqueGold, style = PaperTypography.labelSmall)
            if (scenario == LandingPreviewMode.UNAVAILABLE) {
                ChampionshipStatusCard("Championship temporarily unavailable",
                    "The official service could not confirm an event. No availability or countdown is fabricated.")
                QuietActionButton("Retry preview", {})
            } else when (scenario) {
                LandingPreviewMode.REGISTERED, LandingPreviewMode.ACTIVE ->
                    ChampionshipRegistrationCard(capacityEvent, registered = true,
                        alias = "Sample Challenger") {
                        if (scenario == LandingPreviewMode.ACTIVE) {
                            PrimaryActionButton("Open question paper", {}, Modifier.fillMaxWidth())
                        }
                    }
                LandingPreviewMode.VALIDATION ->
                    ChampionshipStatusCard("Competition completed · Results under review",
                        "The local simulation is validating submissions. This is not published standing.")
                LandingPreviewMode.PUBLISHED -> {
                    ChampionshipStatusCard("Official results · SIMULATED",
                        "These sample placements are local preview data only.")
                    ChampionshipPodium(
                        listOf(
                            com.paper.sudoku.data.championship.Position("A. Solver", 1, 19_250, 10_000, false),
                            com.paper.sudoku.data.championship.Position("B. Solver", 2, 18_700, 5_000, false),
                            com.paper.sudoku.data.championship.Position("C. Solver", 3, 17_950, 2_500, false)
                        )
                    )
                }
                else -> if (scenario != LandingPreviewMode.UPCOMING) {
                    ChampionshipRegistrationCard(capacityEvent) {
                        PrimaryActionButton(
                            if (capacityEvent.soldOut) "Registration full" else "Reserve your free seat",
                            {},
                            Modifier.fillMaxWidth(),
                            enabled = !capacityEvent.soldOut
                        )
                    }
                }
            }
        },
        registration = null
    )
}

@Composable
private fun LocalQuestionPaper(
    model: ChampionshipPanelModel,
    event: ChampionshipSandbox,
    now: Instant
) {
    ChampionshipPaperHeader(
        eventDate = event.paper.week.opens.atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")),
        participant = "${event.registration?.publicName ?: "Sample Challenger"} · REGISTERED",
        closing = globalClockText(Duration.between(now, event.paper.week.closes).seconds.coerceAtLeast(0)),
        confirmed = event.attempt?.rounds?.count { it.value.receipt != null } ?: 0,
        localPreview = true
    )
    Spacer(Modifier.height(12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Round.entries.forEach { slot ->
            val status = event.attempt?.status(slot, now) ?: PuzzleStatus.NOT_STARTED
            val label = when (status) {
                PuzzleStatus.COMPLETED -> "Submitted · ${points(event.attempt!!.rounds.getValue(slot).receipt!!.cents)}"
                PuzzleStatus.INCORRECT -> "Submitted · 0.00"
                PuzzleStatus.EXPIRED -> "Expired"
                PuzzleStatus.IN_PROGRESS -> "In progress"
                PuzzleStatus.NOT_STARTED -> "Not started"
            }
            ChampionshipRoundCard(
                number = slot.ordinal + 1,
                round = slot,
                status = label,
                action = if (status == PuzzleStatus.IN_PROGRESS) "Continue question" else "Enter question",
                enabled = status == PuzzleStatus.NOT_STARTED || status == PuzzleStatus.IN_PROGRESS,
                onClick = {
                    model.action {
                        val board = event.start(slot, model.seconds)
                        model.drafts.getOrPut(slot) { ContestDraft(board.clues) }
                        model.round = slot
                    }
                },
                prominent = status == PuzzleStatus.IN_PROGRESS || status == PuzzleStatus.COMPLETED
            )
        }
    }
    val confirmed = event.attempt?.rounds?.count { it.value.receipt != null } ?: 0
    if (confirmed == Round.entries.size) {
        ChampionshipActionButton("Finish Championship", { model.localCompleted = true },
            Modifier.fillMaxWidth())
    } else {
        Text("Finish Championship becomes available only after all four local submissions are confirmed.",
            color = LocalSudokuColors.current.inkSecondary, style = PaperTypography.bodySmall)
    }
}

@Composable
private fun LocalCompletionPreview(model: ChampionshipPanelModel, modifier: Modifier) {
    val colors = LocalSudokuColors.current
    Column(modifier.fillMaxSize().paperTexture(colors).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        QuietActionButton("← Question paper", { model.localCompleted = false })
        PaperCard(Modifier.fillMaxWidth(), containerColor = ChampionshipPalette.midnight,
            borderColor = ChampionshipPalette.gold, contentPadding = PaddingValues(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                ChampionshipTrophyArtwork(Modifier.fillMaxWidth().height(136.dp))
                Text("Championship completed", style = PaperTypography.headlineMedium,
                    color = ChampionshipPalette.champagne)
                Text("Your four submissions have been received. Official results will be available after validation.",
                    style = PaperTypography.titleMedium, color = Color.White)
                Text("This local simulation does not imply correctness, qualification or rewards.",
                    style = PaperTypography.bodySmall, color = ChampionshipPalette.silver)
                ChampionshipActionButton("Return to Global", { model.panel = false },
                    Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun TestGrid(model: ChampionshipPanelModel, event: ChampionshipSandbox, round: Round, now: Instant, modifier: Modifier) {
    val draft = model.drafts.getValue(round)
    val deadline = event.attempt!!.rounds.getValue(round).deadline
    val remaining = (Duration.between(now, deadline).toMillis().coerceAtLeast(0) + 999) / 1000
    ContestPlay(modifier, round, remaining, draft, model.message, warning = WARNING,
        stateFor = { index, notes -> model.keypadState(round, index, notes) },
        input = { index, digit, pencil -> model.input(round, index, digit, pencil) },
        undo = { model.undoInput(round) }, confirm = { model.confirm(round) }, back = model::back) {
        if (remaining > 0) {
            QuietActionButton("Test connection: ${model.delivery.label}", {
                model.delivery = Delivery.entries[(model.delivery.ordinal + 1) % Delivery.entries.size]
            })
            QuietActionButton("Advance clock to expiry", { model.action { event.expire(round) } })
        }
    }
}
