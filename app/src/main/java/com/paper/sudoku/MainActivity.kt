package com.paper.sudoku

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.SudokuApp
import com.paper.sudoku.presentation.theme.PaperSudokuTheme

class MainActivity : ComponentActivity() {
    private var notificationRoute by mutableStateOf<String?>(null)

    companion object {
        const val NOTIFICATION_ROUTE_EXTRA = "paper_sudoku_notification_route"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        notificationRoute = intent.getStringExtra(NOTIFICATION_ROUTE_EXTRA)
        val app = application as SudokuApplication
        setContent {
            val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            PaperSudokuTheme(themeMode = settings.themeMode, fontStyle = settings.fontStyle) {
                SudokuApp(
                    app,
                    showLaunchAnimation = savedInstanceState == null,
                    notificationRoute = notificationRoute,
                    onNotificationRouteConsumed = {
                        notificationRoute = null
                        intent.removeExtra(NOTIFICATION_ROUTE_EXTRA)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        notificationRoute = intent.getStringExtra(NOTIFICATION_ROUTE_EXTRA)
    }

    override fun onStart() {
        super.onStart()
        // Resume a pending cloud backup when the player returns. This is a
        // background merge only; it never prompts for login.
        (application as SudokuApplication).apply {
            cloudSync.onAppForeground()
            reminderNotificationManager.ensureChannel()
            applicationScope.launch { reminderScheduler.recover() }
            applicationScope.launch { championshipNotificationScheduler.recover() }
            pencils.refresh()
            billing.refresh()
        }
    }
}
