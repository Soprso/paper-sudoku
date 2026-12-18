package com.paper.sudoku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.SudokuApp
import com.paper.sudoku.presentation.theme.PaperSudokuTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as SudokuApplication
        setContent {
            val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            PaperSudokuTheme(themeMode = settings.themeMode, fontStyle = settings.fontStyle) {
                SudokuApp(app, showLaunchAnimation = savedInstanceState == null)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Resume a pending cloud backup when the player returns. This is a
        // background merge only; it never prompts for login.
        (application as SudokuApplication).apply {
            cloudSync.onAppForeground()
            pencils.refresh()
            billing.refresh()
        }
    }
}
