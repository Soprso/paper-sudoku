package com.paper.sudoku.presentation.global

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.paper.sudoku.data.championship.*
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import kotlinx.coroutines.*
import java.time.Instant
import java.io.File
import java.io.IOException
import java.nio.file.Files
import javax.crypto.KeyGenerator
import org.json.JSONObject

/** Always generate a disposable, unrelated paper. No access to the player's grid. */
internal fun runSubmissionScenarios(week: ChampionshipWeek): List<String> {
    val log = mutableListOf<String>()
    val test = ChampionshipSandbox(week, { 0L })
    test.beginRegistration()
    test.register("Asia/Kolkata")
    test.open()
    fun reject(label: String, operation: () -> Unit) {
        check(runCatching(operation).exceptionOrNull() is IllegalArgumentException) { label }
        log += label
    }
    fun solution(slot: Round) = SudokuSolver.solve(
        SudokuBoard.fromGridString(test.start(slot, 0).clues)
    )!!.toGridString()
    fun change(grid: String, index: Int) =
        grid.replaceRange(index, index + 1, if (grid[index] == '1') "2" else "1")
    val first = Round.EASY_1
    val clues = test.start(first, 0).clues
    val correct = solution(first)
    reject("Incomplete grid rejected") { test.submit(first, clues) }
    reject("Changed clue rejected") { test.submit(first, change(correct, clues.indexOfFirst { it != '0' })) }
    test.submit(first, correct, "lost-response")
    val stored = checkNotNull(test.recover(first))
    check(stored.correct && stored.cents == 3000)
    log += "Correct grid · lost reply recovered on reopen"
    check(test.submit(first, correct, "lost-response") == stored)
    log += "Same request returned original receipt"
    reject("Duplicate rejected") { test.submit(first, correct) }
    reject("Changed retry rejected") { test.submit(first, change(correct, clues.indexOf('0')), "lost-response") }
    val second = Round.EASY_2
    val wrong = change(solution(second), test.start(second, 0).clues.indexOf('0'))
    val zero = test.submit(second, wrong)
    check(!zero.correct && zero.cents == 0 && test.recover(second) == zero)
    log += "Incorrect grid · locked zero recovered on reopen"
    reject("Incorrect puzzle cannot restart") { test.start(second, 0) }
    val medium = solution(Round.MEDIUM)
    test.expire(Round.MEDIUM)
    reject("Expired submission rejected") { test.submit(Round.MEDIUM, medium) }
    val hard = solution(Round.HARD)
    test.close()
    reject("Closed event rejected") { test.submit(Round.HARD, hard) }
    check(test.total == 3000)
    return log
}

/** Exercise the HTTP client + journal with an injected transport only. The date
 * is a v1 wire fixture; the actual domain event always has a test- UUID. */
internal suspend fun clientRecoveryCheck(week: ChampionshipWeek, cache: File): String {
    val test = ChampionshipSandbox(week, { 0L })
    test.beginRegistration()
    test.register("Asia/Kolkata")
    test.open()
    val active = test.start(Round.EASY_1, 0)
    val grid = SudokuSolver.solve(SudokuBoard.fromGridString(active.clues))!!.toGridString()
    val identity = object : ContestIdentity {
        override var uid = "sandbox-only"
        override suspend fun token(owner: String, refresh: Boolean) = if (refresh) "fresh" else "stale"
    }
    val origin = "https://sandbox.invalid"
    val folder = Files.createTempDirectory(cache.toPath(), "contest-check-").toFile()
    val secret = KeyGenerator.getInstance("AES").generateKey()
    var accepted = 0
    val transport = ContestTransport { request ->
        when {
            request.headers["Authorization"] == "Bearer stale" -> HttpResponse(401, """{"error":"UNAUTHENTICATED"}""")
            request.url.endsWith("/submit") -> {
                test.submit(active.round, JSONObject(request.body!!).getString("grid"),
                    request.headers.getValue("Idempotency-Key"))
                accepted++
                throw IOException("Simulated reply loss")
            }
            request.url.endsWith("/me") -> {
                val result = checkNotNull(test.recover(active.round))
                val receipt = Receipt(active.round, result.correct, result.submittedAt.toEpochMilli(),
                    result.remainingSeconds, result.score.baseCents, result.score.bonusCents, result.cents)
                HttpResponse(200, """{"api":1,"serverNow":${test.now.toEpochMilli()},"name":"Test Solver",
                    "zone":"Asia/Kolkata","version":"${test.paper.version}","inactive":false,
                    "closes":${test.registration!!.closes.toEpochMilli()},"rounds":[
                    {"round":"EASY_1","status":"COMPLETED","receipt":${receipt.payload()}},
                    {"round":"EASY_2","status":"NOT_STARTED"},{"round":"MEDIUM","status":"NOT_STARTED"},
                    {"round":"HARD","status":"NOT_STARTED"}]}""")
            }
            else -> error("Unexpected endpoint")
        }
    }
    fun client() = ChampionshipRepository(ChampionshipApiClient(origin, identity, transport),
        SubmissionJournal(folder, origin) { secret })
    try {
        val id = SubmissionId(identity.uid, week.id, test.paper.version, active.round)
        check((runCatching { client().submit(id, grid) }.exceptionOrNull() as? ContestError)?.code == "OFFLINE")
        identity.uid = "different-test-player"
        check((runCatching { client().recover(id) }.exceptionOrNull() as? ContestError)?.code == "ACCOUNT_CHANGED")
        identity.uid = id.owner
        val saved = client().recover(id) as Recovery.Accepted
        check(saved.receipt.correct && accepted == 1)
        client().acknowledge(id, saved.receipt)
        return "Client · refreshed token, lost reply, account isolation and one recovered receipt"
    } finally {
        folder.deleteRecursively()
    }
}

@Composable
internal fun ScenarioRunner() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var running by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf("") }
    QuietActionButton(if (running) "Checking disposable paper…" else "Run isolated submission checks", {
        running = true
        scope.launch {
            try {
                summary = withContext(Dispatchers.Default) {
                    val week = ChampionshipWeek.preview(Instant.now())
                    (runSubmissionScenarios(week) + clientRecoveryCheck(week, context.cacheDir))
                        .joinToString("\n") { "✓ $it" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                summary = "Local checks failed. Try a new disposable paper."
            } finally {
                running = false
            }
        }
    }, enabled = !running)
    if (summary.isNotEmpty()) Text(summary, color = LocalSudokuColors.current.inkSecondary)
}
