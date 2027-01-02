package paper.server

import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import java.time.Instant
import java.util.concurrent.*
import org.junit.Assert.*
import org.junit.Test

class BattlesTest {
    private val store = ContractStore()
    private val clock = TestClock(Instant.ofEpochMilli(10000))
    private val clues = BattleScoringEngine.generate(12)
    private val game = Battles(store, clock) { clues }
    init {
        store.atomic { tx ->
            for (uid in listOf("a", "b", "old") + (1..10).map { "user$it" })
                tx.set("users/$uid/meta/statistics", mapOf("totalScore" to 100L))
        }
    }
    private fun enter(uid: String, kind: String = "quick", code: String = "", turn: Long = 0L) =
        game.enter(uid, kind, code, turn, uid, "cat")
    private val solution = SudokuSolver.solve(SudokuBoard.fromGridString(clues))!!
    private val cells = clues.indices.filter { clues[it] == '0' }
    private fun move(n: Int, wrong: Boolean = false) = cells[n].let {
        BattleScoringEngine.entry(it, if (wrong) solution[it] % 9 + 1 else solution[it]) }
    private fun start(): String {
        val id = enter("a").text("id")
        assertEquals(id, enter("b")["id"])
        game.act("a", "ready", id)
        game.act("b", "ready", id)
        clock.time = clock.time.plusMillis(INTRO)
        return id
    }
    @Test fun admissionIgnoresSubmittedAvatarAndProjectsOnlyAnEligibleCatalogId() {
        val id = "P".repeat(20)
        store.atomic { tx ->
            tx.set(member("a"), mapOf("id" to id))
            tx.set("globalPlayers/$id", mapOf("avatarId" to "bunny"))
            tx.set(member("b"), mapOf("id" to "Q".repeat(20)))
            tx.set("globalPlayers/${"Q".repeat(20)}", mapOf("avatarId" to "battle_milo"))
        }
        val first = game.enter("a", "quick", "", 0, "Alpha", "dragon")
        assertEquals("private", first.fields("mine")["avatar"])
        val second = enter("b")
        assertEquals("bunny", second.fields("opponent")["avatar"])
        assertEquals(true, second.fields("opponent")["avatarShared"])
        assertEquals("private", second.fields("mine")["avatar"])
        assertEquals("private", game.act("a").fields("opponent")["avatar"])
        assertEquals("private", enter("old").fields("mine")["avatar"])
    }

