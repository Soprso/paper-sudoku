package com.paper.sudoku.presentation.theme

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.ThemeMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MidnightPaperTest {
    @Test fun systemIsDefaultAndExplicitChoicesOverrideSystem() {
        assertEquals(ThemeMode.SYSTEM, AppSettings().themeMode)
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromStorage("unknown"))
        assertEquals(ThemeMode.LIGHT, ThemeMode.fromStorage("LIGHT"))
        assertFalse(ThemeMode.LIGHT.usesDarkColors(true))
        assertTrue(ThemeMode.DARK.usesDarkColors(false))
        assertFalse(ThemeMode.SYSTEM.usesDarkColors(false))
        assertTrue(ThemeMode.SYSTEM.usesDarkColors(true))
    }

    @Test fun themeChangesAreEmittedAndSurviveDataStoreRestart() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.cacheDir, "theme-${UUID.randomUUID()}.preferences_pb")
        var scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            var store = PreferenceDataStoreFactory.create(scope = scope) { file }
            var repository = SettingsRepository(store)
            assertEquals(ThemeMode.SYSTEM, repository.settings.first().themeMode)
            for (mode in listOf(ThemeMode.LIGHT, ThemeMode.SYSTEM, ThemeMode.DARK)) {
                repository.setThemeMode(mode)
                assertEquals(mode, repository.settings.first { it.themeMode == mode }.themeMode)
            }
            scope.coroutineContext.job.cancelAndJoin()
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            store = PreferenceDataStoreFactory.create(scope = scope) { file }
            repository = SettingsRepository(store)
            assertEquals(ThemeMode.DARK, repository.settings.first().themeMode)
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
            file.delete()
        }
    }

    @Test fun midnightTextAndBoardNumbersHaveReadableContrast() {
        val colors = DarkPaperColors
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance()
            val y = b.luminance()
            return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
        }
        for (surface in listOf(colors.paper, colors.paperElevated, colors.surfaceRaised)) {
            for (ink in listOf(colors.ink, colors.inkSecondary, colors.inkFaint)) {
                assertTrue("Text contrast $ink on $surface", contrast(ink, surface) >= 4.5f)
            }
        }
        for (surface in listOf(colors.gridBackground, colors.relatedCell, colors.selectedCell,
            colors.matchingNumberCell)) {
            for (ink in listOf(colors.fixedClue, colors.userNumber, colors.pencil)) {
                assertTrue("Board contrast $ink on $surface", contrast(ink, surface) >= 4.5f)
            }
        }
        assertTrue(contrast(colors.accent, colors.onAccent) >= 4.5f)
        assertNotEquals(colors.fixedClue, colors.userNumber)
    }
}
