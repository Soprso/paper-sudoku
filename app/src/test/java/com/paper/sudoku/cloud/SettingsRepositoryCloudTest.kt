package com.paper.sudoku.cloud

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.cloud.SyncableSettings
import com.paper.sudoku.data.preferences.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import java.io.File
import java.util.UUID

/**
 * Local DataStore behaviour for the optional cloud feature.
 *
 * The local store remains the source of truth; these checks make sure account
 * metadata never overwrites a customized profile and that achievement/settings
 * merges stay idempotent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsRepositoryCloudTest {

    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var repository: SettingsRepository
    private lateinit var file: File

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        file = File(context.cacheDir, "cloud-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        repository = SettingsRepository(dataStore)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun `signed out local profile and settings work without any account`() = runBlocking {
        repository.setPlayerName("Ada")
        repository.setSoundEnabled(false)
        repository.setMistakeLimit(5)

        assertEquals("Ada", repository.playerProfile.first().name)
        assertFalse(repository.settings.first().soundEnabled)
        assertEquals(5, repository.settings.first().mistakeLimit)
    }

    @Test
    fun `a fresh profile adopts the Google identity on sign in`() = runBlocking {
        repository.applyGoogleIdentity(
            uid = "uid-1",
            displayName = "Grace Hopper",
            photoUrl = "https://example.com/photo.png"
        )

        val profile = repository.playerProfile.first()
        assertEquals("Grace Hopper", profile.name)
        assertEquals("https://example.com/photo.png", profile.photoUrl)
        assertFalse(repository.syncableProfile.first().customized)
    }

    @Test
    fun `a customized name is never replaced by a later Google sign in`() = runBlocking {
        repository.setPlayerName("Ada")

        repository.applyGoogleIdentity(
            uid = "uid-1",
            displayName = "Grace Hopper",
            photoUrl = null
        )

        assertEquals("Ada", repository.playerProfile.first().name)
        assertTrue(repository.syncableProfile.first().customized)
    }

    @Test
    fun `choosing an avatar does not block the Google display name`() = runBlocking {
        repository.setPlayerAvatar("fox")

        repository.applyGoogleIdentity(
            uid = "uid-1",
            displayName = "Grace Hopper",
            photoUrl = "https://example.com/photo.png"
        )

        val profile = repository.playerProfile.first()
        assertEquals("Grace Hopper", profile.name)
        assertEquals("fox", profile.avatarId)
        // The chosen portrait still hides the Google photo.
        assertNull(profile.photoUrl)
    }

    @Test
    fun `a Google-derived name follows later account changes until it is hand edited`() = runBlocking {
        repository.applyGoogleIdentity("uid-1", "Grace", null)
        repository.applyGoogleIdentity("uid-1", "Grace Hopper", null)
        assertEquals("Grace Hopper", repository.playerProfile.first().name)

        repository.setPlayerName("Ada")
        repository.applyGoogleIdentity("uid-1", "Grace Hopper", null)
        assertEquals("Ada", repository.playerProfile.first().name)
    }

    @Test
    fun `the Google name is shown again after a restart`() = runBlocking {
        repository.applyGoogleIdentity("uid-1", "Grace Hopper", null)

        val afterRestart = SettingsRepository(dataStore)
        assertEquals("Grace Hopper", afterRestart.playerProfile.first().name)

        afterRestart.applyGoogleIdentity("uid-1", "Grace Hopper", null)
        assertEquals("Grace Hopper", afterRestart.playerProfile.first().name)
    }

    @Test
    fun `a restored custom name is not replaced by a later Google sign in`() = runBlocking {
        repository.applySyncedProfile(
            com.paper.sudoku.data.cloud.SyncableProfile(
                name = "Ada",
                avatarId = "fox",
                customized = true,
                updatedAt = 500
            )
        )

        repository.applyGoogleIdentity("uid-1", "Grace Hopper", null)

        assertEquals("Ada", repository.playerProfile.first().name)
        assertTrue(repository.syncableProfile.first().customized)
    }

    @Test
    fun `choosing a local avatar hides the Google photo`() = runBlocking {
        repository.applyGoogleIdentity("uid-1", "Grace", "https://example.com/photo.png")

        repository.setPlayerAvatar("fox")

        val profile = repository.playerProfile.first()
        assertEquals("fox", profile.avatarId)
        assertNull(profile.photoUrl)
    }

    @Test
    fun `restoring a cloud profile keeps its identity and customization flag`() = runBlocking {
        repository.applySyncedProfile(
            com.paper.sudoku.data.cloud.SyncableProfile(
                name = "Grace",
                avatarId = "bunny",
                customized = true,
                updatedAt = 500
            )
        )

        val profile = repository.playerProfile.first()
        assertEquals("Grace", profile.name)
        assertEquals("bunny", profile.avatarId)
        assertTrue(repository.syncableProfile.first().customized)
    }

    @Test
    fun `achievement restore is a union and never duplicates or re-dates an unlock`() = runBlocking {
        repository.mergeUnlockedAchievements(setOf("first"))
        val originalTime = repository.achievementUnlockTimestamps.first().getValue("first")

        // A later cloud timestamp must never move an existing unlock forward.
        repository.applySyncedAchievements(mapOf("first" to Long.MAX_VALUE, "second" to 2L))
        repository.applySyncedAchievements(mapOf("first" to Long.MAX_VALUE, "second" to 99L))

        assertEquals(setOf("first", "second"), repository.unlockedAchievementIds.first())
        val timestamps = repository.achievementUnlockTimestamps.first()
        assertEquals(originalTime, timestamps["first"])
        assertEquals(2L, timestamps["second"])
    }

    @Test
    fun `merged settings are applied without re-stamping their fields`() = runBlocking {
        val merged = SyncableSettings(
            soundEnabled = false,
            hapticsEnabled = false,
            mistakeLimit = 5,
            themeMode = "LIGHT",
            updatedAt = mapOf(
                SyncableSettings.FIELD_SOUND to 111L,
                SyncableSettings.FIELD_MISTAKE_LIMIT to 222L
            )
        )

        repository.applySyncedSettings(merged)
        val stored = repository.syncableSettings.first()

        assertFalse(stored.soundEnabled)
        assertFalse(stored.hapticsEnabled)
        assertEquals(5, stored.mistakeLimit)
        assertEquals(111L, stored.updatedAt[SyncableSettings.FIELD_SOUND])
        assertEquals(222L, stored.updatedAt[SyncableSettings.FIELD_MISTAKE_LIMIT])
    }

    @Test
    fun `a pending cloud reset survives restart and stays scoped to its account`() = runBlocking {
        val accountRepository = SettingsRepository(
            dataStore,
            partitionState = com.paper.sudoku.data.partition.PartitionState(
                "uid-1",
                initiallyReady = true
            )
        )
        accountRepository.markPending("uid-1")

        val afterRestart = SettingsRepository(
            dataStore,
            partitionState = com.paper.sudoku.data.partition.PartitionState(
                "uid-1",
                initiallyReady = true
            )
        )
        assertEquals("uid-1", afterRestart.pendingUid())

        afterRestart.clearPending()
        assertNull(afterRestart.pendingUid())

        val otherAccount = SettingsRepository(
            dataStore,
            partitionState = com.paper.sudoku.data.partition.PartitionState(
                "uid-2",
                initiallyReady = true
            )
        )
        assertNull(otherAccount.pendingUid())
    }

    @Test
    fun `signing out and reopening the app keeps progress and profile`() = runBlocking {
        repository.setPlayerName("Ada")
        repository.setThemeMode(com.paper.sudoku.domain.model.ThemeMode.LIGHT)
        repository.mergeUnlockedAchievements(setOf("first"))

        // Signing out only clears the Firebase/Credential session; nothing in
        // this local store is touched. A new repository over the same file
        // models the next app launch after sign-out.
        val afterRestart = SettingsRepository(dataStore)

        assertEquals("Ada", afterRestart.playerProfile.first().name)
        assertEquals(
            setOf("first"),
            afterRestart.unlockedAchievementIds.first()
        )
    }
}
