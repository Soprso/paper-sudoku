package com.paper.sudoku.game

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.TestPuzzles
import com.paper.sudoku.data.cloud.CloudMerge
import com.paper.sudoku.data.cloud.Connectivity
import com.paper.sudoku.data.cloud.verifySessionSnapshot
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.repository.*
import com.paper.sudoku.domain.board.*
import com.paper.sudoku.domain.game.SudokuGameSession
import com.paper.sudoku.domain.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class PencilInventoryTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val name = "${UUID.randomUUID()}.db"
    private fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).allowMainThreadQueries().build()
    private var db = open()
    private val dao get() = db.pencilDao()
    private val owner = MutableStateFlow<String?>("alice")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @After fun close() { scope.cancel(); db.close(); context.deleteDatabase(name) }
    private val committed = mutableSetOf<String>()
    private val delivered = mutableSetOf<String>()
    private val outputs = mutableMapOf<String, String>()
    private val plans = mutableMapOf<String, JSONObject>()
    private var delivery = ""
    private var reserved = ""
    private var fault = ""
    private var revision = 0L
    private val api: suspend (String, String, JSONObject) -> JSONObject = { uid, path, body ->
        check(owner.value == uid)
        val id = body.optString("use")
        val reply = JSONObject().put("api", 1).put("serverNow", 0).put("use", id).put("uid", owner.value)
        when (path.substringAfterLast('/')) {
            "reserve" -> {
                check(reserved.isEmpty() && delivery.isEmpty())
                plans[id] = body
                reserved = id
                revision++
                if (fault == "reservation") throw IOException()
                if (fault == "switch") owner.value = "bob"
                reply.put("outcome", "RESERVED")
            }
            "cancel" -> {
                reserved = ""
                reply.put("outcome", if (id in plans) "CANCELLED" else "UNKNOWN_OPERATION")
            }
            "commit" -> {
                if (fault == "offline") throw IOException()
                if (fault == "expired") {
                    reserved = ""
                    reply.put("outcome", "EXPIRED")
                } else {
                    if (committed.add(id)) {
                        check(reserved == id)
                        delivery = id
                        reserved = ""
                        revision++
                        reply.put("outcome", "COMMITTED")
                    } else reply.put("outcome", "ALREADY_COMMITTED")
                    if (fault == "response") throw IOException()
                    if (fault == "switch recovery") owner.value = "bob"
                    if (id in delivered) reply.put("deliveredAt", 123L)
                    if (fault == "wrong id") reply.put("use", "not-this-operation")
                    if (fault == "wrong state") reply.put("outcome", "UNKNOWN_OPERATION")
                    reply.put("result", if (fault == "bad result") plans.getValue(id).getString("input")
                        else outputs.getValue(id))
                    for (field in listOf("attempt", "board", "input")) reply.put(field, plans.getValue(id).getString(field))
                    reply.put("resultRevision", revision).put("bucket", if (fault == "earned") "earned" else "free")
                }
            }
            "delivered" -> {
                if (delivered.add(id)) {
                    check(id == delivery)
                    delivery = ""
                }
                if (fault == "lost ack") throw IOException()
                reply.put("outcome", "DELIVERED")
                if (fault != "generic ack") {
                    reply.put("deliveredAt", 123L)
                    for (field in listOf("attempt", "board")) reply.put(field, plans.getValue(id).getString(field))
                    if (fault == "wrong board") reply.put("board", "unrelated")
                }
            }
        }
        val free = if (fault == "earned") 0 else if (owner.value == "alice") 5 - committed.size else 5
        if (fault == "earned") reply.put("earned", 3 - committed.size)
        reply.put("free", free).put("paid", if (fault == "earned") 4 else 0).put("revision", revision)
            .put("busy", reserved.isNotEmpty()).put("delivery", delivery).put("shop", true)
    }
    private fun repository(journal: PencilDao = dao) = PencilRepository(journal, owner, scope, api)
    private fun plan() = PencilOperation.plan("alice", "attempt", BoardGeometry.CLASSIC,
        SudokuGameSession(TestPuzzles.easyPuzzle).snapshot())!!
    private suspend fun interrupted(reason: String): PencilOperation {
        val inventory = repository()
        inventory.recover("alice")
        val op = plan()
        outputs[op.id] = op.result
        fault = reason
        val failure = runCatching { inventory.use(op) { fail("no unconfirmed notes"); false } }
        assertTrue(failure.isFailure)
        fault = ""
        return op
    }

    @Test fun earnedReceiptUsesExistingJournalWithoutDebitingPaidStock() = runBlocking {
        fault = "earned"
        val repo = repository()
        repo.recover("alice")
        assertEquals(7L, repo.balance.value!!.total)
        val operation = plan()
        outputs[operation.id] = operation.result
        assertTrue(repo.use(operation) { dao.transition(it.uid, it.id, "CONFIRMED", "APPLIED") == 1 })
        repository().recover("alice")
        assertEquals(2L, repo.balance.value!!.earned)
        assertEquals(4L, repo.balance.value!!.paid)
        assertEquals(6L, repo.balance.value!!.total)
        assertNull(dao.pending("alice"))
    }

    @Test fun crashBeforeAndAfterReservationCancelsUndecidedIntent() = runBlocking {
        dao.insert(plan())
        repository().recover("alice")
        assertNull(dao.pending("alice"))
        interrupted("reservation")
        assertEquals("PREPARED", dao.pending("alice")?.phase)
        repository().recover("alice")
        assertNull(dao.pending("alice"))
        assertTrue(reserved.isEmpty() && committed.isEmpty())
    }

    @Test fun offlineBeforeCommitAndExpiredReservationNeverApply() = runBlocking {
        interrupted("offline")
        assertTrue(committed.isEmpty())
        assertEquals("RESERVED", dao.pending("alice")?.phase)
        fault = "expired"
        val repo = repository()
        repo.recover("alice")
        assertNull(dao.pending("alice"))
        assertTrue(repo.progress.value!!.message.contains("expired"))
        assertEquals(5L, repo.balance.value!!.total)
    }

    @Test fun restartRetriesUnsentAndLostResponsesWithoutAnotherReservation() = runBlocking {
        for (reason in listOf("offline", "response", "wrong id", "wrong state")) {
            val op = interrupted(reason)
            assertEquals("RESERVED", dao.pending("alice")?.phase)
            db.close()
            db = open()
            val repo = repository()
            repo.recover("alice")
            val receipt = repo.progress.value!!.receipt!!
            assertEquals(op.copy(phase = "CONFIRMED"), receipt)
            assertTrue(receipt.rows().isNotEmpty())
            repo.viewed(receipt)
            repo.recover("alice")
            assertNull(dao.pending("alice"))
        }
        assertEquals(4, committed.size)
        assertEquals(4, plans.size)
    }

    @Test fun journalFailureAndAccountSwitchCannotApply() = runBlocking {
        val broken = object : PencilDao by dao {
            override suspend fun insert(op: PencilOperation) { throw IOException() }
        }
        val inventory = repository(broken)
        inventory.recover("alice")
        assertTrue(runCatching { inventory.use(plan()) { fail(); false } }.isFailure)
        assertTrue(plans.isEmpty())
        interrupted("switch")
        assertNull(dao.pending("bob"))
        owner.value = "alice"
        repository().recover("alice")
        assertTrue(committed.isEmpty())
    }

    @Test fun recoverResultEvenIfLocalJournalIsGone() = runBlocking {
        val op = interrupted("response")
        dao.remove("alice", op.id, "RESERVED")
        val fresh = repository()
        fault = "bad result"
        assertTrue(runCatching { fresh.recover("alice") }.isFailure)
        assertNull(dao.pending("alice"))
        fault = "switch recovery"
        assertTrue(runCatching { fresh.recover("alice") }.isFailure)
        assertNull(dao.pending("bob"))
        assertNull(fresh.progress.value)
        owner.value = "alice"
        fault = ""
        fresh.recover("alice")
        assertEquals(op.result, fresh.progress.value?.receipt?.result)
        assertEquals(1, committed.size)
    }

    @Test fun failedPersistenceThenLostOrUnboundAcknowledgementKeepsExactJournal() = runBlocking {
        val repo = repository()
        repo.recover("alice")
        val op = plan()
        outputs[op.id] = op.result
        assertTrue(runCatching { repo.use(op) { throw IOException("disk full") } }.isFailure)
        val confirmed = op.copy(phase = "CONFIRMED")
        assertEquals(confirmed, dao.pending("alice"))
        repo.recover("alice")
        assertEquals(confirmed, repo.progress.value?.receipt)
        assertFalse(repo.use(plan()) { fail(); false })
        repo.viewed(confirmed)
        for (reason in listOf("lost ack", "generic ack", "wrong board")) {
            fault = reason
            assertTrue(runCatching { repository().recover("alice") }.isFailure)
            assertEquals(op.copy(phase = "APPLIED"), dao.pending("alice"))
        }
        fault = ""
        repository().recover("alice")
        assertNull(dao.pending("alice"))
        assertEquals(setOf(op.id), committed)
    }

    @Test fun anotherDeviceAcknowledgedBeforeRestoreDoesNotApplyAgain() = runBlocking {
        val op = interrupted("response")
        val repo = repository()
        repo.recover("alice")
        val receipt = repo.progress.value!!.receipt!!
        delivered.add(op.id)
        delivery = ""
        assertFalse(repo.use(receipt) { fail("already accepted"); false })
        assertNull(dao.pending("alice"))
        assertEquals(1, committed.size)
    }

    @Test fun startupAccountRestorationAndReconnectDriveTheRealWorker() = runBlocking {
        val op = interrupted("offline")
        owner.value = null
        val online = MutableStateFlow(false)
        fault = "offline"
        val restored = repository()
        restored.start(object : Connectivity {
            override val isOnline = online
            override fun isCurrentlyOnline() = online.value
        })
        owner.value = "alice"
        withTimeout(5000) {
            restored.progress.first { it?.message?.contains("Retrying") == true }
            assertTrue(committed.isEmpty())
            fault = ""
            online.value = true
            val result = restored.progress.first { it?.receipt != null }
            assertEquals(op.id, result?.receipt?.id)
            assertEquals(1, committed.size)
        }
        scope.coroutineContext.job.cancelAndJoin()
    }

    @Test fun roomSaveAndDeliveryMarkerAreAtomicAndStaleCloudPlanCannotWin() = runBlocking {
        val games = GameRepository(db)
        val stored = games.ensureSession(TestPuzzles.easyPuzzle, GameMode.LEVEL)
        val before = stored.entity
        val game = SudokuGameSession(stored.puzzle)
        val op = PencilOperation.plan("alice", PencilOperation.classicIdentity(before),
            BoardGeometry.CLASSIC, game.snapshot())!!
        outputs[op.id] = op.result
        game.fastPencil()
        // The marker update fails after the SQL session update. Room must roll both back.
        assertTrue(runCatching {
            games.saveProgress(stored, game.snapshot(), 100, pencil = op.copy(phase = "CONFIRMED"))
        }.isFailure)
        assertEquals(before, games.getSessionByKey(before.sessionKey))
        val inventory = repository()
        inventory.recover("alice")
        assertTrue(inventory.use(op) { confirmed ->
            games.saveProgress(stored, game.snapshot(), 100, pencil = confirmed)
            true
        })
        db.close()
        db = open()
        assertEquals("APPLIED", dao.pending("alice")?.phase)
        val after = GameRepository(db).getSessionByKey(before.sessionKey)!!
        assertEquals(game.snapshot().notes, GameRepository.decodeNotes(after.notes))
        assertTrue(runCatching { verifySessionSnapshot(mapOf(before.sessionKey to before), listOf(after)) }.isFailure)
        val stale = before.copy(updatedAt = after.updatedAt + 1000)
        assertEquals(after, CloudMerge.mergeSessions(listOf(after), listOf(stale), emptySet()).single())
        assertTrue(game.undo().changed)
        val undone = GameRepository(db).saveProgress(stored.copy(entity = after), game.snapshot(), 101)
        val skewed = after.copy(updatedAt = undone.updatedAt + 10000)
        assertEquals(undone, CloudMerge.mergeSessions(listOf(undone), listOf(skewed), emptySet()).single())
        val fork = skewed.copy(notes = skewed.notes.substringBeforeLast(";v") + ";v${GameRepository.noteGeneration(undone.notes)}")
        assertEquals(undone, CloudMerge.mergeSessions(listOf(undone), listOf(fork), emptySet()).single())
        val restarted = repository()
        restarted.recover("alice")
        assertNull(dao.pending("alice"))
        assertNull(restarted.progress.value?.receipt)
        assertEquals(1, committed.size)
    }

    @Test fun oneBalanceAcrossModesAndDifficulties() = runBlocking {
        fun numbered(g: BoardGeometry): BoardSession {
            val solution = g.indices.map { (g.row(it) * g.boxWidth + g.row(it) / g.boxHeight + g.col(it)) % g.size + 1 }
            return BoardSession(BoardSnapshot(BoardPuzzle(listOf(0) + solution.drop(1), solution, g)))
        }
        val repo = repository()
        repo.recover("alice")
        val games = listOf(SudokuGameSession(TestPuzzles.easyPuzzle), numbered(BoardGeometry.MINI),
            numbered(BoardGeometry.HEX), SudokuGameSession(TestPuzzles.easyPuzzle.copy(difficulty = Difficulty.DIABOLICAL)))
        games.forEachIndexed { i, game ->
            val g = BoardGeometry.entries.single { it.indices.count() == game.snapshot().grid.size }
            val op = PencilOperation.plan("alice", "board$i", g, game.snapshot())!!
            assertEquals(g.pencilResult(op.input), op.result)
            outputs[op.id] = op.result
            assertTrue(repo.use(op) {
                check(dao.transition(it.uid, it.id, "CONFIRMED", "APPLIED") == 1)
                game.fastPencil().changed
            })
            assertTrue(game.undo().changed)
            repo.recover("alice")
            assertEquals(4L - i, repo.balance.value!!.total)
        }
    }
}
