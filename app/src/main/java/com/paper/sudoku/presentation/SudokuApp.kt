package com.paper.sudoku.presentation

import com.paper.sudoku.presentation.components.PaperDialogShape
import com.paper.sudoku.presentation.components.paperSelection
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.ContextCompat
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.launch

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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.runtime.saveable.rememberSaveable
import com.paper.sudoku.domain.retention.StartupPopup
import com.paper.sudoku.domain.retention.startupPopup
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
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import com.paper.sudoku.domain.retention.NotificationOnboarding
import com.paper.sudoku.presentation.game.GameScreen
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.game.studio.BoardStudioHost
import com.paper.sudoku.presentation.global.GlobalDestination
import com.paper.sudoku.presentation.global.ChampionshipGuide
import com.paper.sudoku.util.*
import com.paper.sudoku.presentation.home.HomeScreen
import com.paper.sudoku.presentation.home.HomeViewModel
import com.paper.sudoku.presentation.home.HomeLoadStage
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.LocalViewed
import com.paper.sudoku.presentation.components.UpdateDot
import com.paper.sudoku.presentation.components.WelcomeGift
import com.paper.sudoku.data.preferences.Updates
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.presentation.profile.ProfileScreen
import com.paper.sudoku.presentation.profile.ProfileViewModel
import com.paper.sudoku.presentation.settings.HowToPlayScreen
import com.paper.sudoku.presentation.settings.SettingsScreen
import com.paper.sudoku.presentation.settings.AccountScreen
import com.paper.sudoku.data.auth.DeletionState
import com.paper.sudoku.presentation.settings.SettingsViewModel
import com.paper.sudoku.presentation.shop.PuzzleCollectionScreen
import com.paper.sudoku.presentation.shop.PuzzleShopScreen
import com.paper.sudoku.presentation.shop.PuzzleShopViewModel
import com.paper.sudoku.data.repository.CHALLENGE_VAULT_PRODUCT_ID
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.SystemBars
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.util.rememberFeedbackController

