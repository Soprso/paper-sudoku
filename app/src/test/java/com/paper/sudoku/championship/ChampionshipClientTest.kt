package com.paper.sudoku.championship

import android.app.Application
import com.paper.sudoku.data.championship.*
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.championship.displayedLifetime
import com.paper.sudoku.domain.championship.medalGallery
import com.paper.sudoku.presentation.global.WorkingBoard
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import javax.crypto.KeyGenerator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChampionshipClientTest {
    @get:Rule val temp = TemporaryFolder()
    private val encryption = KeyGenerator.getInstance("AES").generateKey()
    private val origin = "https://contest.invalid"
    private val uid = "alice"
    private val day = "2026-12-19"
    private val slot = Round.EASY_1
    private val id = SubmissionId(uid, day, "hash", slot)
    private val grid = "123456789".repeat(9)
    private val clues = "0".repeat(81)
    private val receipt = Receipt(slot, true, 1500, 72, 1500, 180, 1680)
    private val calls = mutableListOf<HttpRequest>()
    private val refreshes = mutableListOf<Boolean>()
    private var switchDuringToken = false
    private val identity = object : ContestIdentity {
        override var uid: String? = "alice"
        override suspend fun token(owner: String, refresh: Boolean): String {
            refreshes.add(refresh)
            if (switchDuringToken) uid = "bob"
            return if (refresh) "fresh" else "first"
        }
    }
    private var answer: (HttpRequest) -> HttpResponse = { error("Unexpected call") }
    private fun journal(host: String = origin) = SubmissionJournal(temp.root, host) { encryption }
    private fun api() = ChampionshipApiClient(origin, identity, ContestTransport {
        calls.add(it)
        answer(it)
    }) { 500L }
    private fun repo() = ChampionshipRepository(api(), journal())
    private fun ok(body: String) = HttpResponse(200, JSONObject(body).put("api", 1).put("serverNow", 1000).toString())
    private fun error(status: Int, code: String) = HttpResponse(status, """{"api":1,"error":"$code"}""")
    private fun me(status: String = "IN_PROGRESS", draft: String = "") = ok("""
        {"zone":"Asia/Kolkata","closes":70000,"name":"Fox","version":"hash","inactive":false,
        "rounds":[{"round":"EASY_1","status":"$status","deadline":61000,"clues":"$clues"$draft},
        {"round":"EASY_2","status":"NOT_STARTED"},{"round":"MEDIUM","status":"NOT_STARTED"},
        {"round":"HARD","status":"NOT_STARTED"}]}
    """)

    private suspend fun rejected(code: String, action: suspend () -> Unit) {
        try {
            action()
            fail("Expected $code")
        } catch (failure: ContestError) { assertEquals(code, failure.code) }
    }

    @Test fun publicBrowsingSendsNoTokenAndRegistrationUsesOnlyAllowedFields() = runBlocking {
        answer = { ok("""{"eventId":"$day","status":"REGISTRATION","version":"hash","opens":10,"resultsAt":20,
            "rounds":[{"round":"EASY_1","seconds":600,"base":15},{"round":"EASY_2","seconds":600,"base":15},
            {"round":"MEDIUM","seconds":900,"base":30},{"round":"HARD","seconds":1500,"base":40}]}""") }
        val event = repo().event()
        assertTrue(refreshes.isEmpty())
        assertFalse("Authorization" in calls.single().headers)
        answer = { ok("""{"zone":"Asia/Kolkata","name":"Fox","version":"hash","closes":70000}""") }
        assertEquals("Fox", repo().register(uid, event, "Asia/Kolkata").name)
        assertEquals("$origin/v1/weeks/$day/register", calls.last().url)
        assertEquals(setOf("zone", "version"), JSONObject(calls.last().body!!).keys().asSequence().toSet())
        answer = { error(409, "ALREADY_ENTERED") }
        rejected("ALREADY_ENTERED") { repo().register(uid, event, "Asia/Kolkata") }
    }

    @Test fun oneAuthRefreshPreservesOriginalRequestAndCompletedReceipt() = runBlocking {
        answer = { request ->
            assertEquals(grid, journal().load(id).grid)
            if (request.headers["Authorization"] == "Bearer first") error(401, "UNAUTHENTICATED")
            else ok(receipt.payload().toString())
        }
        assertEquals(receipt, repo().submit(id, grid))
        assertEquals(listOf(false, true), refreshes)
        assertEquals("Bearer fresh", calls.last().headers["Authorization"])
        assertEquals(calls.first().headers["Idempotency-Key"], calls.last().headers["Idempotency-Key"])
        assertEquals(calls.first().body, calls.last().body)
        assertEquals("POST", calls.first().method)
        assertEquals(receipt, repo().submit(id, grid))
        assertEquals(2, calls.size)
        assertNull(journal().load(id).grid)
        assertEquals(receipt, (repo().recover(id) as Recovery.Accepted).receipt)
        repo().acknowledge(id, receipt)
        assertTrue(repo().submissions(uid).isEmpty())
    }

    @Test fun lostResponseReopensEncryptedJournalAndRetrievesReceiptWithoutPostingAgain() = runBlocking {
        answer = { throw IOException() }
        rejected("OFFLINE") { repo().submit(id, grid) }
        val file = temp.root.walk().single { it.extension == "sealed" }
        assertFalse(file.readText().contains(grid))
        assertEquals(grid, journal().load(id).grid)
        assertTrue(journal("https://different.invalid").list(uid).isEmpty())
        assertTrue(journal().list("bob").isEmpty())
        val wrong = receipt.copy(correct = false, base = 0, bonus = 0, total = 0)
        answer = { if (it.url.endsWith("/me")) me() else ok(wrong.payload().toString()) }
        assertEquals(wrong, (repo().recover(id) as Recovery.Accepted).receipt)
        assertEquals(wrong, journal().load(id).receipt)
        assertEquals(1, calls.count { it.method == "POST" })
    }

    @Test fun explicitRetryAfterNoReceiptKeepsExactKeyAndGrid() = runBlocking {
        answer = { error(503, "BUSY") }
        rejected("BUSY") { repo().submit(id, grid) }
        rejected("PENDING") { repo().submit(id, "1".repeat(81)) }
        answer = { when {
            it.url.endsWith("/me") -> me()
            it.url.endsWith("/receipt") -> error(404, "NO_RECEIPT")
            else -> ok(receipt.payload().toString())
        } }
        assertSame(Recovery.RetryAvailable, repo().recover(id))
        assertEquals(1, calls.count { it.method == "POST" })
        assertEquals(receipt, (repo().recover(id, retry = true) as Recovery.Accepted).receipt)
        val posts = calls.filter { it.method == "POST" }
        assertEquals(2, posts.size)
        assertEquals(posts.first().headers["Idempotency-Key"], posts.last().headers["Idempotency-Key"])
        assertEquals(posts.first().body, posts.last().body)
        assertEquals(setOf("grid"), JSONObject(posts.last().body!!).keys().asSequence().toSet())
    }

    @Test fun accountSwitchDuringTokenFetchAndLaterSignOutNeverTransferTheJournal() = runBlocking {
        switchDuringToken = true
        rejected("ACCOUNT_CHANGED") { repo().submit(id, grid) }
        rejected("ACCOUNT_CHANGED") { repo().recover(id, true) }
        identity.uid = null
        rejected("ACCOUNT_CHANGED") { repo().recover(id) }
        assertTrue(calls.isEmpty())
        switchDuringToken = false
        identity.uid = uid
        answer = { error(401, "UNAUTHENTICATED") }
        rejected("UNAUTHENTICATED") { repo().recover(id) }
        assertEquals(2, calls.size)
        assertEquals(grid, journal().load(id).grid)
    }

    @Test fun malformedInputAndCorruptionFailClosed() = runBlocking {
        assertThrows(IllegalArgumentException::class.java) { ChampionshipApiClient("http://example.com", identity) }
        rejected("INVALID_GRID") { repo().submit(id, clues) }
        assertTrue(calls.isEmpty())
        answer = { HttpResponse(200, "waking up") }
        rejected("INVALID_RESPONSE") { repo().submit(id, grid) }
        val file = temp.root.walk().single { it.extension == "sealed" }
        file.writeBytes(file.readBytes().apply { this[lastIndex] = (last().toInt() xor 1).toByte() })
        rejected("JOURNAL") { repo().submit(id, grid) }
        assertEquals(1, calls.size)
    }

    @Test fun originValidationAllowsOnlyTheApprovedLocalIntegrationHttpOrigin() {
        validateChampionshipOrigin("https://contest.invalid", allowLocalHttp = false)
        validateChampionshipOrigin("http://127.0.0.1:18080", allowLocalHttp = true)
        assertThrows(IllegalArgumentException::class.java) {
            validateChampionshipOrigin("http://127.0.0.1:18080", allowLocalHttp = false)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateChampionshipOrigin("http://localhost:18080", allowLocalHttp = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateChampionshipOrigin("http://192.168.1.10:18080", allowLocalHttp = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            validateChampionshipOrigin("http://127.0.0.1:18081", allowLocalHttp = true)
        }
    }

    @Test fun expiredRequestRecheckedWithoutRetryEvenOnExplicitRetry() = runBlocking {
        journal().reserve(id, grid)
        answer = { if (it.url.endsWith("/me")) me("EXPIRED") else error(404, "NO_RECEIPT") }
        assertSame(Recovery.Expired, repo().recover(id, true))
        assertEquals(2, calls.count { it.url.endsWith("/me") })
        assertTrue(calls.none { it.method == "POST" })
        assertTrue(journal().load(id).expired)
        assertNull(journal().load(id).grid)
        answer = { if (it.url.endsWith("/me")) me("EXPIRED") else ok(receipt.payload().toString()) }
        assertEquals(receipt, (repo().recover(id) as Recovery.Accepted).receipt)
    }

    @Test fun restoredDraftNotesTimerAndStaleRevision() = runBlocking {
        answer = { ok("""{"round":"EASY_1","deadline":61000,"clues":"$clues"}""") }
        val started = repo().start(uid, day, slot)
        assertEquals(60000, started.timer!!.remainingMs(500))
        val board = WorkingBoard(slot, started.board!!, started.timer)
        board.input(2, 7, true)
        board.input(1, 3, false)
        answer = { ok("""{"revision":1}""") }
        assertEquals(1L, repo().save(uid, day, slot, board.board))
        assertEquals("PUT", calls.last().method)
        val draft = JSONObject(calls.last().body!!).put("revision", 1)
        answer = { me(draft = ""","draft":$draft""") }
        val restored = repo().entry(uid, day).slots.getValue(slot)
        assertEquals(30000, restored.timer!!.remainingMs(30500))
        assertEquals(0, restored.timer.remainingMs(60500))
        assertEquals('3', restored.board!!.draft.grid[1])
        assertEquals('1', restored.board.notes[24])
        answer = { error(409, "STALE_DRAFT") }
        rejected("STALE_DRAFT") { repo().save(uid, day, slot, restored.board) }
    }

    @Test fun historicalAwardsAreNotAddedToGameplayTwice() = runBlocking {
        answer = { ok("""{"total":20000,"items":[{"eventId":"$day","points":10000,"position":1}]}""") }
        val confirmed = repo().credits(uid)
        assertEquals(95000, displayedLifetime(75000, confirmed.total))
        answer = { ok("""{"items":[{"eventId":"2026-12-26","place":1,"awardedAt":1798425000000},
            {"eventId":"2026-12-19","place":1,"awardedAt":1797820200000}]}""") }
        val gallery = medalGallery(repo().medals(uid), true)
        assertEquals(setOf(ChampionshipMedal.GOLD), gallery.keys)
        assertEquals(2, gallery.getValue(ChampionshipMedal.GOLD).size)
    }

    @Test fun eligibilityRegistrationStatusWithdrawalAndPublishedPages() = runBlocking {
        answer = { ok("""{"eligible":true,"reason":"AVAILABLE","closes":70000}""") }
        assertEquals("AVAILABLE", repo().eligibility(uid, day, "Asia/Kolkata").reason)
        assertTrue(calls.last().url.endsWith("/eligibility?zone=Asia%2FKolkata"))
        answer = { ok("""{"zone":"Asia/Kolkata","closes":70000,"name":"Fox","version":"hash","inactive":true}""") }
        assertTrue(repo().registration(uid, day).inactive)
        answer = { ok("""{"withdrawn":true}""") }
        repo().withdraw(uid, day)
        assertEquals("{}", calls.last().body)
        answer = { error(404, "NOT_PUBLISHED") }
        rejected("NOT_PUBLISHED") { repo().results(uid, day, true) }
        answer = { ok("""{"events":["$day"]}""") }
        assertEquals(day, repo().history(uid, "2026-12-26").single())
        assertTrue(calls.last().url.endsWith("/history?after=2026-12-26"))
        answer = { ok("""{"eventId":"$day","publishedAt":900,"count":1,"results":[
            {"position":1,"name":"Fox","mine":true,"totalCents":12120,"reward":10000}]}""") }
        assertEquals(12120, repo().results(uid, day, true).rows.single().total)
        assertTrue(calls.last().url.endsWith("/results/me"))
        assertEquals(1, repo().results(uid, day, false).rows.single().rank)
        assertTrue(calls.last().url.endsWith("/results?offset=0"))
    }

    @Test fun ambiguousOrMalformedReceiptCannotTriggerResubmission() = runBlocking {
        journal().reserve(id, grid)
        for (response in listOf(error(503, "BUSY"), HttpResponse(404, """{"error":"NO_RECEIPT"}"""),
            ok(receipt.copy(round = Round.HARD).payload().toString()))) {
            answer = { if (it.url.endsWith("/me")) me() else response }
            assertTrue(runCatching { repo().recover(id, true) }.exceptionOrNull() is ContestError)
            assertEquals(grid, journal().load(id).grid)
        }
        assertTrue(calls.all { it.method == "GET" })
    }
}
