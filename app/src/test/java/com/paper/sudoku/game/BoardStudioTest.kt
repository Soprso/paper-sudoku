package com.paper.sudoku.game

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.game.studio.BoardSkinRegistry
import com.paper.sudoku.presentation.theme.DarkPaperColors
import com.paper.sudoku.presentation.theme.LightPaperColors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BoardStudioTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun `all variants resolve and custom inks contrast with cells`() {
        val skins = BoardSkinRegistry.skins
        assertEquals(8, skins.size)
        assertEquals(BoardSkinId.entries.toSet(), skins.map { it.id }.toSet())
        assertSame(LightPaperColors, BoardSkinRegistry[BoardSkinId.CLASSIC].light.colors)
        assertSame(DarkPaperColors, BoardSkinRegistry[BoardSkinId.CLASSIC].dark.colors)
        for (skin in skins) {
            assertEquals(skin.id, BoardSkinId.fromStorage(skin.id.storageKey))
            for (dark in listOf(false, true)) {
                val c = skin.resolve(dark).colors
                assertEquals(dark, c.isDark)
                assertNotEquals(c.selectedCell, c.relatedCell)
                assertNotEquals(c.fixedClue, c.userNumber)
                if (skin.id == BoardSkinId.CLASSIC) continue
                fun checkContrast(ink: Color, fill: Color, target: Float = 4.5f) {
                    val a = ink.luminance() + .05f
                    val b = fill.luminance() + .05f
                    val ratio = maxOf(a, b) / minOf(a, b)
                    assertTrue("${skin.name} dark=$dark $ink on $fill: $ratio", ratio >= target)
                }
                for (fill in listOf(c.gridBackground, c.selectedCell, c.relatedCell, c.matchingNumberCell, c.matchingCell)) {
                    for (ink in listOf(c.fixedClue, c.userNumber, c.pencil, c.hint)) checkContrast(ink, fill)
                    checkContrast(c.lineThick, fill, 3f)
                }
                checkContrast(c.error, c.errorWash)
                checkContrast(c.hint, c.hintWash)
                checkContrast(c.correct, c.paper)
                checkContrast(c.ink, skin.resolve(dark).key)
            }
        }
    }

    @Test fun `device preference survives reopening and tolerates unknown IDs`() = runBlocking {
        val file = temp.root.resolve("studio.preferences_pb")
        suspend fun open(block: suspend (SettingsRepository) -> Unit) {
            val job = SupervisorJob()
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
            try {
                block(SettingsRepository(store))
            } finally {
                job.cancelAndJoin()
            }
        }
        open {
            assertEquals(BoardSkinId.CLASSIC, it.boardSkin.first())
            val settings = it.settings.first()
            it.setBoardSkin(BoardSkinId.FROST)
            assertEquals(settings, it.settings.first())
        }
        open { assertEquals(BoardSkinId.FROST, it.boardSkin.first()) }
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
            store.edit { it[stringPreferencesKey("device_board_skin")] = "future_style" }
            assertEquals(BoardSkinId.CLASSIC, SettingsRepository(store).boardSkin.first())
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test fun `changing skins preserves active moves notes timer undo and pause`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<SudokuApplication>()
        val repo = MiniRepository(app, PartitionState("studio", initiallyReady = true))
        val puzzle = repo.open().snapshot.puzzle
        val spaces = puzzle.clues.indices.filter { puzzle.clues[it] == 0 }
        Dispatchers.setMain(Dispatchers.Unconfined)
        val vm = GameViewModel(app.puzzleRepository, app.gameRepository, app.statisticsRepository,
            app.achievementsRepository, app.settingsRepository, SavedStateHandle(), app.applicationScope,
            miniRepository = repo)
        try {
            withTimeout(10000) {
                vm.state.first { it.cells.isNotEmpty() && !it.isLoading }
                vm.onCellSelected(spaces[0])
                vm.onNumberPressed(puzzle.solution[spaces[0]])
                vm.onCellSelected(spaces[1])
                vm.togglePencilMode()
                val beforeNote = vm.state.value.cells
                vm.onNumberPressed(puzzle.solution[spaces[1]])
                val playing = vm.state.value
                assertNotEquals(beforeNote, playing.cells)
                assertTrue(playing.canUndo)
                vm.openBoardStudio()
                val elapsed = vm.elapsedMillis.value
                for (id in listOf(BoardSkinId.OCEAN, BoardSkinId.GOLD)) {
                    vm.selectBoardSkin(id)
                    vm.boardSkin.first { it == id }
                    assertEquals(playing, vm.state.value)
                    assertEquals(elapsed, vm.elapsedMillis.value)
                }
                vm.closeBoardStudio()
                assertEquals(playing, vm.state.value)
                vm.onUndo()
                assertEquals(beforeNote, vm.state.value.cells)
                vm.pauseGame()
                vm.openBoardStudio()
                vm.closeBoardStudio()
                assertTrue(vm.state.value.paused)
            }
        } finally {
            vm.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }
}
