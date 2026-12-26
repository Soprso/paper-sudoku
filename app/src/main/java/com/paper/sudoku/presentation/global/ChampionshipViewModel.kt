package com.paper.sudoku.presentation.global

import android.app.Application
import com.paper.sudoku.data.retention.observeContest
import com.paper.sudoku.data.retention.contestFailure
import com.paper.sudoku.data.retention.observeAwards
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.championship.*
import com.paper.sudoku.data.cloud.LeaderboardRepository
import com.paper.sudoku.domain.championship.*
import com.paper.sudoku.presentation.game.GameUiState
import kotlinx.coroutines.*
import java.time.ZoneId

internal fun contestMessage(error: Exception): String {
    val problem = error as? ContestError
    return when {
        problem?.status == 401 || problem?.code in listOf("AUTH", "ACCOUNT_CHANGED", "GOOGLE_REQUIRED") ->
            "Sign in again with the original Google account, then refresh."
        problem?.status == 429 -> "Too many requests. Wait a minute before trying again."
        else -> when (problem?.code) {
            "OFFLINE" -> "Couldn’t connect. Check your internet and try again."
            "TIMEOUT", "UNAVAILABLE", "BUSY" -> "The service may be waking up. Try again shortly."
            "CHAMPIONSHIP_DISABLED" -> "Saturday Championship is temporarily unavailable. Your saved local game data is safe."
            "GLOBAL_REQUIRED" -> "Join Global with a public name first."
            "INVALID_ZONE" -> "Choose a valid IANA time zone."
            "REGISTRATION_NOT_OPEN" -> "Registration has not opened yet. Check back on Monday at 08:00 IST."
            "ALREADY_ENTERED" -> "Already registered. Refresh to recover your entry."
            "CLOSED", "NOT_PLAYING", "ATTEMPT_REJECTED" -> "This action was declined. Refresh to check the timer and saved result."
            "ENTRY_INACTIVE" -> "This entry is no longer active."
            "STALE_VERSION", "NOT_PREPARED" -> "The paper isn’t available. Refresh the event."
            "STALE_DRAFT" -> "Another device saved a different draft. Check the server copy before continuing."
            "FULL" -> "This championship has reached its registration limit."
            "NOT_PUBLISHED" -> "Results haven’t been published yet."
            "EVENT_VOID" -> "This championship has been cancelled."
            "INVALID_RESPONSE" -> "Couldn’t verify the server response. Please retry."
            "PENDING" -> "Check the saved submission before playing this puzzle."
            "JOURNAL" -> "Secure submission storage is unavailable. Check your saved result before retrying."
            else -> "Couldn’t confirm the operation. Please refresh."
        }
    }
}

internal class WorkingBoard(val round: Round, initial: Checkpoint, var timer: ContestCountdown) {
    var board by mutableStateOf(initial)
    var revision = initial.revision
    var saved = initial
    var conflict by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var saveError by mutableStateOf("")
    private val undo = mutableStateListOf<Pair<Int, Checkpoint>>()

    fun keypad(index: Int?, pencil: Boolean): GameUiState {
        val draft = board.draft
        return GameUiState(isLoading = false, selectedIndex = index, pencilMode = pencil,
            canUndo = undo.isNotEmpty(), highlightedNumber = index?.let { draft.grid[it].digitToInt() } ?: 0,
            completedNumbers = (1..9).filterTo(mutableSetOf()) { n -> draft.grid.count { it == n.digitToChar() } == 9 },
            cells = draft.cells().map { cell ->
                cell.copy(notes = (1..9).filterTo(mutableSetOf()) { board.notes[cell.index * 9 + it - 1] == '1' })
            })
    }

    fun input(index: Int?, digit: Int, pencil: Boolean) {
        if (index == null || board.draft.clues[index] != '0') return
        val draft = board.draft
        val start = index * 9
        val next = if (pencil && digit != 0) {
            if (draft.grid[index] != '0') return
            val bit = start + digit - 1
            Checkpoint(draft, board.notes.replaceRange(bit, bit + 1, if (board.notes[bit] == '1') "0" else "1"))
        } else Checkpoint(draft.edit(index, digit), board.notes.replaceRange(start, start + 9, "000000000"))
        undo.add(index to board)
        board = next
    }

