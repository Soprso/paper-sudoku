package com.paper.sudoku.mini

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.domain.mini.MiniSession
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.GameStatus
import com.paper.sudoku.presentation.game.FeedbackEvent
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.game.LineCompletionEvent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MiniGameplayTest {
    @Test fun `selected completed Mini route replays without altering points or original result`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SudokuApplication>()
        val repo = MiniRepository(app, PartitionState("replay-view-model", initiallyReady = true))
        val original = repo.open()
        val game = MiniSession(original.snapshot)
        for (i in original.snapshot.grid.indices) if (original.snapshot.grid[i] == 0) {
            game.selectCell(i)
            game.enterValue(original.snapshot.puzzle.solution[i])
        }
        repo.save(original, game.snapshot(), 42000)
        val before = repo.documents(original.owner)
        val stats = repo.statistics(original.owner)
        Dispatchers.setMain(Dispatchers.Unconfined)
        var forcedSync = false
        val routeState = SavedStateHandle(mapOf(
            "miniBoard" to original.snapshot.puzzle.key, "miniOwner" to original.owner))
        val vm = GameViewModel(app.puzzleRepository, app.gameRepository, app.statisticsRepository,
            app.achievementsRepository, app.settingsRepository, routeState,
            app.applicationScope, onCloudSyncRequested = { if (it) forcedSync = true }, miniRepository = repo)
        try {
            withTimeout(10000) {
                val start = vm.state.first { !it.isLoading && it.cells.isNotEmpty() }
                assertEquals(original.difficulty, start.difficulty)
                assertEquals(0, start.currentScore)
                val message = async(start = CoroutineStart.UNDISPATCHED) { vm.pencilMessages.first() }
                vm.onFastPencil(login = { fail("Replay must not start checkout or login") })
                assertTrue(message.await().contains("unsaved replays"))
                assertTrue(vm.state.value.cells.all { it.notes.isEmpty() })
                for (i in original.snapshot.grid.indices) if (original.snapshot.grid[i] == 0) {
                    vm.onCellSelected(i)
                    vm.onNumberPressed(original.snapshot.puzzle.solution[i])
                }
                assertEquals(GameStatus.COMPLETED, vm.state.value.status)
                assertEquals(before, repo.documents(original.owner))
                assertEquals(stats, repo.statistics(original.owner))
                assertFalse(forcedSync)
                assertNull(vm.state.value.achievementUnlock)
                vm.load()
                vm.state.first { !it.isLoading && it.boardLoadId > start.boardLoadId }
                assertNotEquals(original.snapshot.puzzle.key, routeState.get<String>("miniActiveBoard"))
                assertEquals(original.owner, routeState.get<String>("miniActiveOwner"))
                assertEquals(stats.points, repo.statistics(original.owner).points)
            }
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun `restored last move drives the shared feedback wave and completion flow`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SudokuApplication>()
        val repo = MiniRepository(app, PartitionState("view-model", initiallyReady = true))
        val attempt = repo.open()
        val game = MiniSession(attempt.snapshot)
        val puzzle = attempt.snapshot.puzzle
        val spaces = puzzle.clues.indices.filter { puzzle.clues[it] == 0 }
        for (i in spaces.dropLast(1)) {
            game.selectCell(i)
            game.enterValue(puzzle.solution[i])
        }
        repo.save(attempt, game.snapshot(), 42000L)
        val completionSync = CompletableDeferred<Unit>()
        Dispatchers.setMain(Dispatchers.Unconfined)
        val vm = GameViewModel(app.puzzleRepository, app.gameRepository, app.statisticsRepository,
            app.achievementsRepository, app.settingsRepository, SavedStateHandle(), app.applicationScope,
            onCloudSyncRequested = { force -> if (force) completionSync.complete(Unit) }, miniRepository = repo)
        try {
            withTimeout(10000) {
                val start = vm.state.first { it.cells.isNotEmpty() }
                assertEquals(BoardGeometry.MINI, start.geometry)
                assertEquals(attempt.difficulty, start.difficulty)
                assertEquals(36, start.cells.size)
                assertTrue(start.restoredBoard)
                assertTrue(vm.sightAvailable(start))
                assertFalse(vm.sightAvailable(start.copy(isDaily = true)))
                assertFalse(vm.sightAvailable(start.copy(shopTitle = "Vault")))
                assertEquals(0, vm.sightBalance("no-wallet"))
                assertNull(vm.prepareSight("no-wallet"))
                assertEquals(game.currentScore, start.currentScore)
                assertTrue(vm.elapsedMillis.value >= 42000L)
                val last = spaces.last()
                vm.onCellSelected(last)
                vm.onHint()
                assertEquals(1, vm.state.value.hintDialog?.level)
                vm.advanceHint()
                vm.advanceHint()
                assertEquals(last, vm.state.value.hintHighlight?.targetIndex)
                assertEquals(start.difficulty, vm.state.value.difficulty)
                vm.dismissHint()
                val sound = async(start = CoroutineStart.UNDISPATCHED) {
                    vm.feedback.first { it == FeedbackEvent.CORRECT_ENTRY }
                }
                val wave = async(start = CoroutineStart.UNDISPATCHED) { vm.lineCompletionEvents.first() }
                vm.onNumberPressed(puzzle.solution[last])
                assertEquals(FeedbackEvent.CORRECT_ENTRY, sound.await())
                val event = wave.await()
                assertTrue(event.celebrateBoard)
                assertEquals(BoardGeometry.MINI, event.geometry)
                assertEquals(1, event.scoreEvents.count { it.type == ScoreEventType.PUZZLE_COMPLETION })
                assertTrue(vm.state.value.isFinishing)
                assertFalse(vm.state.value.showCompletionOverlay)
                vm.finishMiniAnimation(event.puzzleKey)
                assertTrue(vm.state.value.showCompletionOverlay)
                assertEquals(GameStatus.COMPLETED, vm.state.value.status)
                assertEquals(game.currentScore + 360, vm.state.value.completion?.finalScore)
                assertEquals(attempt.difficulty, vm.state.value.completion?.difficulty)
                completionSync.await()
                repo.resumable.first { !it }
                vm.load()
                val next = vm.state.first { !it.isLoading && it.boardLoadId > start.boardLoadId }
                assertEquals(GameStatus.IN_PROGRESS, next.status)
                assertEquals(0, next.currentScore)
            }
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    @Test fun `classic defaults preserve full size rows columns and spiral`() {
        val event = LineCompletionEvent("classic", row = 8, column = 8, subgrid = 8)
        assertEquals((72..80).toList(), event.rowCells())
        assertEquals((8..80 step 9).toList(), event.columnCells())
        assertEquals(listOf(70,69,60,61,62,71,80,79,78), event.subgridCells())
        assertFalse(event.celebrateBoard)
    }
}
