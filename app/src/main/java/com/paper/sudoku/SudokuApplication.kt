package com.paper.sudoku

import android.app.Application
import android.os.Build
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.paper.sudoku.data.auth.GoogleAuthRepository
import com.paper.sudoku.data.championship.ChampionshipApiClient
import com.paper.sudoku.data.championship.FirebaseContestIdentity
import com.paper.sudoku.data.cloud.CloudSyncCoordinator
import com.paper.sudoku.data.cloud.CosmeticEntitlementClient
import com.paper.sudoku.data.cloud.CloudSyncRepository
import com.paper.sudoku.data.cloud.ConnectivityMonitor
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionManager
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.preferences.sudokuSettingsDataStore
import com.paper.sudoku.data.retention.GameplayActivityTracker
import com.paper.sudoku.data.retention.ReminderNotificationManager
import com.paper.sudoku.data.retention.ReminderScheduler
import com.paper.sudoku.data.retention.EngagementCoordinator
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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject

class SudokuApplication : Application() {
    internal val playProgress by lazy {
        com.paper.sudoku.data.play.PlayProgress(applicationContext.sudokuSettingsDataStore, partitionState)
    }
    internal var playEnabled = false
        private set

    /** Outlives individual screens so a final save is never lost on navigation. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val reminderScheduler: ReminderScheduler by lazy {
        ReminderScheduler(this, settingsRepository)
    }
    val reminderNotificationManager: ReminderNotificationManager by lazy {
        ReminderNotificationManager(this)
    }
    internal val championshipNotificationScheduler: com.paper.sudoku.data.retention.ChampionshipNotificationScheduler by lazy {
        com.paper.sudoku.data.retention.ChampionshipNotificationScheduler(this, settingsRepository)
    }
    val engagementCoordinator: EngagementCoordinator by lazy {
        EngagementCoordinator(settingsRepository, gameRepository, statisticsRepository)
    }
    val gameplayActivityTracker: GameplayActivityTracker by lazy {
        GameplayActivityTracker(settingsRepository, reminderScheduler, applicationScope)
    }

    /**
     * The single source of truth for which local partition (guest or a Google
     * UID) repositories read and write. It starts not-ready so no repository
     * can observe account data before the one-time ownership migration ends.
     */
    internal val partitionState = PartitionState(
        initialOwner = PartitionIds.GUEST,
        initiallyReady = false
    )

    internal fun configureFirestore() {
        // Room / DataStore own offline state. Do not persist a second multi-user write queue.
        val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        db.firestoreSettings = com.google.firebase.firestore.FirebaseFirestoreSettings.Builder()
            .setLocalCacheSettings(com.google.firebase.firestore.MemoryCacheSettings.newBuilder().build())
            .build()
    }

    // The activity starts this once after presentation. No launch or Home
    // readiness signal depends on the ads SDK loading its modules or WebView.
    internal val adsInitialization = applicationScope.launch(Dispatchers.IO, start = CoroutineStart.LAZY) {
        if (!Build.FINGERPRINT.contains("robolectric")) {
            runCatching {
                if (BuildConfig.DEBUG && BuildConfig.COSMETIC_A015_INTEGRATION) {
                    configureCosmeticTestDevice()
                }
                MobileAds.initialize(this@SudokuApplication)
            }
                .onFailure { exception ->
                    Log.w("SudokuApplication", "Mobile Ads initialisation failed", exception)
                }
        }
    }