    fun undo(): Int? = undo.removeLastOrNull()?.let { board = it.second; it.first }
}

internal enum class ContestPage { GUIDE, PAPER, PLAY, RECEIPT, PENDING, COMPLETE, HISTORY, RESULTS }

internal class ChampionshipViewModel(app: Application) : AndroidViewModel(app) {
    private val auth = (app as SudokuApplication).authRepository
    val accounts = auth.currentAccount
    private val repo = ChampionshipRepository(
        ChampionshipApiClient(BuildConfig.CHAMPIONSHIP_ORIGIN, FirebaseContestIdentity(auth)),
        SubmissionJournal.android(app, BuildConfig.CHAMPIONSHIP_ORIGIN))
    private val global = LeaderboardRepository()
    private var task: Job? = null
    private var saver: Job? = null
    private val boards = mutableMapOf<Round, WorkingBoard>()
    var owner by mutableStateOf<String?>(null)
        private set
    private val uid get() = owner ?: throw ContestError("AUTH")
    var page by mutableStateOf(ContestPage.GUIDE)
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var event by mutableStateOf<Event?>(null)
    var entry by mutableStateOf<Entry?>(null)
    var alias by mutableStateOf<String?>(null)
    var zone by mutableStateOf(ZoneId.systemDefault().id)
    var eligibility by mutableStateOf<Eligibility?>(null)
    var playing by mutableStateOf<WorkingBoard?>(null)
    var journal by mutableStateOf(emptyList<Submission>())
    var selected by mutableStateOf<SubmissionId?>(null)
    var receipt by mutableStateOf<Receipt?>(null)
    var recovery by mutableStateOf<Recovery?>(null)
    var history by mutableStateOf(emptyList<String>())
    var medals by mutableStateOf(emptyList<MedalRecord>())
    var credits by mutableStateOf<Credits?>(null)
    var results by mutableStateOf<Results?>(null)
    var personal by mutableStateOf<Position?>(null)
    var confirmLeaveRound by mutableStateOf(false)

    init {
        viewModelScope.launch {
            accounts.collect { account ->
                if (owner != account?.uid || event == null) {
                    task?.cancel()
                    saver?.cancel()
                    busy = false
                    owner = account?.uid
                    event = null
                    entry = null
                    selected = null
                    journal = emptyList()
                    recovery = null
                    receipt = null
                    eligibility = null
                    alias = null
                    zone = ZoneId.systemDefault().id
                    history = emptyList()
                    medals = emptyList()
                    credits = null
                    personal = null
                    results = null
                    boards.clear()
                    playing = null
                    page = ContestPage.GUIDE
                    refresh()
                }
            }
        }
    }

