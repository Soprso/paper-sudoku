package com.paper.sudoku.presentation.global

import android.app.Application
import com.paper.sudoku.domain.championship.ChampionshipWeek
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ClientScenarioTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun isolatedPanelExercisesTheClientAndDiscardsOnlyItsOwnFiles() = runBlocking {
        val marker = directory.newFile("untouched")
        clientRecoveryCheck(ChampionshipWeek(LocalDate.parse("2026-12-19")), directory.root)
        assertTrue(directory.root.listFiles()!!.single() == marker)
    }
}
