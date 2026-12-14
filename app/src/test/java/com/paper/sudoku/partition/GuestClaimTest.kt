package com.paper.sudoku.partition

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.partition.GuestImportResult
import com.paper.sudoku.data.partition.LEGACY_MULTI_CLAIM_OWNER
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionManager
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * The signed-out guest partition is device state and can only be claimed by one
 * Google account. These tests cover the first claim, incremental imports,
 * duplicate suppression, cross-account refusal, restart persistence, an
 * interrupted import, concurrent account switches and the existing
 * account-to-account isolation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GuestClaimTest {

    private lateinit var database: AppDatabase
    private lateinit var file: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var state: PartitionState
    private lateinit var settings: SettingsRepository
    private lateinit var manager: PartitionManager
    private var now = 1_000L

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        file = File(context.cacheDir, "guest-claim-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        state = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        settings = SettingsRepository(
            dataStore = dataStore,
            clock = { now },
            partitionState = state
        )
        manager = PartitionManager(
            database = database,
            settingsRepository = settings,
            partitionState = state,
            clock = { now }
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
        database.close()
    }

    @Test
    fun `first import into A copies guest progress and claims the partition`() = runBlocking {
        seedGuestProgress()
        state.activate("uid-a")
        settings.setPlayerName("Account A")
        insertCompleted("uid-a", "level:EASY:9")

        val result = manager.importGuestInto("uid-a")

        assertEquals(GuestImportResult.IMPORTED, result)
        val claim = settings.guestClaim()
        assertNotNull(claim)
        assertEquals("uid-a", claim!!.ownerUid)
        assertEquals(now, claim.claimedAt)
        assertFalse(claim.pending)
        assertTrue(claim.isClaimed)
        assertEquals(3, claim.importedRecordCount)

        // A keeps its own row and gains the guest row; the guest partition is
        // untouched.
        assertEquals(
            setOf("level:EASY:9", "level:EASY:1"),
            database.completedGameDao().getAllForOwner("uid-a").map { it.sessionKey }.toSet()
        )
        assertEquals(2, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.dailyPuzzleDao().countForOwner("uid-a"))
        assertEquals(1, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
        assertEquals(1, database.gameSessionDao().getAllForOwner(PartitionIds.GUEST).size)
        assertEquals(1, database.dailyPuzzleDao().countForOwner(PartitionIds.GUEST))
        assertEquals("Account A", settings.playerProfile.first().name)
    }

    @Test
    fun `A imports newly earned guest progress later`() = runBlocking {
        seedGuestProgress()
        manager.importGuestInto("uid-a")

        insertGuestCompleted("level:EASY:2")
        now = 2_000L
        val result = manager.importGuestInto("uid-a")

        assertEquals(GuestImportResult.IMPORTED, result)
        assertEquals(2, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(2, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
        val claim = settings.guestClaim()!!
        assertEquals("uid-a", claim.ownerUid)
        assertEquals(1_000L, claim.claimedAt)
        assertEquals(2_000L, claim.lastImportedAt)
    }

    @Test
    fun `replaying an import never duplicates guest records`() = runBlocking {
        seedGuestProgress()
        manager.importGuestInto("uid-a")
        val firstCount = database.completedGameDao().getAllForOwner("uid-a").size
        val firstClaim = settings.guestClaim()!!

        val result = manager.importGuestInto("uid-a")

        assertEquals(GuestImportResult.NOTHING_NEW, result)
        assertEquals(firstCount, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.dailyPuzzleDao().countForOwner("uid-a"))
        assertEquals(firstClaim.importedRecordCount, settings.guestClaim()!!.importedRecordCount)
    }

    @Test
    fun `B cannot import guest data claimed by A`() = runBlocking {
        seedGuestProgress()
        manager.importGuestInto("uid-a")

        assertEquals(GuestImportResult.CLAIMED_BY_OTHER, manager.importGuestInto("uid-b"))
        assertTrue(database.completedGameDao().getAllForOwner("uid-b").isEmpty())
        assertTrue(database.gameSessionDao().getAllForOwner("uid-b").isEmpty())
        assertEquals(0, database.dailyPuzzleDao().countForOwner("uid-b"))
        assertEquals("uid-a", settings.guestClaim()!!.ownerUid)
    }

    @Test
    fun `C cannot import guest data claimed by A`() = runBlocking {
        seedGuestProgress()
        manager.importGuestInto("uid-a")

        assertEquals(GuestImportResult.CLAIMED_BY_OTHER, manager.importGuestInto("uid-c"))
        assertTrue(database.completedGameDao().getAllForOwner("uid-c").isEmpty())
        assertEquals("uid-a", settings.guestClaim()!!.ownerUid)
    }

    @Test
    fun `signing out deletes neither guest nor account data`() = runBlocking {
        seedGuestProgress()
        manager.importGuestInto("uid-a")
        val claimedAt = settings.guestClaim()!!.claimedAt

        state.activate(null)

        assertEquals(1, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.dailyPuzzleDao().countForOwner("uid-a"))
        assertEquals("uid-a", settings.guestClaim()!!.ownerUid)
        assertEquals(claimedAt, settings.guestClaim()!!.claimedAt)
    }

    @Test
    fun `app restart preserves guest ownership`() = runBlocking {
        seedGuestProgress()
        manager.importGuestInto("uid-a")

        // Same persisted stores, fresh repositories as after a cold start.
        val restartedSettings = SettingsRepository(
            dataStore = dataStore,
            clock = { now },
            partitionState = PartitionState("uid-b", initiallyReady = true)
        )
        val restartedManager = PartitionManager(
            database = database,
            settingsRepository = restartedSettings,
            partitionState = PartitionState("uid-b", initiallyReady = true)
        )

        val claim = restartedSettings.guestClaim()
        assertNotNull(claim)
        assertEquals("uid-a", claim!!.ownerUid)
        assertTrue(claim.isClaimed)
        assertEquals("uid-a", restartedManager.guestClaimOwner())
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
    }

    @Test
    fun `an interrupted import is a resumable reservation not a successful claim`() = runBlocking {
        seedGuestProgress()
        // Simulate the process dying after the reservation but before the copy.
        val reservation = settings.beginGuestClaim("uid-a")
        assertNotNull(reservation)
        assertNull(reservation!!.claimedAt)
        assertTrue(reservation.pending)
        assertFalse(reservation.isClaimed)

        val result = manager.importGuestInto("uid-a")

        assertEquals(GuestImportResult.IMPORTED, result)
        assertTrue(settings.guestClaim()!!.isClaimed)
    }

    @Test
    fun `a copy failure after reservation never leaves a successful claim`() = runBlocking {
        seedGuestProgress()
        settings.beginGuestClaim("uid-a")
        // Force the copy transaction to fail after the reservation exists.
        database.openHelper.writableDatabase.execSQL("DROP TABLE daily_puzzles")

        runCatching { manager.importGuestInto("uid-a") }

        val claim = settings.guestClaim()
        assertNotNull(claim)
        assertNull(claim!!.claimedAt)
        assertTrue(claim.pending)
        assertFalse(claim.isClaimed)
    }

    @Test
    fun `concurrent imports for two accounts produce exactly one owner`() = runBlocking {
        seedGuestProgress()

        val results = coroutineScope {
            listOf("uid-a", "uid-b").map { uid ->
                async(Dispatchers.Default) { manager.importGuestInto(uid) }
            }.awaitAll()
        }

        assertEquals(1, results.count { it == GuestImportResult.IMPORTED })
        assertEquals(1, results.count { it == GuestImportResult.CLAIMED_BY_OTHER })
        val owner = settings.guestClaim()!!.ownerUid
        assertTrue(owner == "uid-a" || owner == "uid-b")
        val other = if (owner == "uid-a") "uid-b" else "uid-a"
        assertEquals(1, database.completedGameDao().getAllForOwner(owner).size)
        assertTrue(database.completedGameDao().getAllForOwner(other).isEmpty())
        assertEquals(1, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
    }

    @Test
    fun `account to account isolation survives a guest import`() = runBlocking {
        seedGuestProgress()
        insertCompleted("uid-b", "level:EASY:7")

        manager.importGuestInto("uid-a")

        assertEquals(
            listOf("level:EASY:7"),
            database.completedGameDao().getAllForOwner("uid-b").map { it.sessionKey }
        )
        assertTrue(
            database.completedGameDao().getAllForOwner("uid-a")
                .none { it.sessionKey == "level:EASY:7" }
        )
        assertEquals("uid-a", settings.guestClaim()!!.ownerUid)
    }

    @Test
    fun `a legacy guest already copied into one account is attributed to it`() = runBlocking {
        seedGuestProgress()
        // The pre-claim build copied the guest row verbatim into uid-a.
        insertCompleted("uid-a", "level:EASY:1")

        PartitionManager(
            database = database,
            settingsRepository = settings,
            partitionState = state,
            clock = { now }
        ).initialize(null)

        val claim = settings.guestClaim()
        assertNotNull(claim)
        assertEquals("uid-a", claim!!.ownerUid)
        assertTrue(claim.isClaimed)
        assertFalse(manager.shouldOfferGuestImport("uid-a"))
        // The replay fills in guest rows the legacy copy missed, but the
        // already-imported completion is never duplicated.
        manager.importGuestInto("uid-a")
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-a").size)
        assertEquals(1, database.dailyPuzzleDao().countForOwner("uid-a"))
    }

    @Test
    fun `a legacy guest copied into two accounts blocks every account`() = runBlocking {
        seedGuestProgress()
        insertCompleted("uid-a", "level:EASY:1")
        insertCompleted("uid-b", "level:EASY:1")

        PartitionManager(
            database = database,
            settingsRepository = settings,
            partitionState = state,
            clock = { now }
        ).initialize(null)

        assertEquals(LEGACY_MULTI_CLAIM_OWNER, settings.guestClaim()!!.ownerUid)
        assertEquals(GuestImportResult.CLAIMED_BY_OTHER, manager.importGuestInto("uid-a"))
        assertEquals(GuestImportResult.CLAIMED_BY_OTHER, manager.importGuestInto("uid-c"))
        assertTrue(database.completedGameDao().getAllForOwner("uid-c").isEmpty())
        assertFalse(manager.shouldOfferGuestImport("uid-a"))
    }

    private suspend fun seedGuestProgress() {
        state.activate(null)
        settings.setPlayerName("Guest player")
        insertGuestCompleted("level:EASY:1")
        database.gameSessionDao().insertIfAbsent(
            GameSessionEntity(
                ownerUid = PartitionIds.GUEST,
                sessionKey = "level:EASY:1",
                mode = "LEVEL",
                puzzleId = 1,
                dailyDate = null,
                difficulty = "EASY",
                level = 1,
                initialGrid = "grid",
                solution = "solution",
                playerGrid = "player",
                notes = "",
                hintedCells = "",
                lockedCells = "",
                mistakes = 1,
                hintsUsed = 0,
                elapsedMillis = 3_000,
                status = "IN_PROGRESS",
                startedAt = 100,
                updatedAt = 200
            )
        )
        database.dailyPuzzleDao().insertIfAbsent(
            DailyPuzzleEntity(
                date = "2026-12-14",
                ownerUid = PartitionIds.GUEST,
                puzzle = "grid",
                solution = "solution",
                difficulty = "EASY",
                seed = 7,
                generatedAt = 100
            )
        )
    }

    private suspend fun insertGuestCompleted(key: String) =
        insertCompleted(PartitionIds.GUEST, key)

    private suspend fun insertCompleted(owner: String, key: String) {
        database.completedGameDao().insertIfAbsent(
            CompletedGameEntity(
                ownerUid = owner,
                sessionKey = key,
                puzzleId = null,
                difficulty = "EASY",
                level = key.substringAfterLast(':').toIntOrNull(),
                dailyDate = null,
                isDaily = false,
                durationMillis = 60_000,
                mistakes = 0,
                hintsUsed = 0,
                completedAt = now,
                wasPerfect = true,
                score = 100
            )
        )
    }
}