    override fun onCreate() {
        super.onCreate()
        if (!Build.FINGERPRINT.contains("robolectric")) {
            playEnabled = runCatching { com.google.android.gms.games.PlayGamesSdk.initialize(this) }
                .onFailure { Log.w("PaperGames", "Play Games initialization unavailable") }.isSuccess
        }
        applicationScope.launch(Dispatchers.IO) { reminderNotificationManager.ensureChannel() }
        applicationScope.launch(Dispatchers.IO) {
            // Install the offline policy before publishing the partition or
            // starting any clients that can read from Firestore.
            if (!Build.FINGERPRINT.contains("robolectric")) configureFirestore()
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
                deletion.resume()
                if (playEnabled) applicationScope.launch {
                    partitionState.active.collectLatest { owner ->
                        if (owner != PartitionIds.GUEST) runCatching {
                            playProgress.save(owner, achievementsRepository.playHistory(owner))
                        }.onFailure {
                            if (it !is kotlinx.coroutines.CancellationException)
                                Log.w("PaperGames", "Local catch-up deferred")
                        }
                    }
                }
                pencils.start(connectivityMonitor)
                sight?.start()
                billing.start(connectivityMonitor)
                cloudSync.start()
                cosmetics.start(connectivityMonitor)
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

            // Keep the single local reminder schedule aligned with the active
            // owner. WorkManager itself survives restarts; this repairs work
            // that was never registered because permission or activity was
            // unavailable, without resetting an existing pending request.
            settingsRepository.activePartition
                .distinctUntilChanged()
                .collectLatest {
                    runCatching { reminderScheduler.recover(force = true) }
                        .onFailure { error ->
                            Log.w("SudokuApplication", "Reminder recovery failed", error)
                        }
                    runCatching { championshipNotificationScheduler.recover() }
                        .onFailure { error ->
                            Log.w("SudokuApplication", "Championship notification recovery failed", error)
                        }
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
            credits = { uid, refresh -> com.paper.sudoku.data.cloud.confirmedCredits(uid, refresh, settingsRepository) },
            partitionState = partitionState
        )
    }

    internal val deletion by lazy { com.paper.sudoku.data.auth.AccountDeletion(this) }
    val authRepository: GoogleAuthRepository by lazy { GoogleAuthRepository(closing = deletion.acceptedUid) }
    val accountOwner: StateFlow<String?> by lazy {
        authRepository.currentAccount
            .map { it?.uid }
            .stateIn(applicationScope, SharingStarted.Eagerly, authRepository.currentAccount.value?.uid)
    }
    private val inventoryClient by lazy {
        BuildConfig.PENCIL_ORIGIN.ifEmpty {
            if (BuildConfig.DEBUG && BuildConfig.APPLICATION_ID == "com.paper.sudoku.staging")
                BuildConfig.CHAMPIONSHIP_ORIGIN else ""
        }.takeIf { it.isNotEmpty() }?.let { ChampionshipApiClient(it, FirebaseContestIdentity(authRepository)) }
    }
    internal val dailyLogin by lazy {
        inventoryClient?.let { client ->
            com.paper.sudoku.data.repository.DailyLogin(pencils.owner, partitionState.active,
                connectivityMonitor.isOnline,
                visit = { uid -> client.request("/rewards/status", uid, "POST", org.json.JSONObject()) },
                claim = { uid, day -> client.request("/rewards/collect", uid, "POST",
                    org.json.JSONObject().put("expectedDay", day)) },
                refreshWallets = { uid -> refreshConsumables(uid) })
        }
    }
    internal fun refreshConsumables(uid: String) {
        if (uid != pencils.owner.value || uid != partitionState.current) return
        pencils.refresh()
        applicationScope.launch { sight?.refresh(uid) }
    }
    internal val consumables by lazy {
        sight?.let {
            com.paper.sudoku.data.repository.consumableBalances(pencils.owner, partitionState.active,
                pencils.balance, it.balances)
        }
    }
    internal val sight by lazy {
        inventoryClient?.let { client ->
            com.paper.sudoku.data.repository.SightWallet(java.io.File(noBackupFilesDir, "sight_assistance"),
                settingsRepository, pencils.owner, applicationScope) { uid, path, body ->
                client.request(path, uid, "POST", body).json
            }
        }
    }
    val pencils by lazy {
        val account = authRepository.currentAccount
        val owner = account.map { it?.uid }.stateIn(applicationScope, SharingStarted.Eagerly, account.value?.uid)
        PencilRepository(database.pencilDao(), owner, applicationScope, inventoryClient?.let { http ->
            { uid, path, body -> http.request(path, uid, "POST", body).json }
        }) { op ->
            when (op.geometry) {
                com.paper.sudoku.domain.model.BoardGeometry.MINI -> miniRepository.applied(op)
                com.paper.sudoku.domain.model.BoardGeometry.HEX -> hexRepository.applied(op)
                else -> false
            }
        }
    }
    val billing by lazy {
        val client = BuildConfig.PENCIL_ORIGIN.takeIf { it.isNotEmpty() }?.let {
            ChampionshipApiClient(it, FirebaseContestIdentity(authRepository))
        }
        PencilBilling(
            this,
            pencils,
            applicationScope,
            database.pencilPurchaseDao(),
            settingsRepository,
            accountOwner,
            redeemVault = client?.let { http ->
                { uid, token ->
                    http.request(
                        "/challenge-vault/redeem",
                        uid,
                        "POST",
                        JSONObject().put("token", token)
                    ).json.optBoolean("unlocked", false)
                }
            },
            recoverVault = client?.let { http ->
                { uid, token ->
                    http.request("/challenge-vault/recover", uid, "POST", JSONObject().put("token", token))
                        .json.optBoolean("unlocked", false)
                }
            }
        )
    }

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

    private fun configureCosmeticTestDevice() {
        if (Build.MANUFACTURER != "Nothing" || Build.MODEL != "A015") return
        // Ads SDK 25.5.0 test-device ID format. Never persist or log the device ID.
        // Only the SDK's isTestDevice check can authorize an integration request.
        val id = android.provider.Settings.Secure.getString(contentResolver,
            android.provider.Settings.Secure.ANDROID_ID)?.takeIf { it.isNotBlank() } ?: return
        val testId = java.security.MessageDigest.getInstance("MD5").digest(id.toByteArray())
            .joinToString("") { "%02X".format(it) }
        MobileAds.setRequestConfiguration(MobileAds.getRequestConfiguration().toBuilder()
            .setTestDeviceIds(listOf(testId)).build())
        val testMode = com.google.android.gms.ads.AdRequest.Builder().build().isTestDevice(this)
        Log.i("CosmeticIntegration", "SDK test-device mode: $testMode")
    }

    internal val cosmetics by lazy {
        val origin = if (BuildConfig.DEBUG && BuildConfig.COSMETIC_A015_INTEGRATION)
            "https://paper-sudoku-production.onrender.com" else BuildConfig.PENCIL_ORIGIN
        CosmeticEntitlementClient(settingsRepository, applicationScope, FirebaseContestIdentity(authRepository),
            origin, BuildConfig.COSMETIC_AD_UNIT_ID)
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
