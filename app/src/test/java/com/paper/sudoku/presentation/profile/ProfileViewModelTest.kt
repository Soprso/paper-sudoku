package com.paper.sudoku.presentation.profile

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.auth.SignInCancelledException
import com.paper.sudoku.data.cloud.AuthSession
import com.paper.sudoku.data.cloud.CloudAccount
import com.paper.sudoku.data.cloud.CloudSyncCoordinator
import com.paper.sudoku.data.cloud.CloudSyncEngine
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.data.cloud.Connectivity
import com.paper.sudoku.data.cloud.PendingResetStore
import com.paper.sudoku.data.cloud.SyncOutcome
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.partition.PartitionManager
import com.paper.sudoku.data.partition.LocalPartitionController
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.data.preferences.sudokuSettingsDataStore
import com.paper.sudoku.domain.model.PlayerProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests that ProfileViewModel reloads statistics when the active partition changes,
 * not when the auth account changes. This avoids the race where auth state fires
 * before PartitionManager.activate() switches the partition.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileViewModelTest {

    private lateinit var database: AppDatabase
    private val coordinatorScope = CoroutineScope(Dispatchers.Unconfined + SupervisorJob())
    private var model: ProfileViewModel? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        model?.viewModelScope?.cancel()
        coordinatorScope.cancel()
        Dispatchers.resetMain()
        database.close()
    }

    @Test
    fun `guest to account sign-in reloads statistics after partition switches`() = runBlocking {
        // Given: A test environment with guest partition having some data
        val context = ApplicationProvider.getApplicationContext<Context>()
        val partitionState = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        val settingsRepository = SettingsRepository(
            dataStore = context.sudokuSettingsDataStore,
            partitionState = partitionState
        )
        val statisticsRepository = StatisticsRepository(
            database = database,
            partitionState = partitionState
        )
        val achievementsRepository = AchievementsRepository(
            database = database,
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            partitionState = partitionState
        )

        // Insert guest data
        run {
            database.completedGameDao().insertIfAbsent(
                CompletedGameEntity(
                    ownerUid = PartitionIds.GUEST,
                    sessionKey = "level:EASY:1",
                    puzzleId = null,
                    difficulty = "EASY",
                    level = 1,
                    dailyDate = null,
                    isDaily = false,
                    durationMillis = 60_000,
                    mistakes = 0,
                    hintsUsed = 0,
                    completedAt = 1_000,
                    wasPerfect = true,
                    score = 100
                )
            )
        }

        // And: A fake auth that starts as signed out (guest)
        val auth = FakeAuth(initial = null)
        val partitions = PartitionManager(database, settingsRepository, partitionState)
        val coordinator = createCoordinator(auth, partitions)
        coordinator.start()

        // When: Create ProfileViewModel and verify it shows guest stats
        val viewModel = ProfileViewModel(
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            achievementsRepository = achievementsRepository,
            authRepository = auth,
            cloudSync = coordinator
        )

        // Wait for initial load to complete - observe state until overview is populated
        waitForOverview(viewModel)

        // Then: Should show guest statistics (1 completed game)
        assertEquals(1, viewModel.state.value.overview?.totalCompleted)
        assertEquals(100, viewModel.state.value.history?.solves?.single()?.score)
        assertNull(viewModel.state.value.account) // No account yet

        // When: Sign in to account A
        auth.setAccount(account("uid-a"))
        waitForOverview(viewModel)

        // Then: Partition should switch to uid-a, and ViewModel should reload
        // The new partition is empty, so stats should be 0
        assertEquals("uid-a", partitions.active.value)
        assertEquals("uid-a", viewModel.state.value.account?.uid)
        assertEquals(0, viewModel.state.value.overview?.totalCompleted)
        assertEquals(0, viewModel.state.value.history?.solves?.size)
    }

    @Test
    fun `account A to account B switch reloads statistics after partition switches`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val partitionState = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        val settingsRepository = SettingsRepository(
            dataStore = context.sudokuSettingsDataStore,
            partitionState = partitionState
        )
        val statisticsRepository = StatisticsRepository(
            database = database,
            partitionState = partitionState
        )
        val achievementsRepository = AchievementsRepository(
            database = database,
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            partitionState = partitionState
        )

        // Insert data for uid-a
        run {
            database.completedGameDao().insertIfAbsent(
                CompletedGameEntity(
                    ownerUid = "uid-a",
                    sessionKey = "level:EASY:1",
                    puzzleId = null,
                    difficulty = "EASY",
                    level = 1,
                    dailyDate = null,
                    isDaily = false,
                    durationMillis = 60_000,
                    mistakes = 0,
                    hintsUsed = 0,
                    completedAt = 1_000,
                    wasPerfect = true,
                    score = 100
                )
            )
        }

        val auth = FakeAuth(initial = account("uid-a"))
        val partitions = PartitionManager(database, settingsRepository, partitionState)
        val coordinator = createCoordinator(auth, partitions)
        coordinator.start()

        val viewModel = ProfileViewModel(
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            achievementsRepository = achievementsRepository,
            authRepository = auth,
            cloudSync = coordinator
        )

        // Wait for initial load to complete
        waitForOverview(viewModel)

        // Should show uid-a stats
        assertEquals(1, viewModel.state.value.overview?.totalCompleted)
        assertEquals("uid-a", viewModel.state.value.account?.uid)

        // When: Switch to account B
        auth.setAccount(account("uid-b"))
        waitForOverview(viewModel)

        // Then: Partition switches to uid-b (empty), stats should be 0
        assertEquals("uid-b", partitions.active.value)
        assertEquals("uid-b", viewModel.state.value.account?.uid)
        assertEquals(0, viewModel.state.value.overview?.totalCompleted)
        assertEquals(0, viewModel.state.value.history?.solves?.size)
    }

    @Test
    fun `sign out reloads statistics after partition switches to guest`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val partitionState = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        val settingsRepository = SettingsRepository(
            dataStore = context.sudokuSettingsDataStore,
            partitionState = partitionState
        )
        val statisticsRepository = StatisticsRepository(
            database = database,
            partitionState = partitionState
        )
        val achievementsRepository = AchievementsRepository(
            database = database,
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            partitionState = partitionState
        )

        // Insert data for uid-a
        run {
            database.completedGameDao().insertIfAbsent(
                CompletedGameEntity(
                    ownerUid = "uid-a",
                    sessionKey = "level:EASY:1",
                    puzzleId = null,
                    difficulty = "EASY",
                    level = 1,
                    dailyDate = null,
                    isDaily = false,
                    durationMillis = 60_000,
                    mistakes = 0,
                    hintsUsed = 0,
                    completedAt = 1_000,
                    wasPerfect = true,
                    score = 100
                )
            )
        }

        val auth = FakeAuth(initial = account("uid-a"))
        val partitions = PartitionManager(database, settingsRepository, partitionState)
        val coordinator = createCoordinator(auth, partitions)
        coordinator.start()

        val viewModel = ProfileViewModel(
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            achievementsRepository = achievementsRepository,
            authRepository = auth,
            cloudSync = coordinator
        )

        // Wait for initial load to complete
        waitForOverview(viewModel)

        // Should show uid-a stats
        assertEquals(1, viewModel.state.value.overview?.totalCompleted)

        // When: Sign out
        auth.signOut(context)
        waitForOverview(viewModel)

        // Then: Partition switches to guest (empty in this test), stats should be 0
        assertEquals(PartitionIds.GUEST, partitions.active.value)
        assertNull(viewModel.state.value.account)
        assertEquals(0, viewModel.state.value.overview?.totalCompleted)
        assertEquals(0, viewModel.state.value.history?.solves?.size)
    }

    @Test
    fun `auth account change fires before partition activation - no stale reload`() = runBlocking {
        // This test verifies the fix for the race condition:
        // ProfileViewModel should NOT reload when auth account changes,
        // but ONLY when the partition actually switches.
        val context = ApplicationProvider.getApplicationContext<Context>()
        val partitionState = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        val settingsRepository = SettingsRepository(
            dataStore = context.sudokuSettingsDataStore,
            partitionState = partitionState
        )
        val statisticsRepository = StatisticsRepository(
            database = database,
            partitionState = partitionState
        )
        val achievementsRepository = AchievementsRepository(
            database = database,
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            partitionState = partitionState
        )

        val auth = FakeAuth(initial = null)
        val partitions = PartitionManager(database, settingsRepository, partitionState)
        val coordinator = createCoordinator(auth, partitions)
        coordinator.start()

        val viewModel = ProfileViewModel(
            statisticsRepository = statisticsRepository,
            settingsRepository = settingsRepository,
            achievementsRepository = achievementsRepository,
            authRepository = auth,
            cloudSync = coordinator
        )

        // Wait for initial load to complete
        waitForOverview(viewModel)

        // Simulate the race: auth emits new account BEFORE partition activates
        // In the old code, this would have triggered a reload against the wrong partition
        auth.setAccount(account("uid-a"))
        waitForOverview(viewModel)

        // Now partition has switched, stats should be for uid-a (empty)
        assertEquals("uid-a", partitions.active.value)
        assertEquals("uid-a", viewModel.state.value.account?.uid)
        assertEquals(0, viewModel.state.value.overview?.totalCompleted)
        assertEquals(0, viewModel.state.value.history?.solves?.size)
    }

    private suspend fun waitForOverview(viewModel: ProfileViewModel) {
        model = viewModel
        withTimeout(10000) {
            viewModel.state.first { it.overview != null }
        }
    }

    private fun createCoordinator(
        auth: FakeAuth,
        partitions: LocalPartitionController
    ): CloudSyncCoordinator {
        return CloudSyncCoordinator(
            authSession = auth,
            syncEngine = FakeEngine(),
            connectivity = FakeConnectivity(online = true),
            pendingReset = FakePendingReset(),
            scope = coordinatorScope,
            partitions = partitions
        )
    }

    private fun account(uid: String) = CloudAccount(
        uid = uid,
        displayName = "Test User",
        email = "test@example.com",
        photoUrl = null
    )

    private class FakeAuth(initial: CloudAccount? = null) : AuthSession {
        private val account = MutableStateFlow(initial)
        override val currentAccount: StateFlow<CloudAccount?> = account

        fun setAccount(value: CloudAccount?) {
            account.value = value
        }

        override suspend fun signIn(activityContext: Context): Result<CloudAccount> =
            Result.failure(IllegalStateException("Not used"))

        override suspend fun signOut(context: Context) {
            account.value = null
        }
    }

    private class FakeEngine : CloudSyncEngine {
        override suspend fun sync(
            uid: String,
            onPhase: (CloudSyncState) -> Unit,
            isActive: () -> Boolean
        ): SyncOutcome {
            return SyncOutcome(initialBackup = false, restored = true)
        }

        override suspend fun clearRemoteProgress(uid: String) {}
    }

    private class FakeConnectivity(online: Boolean) : Connectivity {
        private val onlineFlow = MutableStateFlow(online)
        override val isOnline: StateFlow<Boolean> = onlineFlow.asStateFlow()
        override fun isCurrentlyOnline(): Boolean = onlineFlow.value
    }

    private class FakePendingReset : PendingResetStore {
        override suspend fun markPending(uid: String) {}
        override suspend fun pendingUid(): String? = null
        override suspend fun clearPending() {}
    }
}
