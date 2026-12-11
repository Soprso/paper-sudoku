package com.paper.sudoku

import android.app.Application
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.preferences.sudokuSettingsDataStore
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PuzzleRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.domain.engine.SudokuGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SudokuApplication : Application() {

    /** Outlives individual screens so a final save is never lost on navigation. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Completions written before scoring was functional have score = 0.
        // Repair them once at startup so every surface reads the same number.
        applicationScope.launch {
            runCatching { gameRepository.backfillLegacyScores() }
        }
    }

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(applicationContext.sudokuSettingsDataStore)
    }

    val puzzleRepository: PuzzleRepository by lazy {
        PuzzleRepository(
            puzzleDao = database.puzzleDao(),
            dailyPuzzleDao = database.dailyPuzzleDao(),
            source = SudokuGenerator()
        )
    }

    val gameRepository: GameRepository by lazy { GameRepository(database) }

    val statisticsRepository: StatisticsRepository by lazy { StatisticsRepository(database) }

    val achievementsRepository: AchievementsRepository by lazy { AchievementsRepository(database) }
}