@Composable
fun SudokuApp(
    app: SudokuApplication,
    launchExited: Boolean,
    onLaunchReady: () -> Unit,
    notificationRoute: String? = null,
    onNotificationRouteConsumed: () -> Unit = {}
) {
    val deletion by app.deletion.state.collectAsStateWithLifecycle()
    if (launchExited) {
        val palette = LocalSudokuColors.current
        SystemBars(palette.isDark)
    }
    LaunchedEffect(deletion) {
        if (deletion != DeletionState.IDLE) onLaunchReady()
    }
    var returnToSettings by rememberSaveable { mutableStateOf(false) }
    if (deletion == DeletionState.FAILED) {
        AccountScreen(app, owner = app.deletion.failedOwner, deletion = deletion, back = {
            returnToSettings = true
            app.deletion.dismiss()
        })
        return
    }
    if (deletion != DeletionState.IDLE) {
        AccountScreen(app, deletion = deletion)
        return
    }
    val navController = rememberNavController()
    LaunchedEffect(returnToSettings) {
        if (returnToSettings) {
            navController.navigate(Routes.SETTINGS) { launchSingleTop = true }
            returnToSettings = false
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val colors = LocalSudokuColors.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val account by app.authRepository.currentAccount.collectAsStateWithLifecycle()
    val activityLifecycle = LocalLifecycleOwner.current.lifecycle
    val rewards = app.dailyLogin
    LaunchedEffect(activityLifecycle, rewards) {
        if (rewards != null) activityLifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            rewards.foreground()
        }
    }
    var showGlobalSignInPrompt by remember { mutableStateOf(false) }
    var globalSignInInProgress by remember { mutableStateOf(false) }
    suspend fun signInForPencils(): Boolean {
        app.cloudSync.onSignInStarted()
        return app.authRepository.signIn(context).onFailure {
            app.cloudSync.onSignInFailed()
            if (it !is com.paper.sudoku.data.auth.SignInCancelledException) {
                android.widget.Toast.makeText(context, "Sign-in unavailable. Please retry.", android.widget.Toast.LENGTH_SHORT).show()
            }
        }.isSuccess
    }
    val loadedSettings by app.settingsRepository.settings.collectAsStateWithLifecycle(initialValue = null)
    val settings = loadedSettings ?: AppSettings()
    var introHandled by rememberSaveable(account?.uid) { mutableStateOf(false) }
    var permissionRequestStarted by rememberSaveable { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRequestStarted = false
        coroutineScope.launch {
            if (granted) {
                app.settingsRepository.setRemindersEnabled(true)
                app.reminderScheduler.reschedule("onboarding permission granted")
            } else {
                app.settingsRepository.setRemindersEnabled(false)
                app.reminderScheduler.cancel("onboarding permission denied")
            }
        }
    }
    val showBottomBar = currentRoute == Routes.HOME ||
        (Routes.isGlobal(currentRoute) && currentRoute != Routes.WEEKLY_CONTEST) ||
        currentRoute == Routes.PUZZLE_SHOP ||
        currentRoute == Routes.PUZZLE_COLLECTION ||
        currentRoute == Routes.PROFILE ||
        currentRoute == Routes.SETTINGS

    fun navigateToTab(route: String) {
        if (route == Routes.GLOBAL && account == null) {
            showGlobalSignInPrompt = true
            return
        }
        if (route == Routes.GLOBAL && Routes.isGlobal(currentRoute)) {
            navController.popBackStack(Routes.GLOBAL, inclusive = false)
            return
        }
        navController.navigate(route) {
            popUpTo(Routes.HOME) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val puzzleShopViewModel: PuzzleShopViewModel =
        viewModel(factory = PuzzleShopViewModel.factory(app))
    val puzzleShopState by puzzleShopViewModel.state.collectAsStateWithLifecycle()
    val billingPrices by app.billing.prices.collectAsStateWithLifecycle()
    val billingCatalogMessage by app.billing.catalogMessage.collectAsStateWithLifecycle()
    val billingMessage by app.billing.message.collectAsStateWithLifecycle()
    val vaultOwnershipConflict by app.billing.vaultOwnershipConflict.collectAsStateWithLifecycle()
    // Reload permanent Shop progress whenever the Shop or collection is opened
    // (including returning from a completed challenge).
    LaunchedEffect(currentRoute) {
        if (currentRoute == Routes.PUZZLE_SHOP || currentRoute == Routes.PUZZLE_COLLECTION) {
            puzzleShopViewModel.refresh()
        }
        if (currentRoute == Routes.PUZZLE_COLLECTION) {
            app.billing.refresh(showCatalog = true)
        }
    }

    // The CompositionLocal already reflects the effective Light/Dark/System
    // choice from PaperSudokuTheme, so this follows both explicit preference
    // and the system setting without duplicating theme detection here.
    val backgroundPainter = painterResource(
        id = if (colors.isDark) R.drawable.matte_midnight else R.drawable.matte_ivory
    )
    var homeStage by remember { mutableStateOf(HomeLoadStage.START) }
    var skipLaunch by remember { mutableStateOf(false) }
    LaunchedEffect(notificationRoute) {
        if (!notificationRoute.isNullOrBlank()) {
            // A notification may deep-link before Home composes, so do not
            // leave the launch overlay waiting for Home's loading callback.
            skipLaunch = true
            navController.navigate(notificationRoute) { launchSingleTop = true }
            onNotificationRouteConsumed()
        }
    }

    val owner = PartitionIds.normalize(account?.uid)
    val pending by app.settingsRepository.updates.collectAsStateWithLifecycle(Updates(""))
    val saturday = BuildConfig.CHAMPIONSHIP_ENABLED && app.sight?.championship?.collectAsStateWithLifecycle()?.value == true
    val updates = if (owner == pending.owner) pending.visible(saturday && account != null) else Updates(owner)
    val audio = rememberUiAudio(loadedSettings?.soundEnabled == true)
    var previousRoute by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(currentRoute) {
        if (previousRoute != null && previousRoute != currentRoute) audio.play(Cue.Slide)
        previousRoute = currentRoute
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalUiAudio provides audio, LocalUpdates provides updates, LocalViewed provides { topic ->
        val id = updates.value(topic)
        app.applicationScope.launch {
            app.settingsRepository.updateLocal(owner) { viewed(topic, id) }
        }
        Unit
    }) {
    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        Image(
            painter = backgroundPainter,
            contentDescription = null,
            // The soft lighting is composed in relative coordinates, including in landscape.
            contentScale = ContentScale.FillBounds,
            modifier = Modifier.matchParentSize()
        )
        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = Color.Transparent,
            bottomBar = {
                if (showBottomBar) {
                    PaperBottomBar(
                        currentRoute = currentRoute,
                        settings = settings,
                        onNavigate = ::navigateToTab
                    )
                }
            }
        ) { innerPadding ->
            val page = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
            NavHost(
                navController = navController,
                startDestination = Routes.HOME,
                enterTransition = { fadeIn(tween(180)) + slideInVertically(tween(210)) { it / 60 } },
                exitTransition = { fadeOut(tween(160)) },
                popEnterTransition = { fadeIn(tween(175)) + scaleIn(tween(195), initialScale = .992f) },
                popExitTransition = { fadeOut(tween(160)) }
            ) {
                composable(Routes.HOME) {
                    val viewModel: HomeViewModel = viewModel(factory = HomeViewModel.factory(app))
                    var resumingInterrupted by remember { mutableStateOf(false) }
                    val hexHistory by app.hexRepository.boardHistory.collectAsStateWithLifecycle(null)
                    val miniHistory by app.miniRepository.boardHistory.collectAsStateWithLifecycle(null)
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    LaunchedEffect(state.loadStage, state.dbError) {
                        if (!launchExited) {
                            homeStage = state.loadStage
                            if (state.dbError != null) skipLaunch = true
                        }
                    }
                    // Stop auto-refresh when a database error is present; user must manually retry.
                    RefreshOnResume(
                        allowAutoRefresh = state.dbError == null,
                        onResume = { viewModel.refresh() }
                    )
                    val lifecycle by it.lifecycle.currentStateAsState()
                    val ready = launchExited && !state.isLoading && state.dbError == null &&
                        loadedSettings != null && notificationRoute.isNullOrBlank() &&
                        backStackEntry == it && lifecycle == Lifecycle.State.RESUMED
                    var interactive by remember { mutableStateOf(false) }
                    LaunchedEffect(ready) {
                        interactive = false
                        if (ready) androidx.compose.runtime.withFrameNanos { interactive = true }
                    }
                    val granted = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
                        context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    LaunchedEffect(ready, granted, settings.notificationPermissionAsked, settings.notificationOnboardingCompleted) {
                        if (ready && !settings.notificationOnboardingCompleted &&
                            (granted || settings.notificationPermissionAsked)) {
                            app.settingsRepository.completeNotificationOnboarding()
                        }
                    }
                    val popup = startupPopup(ready && interactive, permissionRequestStarted,
                        !introHandled && NotificationOnboarding.shouldShow(Build.VERSION.SDK_INT >= 33, granted, settings),
                        state.showDailyPrompt && state.daily != null)
                    LaunchedEffect(popup, state.date) {
                        if (popup == StartupPopup.DAILY) viewModel.dailyPromptPresented(state.date)
                    }
                    if (popup == StartupPopup.NOTIFICATION) {
                        NotificationIntroduction(
                            onEnable = {
                                introHandled = true
                                permissionRequestStarted = true
                                app.applicationScope.launch {
                                    app.settingsRepository.completeNotificationOnboarding()
                                }
                                if (Build.VERSION.SDK_INT >= 33) {
                                    permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    app.applicationScope.launch {
                                        if (app.reminderNotificationManager.status() ==
                                            com.paper.sudoku.data.retention.ReminderNotificationStatus.AVAILABLE
                                        ) {
                                            app.settingsRepository.setRemindersEnabled(true)
                                            app.reminderScheduler.reschedule("onboarding enabled")
                                        } else {
                                            app.settingsRepository.setRemindersEnabled(false)
                                        }
                                        permissionRequestStarted = false
                                    }
                                }
                            },
                            onLater = {
                                introHandled = true
                                app.applicationScope.launch {
                                    app.settingsRepository.completeNotificationOnboarding()
                                    app.settingsRepository.setRemindersEnabled(false)
                                    app.reminderScheduler.cancel("onboarding declined")
                                }
                            }
                        )
                    }
                    Box(Modifier.fillMaxSize()) {
                    HomeScreen(
                        dailyRewards = if (rewards == null) null else ({
                            com.paper.sudoku.presentation.home.DailyRewardsCard(app, rewards, account?.uid, settings) {
                                coroutineScope.launch { signInForPencils() }
                            }
                        }),
                        onBattle = if (com.paper.sudoku.BuildConfig.BATTLE_ENABLED) ({
                            navController.navigate(Routes.BATTLE) { launchSingleTop = true }
                        }) else null,
                        onPractice = { navController.navigate(Routes.PRACTICE) { launchSingleTop = true } },
                        hexHistory = hexHistory,
                        onChooseHexBoard = { board ->
                            hexHistory?.let { history ->
                                app.applicationScope.launch { app.hexRepository.acknowledgeAnnouncement(history.owner) }
                                navController.navigate(Routes.hex(board.key, history.owner)) { launchSingleTop = true }
                            }
                        },
                        onAcknowledgeHex = {
                            hexHistory?.let { history ->
                                app.applicationScope.launch { app.hexRepository.acknowledgeAnnouncement(history.owner) }
                            }
                        },
                        miniHistory = miniHistory,
                        onChooseMiniBoard = { board ->
                            miniHistory?.let { history ->
                                app.applicationScope.launch { app.miniRepository.acknowledgeAnnouncement(history.owner) }
                                navController.navigate(Routes.mini(board.key, history.owner)) { launchSingleTop = true }
                            }
                        },
                        onAcknowledgeMini = {
                            miniHistory?.let { history ->
                                app.applicationScope.launch { app.miniRepository.acknowledgeAnnouncement(history.owner) }
                            }
                        },
                        onPlayMini = { navController.navigate(Routes.MINI) { launchSingleTop = true } },
                        modifier = page,
                        state = state.copy(showDailyPrompt = popup == StartupPopup.DAILY),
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
                            if (!resumingInterrupted) {
                                resumingInterrupted = true
                                navController.navigate(
                                    Routes.game(
                                        mode = info.mode,
                                        difficulty = info.difficulty,
                                        level = info.level ?: 1,
                                        replay = info.mode == GameMode.REPLAY
                                    )
                                ) {
                                    launchSingleTop = true
                                }
                            }
                        },
                        onRetry = { viewModel.refresh(force = true) },
                        onRefresh = { viewModel.refresh(force = true) },
                        onDismissDailyPrompt = { viewModel.dismissDailyPrompt() },
                        onDismissInterruptionNotice = { viewModel.dismissInterruptionNotice() },
                        onResumeInterrupted = { info ->
                            if (!resumingInterrupted) {
                                resumingInterrupted = true
                                navController.navigate(
                                    Routes.game(
                                        mode = info.mode,
                                        difficulty = info.difficulty,
                                        level = info.level ?: 1,
                                        replay = info.mode == GameMode.REPLAY
                                    )
                                ) {
                                    launchSingleTop = true
                                }
                            }
                        }
                    )
                    WelcomeGift(ready && interactive && popup == StartupPopup.NONE && !permissionRequestStarted &&
                        !state.showInterruptionNotice && !showGlobalSignInPrompt && !resumingInterrupted,
                        Modifier.align(Alignment.BottomCenter).padding(innerPadding).padding(16.dp))
                    }
                }

                if (com.paper.sudoku.BuildConfig.BATTLE_ENABLED) composable(Routes.BATTLE) {
                    val partition by app.partitionState.active.collectAsStateWithLifecycle()
                    if (partition == owner) androidx.compose.runtime.key(owner) {
                        val battle: com.paper.sudoku.presentation.battle.BattleViewModel = viewModel(key = "battle:$owner")
                        com.paper.sudoku.presentation.battle.BattleScreen(battle, settings, page,
                            signIn = { coroutineScope.launch { signInForPencils() } },
                            home = { navController.popBackStack() })
                    }
                }
                composable(Routes.PROFILE) {
                    val viewModel: ProfileViewModel = viewModel(factory = ProfileViewModel.factory(app))
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    RefreshOnResume(allowAutoRefresh = true, onResume = viewModel::refresh)
                    ProfileScreen(
                        inventory = {
                            if (account?.uid == state.account?.uid)
                                com.paper.sudoku.presentation.shop.InventorySummary(app, state.account?.uid)
                        },
                        modifier = page,
                        state = state,
                        onRetry = viewModel::refresh,
                        onUpdateName = viewModel::updateName,
                        onUpdateAvatar = viewModel::updateAvatar,
                        onDismissAchievement = viewModel::dismissAchievementNotification,
                        onSignIn = viewModel::signIn,
                        onSignOut = viewModel::signOut,
                        onRetrySync = viewModel::retrySync,
                        onImportGuestProgress = viewModel::importGuestProgress,
                        onKeepGuestSeparate = viewModel::keepGuestSeparate,
                        onDismissGuestClaimNotice = viewModel::dismissGuestClaimNotice,
                        onOpenChallengeVault = {
                            navController.navigate(Routes.PUZZLE_SHOP) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                listOf(Routes.GLOBAL, Routes.LEADERBOARDS, Routes.PUBLIC_PLAYER_PROFILE).forEach { route ->
                    composable(route) { entry ->
                        // Reuse the first page for the preview and list. Profile reads have their own state.
                        val owner = remember(entry) {
                            if (route == Routes.LEADERBOARDS) navController.getBackStackEntry(Routes.GLOBAL) else entry
                        }
                        GlobalDestination(
                            app, route, entry.arguments?.getString("playerId"), settings,
                            vm = viewModel(viewModelStoreOwner = owner),
                            modifier = page,
                            onProfile = { navigateToTab(Routes.PROFILE) },
                            onOpen = { target -> navController.navigate(target) { launchSingleTop = true } },
                            onBack = { navController.popBackStack() }
                        )
                    }
                }

                // Old notifications and restored navigation stacks can still reference these routes.
                composable(Routes.WEEKLY_CONTEST) {
                    if (BuildConfig.CHAMPIONSHIP_ENABLED) ChampionshipGuide(page) { navController.popBackStack() }
                    else LaunchedEffect(Unit) { navigateToTab(Routes.GLOBAL) }
                }
                composable(Routes.TOURNAMENTS) {
                    LaunchedEffect(Unit) { navigateToTab(Routes.GLOBAL) }
                }

                for (route in listOf(Routes.DELETE_ACCOUNT, Routes.RESTORE_VAULT)) {
                    composable(route) {
                        val owner by app.accountOwner.collectAsState()
                        if (owner == null) {
                            LaunchedEffect(Unit) { navController.popBackStack() }
                        } else AccountScreen(app, owner = owner, restore = route == Routes.RESTORE_VAULT,
                            back = { navController.popBackStack() })
                    }
                }
                composable(Routes.SETTINGS) {
                    // Read auth at the destination, rather than relying on a
                    // value captured by a restored NavHost entry. Profile and
                    // Settings observe the same application repository across
                    // login, logout and account switching.
                    // This destination can be restored while its lifecycle is
                    // below RESUMED. A plain StateFlow collection plus a keyed
                    // subtree prevents a stale signed-out snapshot from being
                    // retained after login/account switching.
                    val settingsOwner by app.accountOwner.collectAsState()
                    LaunchedEffect(settingsOwner) {
                        if (BuildConfig.DEBUG) {
                            android.util.Log.i(
                                "PaperAuthState",
                                "settingsOwnerPresent=${settingsOwner != null}"
                            )
                        }
                    }
                    val viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(app))
                    val openedFromGame =
                        navController.previousBackStackEntry?.destination?.route == Routes.GAME_PATTERN
                    key(settingsOwner) {
                        SettingsScreen(
                            signedIn = settingsOwner != null,
                            modifier = page,
                            viewModel = viewModel,
                            onBackToGame = if (openedFromGame) {
                                { navController.popBackStack() }
                            } else {
                                null
                            },
                            navController = navController
                        )
                    }
                }

                composable(Routes.PENCIL_ITEMS) {
                    PuzzleShopScreen(
                        inventory = { com.paper.sudoku.presentation.shop.Inventory(app, account?.uid, settings) {
                            coroutineScope.launch { signInForPencils() }
                        } },
                        modifier = page, settings = settings, state = puzzleShopState,
                        items = { com.paper.sudoku.presentation.shop.PencilItems(app, true,
                            { coroutineScope.launch { signInForPencils() } }, { navController.popBackStack() }) },
                        onOpenCollection = { navController.navigate(Routes.PUZZLE_COLLECTION) },
                        vaultPrice = billingPrices[CHALLENGE_VAULT_PRODUCT_ID],
                        purchaseMessage = billingCatalogMessage ?: billingMessage,
                        purchaseEnabled = BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED,
                        ownershipConflict = vaultOwnershipConflict,
                        onBuyVault = {
                            (context as? android.app.Activity)?.let { app.billing.buyChallengeVault(it) }
                        },
                        onRestoreVault = { app.billing.refresh(showCatalog = true) }
                    )
                }
                composable(Routes.PUZZLE_SHOP) {
                    PuzzleShopScreen(
                        inventory = { com.paper.sudoku.presentation.shop.Inventory(app, account?.uid, settings) {
                            coroutineScope.launch { signInForPencils() }
                        } },
                        modifier = page,
                        settings = settings,
                        state = puzzleShopState,
                        items = { com.paper.sudoku.presentation.shop.PencilItems(app, false,
                            { coroutineScope.launch { signInForPencils() } }) },
                        onOpenCollection = {
                            navController.navigate(Routes.PUZZLE_COLLECTION) {
                                launchSingleTop = true
                            }
                        },
                        vaultPrice = billingPrices[CHALLENGE_VAULT_PRODUCT_ID],
                        purchaseMessage = billingCatalogMessage ?: billingMessage,
                        purchaseEnabled = BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED,
                        ownershipConflict = vaultOwnershipConflict,
                        onBuyVault = {
                            (context as? android.app.Activity)?.let { app.billing.buyChallengeVault(it) }
                        },
                        onRestoreVault = { app.billing.refresh(showCatalog = true) }
                    )
                }

                composable(Routes.PUZZLE_COLLECTION) {
                    PuzzleCollectionScreen(
                        modifier = page,
                        settings = settings,
                        state = puzzleShopState,
                        onBack = { navController.popBackStack() },
                        vaultPurchased = puzzleShopState.vaultPurchased,
                        vaultPrice = billingPrices[CHALLENGE_VAULT_PRODUCT_ID],
                        purchaseMessage = billingCatalogMessage ?: billingMessage,
                        purchaseEnabled = BuildConfig.CHALLENGE_VAULT_PURCHASE_ENABLED,
                        ownershipConflict = vaultOwnershipConflict,
                        onBuyVault = {
                            (context as? android.app.Activity)?.let { app.billing.buyChallengeVault(it) }
                        },
                        onRestoreVault = { app.billing.refresh(showCatalog = true) },
                        onOpenPuzzle = { puzzle, replay ->
                            navController.navigate(
                                Routes.game(
                                    mode = GameMode.SHOP,
                                    difficulty = puzzle.difficulty,
                                    replay = replay,
                                    shopId = puzzle.id
                                )
                            ) {
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(Routes.PRACTICE) { entry ->
                    val scope = rememberCoroutineScope()
                    var opening by remember { mutableStateOf(false) }
                    var failed by remember { mutableStateOf(false) }
                    androidx.compose.runtime.key(owner) {
                    com.paper.sudoku.presentation.practice.PracticeScreen(
                        onMilestone = { key ->
                            if (app.playEnabled) app.applicationScope.launch {
                                runCatching { app.playProgress.save(owner, mapOf(key to 1)) }
                            }
                        },
                        modifier = page,
                        settings = settings,
                        onExit = { navController.popBackStack() },
                        opening = opening,
                        failed = failed,
                        onEasy = {
                            // Resolve Home's resume-first choice only after explicitly leaving practice.
                            if (!opening) scope.launch {
                                opening = true
                                failed = false
                                val easy = Difficulty.EASY
                                val route = runCatching {
                                    val active = app.gameRepository.getActiveSessionByDifficulty(easy)
                                    val mode = active?.let { GameMode.fromStorage(it.mode) } ?: GameMode.LEVEL
                                    val level = active?.level ?: app.statisticsRepository.levelProgress(easy).currentLevel
                                    Routes.game(mode, easy, level, replay = mode == GameMode.REPLAY)
                                }.getOrNull()
                                opening = false
                                if (route == null) failed = true
                                else if (navController.currentBackStackEntry == entry) {
                                    navController.navigate(route) { popUpTo(Routes.HOME) }
                                }
                            }
                        }
                    )
                    }
                }

                composable(Routes.HOW_TO_PLAY) {
                    HowToPlayScreen(
                        settings = settings,
                        modifier = page,
                        onBack = { navController.popBackStack() }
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
                        },
                        navArgument("shop") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("miniBoard") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("miniOwner") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("hexBoard") {
                            type = NavType.StringType
                            defaultValue = ""
                        },
                        navArgument("hexOwner") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { entry ->
                    val savedStateHandle = entry.savedStateHandle
                    val factory = object : ViewModelProvider.Factory {
                        @Suppress("UNCHECKED_CAST")
                        override fun <T : ViewModel> create(modelClass: Class<T>): T {
                            return GameViewModel(
                                miniRepository = if (entry.arguments?.getString("mode") == Routes.MINI_MODE)
                                    app.miniRepository else null,
                                hexRepository = if (entry.arguments?.getString("mode") == Routes.HEX_MODE)
                                    app.hexRepository else null,
                                puzzleRepository = app.puzzleRepository,
                                gameRepository = app.gameRepository,
                                statisticsRepository = app.statisticsRepository,
                                achievementsRepository = app.achievementsRepository,
                                settingsRepository = app.settingsRepository,
                                savedStateHandle = savedStateHandle,
                                applicationScope = app.applicationScope,
                                inventory = app.pencils,
                                sight = app.sight,
                                 onCloudSyncRequested = { force ->
                                     app.cloudSync.requestSync(force = force)
                                 },
                                 gameplayActivityTracker = app.gameplayActivityTracker
                            ) as T
                        }
                    }
                    val viewModel: GameViewModel = viewModel(factory = factory)
                    BoardStudioHost(viewModel) { rewardedAds ->
                        GameScreen(
                            rewardedHintAdManager = rewardedAds,
                            inventory = app.pencils,
                            signIn = { signInForPencils() },
                            onItems = {
                                viewModel.pauseGame()
                                navController.navigate(Routes.PENCIL_ITEMS) { launchSingleTop = true }
                            },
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
        if (!launchExited && (skipLaunch || (homeStage == HomeLoadStage.READY && loadedSettings != null))) {
            LaunchedEffect(Unit) { onLaunchReady() }
        }
        if (showGlobalSignInPrompt) {
            GlobalSignInPrompt(
                signingIn = globalSignInInProgress,
                onContinue = {
                    if (!globalSignInInProgress) {
                        globalSignInInProgress = true
                        coroutineScope.launch {
                            val signedIn = signInForPencils()
                            globalSignInInProgress = false
                            showGlobalSignInPrompt = false
                            if (signedIn) navigateToTab(Routes.GLOBAL)
                        }
                    }
                },
                onDismiss = { if (!globalSignInInProgress) showGlobalSignInPrompt = false }
            )
        }
    }
}

@Composable
private fun NotificationIntroduction(
    onEnable: () -> Unit,
    onLater: () -> Unit
) {
    val colors = LocalSudokuColors.current
    ModalCue(Cue.Notice)
    Dialog(onDismissRequest = onLater) {
        Surface(
            shape = PaperDialogShape,
            color = colors.paper,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    "Stay in the Sudoku loop! 🧩",
                    style = PaperTypography.headlineMedium,
                    color = colors.ink
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Get occasional friendly reminders about daily challenges, new puzzles and achievements. We promise to keep them thoughtful and occasional.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = "Enable Reminders",
                    onClick = onEnable,
                    modifier = Modifier.fillMaxWidth()
                )
                QuietActionButton(
                    text = "Maybe Later",
                    onClick = onLater,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun GlobalSignInPrompt(
    signingIn: Boolean,
    onContinue: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    ModalCue()
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = PaperDialogShape,
            color = colors.paper,
            tonalElevation = 6.dp
        ) {
            Column(Modifier.padding(24.dp)) {
                Text(
                    "Join the Global community 🌍",
                    style = PaperTypography.headlineMedium,
                    color = colors.ink
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "Sign in with Google to view leaderboards and take part in Global features.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = if (signingIn) "Signing in…" else "Continue with Google",
                    onClick = onContinue,
                    enabled = !signingIn,
                    leadingIcon = ImageVector.vectorResource(R.drawable.ic_google_g),
                    modifier = Modifier.fillMaxWidth()
                )
                QuietActionButton(
                    text = "Not now",
                    onClick = onDismiss,
                    enabled = !signingIn,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Triggers a callback on [ON_RESUME] only while [allowAutoRefresh] is true.
 * This prevents repeated automatic retries when the database is in a failed state.
 * A successful refresh should reset the condition (e.g., by clearing the error).
 */
@Composable
private fun RefreshOnResume(
    allowAutoRefresh: Boolean,
    onResume: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val callback = remember(onResume) { onResume }
    DisposableEffect(lifecycleOwner, allowAutoRefresh) {
        if (!allowAutoRefresh) return@DisposableEffect onDispose { }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) callback()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

@Composable
internal fun PaperBottomBar(
    currentRoute: String?,
    settings: AppSettings,
    onNavigate: (String) -> Unit
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    fun navigateWithSound(route: String) {
        feedback.ui(Cue.Nav, settings.soundEnabled)
        feedback.tap(false, settings.hapticsEnabled)
        onNavigate(route)
    }
    val tab = when {
        currentRoute == Routes.PROFILE -> 1
        Routes.isGlobal(currentRoute) -> 2
        currentRoute == Routes.PUZZLE_SHOP || currentRoute == Routes.PUZZLE_COLLECTION -> 3
        currentRoute == Routes.SETTINGS -> 4
        else -> 0
    }
    val indicator = animateFloatAsState(tab.toFloat(), tween(195), label = "active page")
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
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .height(62.dp)
                    .padding(horizontal = 6.dp)
                    .drawBehind {
                        val fraction = (indicator.value + .5f) / 5f
                        val x = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl)
                            1f - fraction else fraction
                        drawCircle(colors.accentSoft, 16.dp.toPx(), Offset(x * size.width, 21.dp.toPx()))
                    },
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
                    icon = Icons.Outlined.Person,
                    label = "Profile",
                    selected = currentRoute == Routes.PROFILE,
                    onClick = { navigateWithSound(Routes.PROFILE) },
                    modifier = Modifier.weight(1f)
                )
                BottomBarItem(
                    icon = Icons.Outlined.Language,
                    label = "Global",
                    selected = Routes.isGlobal(currentRoute),
                    onClick = { navigateWithSound(Routes.GLOBAL) },
                    modifier = Modifier.weight(1f)
                )
                BottomBarItem(
                    icon = Icons.Outlined.Storefront,
                    label = "Shop",
                    selected = currentRoute == Routes.PUZZLE_SHOP ||
                        currentRoute == Routes.PUZZLE_COLLECTION,
                    onClick = { navigateWithSound(Routes.PUZZLE_SHOP) },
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
                .size(32.dp).paperSelection(selected),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) colors.accent else colors.inkSecondary,
                modifier = Modifier.size(20.dp)
            )
            val updates = LocalUpdates.current
            UpdateDot(when (label) { "Profile" -> updates.profile; else -> false },
                "$label updates", Modifier.align(Alignment.TopEnd))
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            maxLines = 1,
            style = PaperTypography.labelSmall.copy(
                fontSize = opticalSp(10f, OpticalTier.Label),
                letterSpacing = 0.4.sp
            ),
            color = if (selected) colors.accent else colors.inkSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}
