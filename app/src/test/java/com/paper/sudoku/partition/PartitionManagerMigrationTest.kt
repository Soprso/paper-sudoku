package com.paper.sudoku.partition

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.entity.DailyPuzzleEntity
import com.paper.sudoku.data.entity.GameSessionEntity
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionManager
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.UUID

/**
 * Covers the hand-off from the pre-partition database to the account that owned
 * the device before the upgrade.
 *
 * The DataStore ownership migration and the Room re-attribution run in two
 * separate stores, so the hand-off is retried on the next launch if the process
 * dies in between. Re-running it must not keep stealing genuinely new guest
 * progress.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PartitionManagerMigrationTest {

    private lateinit var database: AppDatabase
    private lateinit var file: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var settings: SettingsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        file = File(context.cacheDir, "partition-manager-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        settings = SettingsRepository(
            dataStore,
            partitionState = PartitionState(PartitionIds.GUEST)
        )
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
        database.close()
    }

    @Test
    fun `an interrupted ownership hand off is retried on the next launch`() = runBlocking {
        seedLegacyPreferences("uid-legacy")
        insertLegacyRows()

        // Simulate the launch that migrated DataStore but stopped before the
        // Room transaction ran.
        assertEquals("uid-legacy", settings.migrateLegacyPartitions()?.ownerUid)

        val state = PartitionState(PartitionIds.GUEST)
        PartitionManager(database, settings, state).initialize(initialUid = null)

        assertFalse(settings.legacyRoomAdoptionPending())
        assertEquals(1, database.gameSessionDao().getAllForOwner("uid-legacy").size)
        assertEquals(1, database.completedGameDao().getAllForOwner("uid-legacy").size)
        assertEquals(
            "uid-legacy",
            database.dailyPuzzleDao()
                .getByDateForOwner("2026-12-14", "uid-legacy")
                ?.ownerUid
        )
        assertEquals(0, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
    }

    @Test
    fun `a completed hand off never adopts later guest progress`() = runBlocking {
        seedLegacyPreferences("uid-legacy")
        insertLegacyRows()

        val state = PartitionState(PartitionIds.GUEST)
        PartitionManager(database, settings, state).initialize(initialUid = null)

        // The hand-off is done. Anything the player earns as a guest afterwards
        // belongs to the guest partition forever.
        database.completedGameDao().insertIfAbsent(
            completed(PartitionIds.GUEST, "level:EASY:2")
        )

        PartitionManager(database, settings, PartitionState(PartitionIds.GUEST))
            .initialize(initialUid = null)

        assertEquals(1, database.completedGameDao().getAllForOwner("uid-legacy").size)
        assertEquals(1, database.completedGameDao().getAllForOwner(PartitionIds.GUEST).size)
    }

    private suspend fun seedLegacyPreferences(uid: String) {
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("google_uid")] = uid
            prefs[stringPreferencesKey("player_name")] = "Legacy player"
        }
    }

    private suspend fun insertLegacyRows() {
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
                hintsUsed = 2,
                elapsedMillis = 3_000,
                status = "IN_PROGRESS",
                startedAt = 100,
                updatedAt = 200
            )
        )
        database.completedGameDao().insertIfAbsent(completed(PartitionIds.GUEST, "level:EASY:1"))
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
}
