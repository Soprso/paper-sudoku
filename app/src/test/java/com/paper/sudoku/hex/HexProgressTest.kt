package com.paper.sudoku.hex

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.cloud.StaleSyncException
import com.paper.sudoku.data.cloud.syncMini
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.*
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.*
import com.paper.sudoku.domain.board.BoardSession
import com.paper.sudoku.domain.hex.HexHints
import com.paper.sudoku.domain.model.BoardGeometry.HEX
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.game.LineCompletionEvent
import java.io.File
import java.util.UUID
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HexProgressTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private fun store() = PreferenceDataStoreFactory.create(scope = scope) {
        File(context.cacheDir, "${UUID.randomUUID()}.preferences_pb")
    }
    private val partitions = PartitionState.readyGuest()
    private val local = store()
    private val repo = HexRepository(local, partitions)
    private val mini = MiniRepository(store(), partitions)
    private val settings = SettingsRepository(store(), partitionState = partitions)
    private val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
    private val stats = StatisticsRepository(db, partitionState = partitions, miniRepository = mini, hexRepository = repo)

    @After fun close() {
        scope.cancel()
        db.close()
    }

    private fun solve(attempt: BoardAttempt): BoardSession {
        val session = BoardSession(attempt.snapshot)
        for (i in attempt.snapshot.grid.indices) if (attempt.snapshot.grid[i] == 0) {
            session.selectCell(i)
            session.enterValue(attempt.snapshot.puzzle.solution[i])
        }
        assertEquals(GameStatus.COMPLETED, session.currentStatus)
        return session
    }

    @Test fun atomicNumberedDeliverySurvivesReopenAndStaleRemoteAfterUndo() = runBlocking {
        for (boards in listOf(mini, repo)) {
            val attempt = boards.open()
            val game = BoardSession(attempt.snapshot)
            val key = attempt.snapshot.puzzle.key
            val before = boards.documents(attempt.owner).getValue(key)
            val op = PencilOperation.plan("alice", attempt.persistentId, boards.geometry, game.snapshot())!!
                .copy(phase = "CONFIRMED")
            assertTrue(game.fastPencil().changed)
            val wrong = op.copy(board = "other")
            assertTrue(runCatching { boards.save(attempt, game.snapshot(), 1, wrong) }.isFailure)
            assertFalse(boards.applied(op))
            assertEquals(before, boards.documents(attempt.owner).getValue(key))
            assertTrue(boards.save(attempt, game.snapshot(), 2, op))
            assertTrue(boards.applied(op))
            val filled = boards.documents(attempt.owner).getValue(key)
            boards.merge(attempt.owner, listOf(before.copy(updatedAt = filled.updatedAt + 10000)))
            assertEquals(filled, boards.documents(attempt.owner).getValue(key))
            val reopened = boards.open(boardKey = key)
            assertEquals(attempt.persistentId, reopened.persistentId)
            assertEquals(game.snapshot().notes, reopened.snapshot.notes)
            assertTrue(game.undo().changed)
            assertTrue(boards.save(reopened, game.snapshot(), 3))
            val undone = boards.documents(attempt.owner).getValue(key)
            assertTrue(undone.noteGeneration > filled.noteGeneration)
            boards.merge(attempt.owner, listOf(filled.copy(updatedAt = undone.updatedAt + 10000)))
            assertTrue(boards.open(boardKey = key).snapshot.notes.isEmpty())
            assertTrue(boards.applied(op))
        }
    }

    @Test fun replayCannotRecordDeliveryEvenAfterRepositoryRecreation() = runBlocking {
        val attempt = repo.open()
        val key = attempt.snapshot.puzzle.key
        assertTrue(repo.save(attempt, solve(attempt).snapshot(), 10))
        repeat(2) {
            val restarted = HexRepository(local, partitions)
            val replay = restarted.open(boardKey = key)
            val op = PencilOperation.plan("alice", replay.persistentId, HEX, replay.snapshot)!!
            assertTrue(replay.replay)
            assertFalse(restarted.save(replay, replay.snapshot, 1, op))
            assertFalse(restarted.applied(op))
        }
    }

    @Test fun allModesContributeOnceAfterReplayAndGuestImport() = runBlocking {
        val classic = com.paper.sudoku.data.entity.CompletedGameEntity(
            sessionKey = "level:EASY:1", puzzleId = 1, difficulty = "EASY", level = 1,
            dailyDate = null, isDaily = false, durationMillis = 10000, mistakes = 0,
            hintsUsed = 0, completedAt = 100000, wasPerfect = true, score = 1920, finalScore = 1920
        )
        repeat(2) { db.completedGameDao().insertIfAbsent(classic) }
        var expected = classic.score
        for (boards in listOf(mini, repo)) {
            val attempt = boards.open()
            val solved = solve(attempt)
            assertTrue(boards.save(attempt, solved.snapshot(), 60000))
            expected += solved.currentScore
            val replay = boards.open(boardKey = attempt.snapshot.puzzle.key)
            assertTrue(replay.replay)
            assertFalse(boards.save(replay, solve(replay).snapshot(), 90000))
        }
        assertEquals(expected, stats.overview().totalScore)
        val manager = PartitionManager(db, settings, partitions, miniRepository = mini, hexRepository = repo)
        manager.activate("alice")
        assertEquals(0, stats.overview().totalScore)
        repeat(2) { manager.importGuestInto("alice") }
        assertEquals(expected, stats.overview().totalScore)
        assertEquals(expected, stats.profileStatistics().combinedLifetimeScore)
        manager.activate("bob")
        assertEquals(0, stats.overview().totalScore)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test fun gameRouteRestoresLetterInputHintAndCompletion() = runBlocking {
        val attempt = repo.open()
        val puzzle = attempt.snapshot.puzzle
        val holes = HEX.indices.filter { puzzle.clues[it] == 0 }
        val last = holes.last { puzzle.solution[it] > 9 && it > 80 }
        val session = BoardSession(attempt.snapshot)
        for (i in holes - last) {
            session.selectCell(i)
            session.enterValue(puzzle.solution[i])
        }
        assertTrue(repo.save(attempt, session.snapshot(), 50000))
        val app = ApplicationProvider.getApplicationContext<SudokuApplication>()
        val route = SavedStateHandle(mapOf("mode" to "HEX", "hexBoard" to puzzle.key, "hexOwner" to attempt.owner))
        Dispatchers.setMain(Dispatchers.Unconfined)
        val vm = GameViewModel(app.puzzleRepository, app.gameRepository, stats,
            AchievementsRepository(db, stats, settings, partitions), settings, route, scope, hexRepository = repo)
        try {
            withTimeout(15000) {
                val state = vm.state.first { !it.isLoading }
                assertEquals(HEX, state.geometry)
                assertEquals(256, state.cells.size)
                vm.onCellSelected(last)
                vm.onHint()
                repeat(2) { vm.advanceHint() }
                assertEquals(last, vm.state.value.hintHighlight?.targetIndex)
                vm.dismissHint()
                val wave = async(start = CoroutineStart.UNDISPATCHED) { vm.lineCompletionEvents.first() }
                vm.onNumberPressed(puzzle.solution[last])
                assertEquals(HEX, wave.await().geometry)
                assertEquals(HEX, vm.state.value.completion?.geometry)
                assertEquals(session.currentScore + 360, vm.state.value.completion?.finalScore)
                assertEquals(1, repo.boardHistory.first { it.completed == 1 }.completed)
            }
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun notesHistoryLeaseAndReplay() = runBlocking {
        val preview = repo.boardHistory.first()
        assertEquals(1, preview.next.number)
        assertFalse(repo.hasGuestProgress())
        val attempt = repo.open(boardKey = preview.next.key, expectedOwner = preview.owner)
        val puzzle = attempt.snapshot.puzzle
        assertEquals(HexHints.evaluate(puzzle), preview.next.difficulty)
        val session = BoardSession(attempt.snapshot)
        val holes = HEX.indices.filter { puzzle.clues[it] == 0 && puzzle.solution[it] > 9 }
        session.selectCell(holes.first())
        assertTrue(session.togglePencilNote(puzzle.solution[holes.first()]).changed)
        session.selectCell(holes.last())
        session.enterValue(puzzle.solution[holes.last()])
        assertTrue(repo.save(attempt, session.snapshot(), 5000))
        val resumed = HexRepository(local, partitions).open()
        assertEquals(session.snapshot(), resumed.snapshot)
        assertFalse(repo.save(attempt, session.snapshot(), 6000))
        val done = solve(resumed)
        assertTrue(repo.save(resumed, done.snapshot(), 90000))
        assertFalse(repo.save(resumed, done.snapshot(), 100000))
        val history = repo.boardHistory.first()
        assertEquals(2, history.next.number)
        assertEquals(100, history.boards.single().progress)
        assertEquals(done.currentScore, history.boards.single().score)
        val before = repo.documents(attempt.owner)
        val replay = repo.open(boardKey = puzzle.key)
        assertTrue(replay.replay)
        assertFalse(repo.save(replay, solve(replay).snapshot(), 1000))
        assertEquals(before, repo.documents(attempt.owner))
        assertEquals(90000L, stats.profileStatistics().hex.best)
        assertEquals(HEX.boxes[15].toSet(), LineCompletionEvent("hex", subgrid = 15, geometry = HEX).subgridCells().toSet())
    }

    @Test fun claimAchievementsRestoreAndAccountIsolation() = runBlocking {
        val manager = PartitionManager(db, settings, partitions, miniRepository = mini, hexRepository = repo)
        val achievements = AchievementsRepository(db, stats, settings, partitions)
        achievements.initialize()
        val attempt = repo.open()
        val solved = solve(attempt)
        assertTrue(repo.save(attempt, solved.snapshot(), 90000))
        val evaluation = achievements.evaluate()
        assertEquals(solved.currentScore, evaluation.rank.score)
        assertTrue(evaluation.pendingNotifications.any { it.definition.id == "hex_solves_1" })
        assertFalse(evaluation.pendingNotifications.any { it.definition.id.startsWith("mini_") })
        manager.activate("one")
        assertEquals(0, stats.overview().totalScore)
        assertTrue(manager.shouldOfferGuestImport("one"))
        assertEquals(GuestImportResult.IMPORTED, manager.importGuestInto("one"))
        assertEquals(GuestImportResult.NOTHING_NEW, manager.importGuestInto("one"))
        assertTrue("hex_solves_1" in settings.achievementUnlockTimestampsFor("one"))
        val profile = stats.profileStatistics()
        assertEquals(0, profile.mini.played)
        assertEquals(1, profile.hex.completedByDifficulty[attempt.difficulty])
        assertEquals(solved.currentScore, profile.hex.pointsByDifficulty[attempt.difficulty])
        assertEquals(solved.currentScore, profile.combinedLifetimeScore)
        val remote = mutableMapOf<String, BoardDocument>()
        repeat(2) {
            syncMini("one", repo, remote.values, { true }) { doc ->
                assertThrows(IllegalArgumentException::class.java) { BoardDocument.fromMap(doc.toMap()) }
                BoardDocument.fromMap(doc.toMap(), HEX).also { remote[it.key] = it }
            }
        }
        assertEquals(1, remote.size)
        val other = HexRepository(store(), partitions)
        repeat(2) {
            syncMini("one", other, remote.values, { true }) { error("Duplicate upload") }
        }
        assertEquals(profile.hex, other.statistics("one"))
        manager.activate("two")
        assertEquals(GuestImportResult.CLAIMED_BY_OTHER, manager.importGuestInto("two"))
        assertEquals(0, stats.overview().totalScore)
        assertTrue(runCatching { repo.open(expectedOwner = "one") }.isFailure)
        val failure = runCatching { syncMini("one", other, remote.values, { true }) { it } }.exceptionOrNull()
        assertTrue(failure is StaleSyncException)
        assertTrue(other.documents("two").isEmpty())
    }
}