    @Test fun withdrawnWhileWaitingCannotPublishCachedPortrait() {
        val id = "F".repeat(20)
        store.atomic { tx ->
            tx.set(member("a"), mapOf("id" to id))
            tx.set("globalPlayers/$id", mapOf("avatarId" to "dragon"))
        }
        val ticket = enter("a", "create")
        store.atomic { tx ->
            tx.delete(member("a"))
            tx.delete("globalPlayers/$id")
        }
        val joined = enter("b", "join", ticket.text("code"))
        assertEquals("private", joined.fields("opponent")["avatar"])
    }
    @Test fun privateSeatsCountdownAndCancellation() {
        val response = enter("a", "create")
        val code = response.text("code")
        assertEquals(6, code.length)
        assertThrows(Rejected::class.java) { enter("a", "join", code) }
        val id = enter("b", "join", code).text("id")
        assertThrows(Rejected::class.java) { enter("c", "join", code) }
        game.act("a", "ready", id)
        assertFalse("held" in game.act("a"))
        assertEquals(clues, game.act("b", "ready", id)["clues"])
        assertEquals(100L, game.act("a")["held"])
        clock.time = clock.time.plusMillis(PORTRAIT_REVEAL - 1)
        assertThrows(Rejected::class.java) { game.act("b", "moves", id, 0, move(0)) }
        game.act("a", "cancel", id)
        assertNull(store.read("battleGames/$id"))
        assertNull(store.read(summaryPath("a")))
        assertNull(store.read(summaryPath("b")))
        assertTrue(game.act("b").fields("stats").isEmpty())
        assertThrows(Rejected::class.java) { enter("a") }
    }
    @Test fun onlyConfirmedInitiatorPaysAfterRevealAndNoMatchIsRecorded() {
        val id = enter("a").text("id")
        enter("b")
        game.act("a", "ready", id)
        game.act("b", "ready", id)
        clock.time = clock.time.plusMillis(INTRO - 1)
        assertThrows(Rejected::class.java) { game.act("a", "cancel", id) }
        assertNull(store.read(summaryPath("a")))
        store.conflict = {}
        repeat(2) { game.act("a", "withdraw", id) }
        game.act("b", "withdraw", id)
        val stats = game.act("a").fields("stats")
        assertEquals(id, stats["cancelledId"])
        assertEquals(-5L, stats["confirmedTotal"])
        assertEquals(-5L, store.read(summaryPath("a"))!!.data["total"])
        assertNull(store.read(summaryPath("b")))
        assertTrue(game.act("b").fields("stats").isEmpty())
        assertTrue(stats.history().isEmpty())
        assertEquals(0L, stats.countOf("played"))
        assertEquals(0L, stats.countOf("LOSS"))
        store.atomic { it.set("users/a/meta/statistics", mapOf("totalScore" to 105L)) }
        val next = enter("a", turn = 1).text("id")
        enter("b", turn = 1)
        game.act("a", "ready", next)
        game.act("b", "ready", next)
        clock.time = clock.time.plusMillis(INTRO)
        assertThrows(Rejected::class.java) { game.act("a", "withdraw", next) }
        game.act("a", "surrender", next)
        assertEquals(-105L, store.read(summaryPath("a"))!!.data["total"])
        assertEquals(2L, game.act("a").fields("stats")["creditRevision"])
        assertEquals(1L, game.act("a").fields("stats")["played"])
    }
    @Test fun expirationAndConcurrency() {
        enter("old")
        clock.time = clock.time.plusMillis(SEARCH)
        val pool = Executors.newFixedThreadPool(5)
        try {
            val matches = pool.invokeAll((1..10).map { Callable { enter("user$it").text("id") } }).map { it.get() }
            assertEquals(5, matches.distinct().size)
            assertTrue(matches.groupingBy { it }.eachCount().values.all { it == 2 })
        } finally { pool.shutdownNow() }
        assertEquals("EXPIRED", game.act("old")["phase"])
    }
    @Test fun authoritativeMovesPrivacyDeadlineAndRetry() {
        val id = start()
        val entries = move(0, true) + move(1) + move(1)
        repeat(2) { game.act("a", "moves", id, 0, entries) }
        val projection = store.read("battleSignals/b")!!.data
        assertFalse("moves" in projection.fields("opponent"))
        assertFalse("clues" in projection)
        assertEquals(1L, projection.fields("opponent")["mistakes"])
        assertThrows(Rejected::class.java) { game.act("a", "moves", id, 0, move(2)) }
        clock.time = clock.time.plusMillis(DURATION)
        repeat(2) { game.act("a", "moves", id, 3, move(3)) }
        assertEquals(1L, game.act("a").fields("stats")["LOSS"])
        assertEquals(1L, game.act("b").fields("stats")["WIN"])
        assertEquals(1L, game.act("b").fields("stats")["played"])
    }
    @Test fun insufficientBalanceAtAdmissionOrSecondReadyNeverFundsAMatch() {
        store.atomic { it.set("users/a/meta/statistics", mapOf("totalScore" to 24L)) }
        assertThrows(Rejected::class.java) { enter("a") }
        store.atomic { it.set("users/a/meta/statistics", mapOf("totalScore" to 100L)) }
        val id = enter("a").text("id")
        enter("b")
        game.act("a", "ready", id)
        store.atomic { it.set("users/a/meta/statistics", mapOf("totalScore" to 24L)) }
        assertEquals("CANCELLED", game.act("b", "ready", id)["phase"])
        assertNull(store.read(summaryPath("a")))
        assertNull(store.read(summaryPath("b")))
    }

    @Test fun surrenderAndDeletion() {
        val id = start()
        repeat(2) { game.act("a", "surrender", id) }
        assertEquals(-100L, store.read(summaryPath("a"))!!.data["total"])
        assertEquals(200L, game.act("b").fields("stats").history().first()["payout"])
        assertEquals(100L, store.read(summaryPath("b"))!!.data["total"])
        assertEquals(1L, game.act("b").fields("stats")["WIN"])
        store.atomic { it.set("users/a/meta/statistics", mapOf("totalScore" to 200L)) }
        enter("a",turn=1); enter("b",turn=1)
        game.erase("a")
        assertNull(store.read("battleSeats/a"))
        assertEquals("CANCELLED", game.act("b")["phase"])
    }