    private fun work(action: suspend () -> Unit) {
        if (busy || owner != accounts.value?.uid) return
        busy = true
        error = ""
        task = viewModelScope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                getApplication<SudokuApplication>().contestFailure(failure)
                if (isActive) error = contestMessage(failure)
            }
            finally { if (isActive) busy = false }
        }
    }

    private suspend fun syncEntry(id: String): Entry? {
        val value = try { repo.entry(uid, id) } catch (e: ContestError) {
            if (e.code != "NOT_FOUND" || e.status != 404) throw e
            null
        }
        if (value != null && value.registration.version != event?.version) throw ContestError("STALE_VERSION")
        entry = value
        for ((round, board) in boards.toMap()) {
            val server = value?.slots?.get(round)
            val draft = server?.board
            when {
                draft == null -> boards.remove(round)
                board.saved === board.board && !board.saving -> boards.remove(round)
                else -> {
                    board.timer = checkNotNull(server.timer)
                    if (!board.saving && draft.revision != board.revision) board.conflict = true
                }
            }
        }
        return value
    }

    fun refresh(current: Boolean = false) = work {
        val who = owner
        if (who != null) journal = repo.submissions(who)
        val next = repo.event(if (current) null else event?.id)
        if (event?.id != next.id) {
            boards.clear()
            entry = null
            eligibility = null
            alias = null
        }
        event = next
        if (who != null) getApplication<SudokuApplication>().observeContest(who, next)
        if (next.phase == Phase.VOID) {
            boards.clear()
            entry = null
            playing = null
            page = ContestPage.GUIDE
            return@work
        }
        if (who != null && next.version != null && next.phase != Phase.VOID) {
            val wasPlaying = playing?.round
            syncEntry(next.id)
            if (wasPlaying != null && page == ContestPage.PLAY) showSlot(wasPlaying)
        }
        if (who != null && page == ContestPage.GUIDE) {
            journal.firstOrNull { !it.expired && it.id.event == next.id }?.let { reconcile(it.id, false) }
        }
    }

    fun review() = work {
        val id = requireNotNull(event).id
        eligibility = null
        val checked = repo.eligibility(uid, id, zone)
        if (checked.reason != "AVAILABLE") throw ContestError(checked.reason)
        alias = global.memberName(uid) ?: throw ContestError("GLOBAL_REQUIRED")
        eligibility = checked
    }

    fun register() = work {
        val week = requireNotNull(event)
        check(eligibility != null)
        eligibility = null
        try {
            repo.register(uid, week, zone)
        } catch (failure: ContestError) {
            // Registration may already have committed on another device or before a disconnect.
            if (failure.code !in setOf("ALREADY_ENTERED", "OFFLINE", "TIMEOUT", "UNAVAILABLE")) throw failure
            try { repo.registration(uid, week.id) } catch (missing: ContestError) {
                if (missing.code == "NOT_FOUND") throw failure else throw missing
            }
        } finally {
            // Seat counts are advisory; refresh after every registration outcome,
            // including a final-seat conflict or an ambiguous network response.
            runCatching { event = repo.event(week.id) }
        }
        syncEntry(week.id)
        page = ContestPage.PAPER
    }

    fun withdraw() = work {
        val id = requireNotNull(event).id
        repo.withdraw(uid, id)
        boards.clear()
        entry = null
        page = ContestPage.GUIDE
        syncEntry(id)
    }

    fun open(round: Round) = work {
        val week = requireNotNull(event)
        val pending = repo.submissions(uid).firstOrNull { it.id.event == week.id && it.id.round == round }
        if (pending != null) {
            reconcile(pending.id, false)
            return@work
        }
        if (entry?.slots?.get(round)?.state == RoundState.NOT_STARTED) {
            repo.start(uid, week.id, round)
        }
        // Also fetch drafts when a start actually resumed a timer on another device.
        syncEntry(week.id)
        showSlot(round)
    }

    private fun showSlot(round: Round) {
        val slot = entry?.slots?.get(round)
        playing = null
        when {
            slot?.receipt != null -> {
                selected = null
                receipt = slot.receipt
                page = ContestPage.RECEIPT
            }
            slot?.board != null -> {
                playing = boards.getOrPut(round) { WorkingBoard(round, slot.board, checkNotNull(slot.timer)) }
                page = ContestPage.PLAY
            }
            else -> page = ContestPage.PAPER
        }
    }

    fun save(board: WorkingBoard) {
        if (board.conflict || board.saving || board.saved === board.board || busy || boards[board.round] !== board) return
        val who = uid
        val week = requireNotNull(event).id
        val snapshot = board.board
        board.saving = true
        saver = viewModelScope.launch {
            try {
                board.revision = repo.save(who, week, board.round,
                    Checkpoint(snapshot.draft, snapshot.notes, board.revision))
                board.saved = snapshot
                board.saveError = ""
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (failure: Exception) {
                board.saveError = contestMessage(failure)
                board.conflict = (failure as? ContestError)?.code == "STALE_DRAFT"
            } finally { board.saving = false }
        }
    }

    fun reloadBoard(board: WorkingBoard) = work {
        syncEntry(requireNotNull(event).id)
        boards.remove(board.round)
        showSlot(board.round)
    }

    fun confirm(board: WorkingBoard) {
        if (busy || playing !== board || board.conflict || '0' in board.board.draft.grid) return
        val id = SubmissionId(uid, requireNotNull(event).id, requireNotNull(entry).registration.version, board.round)
        val frozen = board.board.draft.grid
        work {
            selected = id
            recovery = null
            page = ContestPage.PENDING
            playing = null
            try {
                accepted(id, repo.submit(id, frozen))
            } catch (e: ContestError) {
                journal = repo.submissions(id.owner)
                if (journal.any { it.id == id }) reconcile(id, false)
                else {
                    page = ContestPage.PAPER
                    throw e
                }
            }
        }
    }

    private suspend fun accepted(id: SubmissionId, value: Receipt) {
        repo.acknowledge(id, value)
        selected = null
        receipt = null
        if (event?.id == id.event) boards.remove(id.round)
        if (event?.id == id.event) syncEntry(id.event)
        page = ContestPage.PAPER
        journal = repo.submissions(id.owner)
    }

    fun checkSubmission(id: SubmissionId, retry: Boolean = false) = work { reconcile(id, retry) }
    private suspend fun reconcile(id: SubmissionId, retry: Boolean) {
        selected = id
        page = ContestPage.PENDING
        recovery = null
        val outcome = repo.recover(id, retry)
        recovery = outcome
        if (outcome == Recovery.Expired) journal = repo.submissions(id.owner)
        if (outcome is Recovery.Accepted) accepted(id, outcome.receipt)
    }

    fun back() {
        if (busy) return
        error = ""
        when (page) {
            ContestPage.PLAY -> {
                confirmLeaveRound = true
            }
            ContestPage.COMPLETE -> page = ContestPage.GUIDE
            ContestPage.RESULTS -> page = ContestPage.HISTORY
            ContestPage.PENDING, ContestPage.RECEIPT -> work {
                val id = selected
                if (id != null && page == ContestPage.RECEIPT) repo.acknowledge(id, requireNotNull(receipt))
                selected = null
                receipt = null
                page = if (entry != null) ContestPage.PAPER else ContestPage.GUIDE
                journal = repo.submissions(uid)
                event?.let { syncEntry(it.id) }
            }
            else -> page = ContestPage.GUIDE
        }
    }

    fun leaveRound() {
        if (page != ContestPage.PLAY) return
        playing?.let(::save)
        playing = null
        confirmLeaveRound = false
        page = ContestPage.PAPER
    }

    fun finishChampionship() {
        val slots = entry?.slots ?: return
        if (Round.entries.any { slots[it]?.receipt == null }) return
        page = ContestPage.COMPLETE
    }

    fun loadHistory() = work {
        page = ContestPage.HISTORY
        history = repo.history(uid)
        credits = repo.credits(uid)
        medals = repo.medals(uid)
        getApplication<SudokuApplication>().observeAwards(uid, medals.maxOfOrNull { it.week.id },
            credits?.rows?.filter { it.points > 0 }?.maxOfOrNull { it.event })
    }
    fun olderEvents() = work { history = (history + repo.history(uid, history.last())).distinct() }
    fun olderCredits() = work {
        val previous = requireNotNull(credits)
        val older = repo.credits(uid, previous.rows.last().event)
        credits = Credits(older.total, (previous.rows + older.rows).distinctBy { it.event })
    }
    fun olderMedals() = work { medals = (medals + repo.medals(uid, medals.last().week.id)).distinctBy { it.week } }
    fun standings(id: String, offset: Int = 0) = work {
        if (offset == 0) {
            personal = null
            results = null
            personal = repo.results(uid, id, true).rows.singleOrNull()
            page = ContestPage.RESULTS
        }
        val next = repo.results(uid, id, false, offset)
        results = Results(id, next.count, if (offset == 0) next.rows else results!!.rows + next.rows)
    }
}
