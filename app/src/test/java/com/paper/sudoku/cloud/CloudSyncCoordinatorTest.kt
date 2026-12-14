package com.paper.sudoku.cloud

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Lifecycle checks for the optional backup coordinator using small fakes.
 *
 * They prove the cloud feature is strictly additive: signed out it never calls
 * the engine, offline work waits for connectivity, and signing out leaves the
 * local database untouched.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CloudSyncCoordinatorTest {

    private lateinit var database: AppDatabase
    private lateinit var coordinatorScope: CoroutineScope

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        if (::coordinatorScope.isInitialized) coordinatorScope.cancel()
        database.close()
    }

    @Test
    fun `signed out play never touches the cloud`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine()
        val coordinator = coordinator(auth, engine)
        coordinator.start()
        runCurrent()

        database.completedGameDao().insertIfAbsent(completedGame("level:EASY:1"))

        coordinator.requestSync(force = true)
        runCurrent()

        assertEquals(CloudSyncState.SignedOut, coordinator.state.value)
        assertTrue(engine.syncedUids.isEmpty())
        assertEquals(1, database.completedGameDao().getAll().size)
    }

    @Test
    fun `sign in starts the initial backup and reaches fully synchronized`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine()
        val coordinator = coordinator(auth, engine)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-1"))
        advanceUntilIdle()

        assertEquals(coordinator.state.value.toString(), listOf("uid-1"), engine.syncedUids)
        assertEquals(CloudSyncState.FullySynchronized, coordinator.state.value)
    }

    @Test
    fun `offline sign in queues the backup and resumes on reconnect`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine()
        val connectivity = FakeConnectivity(online = false)
        val coordinator = coordinator(auth, engine, connectivity)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-1"))
        runCurrent()

        assertEquals(CloudSyncState.OfflinePending, coordinator.state.value)
        assertTrue(engine.syncedUids.isEmpty())

        connectivity.setOnline(true)
        runCurrent()
        advanceUntilIdle()

        assertEquals(listOf("uid-1"), engine.syncedUids)
        assertEquals(CloudSyncState.FullySynchronized, coordinator.state.value)
    }

    @Test
    fun `a failed merge reports a calm failure and keeps local data`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine().apply { failNext = IllegalStateException("network down") }
        val coordinator = coordinator(auth, engine)
        coordinator.start()
        runCurrent()

        database.completedGameDao().insertIfAbsent(completedGame("daily:2026-12-14"))
        auth.setAccount(account("uid-1"))
        advanceUntilIdle()

        val state = coordinator.state.value
        assertTrue(state is CloudSyncState.Failed)
        assertEquals(1, database.completedGameDao().getAll().size)
    }

    @Test
    fun `the profile card reflects signing in and cancelling`() = runTest {
        val auth = FakeAuth()
        val coordinator = coordinator(auth, FakeEngine())
        coordinator.start()
        runCurrent()

        assertEquals(CloudSyncState.SignedOut, coordinator.state.value)

        coordinator.onSignInStarted()
        assertEquals(CloudSyncState.SigningIn, coordinator.state.value)

        coordinator.onSignInFailed()
        assertEquals(CloudSyncState.SignedOut, coordinator.state.value)
    }

    @Test
    fun `sign out keeps local progress and every cloud document`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val auth = FakeAuth()
        val engine = FakeEngine()
        val coordinator = coordinator(auth, engine)
        coordinator.start()
        runCurrent()

        database.completedGameDao().insertIfAbsent(completedGame("level:MEDIUM:2"))
        auth.setAccount(account("uid-1"))
        advanceUntilIdle()
        assertEquals(1, engine.syncedUids.size)

        auth.signOut(context)
        advanceUntilIdle()

        assertEquals(CloudSyncState.SignedOut, coordinator.state.value)
        assertEquals(1, database.completedGameDao().getAll().size)
        assertTrue(engine.clearedUids.isEmpty())
    }

    @Test
    fun `an explicit statistics reset is mirrored to the cloud`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine()
        val coordinator = coordinator(auth, engine)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-1"))
        advanceUntilIdle()

        coordinator.clearCloudProgress()
        advanceUntilIdle()

        assertEquals(listOf("uid-1"), engine.clearedUids)
    }

    @Test
    fun `a reset made offline is applied before the next merge`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine()
        val connectivity = FakeConnectivity(online = false)
        val pending = FakePendingReset()
        val coordinator = coordinator(auth, engine, connectivity, pending)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-1"))
        runCurrent()
        coordinator.clearCloudProgress()
        runCurrent()

        assertTrue(engine.clearedUids.isEmpty())
        assertEquals("uid-1", pending.pendingUid())

        connectivity.setOnline(true)
        runCurrent()
        advanceUntilIdle()

        assertEquals(listOf("uid-1"), engine.clearedUids)
        assertTrue(engine.syncedUids.contains("uid-1"))
        assertEquals(null, pending.pendingUid())
    }

    @Test
    fun `a pending reset for one account is never applied to another`() = runTest {
        val auth = FakeAuth()
        val engine = FakeEngine()
        val connectivity = FakeConnectivity(online = false)
        val pending = FakePendingReset()
        val coordinator = coordinator(auth, engine, connectivity, pending)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-1"))
        runCurrent()
        coordinator.clearCloudProgress()
        runCurrent()

        auth.setAccount(account("uid-2"))
        connectivity.setOnline(true)
        runCurrent()
        advanceUntilIdle()

        assertTrue(engine.clearedUids.isEmpty())
        assertEquals("uid-1", pending.pendingUid())
        assertTrue(engine.syncedUids.contains("uid-2"))
    }

    private fun TestScope.coordinator(
        auth: FakeAuth,
        engine: FakeEngine,
        connectivity: FakeConnectivity = FakeConnectivity(online = true),
        pendingReset: FakePendingReset = FakePendingReset()
    ): CloudSyncCoordinator {
        coordinatorScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        return CloudSyncCoordinator(
            authSession = auth,
            syncEngine = engine,
            connectivity = connectivity,
            pendingReset = pendingReset,
            scope = coordinatorScope
        )
    }

    private fun account(uid: String) = CloudAccount(
        uid = uid,
        displayName = "Grace Hopper",
        email = "grace@example.com",
        photoUrl = null
    )

    private fun completedGame(key: String) = CompletedGameEntity(
        id = 0,
        sessionKey = key,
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

    private class FakeAuth(initial: CloudAccount? = null) : AuthSession {
        private val account = MutableStateFlow(initial)
        override val currentAccount: StateFlow<CloudAccount?> = account

        fun setAccount(value: CloudAccount?) {
            account.value = value
        }

        override suspend fun signIn(activityContext: Context): Result<CloudAccount> =
            Result.failure(IllegalStateException("Not used in this test"))

        override suspend fun signOut(context: Context) {
            account.value = null
        }
    }

    private class FakeEngine : CloudSyncEngine {
        val syncedUids = mutableListOf<String>()
        val clearedUids = mutableListOf<String>()
        var failNext: Exception? = null

        override suspend fun sync(
            uid: String,
            onPhase: (CloudSyncState) -> Unit,
            isActive: () -> Boolean
        ): SyncOutcome {
            onPhase(CloudSyncState.Synchronizing)
            failNext?.let { error ->
                failNext = null
                throw error
            }
            syncedUids += uid
            return SyncOutcome(initialBackup = syncedUids.size == 1, restored = false)
        }

        override suspend fun clearRemoteProgress(uid: String) {
            clearedUids += uid
        }
    }

    private class FakeConnectivity(online: Boolean) : Connectivity {
        private val onlineFlow = MutableStateFlow(online)
        override val isOnline: Flow<Boolean> = onlineFlow

        override fun isCurrentlyOnline(): Boolean = onlineFlow.value

        fun setOnline(value: Boolean) {
            onlineFlow.value = value
        }
    }

    private class FakePendingReset : PendingResetStore {
        private var uid: String? = null

        override suspend fun markPending(uid: String) {
            this.uid = uid
        }

        override suspend fun pendingUid(): String? = uid

        override suspend fun clearPending() {
            uid = null
        }
    }
}
