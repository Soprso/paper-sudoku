package com.paper.sudoku

import android.app.Application
import android.os.Build
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.paper.sudoku.data.auth.GoogleAuthRepository
import com.paper.sudoku.data.cloud.CloudSyncCoordinator
import com.paper.sudoku.data.cloud.CloudSyncRepository
import com.paper.sudoku.data.cloud.ConnectivityMonitor
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionManager
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.preferences.sudokuSettingsDataStore
import com.paper.sudoku.data.retention.GameplayActivityTracker
import com.paper.sudoku.data.retention.ReminderScheduler
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.data.repository.PencilRepository
import com.paper.sudoku.data.repository.PencilBilling
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.data.repository.HexRepository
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
    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(this, settingsRepository)
    }
    val gameplayActivityTracker: GameplayActivityTracker by lazy {
        GameplayActivityTracker(settingsRepository, reminderScheduler, applicationScope)
    }

    /**
     * The single source of truth for which local partition (guest or a Google
     * UID) repositories read and write. It starts not-ready so no repository
     * can observe account data before the one-time ownership migration ends.
     */
    private val partitionState = PartitionState(
        initialOwner = PartitionIds.GUEST,
        initiallyReady = false
    )

    override fun onCreate() {
        super.onCreate()
        // Mobile Ads is initialised exactly once per process, before the first
        // rewarded ad is loaded. Robolectric skips it because unit tests never
        // exercise the real SDK or any ad traffic.
        if (!Build.FINGERPRINT.contains("robolectric")) {
            runCatching { MobileAds.initialize(this) }
                .onFailure { exception ->
                    Log.w("SudokuApplication", "Mobile Ads initialisation failed", exception)
                }
        }

        applicationScope.launch {
            // Resolve the persisted Firebase session into a local partition and
            // migrate pre-partition data exactly once before anything reads it.
            val initialUid = runCatching { authRepository.currentAccount.value?.uid }
                .getOrNull()
            runCatching { partitionManager.initialize(initialUid) }
                .onFailure { exception ->
                    Log.e("SudokuApplication", "Local partition migration failed", exception)
                    // Fail safe: guest partition, but let the app proceed.
                    partitionState.activate(null)
                    partitionState.markReady()
                }

            // Optional Google backup. Starting the coordinator only attaches
            // listeners; it never prompts for login and never blocks local play.
            // Robolectric has no Firebase project, so unit tests skip the
            // listeners while still exercising the same coordinator with fakes.
            if (!Build.FINGERPRINT.contains("robolectric")) {
                cloudSync.start()
                pencils.start(connectivityMonitor)
                    billing.start(connectivityMonitor)
            }

            // Completions written before scoring was functional have score = 0.
            // Repair them once at startup so every surface reads the same number.
            runCatching { gameRepository.backfillLegacyScores() }
                .onFailure { exception ->
                    // Log database/backfill failures without crashing.
                    Log.e("SudokuApplication", "Legacy score backfill failed", exception)
                }
            // Seed historical achievements once. Failures must never block the app.
            runCatching { achievementsRepository.initialize() }
                .onFailure { exception ->
                    Log.e("SudokuApplication", "Achievement initialisation failed", exception)
                }
        }
    }

    val database: AppDatabase by lazy { AppDatabase.get(this) }

    val settingsRepository: SettingsRepository by lazy {
        SettingsRepository(
            dataStore = applicationContext.sudokuSettingsDataStore,
            partitionState = partitionState
        )
    }

    val partitionManager: PartitionManager by lazy {
        PartitionManager(
            miniRepository = miniRepository,
            hexRepository = hexRepository,
            database = database,
            settingsRepository = settingsRepository,
            partitionState = partitionState
        )
    }

    val puzzleRepository: PuzzleRepository by lazy {
        PuzzleRepository(
            puzzleDao = database.puzzleDao(),
            dailyPuzzleDao = database.dailyPuzzleDao(),
            source = SudokuGenerator(),
            partitionState = partitionState
        )
    }

    val hexRepository by lazy { HexRepository(this, partitionState) }
    val miniRepository by lazy { MiniRepository(this, partitionState) }

    val gameRepository: GameRepository by lazy {
        GameRepository(database = database, partitionState = partitionState)
    }

    val statisticsRepository: StatisticsRepository by lazy {
        StatisticsRepository(database = database, partitionState = partitionState, miniRepository = miniRepository,
            hexRepository = hexRepository)
    }

    val achievementsRepository: AchievementsRepository by lazy {
        AchievementsRepository(
            database = database,
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            credits = { uid, refresh -> com.paper.sudoku.data.cloud.confirmedCredits(uid, refresh) },
            partitionState = partitionState
        )
    }

    val authRepository: GoogleAuthRepository by lazy { GoogleAuthRepository() }
    val pencils by lazy {
        PencilRepository(database.pencilDao(), authRepository, applicationScope) { op ->
            when (op.geometry) {
                com.paper.sudoku.domain.model.BoardGeometry.MINI -> miniRepository.applied(op)
                com.paper.sudoku.domain.model.BoardGeometry.HEX -> hexRepository.applied(op)
                else -> false
            }
        }
    }
    val billing by lazy { PencilBilling(this, pencils, applicationScope, database.pencilPurchaseDao()) }

    val connectivityMonitor: ConnectivityMonitor by lazy { ConnectivityMonitor(this) }

    val cloudSyncRepository: CloudSyncRepository by lazy {
        CloudSyncRepository(
            miniRepository = miniRepository,
            hexRepository = hexRepository,
            achievementsRepository = achievementsRepository,
            database = database,
            settingsRepository = settingsRepository,
            statisticsRepository = statisticsRepository,
            partitionState = partitionState
        )
    }

    val cloudSync: CloudSyncCoordinator by lazy {
        CloudSyncCoordinator(
            authSession = authRepository,
            syncEngine = cloudSyncRepository,
            connectivity = connectivityMonitor,
            pendingReset = settingsRepository,
            scope = applicationScope,
            partitions = partitionManager,
            onAccountSignedIn = { account ->
                settingsRepository.applyGoogleIdentity(
                    uid = account.uid,
                    displayName = account.displayName,
                    photoUrl = account.photoUrl
                )
            }
        )
    }
}
