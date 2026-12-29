package com.paper.sudoku

import android.os.Bundle
import androidx.activity.ComponentActivity
import android.animation.ValueAnimator
import android.os.Build
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.WindowCompat
import androidx.core.animation.doOnEnd
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.SudokuApp
import com.paper.sudoku.presentation.components.TileOpening
import com.paper.sudoku.presentation.theme.PaperSudokuTheme

class MainActivity : ComponentActivity() {
    internal val games by lazy { com.paper.sudoku.data.play.PlaySession(this, application as SudokuApplication) }
    private var notificationRoute by mutableStateOf<String?>(null)
    private val firstDraw = CompletableDeferred<Unit>()

    companion object {
        const val NOTIFICATION_ROUTE_EXTRA = "paper_sudoku_notification_route"
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Transparent bars come from the launch theme on pre-35 devices.
        // Compose protects controls; the paper surface fills the entire window.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        notificationRoute = intent.getStringExtra(NOTIFICATION_ROUTE_EXTRA)
        val app = application as SudokuApplication
        if (app.playEnabled) games.start()
        val root = FrameLayout(this)
        setContentView(root)
        val opening = if (savedInstanceState == null) TileOpening(this) else null
        if (opening != null) root.addView(opening)

        fun attachHome() {
            if (isDestroyed || isFinishing || !firstDraw.complete(Unit)) return
            val home = ComposeView(this)
            val cover = View(this).apply { isClickable = true }
            var exited by mutableStateOf(opening == null)
            var dark = false
            if (opening != null) {
                home.alpha = 0f
                home.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                opening.onComplete = {
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 300L
                        startDelay = 125L
                        interpolator = PathInterpolator(.4f, 0f, .2f, 1f)
                        var switched = false
                        addUpdateListener {
                            home.alpha = it.animatedValue as Float
                            if (!switched && home.alpha >= .5f) {
                                switched = true
                                WindowCompat.getInsetsController(window, home).apply {
                                    isAppearanceLightStatusBars = !dark
                                    isAppearanceLightNavigationBars = !dark
                                }
                            }
                        }
                        doOnEnd {
                            root.removeView(opening)
                            root.removeView(cover)
                            home.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
                            exited = true
                        }
                        start()
                    }
                }
            }
            home.setContent {
                val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(
                    initialValue = AppSettings()
                )
                dark = settings.themeMode.usesDarkColors(isSystemInDarkTheme())
                PaperSudokuTheme(themeMode = settings.themeMode, fontStyle = settings.fontStyle) {
                    SudokuApp(
                        app,
                        launchExited = exited,
                        onLaunchReady = { opening?.homeReady() },
                        notificationRoute = notificationRoute,
                        onNotificationRouteConsumed = {
                            notificationRoute = null
                            intent.removeExtra(NOTIFICATION_ROUTE_EXTRA)
                        }
                    )
                }
                if (exited) LaunchedEffect(Unit) { app.adsInitialization.start() }
            }
            root.addView(home)
            if (opening != null) root.addView(cover)
        }

        if (opening == null) {
            attachHome()
        } else {
            // On Android 12+ the first traversal can precede actual splash removal.
            // Do not let Home's first measure block the platform's exit callback.
            var started = false
            fun begin() {
                if (started || isDestroyed || isFinishing) return
                started = true
                opening.start()
                root.doOnPreDraw { root.post { attachHome() } }
                root.invalidate()
            }
            if (Build.VERSION.SDK_INT >= 31) {
                splashScreen.setOnExitAnimationListener {
                    it.remove()
                    begin()
                }
                // Android may omit the starting window entirely for an existing process.
                root.doOnPreDraw { root.postDelayed({ begin() }, 180L) }
            } else {
                root.doOnPreDraw { root.post { begin() } }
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
        lifecycleScope.launch {
            firstDraw.await()
            val app = application as SudokuApplication
            app.partitionState.awaitReady()
            if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
            with(app) {
                cloudSync.onAppForeground()
                applicationScope.launch { reminderNotificationManager.ensureChannel() }
                applicationScope.launch { reminderScheduler.recover() }
                applicationScope.launch { championshipNotificationScheduler.recover() }
                pencils.refresh()
                billing.refresh()
            }
        }
    }
}
