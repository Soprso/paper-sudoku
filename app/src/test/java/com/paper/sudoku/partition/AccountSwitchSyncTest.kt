package com.paper.sudoku.partition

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
import com.paper.sudoku.data.cloud.StaleSyncException
import com.paper.sudoku.data.cloud.SyncOutcome
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.partition.GuestImportResult
import com.paper.sudoku.data.partition.LocalPartitionController
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Proves the account lifecycle is bound to the local partition:
 * sign-in selects the account partition, sign-out returns to guest without
 * deleting anything, guest import requires an explicit choice, and an in-flight
 * merge for A cannot write after the active account switches to B.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AccountSwitchSyncTest {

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
    fun `sign in selects the account partition and syncs only that UID`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = false)
        val engine = RecordingEngine()
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-a"))
        advanceUntilIdle()

        assertEquals("uid-a", partitions.active.value)
        assertEquals(listOf("uid-a"), engine.completedUids)
        assertEquals(CloudSyncState.FullySynchronized, coordinator.state.value)
    }

    @Test
    fun `signing out returns to guest and deletes no local progress`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = false)
        val coordinator = coordinator(auth, RecordingEngine(), partitions)
        coordinator.start()
        runCurrent()

        database.completedGameDao().insertIfAbsent(completed("uid-a", "level:EASY:1"))
        auth.setAccount(account("uid-a"))
        advanceUntilIdle()

        val context = ApplicationProvider.getApplicationContext<Context>()
        auth.signOut(context)
        advanceUntilIdle()

        assertEquals(PartitionIds.GUEST, partitions.active.value)
        assertEquals(CloudSyncState.SignedOut, coordinator.state.value)
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-a").size)
    }

    @Test
    fun `guest progress requires an explicit choice before the first merge`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = true)
        val engine = RecordingEngine()
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-a"))
        advanceUntilIdle()

        assertEquals("uid-a", coordinator.guestImportPrompt.value?.uid)
        assertTrue(engine.completedUids.isEmpty())

        coordinator.keepGuestSeparate()
        advanceUntilIdle()

        assertNull(coordinator.guestImportPrompt.value)
        assertTrue(partitions.resolved.contains("uid-a"))
        assertEquals(listOf("uid-a"), engine.completedUids)
    }

    @Test
    fun `importing guest progress copies it and then syncs`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = true)
        val engine = RecordingEngine()
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-a"))
        advanceUntilIdle()
        coordinator.importGuestData()
        advanceUntilIdle()

        assertEquals(listOf("uid-a"), partitions.imported)
        assertEquals(listOf("uid-a"), engine.completedUids)
        assertTrue(partitions.resolved.contains("uid-a"))
    }

    @Test
    fun `the guest owner imports new progress without another prompt`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = true, claimOwner = "uid-a")
        val engine = RecordingEngine()
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-a"))
        advanceUntilIdle()

        assertNull(coordinator.guestImportPrompt.value)
        assertNull(coordinator.guestClaimNotice.value)
        assertEquals(listOf("uid-a"), partitions.imported)
        assertEquals(listOf("uid-a"), engine.completedUids)

        // New guest progress earned after the claim is imported only for A.
        partitions.hasGuestData = true
        auth.signOut(ApplicationProvider.getApplicationContext())
        advanceUntilIdle()
        auth.setAccount(account("uid-a"))
        advanceUntilIdle()

        assertEquals(listOf("uid-a", "uid-a"), partitions.imported)
        assertEquals("uid-a", partitions.claimOwner)
    }

    @Test
    fun `a different account is told the guest partition is already owned`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = true, claimOwner = "uid-a")
        val engine = RecordingEngine()
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-b"))
        advanceUntilIdle()

        assertNull(coordinator.guestImportPrompt.value)
        assertEquals("uid-b", coordinator.guestClaimNotice.value?.uid)
        assertEquals("uid-a", partitions.claimOwner)
        assertEquals(listOf("uid-b"), engine.completedUids)

        // The notice is only recorded once the player acknowledges it.
        assertFalse(partitions.notices.contains("uid-b"))
        coordinator.dismissGuestClaimNotice()
        advanceUntilIdle()
        assertNull(coordinator.guestClaimNotice.value)
        assertTrue(partitions.notices.contains("uid-b"))
        assertTrue(partitions.imported.isEmpty())
    }

    @Test
    fun `an in flight A sync cannot complete after switching to B`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = false)
        val engine = RecordingEngine()
        engine.onSync = { uid ->
            if (uid == "uid-a") auth.setAccount(account("uid-b"))
        }
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-a"))
        advanceUntilIdle()

        assertEquals("uid-b", partitions.active.value)
        assertEquals(listOf("uid-a", "uid-b"), engine.attemptedUids)
        assertEquals(listOf("uid-b"), engine.completedUids)
        assertEquals(CloudSyncState.FullySynchronized, coordinator.state.value)
    }

    @Test
    fun `a persisted session at process start selects its own partition`() = runTest {
        val auth = FakeAuth(initial = account("uid-a"))
        val partitions = FakePartitions(hasGuestData = false)
        val engine = RecordingEngine()
        val coordinator = coordinator(auth, engine, partitions)
        coordinator.start()
        advanceUntilIdle()

        assertEquals("uid-a", partitions.active.value)
        assertTrue(engine.completedUids.contains("uid-a"))
        assertTrue(engine.completedUids.all { it == "uid-a" })
    }

    @Test
    fun `a pending reset for A is never applied while B is active`() = runTest {
        val auth = FakeAuth()
        val partitions = FakePartitions(hasGuestData = false)
        val engine = RecordingEngine()
        val pending = FakePendingReset()
        val coordinator = coordinator(auth, engine, partitions, pending)
        coordinator.start()
        runCurrent()

        auth.setAccount(account("uid-a"))
        advanceUntilIdle()
        coordinator.clearCloudProgress()
        advanceUntilIdle()
        assertEquals(listOf("uid-a"), engine.clearedUids)

        // A marker left over for A must not run for B.
        pending.uid = "uid-a"
        auth.setAccount(account("uid-b"))
        advanceUntilIdle()

        assertEquals(listOf("uid-a"), engine.clearedUids)
        assertEquals("uid-a", pending.uid)
        assertEquals("uid-b", partitions.active.value)
    }

    private fun TestScope.coordinator(
        auth: FakeAuth,
        engine: RecordingEngine,
        partitions: FakePartitions,
        pending: FakePendingReset = FakePendingReset()
    ): CloudSyncCoordinator {
        coordinatorScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + SupervisorJob())
        return CloudSyncCoordinator(
            authSession = auth,
            syncEngine = engine,
            connectivity = FakeConnectivity(online = true),
            pendingReset = pending,
            scope = coordinatorScope,
            partitions = partitions
        )
    }

    private fun account(uid: String) = CloudAccount(
        uid = uid,
        displayName = "Grace Hopper",
        email = "grace@example.com",
        photoUrl = null
    )

    private fun completed(owner: String, key: String) = CompletedGameEntity(
        ownerUid = owner,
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

    private class FakePartitions(
        var hasGuestData: Boolean,
        var claimOwner: String? = null
    ) : LocalPartitionController {
        private val state = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        val resolved = mutableSetOf<String>()
        val imported = mutableListOf<String>()
        val notices = mutableSetOf<String>()

        override val active: StateFlow<String> = state.active

        override suspend fun awaitReady() = state.awaitReady()

        override fun activate(uid: String?) = state.activate(uid)

        override suspend fun guestDataAvailable(): Boolean = hasGuestData

        override suspend fun guestClaimOwner(): String? = claimOwner

        override suspend fun shouldOfferGuestImport(uid: String): Boolean =
            claimOwner == null && hasGuestData && uid !in resolved

        override suspend fun shouldShowGuestClaimNotice(uid: String): Boolean =
            claimOwner != null && claimOwner != uid && hasGuestData && uid !in notices

        override suspend fun markGuestClaimNoticeSeen(uid: String) {
            notices += uid
        }

        override suspend fun importGuestInto(uid: String): GuestImportResult {
            val owner = claimOwner
            if (owner != null && owner != uid) return GuestImportResult.CLAIMED_BY_OTHER
            claimOwner = uid
            imported += uid
            resolved += uid
            hasGuestData = false
            return GuestImportResult.IMPORTED
        }

        override suspend fun markGuestImportResolved(uid: String) {
            resolved += uid
        }
    }

    private class RecordingEngine : CloudSyncEngine {
        val attemptedUids = mutableListOf<String>()
        val completedUids = mutableListOf<String>()
        val clearedUids = mutableListOf<String>()
        var onSync: (String) -> Unit = {}

        override suspend fun sync(
            uid: String,
            onPhase: (CloudSyncState) -> Unit,
            isActive: () -> Boolean
        ): SyncOutcome {
            attemptedUids += uid
            onPhase(CloudSyncState.Synchronizing)
            onSync(uid)
            if (!isActive()) throw StaleSyncException(uid)
            completedUids += uid
            return SyncOutcome(initialBackup = false, restored = true)
        }

        override suspend fun clearRemoteProgress(uid: String) {
            clearedUids += uid
        }
    }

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

    private class FakeConnectivity(online: Boolean) : Connectivity {
        private val onlineFlow = MutableStateFlow(online)
        override val isOnline: Flow<Boolean> = onlineFlow
        override fun isCurrentlyOnline(): Boolean = onlineFlow.value
    }

    private class FakePendingReset : PendingResetStore {
        var uid: String? = null
        override suspend fun markPending(uid: String) {
            this.uid = uid
        }

        override suspend fun pendingUid(): String? = uid

        override suspend fun clearPending() {
            uid = null
        }
    }
}