    @Test fun finishingFirstFreezesThatPlayerAndBreaksScoreTie() {
        store.join("a")
        store.join("b")
        store.atomic { it.set(summaryPath("a"), record("total" to 5000L)) }
        val id = start()
        val card = game.act("b").fields("opponent").fields("card")
        assertEquals(mapOf("lifetime" to 6234L), card)
        val solutions = cells.indices.chunked(16)
        fun finish(uid: String) {
            solutions.forEach { chunk ->
                game.act(uid, "moves", id, chunk.first(), chunk.joinToString("") { move(it) })
            }
        }
        clock.time = clock.time.plusSeconds(65)
        finish("a")
        clock.time = clock.time.plusSeconds(1)
        val frozen = game.act("a", "moves", id, cells.size, move(0, true))
        assertEquals(65000L, frozen.fields("mine")["finish"])
        assertEquals(0L, frozen.fields("mine")["mistakes"])
        val bonus = 4L * cells.map { it / 9 }.distinct().size +
            5L * cells.map { it % 9 }.distinct().size +
            6L * cells.map { it / 27 * 3 + it % 9 / 3 }.distinct().size
        assertEquals(bonus, frozen.fields("mine")["bonus"])
        assertEquals(bonus, store.read("battleSignals/b")!!.data.fields("opponent")["bonus"])
        store.conflict = {}
        finish("b")
        val row = game.act("a").fields("stats").history().first()
        assertEquals(cells.size * 10L + bonus, row["score"])
        assertEquals(row["score"], row["other"])
        val won = 100L + cells.size * 10L + bonus
        assertEquals(row["score"], row["performance"])
        assertEquals(won, row["credit"])
        assertEquals(5000L + won, store.read(summaryPath("a"))!!.data["total"])
        assertEquals(-100L, store.read(summaryPath("b"))!!.data["total"])
        assertEquals(1134L, store.read("globalPlayers/bxxxxxxxxxxxxxxxxxxx")!!.data["score"])
        assertEquals(-100L, game.act("b").fields("stats")["confirmedTotal"])
        assertEquals(1L, store.read(summaryPath("b"))!!.data["battlePlayed"])
        assertEquals(6234L + won, store.read("globalPlayers/axxxxxxxxxxxxxxxxxxx")!!.data["score"])
        assertNull(store.read(creditsPath("a")))
        assertEquals(1L, game.act("a").fields("stats")["WIN"])
        assertEquals(1L, game.act("b").fields("stats")["LOSS"])
        assertNull(store.read("battleGames/$id"))
    }

    @Test fun disconnectedDeadlineSettlesOnlyOnceFromEitherSide() {
        start()
        clock.time = clock.time.plusMillis(DURATION + 5000)
        val pool = Executors.newFixedThreadPool(4)
        try {
            val results = pool.invokeAll(List(8) { i -> Callable {
                game.act(if (i % 2 == 0) "a" else "b").fields("stats")
            } })
            assertTrue(results.all { it.get()["DRAW"] == 1L && it.get().history().first()["credit"] == 0L })
            assertTrue(results.all { it.get().history().first()["payout"] == 100L })
        } finally { pool.shutdownNow() }
    }

    @Test fun unconfirmedPairCannotStartAndStaleTicketCannotCancelReplacement() {
        val id = enter("a").text("id")
        enter("b")
        game.act("a", "ready", id)
        clock.time = clock.time.plusSeconds(21)
        assertEquals("EXPIRED", game.act("b")["phase"])
        assertTrue(game.act("a").fields("stats").isEmpty())
        enter("a", turn = 1)
        assertThrows(Rejected::class.java) { game.act("a", "cancel", id) }
        assertEquals("SEARCHING", game.act("a")["phase"])
    }

    @Test fun fallbackDeadlineFencesDelayedEntryAndReadiness() {
        val until = clock.millis() + 2100
        val id = game.enter("a", "quick", "", 0, "Alpha", "cat", until).text("id")
        clock.time = clock.time.plusMillis(2000)
        assertEquals(until, enter("b")["expires"])
        game.act("b", "ready", id)
        clock.time = clock.time.plusMillis(100)
        assertEquals("EXPIRED", game.act("a", "ready", id)["phase"])
        assertThrows(Rejected::class.java) { game.enter("old", "quick", "", 0, "Late", "cat", until) }
        assertNull(store.read(summaryPath("a")))
        assertNull(store.read(summaryPath("b")))
        assertNull(store.read("battleGames/$id"))
    }
}
