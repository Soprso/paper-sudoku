package com.paper.sudoku.presentation.battle

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.championship.ContestError
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.achievements.RankProgress
import com.paper.sudoku.domain.championship.displayedLifetime
import com.paper.sudoku.data.cloud.confirmedCredits
import com.paper.sudoku.domain.model.PlayerProfile
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import java.util.UUID

internal enum class Stage { LOBBY, MATCHING, CONNECTING, SEARCHING, WAITING, READY, COUNTDOWN, ACTIVE, PENDING, RESULT, CANCELLED, EXPIRED }

internal class BattleViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SudokuApplication
    val owner = PartitionIds.normalize(app.authRepository.currentAccount.value?.uid)
    private val settings = app.settingsRepository
    private val api by lazy { app.battleApi() }
    private fun current() = owner == PartitionIds.normalize(app.authRepository.currentAccount.value?.uid) &&
        owner == app.partitionState.current && !app.partitionState.retired(owner)
    var stage by mutableStateOf(Stage.CONNECTING); private set
    var profile by mutableStateOf(PlayerProfile()); private set
    var online by mutableStateOf<Data>(emptyMap()); private set
    var computer by mutableStateOf<Data>(emptyMap()); private set
    var opponent by mutableStateOf(PlayerProfile()); private set
    var rivalCard by mutableStateOf<Data>(emptyMap()); private set
    var rank by mutableStateOf<RankProgress?>(null); private set
    private var rankJob: Job? = null
    var mine by mutableStateOf(Run()); private set
    var other by mutableStateOf(Run()); private set
    var engine by mutableStateOf<BattleScoringEngine?>(null); private set
    var message by mutableStateOf(""); private set
    var code by mutableStateOf(""); private set
    var ready by mutableStateOf(false); private set
    var rivalReady by mutableStateOf(false); private set
    var remaining by mutableLongStateOf(0); private set
    var held by mutableLongStateOf(0); private set
    var cancellationRequiresConfirmation by mutableStateOf(false); private set
    fun onOpponentRevealed() {
        if (stage == Stage.COUNTDOWN && held > 0) cancellationRequiresConfirmation = true
    }
    var openingBalance by mutableStateOf<Int?>(null); private set
    val introRemaining get() = (start - clock).coerceIn(0, INTRO)
    var selected by mutableStateOf<Int?>(null); private set
    var pencil by mutableStateOf(false); private set
    var notes by mutableStateOf<Map<Int, Set<Int>>>(emptyMap()); private set
    private val undo = mutableStateListOf<Map<Int, Set<Int>>>()
    val canUndo get() = undo.isNotEmpty()
    var skill by mutableStateOf<Skill?>(null); private set
    var character by mutableStateOf<Rival?>(null); private set
    var kind by mutableStateOf(""); private set
    var busy by mutableStateOf(false); private set
    var disconnected by mutableStateOf(false); private set
    var liveUnavailable by mutableStateOf(false); private set
    var quiet by mutableStateOf(false); private set
    var result by mutableStateOf<Data>(emptyMap()); private set
    private var match = ""
    private var seed = 0L
    private var bot: Computer? = null
    private var revision = 0L
    private var turn = -1L
    private var start = 0L
    private var expires = 0L
    private var accepted = 0
    private var flushAt = 0L
    private var lastProgress = 0L
    private var lastTap = ""
    private var tapAt = 0L
    private var listener: ListenerRegistration? = null
    private var signalPending = false
    private var foreground = false
    private var retryAt = 0L
    private var failures = 0
    private var restored: JSONObject? = null
    private var ending = false
    private var pendingExit = ""
    private var requestJob: Job? = null
    private var searchTimer: Job? = null
    private var searchEnd = 0L
    private var leaseRequested = false
    private var preparing = false
    private var deferredDraw = false
    val finding get() = stage == Stage.MATCHING || stage == Stage.SEARCHING ||
        (stage == Stage.READY && kind == "quick")
    private val searchLeft get() = (searchEnd - clock).coerceIn(0L, SEARCH)
    val drawing get() = preparing
    private var loaded = false
    private val clock get() = SystemClock.elapsedRealtime()

    init {
        viewModelScope.launch {
            val data = JSONObject(settings.battleData.first { it.first == owner }.second)
            if (!current()) return@launch
            online = data.stats("online"); computer = data.stats("computer")
            loadRank()
            restored = data.optJSONObject("session")
            loaded = true
            val session = restored
            if (session != null && session.has("skill")) {
                startBot(session)
            }
            else {
                stage = Stage.LOBBY
                if (owner != PartitionIds.GUEST && session != null) {
                    match = session.getString("id"); stage = Stage.PENDING
                    send("state")
                }
            }
        }
        viewModelScope.launch {
            settings.ownedProfile.collect { (partition, person) ->
                if (partition == owner && current()) profile = person
            }
        }
        viewModelScope.launch {
            app.connectivityMonitor.isOnline.distinctUntilChanged().collect { connected ->
                if (foreground && connected && disconnected && skill == null && !busy) retry()
            }
        }
        viewModelScope.launch {
            while (isActive) {
                // No background clock work: elapsedRealtime includes suspension and deep sleep.
                delay(if (foreground && match.isNotEmpty()) 200 else 750)
                if (loaded && foreground && match.isNotEmpty() && current()) tick()
            }
        }
    }

    private suspend fun lifetime() = withContext(Dispatchers.IO) {
        val base = app.statisticsRepository.overview().totalScore.toLong()
        displayedLifetime(base, confirmedCredits(owner, false, settings))
    }

    private fun loadRank() {
        rankJob?.cancel()
        rankJob = viewModelScope.launch {
            val value = lifetime()
            if (current()) rank = RankProgress.from(value)
        }
    }

    private suspend fun updateRank() {
        rankJob?.cancel()
        if (!current()) return
        val before = rank?.score
        val updated = RankProgress.from(lifetime())
        if (!current()) return
        rank = updated
        app.applicationScope.launch {
            if (current()) runCatching {
                app.achievementsRepository.evaluate(expectedOwner = owner, refreshCredits = false,
                    scoreAdded = updated.score - (before ?: updated.score))
            }
        }
    }

    fun visibility(visible: Boolean) {
        foreground = visible
        if (!visible) { listener?.remove(); listener = null; return }
        if (deferredDraw && current()) { startBot(); return }
        if (stage == Stage.MATCHING && preparing) return
        if (stage != Stage.CONNECTING && match.isNotEmpty() && current()) {
            if (skill == null && !busy) retry() else tick()
        }
    }
    override fun onCleared() { listener?.remove() }

    fun lobby() {
        searchTimer?.cancel(); searchTimer = null; leaseRequested = false; preparing = false; deferredDraw = false
        listener?.remove(); listener = null
        stage = Stage.LOBBY; match = ""; engine = null; bot = null; skill = null
        rivalCard = emptyMap(); character = null
        held = 0; openingBalance = null; cancellationRequiresConfirmation = false
        message = ""; kind = ""; ready = false; rivalReady = false; code = ""; ending = false
        mine = Run(); other = Run(); undo.clear(); notes = emptyMap(); pencil = false; selected = null
        accepted = 0; revision = 0; expires = 0; start = 0; pendingExit = ""; quiet = false; flushAt = 0
        disconnected = false; liveUnavailable = false; signalPending = false; failures = 0; retryAt = 0; restored = null
    }
    fun playAgain() {
        val previous = skill
        val quick = kind == "quick"
        lobby()
        if (previous != null || quick) quickMatch() else enter("create")
    }

    fun quickMatch() {
        if (!loaded || !current() || busy || stage != Stage.LOBBY || rank == null) return
        if (owner == PartitionIds.GUEST || rank!!.score < CONTRIBUTION || !app.connectivityMonitor.isCurrentlyOnline()) {
            startBot()
            return
        }
        kind = "quick"; stage = Stage.MATCHING; message = ""
        searchEnd = clock + SEARCH
        searchTimer = viewModelScope.launch {
            delay(SEARCH - 1900)
            if (stage == Stage.MATCHING && !preparing && current() && foreground &&
                match.isNotEmpty() && !busy && liveUnavailable) send("state")
            delay(searchLeft)
            // No readiness has been sent. The server rejects admission and readiness
            // beyond the same deadline, even if a request arrives after cancellation.
            if (stage == Stage.MATCHING && !preparing && current()) fallback()
        }
        send("state")
    }

    private fun fallback() {
        requestJob?.cancel(); requestJob = null; busy = false
        lobby()
        if (foreground) startBot() else {
            deferredDraw = true
            stage = Stage.MATCHING
        }
    }

    fun cancelSearch() {
        if (stage != Stage.MATCHING || preparing) return
        searchTimer?.cancel()
        requestJob?.cancel(); busy = false
        if (match.isEmpty()) lobby() else exitMatch()
    }

    private fun startBot(session: JSONObject? = null) {
        if (!loaded || !current() || match.isNotEmpty() || ending) return
        requestJob?.cancel(); busy = false
        lobby(); preparing = true; stage = Stage.MATCHING; kind = "quick"
        match = session?.getString("id") ?: UUID.randomUUID().toString()
        viewModelScope.launch {
            try {
                val root = JSONObject(settings.battleData.first { it.first == owner }.second)
                val draw = if (session == null) root.drawComputer() else null
                val rival = draw?.rival ?: Rival.entries.find { it.id == session?.optString("character") }
                val level = rival?.skill ?: Skill.valueOf(requireNotNull(session).getString("skill"))
                skill = level; character = rival
                seed = draw?.seed ?: requireNotNull(session).getLong("seed")
                opponent = rival?.person ?: PlayerProfile("Computer · ${level.name}", "robot")
                val (e, cpu) = withContext(Dispatchers.Default) {
                    val board = BattleScoringEngine(session?.getString("clues") ?: BattleScoringEngine.generate(seed))
                    board to Computer(board, level, seed, rival)
                }
                val balance = lifetime()
                if (!current()) return@launch
                rank = RankProgress.from(balance)
                openingBalance = session?.optInt("balance", balance) ?: balance
                held = session?.optLong("held") ?: contribution(balance)
                engine = e; bot = cpu
                start = if (session == null) clock + INTRO else {
                    val boot = System.currentTimeMillis() - clock
                    if (kotlin.math.abs(session.getLong("boot") - boot) < 60000) session.getLong("start")
                    else session.getLong("wall") - boot
                }
                expires = start + DURATION
                if (session != null) { mine = session.runData(); restoreNotes(session) }
                if (draw != null) settings.reserveComputer(owner, draw, snapshot(), balance)
                remaining = introRemaining
                preparing = false; stage = Stage.COUNTDOWN; tick()
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { lobby(); message = "Couldn’t open this puzzle. Please try again." }
        }
    }
    private fun JSONObject.runData() = Run(getString("moves"), getInt("correct"), getInt("mistakes"), getLong("finish"), optInt("bonus"))
    private fun restoreNotes(s: JSONObject) {
        val values = s.optJSONObject("notes") ?: return
        notes = values.keys().asSequence().associate { it.toInt() to values.getString(it).map(Char::digitToInt).toSet() }
    }
    private fun snapshot(): JSONObject {
        val id = match
        val s = JSONObject().put("id", id).put("moves", mine.moves).put("correct", mine.correct)
            .put("mistakes", mine.mistakes).put("finish", mine.finish).put("bonus", mine.bonus).put("exit", pendingExit)
            .put("notes", JSONObject(notes.mapKeys { it.key.toString() }.mapValues { it.value.joinToString("") }))
        skill?.let {
            character?.let { rival -> s.put("character", rival.id) }
            val boot = System.currentTimeMillis() - clock
            s.put("skill", it.name).put("seed", seed).put("start", start).put("wall", start + boot)
                .put("boot", boot).put("clues", engine!!.clues).put("held", held).put("balance", openingBalance)
        }
        return s
    }
    private fun persist() {
        val s = snapshot()
        val local = skill != null
        app.applicationScope.launch(start = CoroutineStart.UNDISPATCHED) {
            settings.editBattle(owner) {
                if (!local || it.optJSONObject("session")?.optString("id") == s.getString("id")) it.put("session", s)
            }
        }
    }
    private suspend fun clearSession(id: String) = withContext(NonCancellable) {
        settings.editBattle(owner) {
            if (it.optJSONObject("session")?.optString("id") == id) it.remove("session")
        }
    }
    private fun finishLocal(surrender: Boolean) {
        if (ending) return
        ending = true
        val outcome = if (surrender) Outcome.LOSS else BattleScoringEngine.result(mine, other)
        val reason = if (surrender) "SURRENDER" else if (mine.done && other.done) "FINISHED" else "TIME"
        val id = match
        val name = opponent.name
        stage = Stage.PENDING
        viewModelScope.launch {
            withContext(NonCancellable) {
                val before = lifetime()
                if (!current()) return@withContext
                settings.completeComputer(owner, id, name, mine, other, outcome, reason, opponent.avatarId, character, before)
            }
            if (!current()) return@launch
            val saved = settings.battleData.first()
            if (saved.first != owner) return@launch
            computer = JSONObject(saved.second).stats("computer")
            result = computer.history().first { it["id"] == id }
            updateRank()
            stage = Stage.RESULT
        }
    }
    fun exitMatch() = leave(false)
    fun confirmCancellation() {
        if (stage == Stage.COUNTDOWN && cancellationRequiresConfirmation) leave(true)
    }
    private fun leave(confirmed: Boolean) {
        if (ending || match.isEmpty()) return
        if (stage == Stage.COUNTDOWN && cancellationRequiresConfirmation && !confirmed) return
        val active = start > 0 && clock >= start
        // A late touch on the disappearing Cancel button is not a confirmed surrender.
        if (active && stage == Stage.COUNTDOWN) { tick(); return }
        if (skill != null) {
            if (active) { tick(); if (!ending) finishLocal(true) }
            else {
                // Don't let a rapid replay race the release of the previous hold.
                ending = true
                stage = Stage.PENDING
                val id = match
                val heldBefore = held
                viewModelScope.launch {
                    withContext(NonCancellable) { settings.cancelComputer(owner, id, confirmed) }
                    if (!current()) return@launch
                    if (confirmed) updateRank()
                    lobby()
                    if (confirmed) message = "Battle cancelled · ${heldBefore - CANCELLATION_FEE} points returned · −$CANCELLATION_FEE Profile points"
                }
            }
        } else {
            pendingExit = if (active) "surrender" else if (confirmed) "withdraw" else "cancel"
            persist(); stage = Stage.PENDING
            if (!busy) send(pendingExit)
        }
    }
    fun enter(mode: String, invitation: String = "") {
        if (busy || !current() || stage != Stage.LOBBY || owner == PartitionIds.GUEST) return
        if ((rank?.score ?: return) < CONTRIBUTION) {
            message = "Private battles need $CONTRIBUTION points. Try free practice in Quick Match."
            return
        }
        if (!app.connectivityMonitor.isCurrentlyOnline()) { message = "Offline. Quick Match is still available."; return }
        kind = mode; code = invitation; stage = Stage.CONNECTING; message = ""
        send("state")
    }
    fun readyUp() { if (!busy && stage == Stage.READY) send("ready") }
    fun retry() { failures = 0; retryAt = 0; send("state") }
    private fun send(action: String, deadline: Long = 0) {
        if (busy || !current() || skill != null || owner == PartitionIds.GUEST) return
        busy = true
        requestJob = viewModelScope.launch {
            var next = ""
            var until = 0L
            try {
                val body = when (action) {
                    "state" -> null
                    "quick" -> JSONObject().put("deadline", deadline).put("revision", turn)
                        .put("name", profile.name.take(24)).put("avatar", "private")
                    "enter" -> JSONObject().put("kind", kind).put("code", code).put("revision", turn)
                        .put("entryPoints", CONTRIBUTION)
                        .put("name", profile.name.take(24)).put("avatar", "private")
                    "moves" -> JSONObject().put("match", match).put("revision", accepted)
                        .put("moves", mine.moves.drop(accepted * 3).take(MAX_BATCH * 3))
                    else -> JSONObject().put("match", match)
                }
                val reply = api.request("/battle/$action", owner, if (body == null) "GET" else "POST", body)
                if (!isActive || !current() || skill != null) return@launch
                disconnected = false; failures = 0; retryAt = 0; message = ""
                val data = reply.json
                val seeking = stage == Stage.MATCHING
                val paired = seeking && data.getString("id").isNotEmpty() && data.getString("phase") != "SEARCHING"
                if (paired) {
                    // The server has paired us or restored an existing game. No local
                    // timeout may replace it, including during a slow disk operation.
                    searchTimer?.cancel()
                    match = data.getString("id")
                    stage = Stage.READY
                }
                turn = data.getLong("turn")
                val stats = data.stats("stats")
                if (stats != online) {
                    val changed = stats.creditRevision > online.creditRevision
                    settings.cacheOnline(owner, stats)
                    online = stats
                    if (changed) updateRank()
                }
                ensureActive()
                if (!current()) return@launch
                if (data.getString("id").isEmpty()) {
                    if (seeking) {
                        if (leaseRequested || data.optLong("entryPoints") != CONTRIBUTION ||
                            (rank?.score ?: 0) < CONTRIBUTION || searchLeft < 400) {
                            fallback(); return@launch
                        }
                        // serverNow was sampled before receipt. Subtracting a margin
                        // makes the server lease expire before the local timer.
                        until = reply.serverNow + searchLeft - 150
                        leaseRequested = true
                        next = "quick"
                    } else if (stage == Stage.CONNECTING && action == "state") next = "enter"
                    else if (match.isNotEmpty()) terminal(data)
                } else {
                    val delta = clock - reply.serverNow - minOf(500L, (clock - reply.sentAt) / 2)
                    if (seeking && (data.getString("phase") == "SEARCHING" ||
                        (!leaseRequested && data.getString("phase") == "READY" &&
                            data.getString("kind") == "quick" && !data.getBoolean("ready")))) {
                        if (!leaseRequested) {
                            // A previous launch left an unconfirmed ticket. Don't adopt
                            // its timer or let it commit during a new search.
                            searchTimer?.cancel()
                            match = data.getString("id"); pendingExit = "cancel"
                            stage = Stage.PENDING; next = "cancel"
                        } else {
                            match = data.getString("id")
                            revision = data.getLong("rev")
                            expires = searchEnd
                            if (foreground && listener == null) listen()
                        }
                    } else applyState(data, delta)
                    if (stage == Stage.READY && kind == "quick" && !ready && pendingExit.isEmpty()) {
                        // Persist the seat before the only request that can create a hold.
                        // On process death, reconnect to this match rather than drawing.
                        val seat = snapshot()
                        settings.editBattle(owner) { root ->
                            val existing = root.optJSONObject("session")
                            check(existing == null || existing.optString("id") == seat.getString("id"))
                            root.put("session", seat)
                        }
                        if (current() && stage == Stage.READY) next = "ready"
                    }
                    if (pendingExit.isNotEmpty()) next = pendingExit
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (!isActive || !current()) return@launch
                val reason = (error as? ContestError)?.code
                if (stage == Stage.MATCHING && reason != "RESUME") {
                    if (!leaseRequested || reason in listOf("LOW_SCORE", "RATE_LIMIT", "SEARCH_ENDED")) fallback()
                    // Ambiguous transport failure: wait out the unconfirmed lease.
                    return@launch
                } else if (reason == "RESUME" || reason == "INVALID_BATCH") {
                    pendingExit = ""; next = "state"
                    if (reason == "INVALID_BATCH") { mine = Run(); accepted = 0; restored = null }
                } else if (match.isEmpty()) {
                    stage = Stage.LOBBY; turn = -1
                    message = when (reason) {
                        "ROOM_UNAVAILABLE", "INVALID_CODE" -> "That room is full, closed or expired. Check the code."
                        "LOW_SCORE" -> "Private battles need $CONTRIBUTION synced points. Try Quick Match."
                        "RATE_LIMIT" -> "Too many attempts. Try again in a minute."
                        else -> "Online play is unavailable. Try again or choose Quick Match."
                    }
                } else {
                    disconnected = true; failures++
                    retryAt = if (failures <= 3) clock + (1000L shl failures) else Long.MAX_VALUE
                    message = "Connection interrupted · Last accepted moves count."
                }
            } finally { if (isActive) busy = false }
            if (next.isNotEmpty() && isActive && (foreground || next != "quick")) send(next, until)
        }
    }
    private suspend fun terminal(data: JSONObject) {
        val id = match
        val phase = data.getString("phase")
        val drawInstead = phase == "EXPIRED" && stage in listOf(Stage.SEARCHING, Stage.READY) &&
            kind == "quick" && data.optString("last") == id && pendingExit.isEmpty()
        val row = online.history().firstOrNull { it["id"] == id }
        clearSession(id)
        if (row != null) {
            // Keep the final board available for an in-flight Classic completion sweep.
            listener?.remove(); listener = null
            match = ""; message = ""; disconnected = false; liveUnavailable = false
            result = row; stage = Stage.RESULT
            return
        }
        lobby()
        when {
            drawInstead -> { requestJob = null; fallback() }
            phase == "EXPIRED" -> stage = Stage.EXPIRED
            else -> {
                stage = Stage.CANCELLED
                if (online["cancelledId"] == id) message = "${CONTRIBUTION - CANCELLATION_FEE} points returned · −$CANCELLATION_FEE Profile points"
            }
        }
    }
    private fun applyState(data: JSONObject, delta: Long) {
        val id = data.getString("id")
        if (match.isNotEmpty() && id != match) lobby()
        if (match != id) lastProgress = clock
        match = id; kind = data.getString("kind"); code = data.getString("code")
        val saved = restored?.takeIf { it.optString("id") == id }
        if (saved != null) { restoreNotes(saved); pendingExit = saved.optString("exit") }
        val version = data.getLong("rev")
        if (version >= revision) progress(data)
        expires = data.getLong("expires") + delta
        val at = data.getLong("start")
        if (at == 0L) stage = Stage.valueOf(data.getString("phase")) else {
            held = data.optLong("held")
            openingBalance = data.getJSONObject("mine").getJSONObject("card").getInt("lifetime")
            if (engine == null) engine = BattleScoringEngine(data.getString("clues"))
            if (start == 0L || stage == Stage.COUNTDOWN || stage == Stage.PENDING) start = at + delta
            val official = data.getJSONObject("mine").runData()
            accepted = official.sequence
            val local = saved?.runData() ?: mine
            mine = if (local.moves.startsWith(official.moves) && local.sequence > accepted) local else official
            if (mine.sequence == accepted) flushAt = 0L
            stage = if (clock < start) Stage.COUNTDOWN else Stage.ACTIVE
        }
        if (pendingExit in listOf("cancel", "withdraw") && start != 0L && clock >= start) pendingExit = ""
        restored = null
        if (pendingExit.isNotEmpty()) stage = Stage.PENDING
        val savingBeforeReady = stage == Stage.READY && kind == "quick" && !ready
        if (!savingBeforeReady && (data.getString("phase") != "PLAY" || saved != null || accepted == 0)) persist()
        remaining = ((if (stage == Stage.COUNTDOWN) start else expires) - clock).coerceAtLeast(0)
        if (foreground && listener == null) listen()
    }
    private fun progress(data: JSONObject) {
        revision = data.getLong("rev")
        ready = data.getBoolean("ready")
        val player = data.getJSONObject("opponent")
        rivalCard = player.stats("card")
        rivalReady = player.getBoolean("ready")
        opponent = PlayerProfile(player.getString("name"),
            if (com.paper.sudoku.BuildConfig.PUBLIC_AVATARS_ENABLED)
                com.paper.sudoku.domain.model.AvatarCatalog.opponent(player.opt("avatar"), player.opt("avatarShared"))
            else "private")
        val run = Run("", player.getInt("correct"), player.getInt("mistakes"), player.getLong("finish"), player.optInt("bonus"))
        if (run != other || lastProgress == 0L) lastProgress = clock
        other = run
    }
    private fun listen() {
        val ticket = match
        listener = FirebaseFirestore.getInstance().document("battleSignals/$owner").addSnapshotListener { snapshot, error ->
            if (!current() || match != ticket || skill != null || !foreground) return@addSnapshotListener
            if (error != null) {
                liveUnavailable = true
                if (!finding) message = "Live progress unavailable · Retry to reconnect"
                listener = null
                return@addSnapshotListener
            }
            if (snapshot == null || snapshot.metadata.isFromCache || snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
            liveUnavailable = false
            val signal = JSONObject(snapshot.data ?: return@addSnapshotListener)
            if (signal.optLong("rev") <= revision) return@addSnapshotListener
            if (signal.optString("last") == match) signalPending = true
            else if (signal.optString("id") == match) {
                if (signal.optString("phase") == "PLAY" && engine != null) progress(signal)
                else signalPending = true
            }
        }
    }
    private fun tick() {
        val now = clock
        if (stage == Stage.MATCHING) {
            if (!preparing && !busy && signalPending && foreground) {
                signalPending = false; send("state")
            }
            return
        }
        if (stage == Stage.COUNTDOWN && now >= start) { stage = Stage.ACTIVE; message = "" }
        if (stage == Stage.CONNECTING || stage == Stage.RESULT || ending || match.isEmpty()) return
        val left = ((if (stage == Stage.COUNTDOWN) start else expires) - now).coerceAtLeast(0)
        if (stage == Stage.COUNTDOWN || (remaining + 999) / 1000 != (left + 999) / 1000) remaining = left
        if (skill != null) {
            if (stage == Stage.ACTIVE) {
                other = bot!!.at(now - start)
                if (now >= expires || mine.done && other.done) finishLocal(false)
            }
            return
        }
        if (stage == Stage.ACTIVE && now >= expires) stage = Stage.PENDING
        quiet = !other.done && now - lastProgress > 30_000L
        if (busy || !foreground || match.isEmpty() || now < retryAt) return
        when {
            disconnected -> send("state")
            pendingExit.isNotEmpty() -> send(pendingExit)
            signalPending || now >= expires -> { signalPending = false; send("state") }
            stage == Stage.ACTIVE && mine.sequence > accepted &&
                (now >= flushAt || mine.done || left < 1800) -> {
                    flushAt = now + 2500
                    send("moves")
                }
        }
    }
    fun select(index: Int) { if (stage == Stage.ACTIVE && !mine.done) selected = index }
    fun toggleNotes() { pencil = !pencil }
    fun undoNote() { if (canUndo) { notes = undo.removeAt(undo.lastIndex); persist() } }
    fun erase() { selected?.let { if (it in notes) editNotes(it, emptySet()) } }
    private fun editNotes(index: Int, values: Set<Int>) {
        if (undo.size >= 80) undo.removeAt(0)
        undo.add(notes); notes = if (values.isEmpty()) notes - index else notes + (index to values); persist()
    }
    fun number(digit: Int, autoRemove: Boolean): Int {
        val board = engine ?: return 0
        val index = selected ?: return 0
        val elapsed = clock - start
        if (!current() || stage != Stage.ACTIVE || mine.done || elapsed !in 0 until DURATION ||
            board.grid(mine)[index] != '0' || mine.sequence >= MAX_MOVES) return 0
        val entry = BattleScoringEngine.entry(index, digit)
        if (entry == lastTap && clock - tapAt < 350) return 0
        lastTap = entry; tapAt = clock
        if (pencil) {
            val old = notes[index].orEmpty()
            editNotes(index, if (digit in old) old - digit else old + digit)
            return 0
        }
        val before = mine.score
        if (mine.sequence == accepted) flushAt = clock + 2500
        mine = board.batch(mine, mine.sequence, entry, elapsed)
        if (mine.score > before) {
            undo.clear(); notes = notes - index
            if (autoRemove) {
                val peers = com.paper.sudoku.domain.model.SudokuBoard.peers(index)
                notes = notes.mapValues { if (it.key in peers) it.value - digit else it.value }
            }
        }
        persist()
        if (mine.done) tick()
        return mine.score - before
    }
}
