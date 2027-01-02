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
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.cloud.CosmeticEntitlementClient
import com.paper.sudoku.data.championship.ContestIdentity
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.BoardShape
import com.paper.sudoku.domain.model.BoardStudioPreferences
import com.paper.sudoku.domain.model.BoardWallpaper
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.game.RewardedHintAdManager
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

    @Test fun regionalContrastAndGeometry() {
        val studio = BoardSkinRegistry.skins.filter { it.light.regions != null }
        assertEquals(5, studio.size)
        var worst = Float.MAX_VALUE
        for (skin in studio) for (dark in listOf(false, true)) {
            val palette = requireNotNull(skin.resolve(dark).regions)
            for (g in BoardGeometry.entries) {
                for (box in g.boxes) {
                    val first = box.first()
                    assertTrue(box.all { palette[g, it] === palette[g, first] })
                    if (g.col(first) > 0) assertNotSame(palette[g, first], palette[g, first - 1])
                    if (g.row(first) > 0) assertNotSame(palette[g, first], palette[g, first - g.size])
                }
                assertEquals(palette.tones.toSet(), g.indices.map { palette[g, it] }.toSet())
            }
            for (c in palette.tones) {
                assertNotEquals(c.fixedClue, c.userNumber)
                for (bg in listOf(c.gridBackground, c.selectedCell, c.relatedCell, c.matchingCell,
                    c.matchingNumberCell, c.errorWash, c.hintWash, c.completionHighlight)) {
                    fun ratio(fg: Color): Float {
                        val x = fg.luminance() + .05f
                        val y = bg.luminance() + .05f
                        return maxOf(x,y) / minOf(x,y)
                    }
                    for (ink in listOf(c.fixedClue, c.userNumber, c.pencil, c.hint, c.error, c.accent, c.sageAccent)) {
                        worst = minOf(worst, ratio(ink))
                        assertTrue("${skin.name} $ink on $bg: ${ratio(ink)}", ratio(ink) >= 4.5f)
                    }
                    assertTrue(ratio(c.lineThin) >= 3f && ratio(c.lineThick) >= 3f)
                }
            }
        }
        println("Minimum regional text contrast: $worst")
    }

    @Test fun `all variants resolve and custom inks contrast with cells`() {
        val skins = BoardSkinRegistry.skins
        assertEquals(13, skins.size)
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
            assertEquals(BoardStudioPreferences(), it.boardStudio.first())
            assertEquals(BoardShape.SQUARE, it.boardStudio.first().shape)
            assertEquals(BoardWallpaper.ORIGINAL, it.boardStudio.first().wallpaper)
            assertEquals(setOf(BoardSkinId.SAKURA, BoardSkinId.AMETHYST, BoardSkinId.NEON),
                BoardSkinId.entries.filter { id -> id.requiresReward }.toSet())
            val settings = it.settings.first()
            it.setBoardShape(BoardShape.ROUNDED)
            it.setBoardWallpaper(BoardWallpaper.AURORA)
            assertEquals(BoardWallpaper.ORIGINAL, it.boardStudio.first().wallpaper)
            it.unlockAndSelectWallpaper(BoardWallpaper.AURORA)
            it.setBoardSkin(BoardSkinId.SAKURA)
            assertEquals(BoardSkinId.CLASSIC, it.boardStudio.first().skin)
            it.unlockAndSelectSkin(BoardSkinId.NEON)
            it.setBoardSkin(BoardSkinId.FROST)
            assertEquals(settings, it.settings.first())
        }
        open {
            assertEquals(BoardStudioPreferences(BoardSkinId.FROST, BoardShape.ROUNDED,
                setOf(BoardSkinId.NEON), BoardWallpaper.AURORA, setOf(BoardWallpaper.AURORA)),
                it.boardStudio.first())
            for (wallpaper in BoardWallpaper.entries) {
                if (wallpaper != BoardWallpaper.ORIGINAL && wallpaper != BoardWallpaper.AURORA) {
                    assertTrue(it.boardStudio.first().locked(wallpaper))
                    it.unlockAndSelectWallpaper(wallpaper)
                }
                it.setBoardWallpaper(wallpaper)
                assertEquals(wallpaper, it.boardStudio.first().wallpaper)
            }
            it.setBoardWallpaper(BoardWallpaper.ORIGINAL)
            assertEquals(BoardWallpaper.ORIGINAL, it.boardStudio.first().wallpaper)
            it.setBoardWallpaper(BoardWallpaper.AURORA)
            assertEquals(BoardWallpaper.AURORA, it.boardStudio.first().wallpaper)
            it.setBoardSkin(BoardSkinId.NEON)
            it.setBoardShape(BoardShape.SQUARE)
            assertEquals(BoardSkinId.NEON, it.boardStudio.first().skin)
        }
        for (skin in BoardSkinRegistry.skins.filter { it.light.regions != null }) {
            assertFalse(skin.id.requiresReward)
            open { it.setBoardSkin(skin.id) }
            open {
                assertEquals(skin.id, it.boardStudio.first().skin)
                assertEquals(setOf(BoardSkinId.NEON), it.boardStudio.first().unlocked)
            }
        }
        val job = SupervisorJob()
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
            store.edit {
                val prefix = PartitionIds.dataPrefix(PartitionIds.GUEST)
                it[stringPreferencesKey(prefix + "board_skin")] = "future_style"
                it[stringPreferencesKey(prefix + "board_shape")] = "future_shape"
                it[stringPreferencesKey(prefix + "board_wallpaper")] = "future_wallpaper"
            }
            val prefs = SettingsRepository(store).boardStudio.first()
            assertEquals(BoardSkinId.CLASSIC, prefs.skin)
            assertEquals(BoardShape.SQUARE, prefs.shape)
            assertEquals(BoardWallpaper.ORIGINAL, prefs.wallpaper)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test fun `unowned development unlocks and guest progress cannot authorize account cosmetics`() = runBlocking {
        val job = SupervisorJob()
        val file = temp.root.resolve("legacy.preferences_pb")
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
            store.edit {
                it[stringPreferencesKey("device_board_skin")] = "sakura_blossom"
                it[stringPreferencesKey("device_board_wallpaper")] = BoardWallpaper.SAKURA.storageKey
            }
            val partition = PartitionState.readyGuest()
            val settings = SettingsRepository(store, partitionState = partition)
            assertEquals(BoardSkinId.CLASSIC, settings.boardStudio.first().skin)
            assertEquals(BoardWallpaper.ORIGINAL, settings.boardStudio.first().wallpaper)
            settings.unlockAndSelectSkin(BoardSkinId.SAKURA)
            settings.copyPartition(PartitionIds.GUEST, "alice")
            partition.activate("alice")
            settings.setBoardSkin(BoardSkinId.SAKURA)
            assertTrue(settings.boardStudio.first().locked(BoardSkinId.SAKURA))
            partition.activate(null)
            assertEquals(BoardSkinId.SAKURA, settings.boardStudio.first().skin)
        } finally {
            job.cancelAndJoin()
        }
    }

    @Test fun `pending rewards survive restart and only verified owner data can resolve them`() = runBlocking {
        val job = SupervisorJob()
        val file = temp.root.resolve("verified.preferences_pb")
        val owner = PartitionState("alice", initiallyReady = true)
        val identity = object : ContestIdentity {
            override val uid get() = owner.current
            override suspend fun token(owner: String, refresh: Boolean): String = error("no live requests")
        }
        try {
            val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { file }
            fun settings() = SettingsRepository(store, partitionState = owner)
            val nonce = "n".repeat(43)
            val id = BoardWallpaper.AURORA.storageKey
            settings().recordCosmeticSession("alice", id, nonce, System.currentTimeMillis() + 10000)
            settings().recordCosmeticSession("alice", id, nonce, 0)
            var doc: Map<String, Any>? = null
            val client = CosmeticEntitlementClient(settings(), this, identity, "", "") { doc }
            assertTrue(client.refresh("alice"))
            assertTrue(settings().boardStudio.first().locked(BoardWallpaper.AURORA))
            owner.activate("bob")
            assertFalse(client.refresh("alice"))
            assertTrue(settings().boardStudio.first().verifying.isEmpty())
            owner.activate("alice")
            assertEquals(setOf(id), settings().boardStudio.first().verifying)
            doc = mapOf("schemaVersion" to 1L, "skins" to listOf("cyber_neon"), "wallpapers" to listOf(id))
            assertFalse(client.refresh("alice"))
            val saved = settings().boardStudio.first()
            assertEquals(BoardWallpaper.AURORA, saved.wallpaper)
            assertTrue(saved.verifying.isEmpty())
            assertFalse(saved.locked(BoardSkinId.NEON))
            val offline = CosmeticEntitlementClient(settings(), this, identity, "", "") { throw java.io.IOException() }
            assertTrue(runCatching { offline.refresh("alice") }.isFailure)
            assertEquals(saved, settings().boardStudio.first())
            owner.activate("bob")
            assertTrue(settings().boardStudio.first().locked(BoardWallpaper.AURORA))
            settings().setBoardShape(BoardShape.ROUNDED)
            owner.activate("alice")
            assertEquals(saved, settings().boardStudio.first())
            settings().recordCosmeticSession("alice", "bamboo_mist", nonce, 1000)
            owner.retire("alice")
            settings().eraseAccount("alice")
            settings().replaceCloudCosmeticEntitlements("alice", setOf(BoardSkinId.NEON), emptySet())
            settings().recordCosmeticSession("alice", id, nonce, 1)
            assertFalse(store.data.first().asMap().keys.any { it.name.startsWith(PartitionIds.dataPrefix("alice")) })
            owner.activate("bob")
            assertEquals(BoardShape.ROUNDED, settings().boardStudio.first().shape)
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
                for (id in BoardSkinId.entries.filter { !it.requiresReward }) {
                    vm.selectBoardSkin(id)
                    vm.boardStudio.first { it.skin == id }
                    assertEquals(playing, vm.state.value)
                    assertEquals(elapsed, vm.elapsedMillis.value)
                }
                vm.selectBoardWallpaper(BoardWallpaper.SAKURA)
                assertEquals(BoardWallpaper.ORIGINAL, vm.boardStudio.value.wallpaper)
                assertNull(vm.beginWallpaperAd(BoardWallpaper.ORIGINAL))
                val skipped = checkNotNull(vm.beginWallpaperAd(BoardWallpaper.MARBLE))
                skipped.onShown()
                vm.onAppBackgrounded()
                assertNull(vm.beginSkinAd(BoardSkinId.SAKURA))
                assertNull(vm.beginWallpaperAd(BoardWallpaper.SAKURA))
                skipped.onDismissed()
                skipped.onReward()
                val failed = checkNotNull(vm.beginWallpaperAd(BoardWallpaper.AURORA))
                failed.onFailed()
                failed.onReward()
                assertNotNull(vm.boardStudioNotice.value)
                val reward = checkNotNull(vm.beginWallpaperAd(BoardWallpaper.SAKURA))
                assertEquals(RewardedHintAdManager.Purpose.Wallpaper(BoardWallpaper.SAKURA), reward.purpose)
                reward.onShown()
                reward.onReward()
                reward.onReward()
                reward.onDismissed()
                vm.wallpaperUnlocked.first { it == BoardWallpaper.SAKURA }
                val applied = vm.boardStudio.value
                assertEquals(BoardWallpaper.SAKURA, applied.wallpaper)
                assertEquals(setOf(BoardWallpaper.SAKURA), applied.unlockedWallpapers)
                assertTrue(applied.locked(BoardSkinId.SAKURA))
                assertNull(vm.beginWallpaperAd(BoardWallpaper.SAKURA))
                assertEquals(playing, vm.state.value)
                vm.selectBoardShape(BoardShape.ROUNDED)
                val previous = vm.boardStudio.first { it.shape == BoardShape.ROUNDED }
                assertEquals(BoardWallpaper.SAKURA, previous.wallpaper)
                assertNull(vm.beginSkinAd(BoardSkinId.GOLD))
                val cancelled = checkNotNull(vm.beginSkinAd(BoardSkinId.NEON))
                cancelled.onShown()
                vm.onAppBackgrounded()
                assertNull(vm.beginSkinAd(BoardSkinId.SAKURA))
                cancelled.onDismissed()
                val unavailable = checkNotNull(vm.beginSkinAd(BoardSkinId.AMETHYST))
                unavailable.onFailed()
                unavailable.onReward()
                assertEquals(previous, vm.boardStudio.value)
                val earned = checkNotNull(vm.beginSkinAd(BoardSkinId.SAKURA))
                assertEquals(RewardedHintAdManager.Purpose.Skin(BoardSkinId.SAKURA), earned.purpose)
                earned.onShown()
                earned.onReward()
                earned.onReward()
                earned.onDismissed()
                val result = vm.boardStudio.first { it.skin == BoardSkinId.SAKURA }
                assertEquals(setOf(BoardSkinId.SAKURA), result.unlocked)
                assertEquals(BoardShape.ROUNDED, result.shape)
                assertEquals(BoardWallpaper.SAKURA, result.wallpaper)
                assertEquals(setOf(BoardWallpaper.SAKURA), result.unlockedWallpapers)
                assertNull(vm.beginSkinAd(BoardSkinId.SAKURA))
                assertEquals(playing.hintAllowance, vm.state.value.hintAllowance)
                assertEquals(elapsed, vm.elapsedMillis.value)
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
