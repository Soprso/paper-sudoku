package com.paper.sudoku.presentation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.paper.sudoku.R
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.presentation.game.GameScreen
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.home.HomeScreen
import com.paper.sudoku.presentation.home.HomeViewModel
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.settings.SettingsScreen
import com.paper.sudoku.presentation.settings.SettingsViewModel
import com.paper.sudoku.presentation.statistics.StatisticsScreen
import com.paper.sudoku.presentation.statistics.StatisticsViewModel
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.util.rememberFeedbackController

@Composable
fun SudokuApp(app: SudokuApplication) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val colors = LocalSudokuColors.current
    val settings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
    val showBottomBar = currentRoute == Routes.HOME ||
        currentRoute == Routes.STATISTICS ||
        currentRoute == Routes.SETTINGS

    val backgroundPainter = painterResource(id = R.drawable.background)

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Image(
            painter = backgroundPainter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                if (showBottomBar) {
                    PaperBottomBar(
                        currentRoute = currentRoute,
                        settings = settings,
                        onNavigate = { route ->
                            navController.navigate(route) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = { fadeIn(tween(220)) },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { fadeOut(tween(160)) }
            ) {
                composable(Routes.HOME) {
                    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(app))
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    RefreshOnResume { viewModel.refresh() }
                    HomeScreen(
                        modifier = Modifier.padding(innerPadding),
                        state = state,
                        settings = settings,
                        onPlayDaily = {
                            viewModel.dismissDailyPrompt()
                            state.daily?.let { daily ->
                                navController.navigate(
                                    Routes.game(
                                        mode = GameMode.DAILY,
                                        difficulty = daily.difficulty,
                                        date = state.date
                                    )
                                )
                            }
                        },
                        onPlayLevel = { difficulty, level, replay ->
                            navController.navigate(
                                Routes.game(
                                    mode = if (replay) GameMode.REPLAY else GameMode.LEVEL,
                                    difficulty = difficulty,
                                    level = level,
                                    replay = replay
                                )
                            )
                        },
                        onContinue = { info ->
                            val difficulty = info.difficulty
                            val level = info.level ?: 1
                            navController.navigate(
                                Routes.game(
                                    mode = info.mode,
                                    difficulty = difficulty,
                                    level = level,
                                    replay = info.mode == GameMode.REPLAY
                                )
                            )
                        },
                        onRetry = { viewModel.refresh(force = true) },
                        onRefresh = { viewModel.refresh(force = true) },
                        onDismissDailyPrompt = { viewModel.dismissDailyPrompt() }
                    )
                }

                composable(Routes.STATISTICS) {
                    val viewModel: StatisticsViewModel = viewModel(factory = StatisticsViewModel.factory(app))
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    RefreshOnResume(viewModel::refresh)
                    StatisticsScreen(
                        modifier = Modifier.padding(innerPadding),
                        state = state,
                        onRetry = viewModel::refresh
                    )
                }

                composable(Routes.SETTINGS) {
                    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(app))
                    val openedFromGame =
                        navController.previousBackStackEntry?.destination?.route == Routes.GAME_PATTERN
                    SettingsScreen(
                        modifier = Modifier.padding(innerPadding),
                        viewModel = viewModel,
                        onBackToGame = if (openedFromGame) {
                            { navController.popBackStack() }
                        } else {
                            null
                        }
                    )
                }

                composable(
                    route = Routes.GAME_PATTERN,
                    arguments = listOf(
                        navArgument("mode") {
                            type = NavType.StringType
                            defaultValue = GameMode.LEVEL.name
                        },
                        navArgument("difficulty") {
                            type = NavType.StringType
                            defaultValue = Difficulty.EASY.name
                        },
                        navArgument("level") {
                            type = NavType.IntType
                            defaultValue = 0
                        },
                        navArgument("date") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("replay") {
                            type = NavType.BoolType
                            defaultValue = false
                        }
                    )
                ) { entry ->
                    val savedStateHandle = entry.savedStateHandle
                    val factory = object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                            return GameViewModel(
                                puzzleRepository = app.puzzleRepository,
                                gameRepository = app.gameRepository,
                                statisticsRepository = app.statisticsRepository,
                                settingsRepository = app.settingsRepository,
                                savedStateHandle = savedStateHandle,
                                applicationScope = app.applicationScope
                            ) as T
                        }
                    }
                    val viewModel: GameViewModel = viewModel(factory = factory)
                    GameScreen(
                        viewModel = viewModel,
                        onBack = { navController.popBackStack() },
                        onNextLevel = { difficulty, level ->
                            navController.navigate(
                                Routes.game(
                                    mode = GameMode.LEVEL,
                                    difficulty = difficulty,
                                    level = level
                                )
                            ) {
                                popUpTo(Routes.HOME) { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onHome = {
                            if (!navController.popBackStack(Routes.HOME, inclusive = false)) {
                                navController.navigate(Routes.HOME) {
                                    popUpTo(0)
                                }
                            }
                        },
                        onSettings = {
                            navController.navigate(Routes.SETTINGS) {
                                launchSingleTop = true
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun RefreshOnResume(onResume: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val callback = remember(onResume) { onResume }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) callback()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
private fun PaperBottomBar(
    currentRoute: String?,
    settings: AppSettings,
    onNavigate: (String) -> Unit
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    fun navigateWithSound(route: String) {
        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
        onNavigate(route)
    }
    Surface(color = colors.paperElevated) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.border)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(62.dp)
                    .padding(horizontal = 26.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomBarItem(
                    icon = Icons.Outlined.Home,
                    label = "Home",
                    selected = currentRoute == Routes.HOME,
                    onClick = { navigateWithSound(Routes.HOME) },
                    modifier = Modifier.weight(1f)
                )
                BottomBarItem(
                    icon = Icons.Outlined.BarChart,
                    label = "Statistics",
                    selected = currentRoute == Routes.STATISTICS,
                    onClick = { navigateWithSound(Routes.STATISTICS) },
                    modifier = Modifier.weight(1f)
                )
                BottomBarItem(
                    icon = Icons.Outlined.Settings,
                    label = "Settings",
                    selected = currentRoute == Routes.SETTINGS,
                    onClick = { navigateWithSound(Routes.SETTINGS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .background(
                    if (selected) colors.accentSoft else Color.Transparent,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) colors.accent else colors.inkSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            style = PaperTypography.labelSmall.copy(
                fontSize = 9.sp,
                letterSpacing = 0.4.sp
            ),
            color = if (selected) colors.accent else colors.inkSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
