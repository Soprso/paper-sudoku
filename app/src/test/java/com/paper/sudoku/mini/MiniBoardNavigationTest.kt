package com.paper.sudoku.mini

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.MiniAttempt
import com.paper.sudoku.data.repository.MiniDocument
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.domain.mini.MiniSession
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.navigation.Routes
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MiniBoardNavigationTest {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val store = PreferenceDataStoreFactory.create(scope = scope) {
        File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "${UUID.randomUUID()}.preferences_pb")
    }
    private val partitions = PartitionState.readyGuest()
    private val repo = MiniRepository(store, partitions)
    @After fun close() { scope.cancel() }

    private suspend fun complete(attempt: MiniAttempt): MiniSession {
        val session = MiniSession(attempt.snapshot)
        for (i in attempt.snapshot.grid.indices) if (attempt.snapshot.grid[i] == 0) {
            session.selectCell(i)
            session.enterValue(attempt.snapshot.puzzle.solution[i])
        }
        repo.save(attempt, session.snapshot(), 50000)
        return session
    }

    @Test fun `one numbered collection allows older resumes and next board without renumbering`() = runBlocking {
        val preview = repo.boardHistory.first()
        assertEquals(1, preview.next.number)
        assertTrue(preview.boards.isEmpty())
        val first = repo.open(boardKey = preview.next.key)
        val secondPreview = repo.boardHistory.first()
        assertEquals(2, secondPreview.next.number)
        val second = repo.open(boardKey = secondPreview.next.key)
        val session = MiniSession(first.snapshot)
        val cell = first.snapshot.grid.indexOf(0)
        session.selectCell(cell)
        session.enterValue(first.snapshot.puzzle.solution[cell])
        val old = repo.open(boardKey = first.snapshot.puzzle.key)
        assertTrue(repo.save(old, session.snapshot(), 5000))
        val history = repo.boardHistory.first()
        assertEquals(listOf(first.snapshot.puzzle.key, second.snapshot.puzzle.key), history.boards.map { it.key })
        assertEquals(listOf(1, 2), history.boards.map { it.number })
        assertEquals(1, history.current.number)
        assertTrue(history.current.progress > 0)
        assertEquals(first.difficulty, history.current.difficulty)
        assertEquals(session.currentScore, history.current.score)
        assertEquals(3, history.next.number)
        assertEquals(session.snapshot(), repo.open(boardKey = first.snapshot.puzzle.key).snapshot)
    }

    @Test fun `replay and replay restart never overwrite a result or invalidate another live board`() = runBlocking {
        val original = repo.open()
        complete(original)
        val live = repo.open()
        val records = repo.documents("guest")
        val stats = repo.statistics("guest")
        val replay = repo.open(boardKey = original.snapshot.puzzle.key)
        assertTrue(replay.replay)
        assertEquals(original.snapshot.puzzle.clues, replay.snapshot.grid)
        assertEquals(0, replay.snapshot.score)
        val won = complete(replay)
        assertFalse(repo.save(replay, won.snapshot(), 50000))
        val restarted = repo.open(restart = replay)
        assertTrue(restarted.replay)
        assertEquals(original.snapshot, restarted.snapshot)
        assertEquals(records, repo.documents("guest"))
        assertEquals(stats, repo.statistics("guest"))
        assertTrue(repo.save(live, live.snapshot, 1000))
        assertEquals(GameStatus.COMPLETED, repo.boardHistory.first().boards.first().status)
        assertEquals(10, repo.boardHistory.first().chapterPercent)
    }

    @Test fun `numbering metadata round trips through existing cloud document and merges idempotently`() = runBlocking {
        val first = repo.open()
        complete(first)
        repo.open()
        val history = repo.boardHistory.first()
        val otherStore = PreferenceDataStoreFactory.create(scope = scope) {
            File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "${UUID.randomUUID()}.preferences_pb")
        }
        val other = MiniRepository(otherStore, partitions)
        val cloud = repo.documents("guest").values.map { MiniDocument.fromMap(it.toMap()) }
        repeat(2) { other.merge("guest", cloud) }
        val restored = other.boardHistory.first()
        assertEquals(history.boards, restored.boards)
        assertEquals(repo.statistics("guest"), other.statistics("guest"))
        assertEquals(0, other.merge("guest", cloud))
    }

    @Test fun `order metadata cannot replace a completed result or change its score`() = runBlocking {
        val first = repo.open()
        val unfinished = repo.documents("guest").values.single()
        complete(first)
        val completed = repo.documents("guest").values.single()
        val lateMetadata = completed.copy(payload = JSONObject(completed.payload)
            .put("boardOrder", completed.boardOrder + 10000).toString())
        assertEquals(completed, completed.merge(lateMetadata))
        val withoutMetadata = unfinished.copy(payload = JSONObject(unfinished.payload)
            .apply { remove("boardOrder") }.toString())
        val merged = completed.merge(withoutMetadata)
        assertEquals(completed.game.toString(), merged.game.toString())
        assertEquals(completed.result(), merged.result())
        assertEquals(completed.boardOrder, merged.boardOrder)
    }

    @Test fun `announcement and board selection remain account scoped across restarts`() = runBlocking {
        val guest = repo.boardHistory.first()
        assertTrue(guest.showNew)
        repo.acknowledgeAnnouncement(guest.owner)
        assertFalse(MiniRepository(store, partitions).boardHistory.first().showNew)
        partitions.activate("a")
        assertTrue(repo.boardHistory.first().showNew)
        assertTrue(runCatching {
            repo.open(boardKey = guest.next.key, expectedOwner = guest.owner)
        }.isFailure)
        assertTrue(repo.documents("a").isEmpty())
        val route = android.net.Uri.parse(Routes.mini(guest.next.key, "owner/with?chars"))
        assertEquals(guest.next.key, route.getQueryParameter("miniBoard"))
        assertEquals("owner/with?chars", route.getQueryParameter("miniOwner"))
    }

    @Test fun `legacy totals have no invented replay entries and existing results gain metadata only`() = runBlocking {
        val first = repo.open()
        complete(first)
        val before = repo.documents("guest").values.single()
        val oldPayload = JSONObject(before.payload).apply { remove("boardOrder") }
        store.edit { prefs ->
            val root = JSONObject(prefs[stringPreferencesKey("guest")]!!)
            val all = root.getJSONObject("records")
            all.getJSONObject(before.key).put("payload", oldPayload.toString())
            all.put("legacy:test", JSONObject().put("updatedAt", 0).put("payload",
                JSONObject().put("completed", 12).put("points", 6000).toString()))
            prefs[stringPreferencesKey("guest")] = root.toString()
        }
        val history = repo.boardHistory.first()
        assertEquals(13, history.completed)
        assertEquals(12, history.legacyCompleted)
        assertEquals(listOf(13), history.boards.map { it.number })
        assertEquals(14, history.next.number)
        val after = repo.documents("guest").getValue(before.key)
        assertEquals(before.updatedAt, after.updatedAt)
        assertEquals(before.game.toString(), after.game.toString())
        assertEquals(before.difficulty, after.difficulty)
        assertTrue(after.data.has("boardOrder"))
    }
}
