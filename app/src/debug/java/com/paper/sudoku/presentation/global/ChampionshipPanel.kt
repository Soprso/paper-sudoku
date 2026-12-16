package com.paper.sudoku.presentation.global

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paper.sudoku.championship.PuzzleStatus
import com.paper.sudoku.championship.SubmissionResult
import com.paper.sudoku.domain.championship.*
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.game.GameUiState
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import kotlinx.coroutines.*
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val WARNING = "DEVELOPER TESTING — NOT AN OFFICIAL EVENT"
internal fun points(cents: Int) = "%d.%02d".format(Locale.ROOT, cents / 100, cents % 100)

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

    fun back() {
        message = ""
        when {
            pending != null -> return
            result != null -> result = null
            preview -> preview = false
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
    if (model.preview) {
        MedalPreview(modifier, model::back)
        return
    }
    if (model.pending != null || model.result != null) {
        SubmissionPanel(model, modifier)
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
                            else "Closes ${event.paper.week.closeIn(zone).atZone(zone)}. Registration locks this zone.")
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
                Round.entries.forEach { slot ->
                    val status = event.attempt?.status(slot, now) ?: PuzzleStatus.NOT_STARTED
                    item {
                        val label = when (status) {
                            PuzzleStatus.COMPLETED -> "Solved · ${points(event.attempt!!.rounds.getValue(slot).receipt!!.cents)}"
                            PuzzleStatus.INCORRECT -> "Incorrect · 0.00"
                            PuzzleStatus.EXPIRED -> "Time expired"
                            PuzzleStatus.IN_PROGRESS -> "Resume"
                            PuzzleStatus.NOT_STARTED -> "Start"
                        }
                        PrimaryActionButton("${slot.label} · $label", {
                            model.action {
                                val board = event.start(slot, model.seconds)
                                model.drafts.getOrPut(slot) { ContestDraft(board.clues) }
                                model.round = slot
                            }
                        }, Modifier.fillMaxWidth(), enabled = status == PuzzleStatus.NOT_STARTED || status == PuzzleStatus.IN_PROGRESS)
                    }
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
