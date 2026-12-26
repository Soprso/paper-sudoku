package com.paper.sudoku.partition

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.model.PlayerProfile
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
 * Proves that DataStore-backed profile, settings, achievements and reset
 * bookkeeping are isolated per local partition while the guest partition is
 * preserved across sign-in.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsPartitionIsolationTest {

    private lateinit var file: File
    private lateinit var scope: CoroutineScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var state: PartitionState
    private lateinit var repository: SettingsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        file = File(context.cacheDir, "partition-test-${UUID.randomUUID()}.preferences_pb")
        scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { file }
        state = PartitionState(PartitionIds.GUEST, initiallyReady = true)
        repository = SettingsRepository(dataStore, partitionState = state)
    }

    @Test fun ambiguousDebitRetriesSameOperationAndCannotCrossAccounts() = runBlocking {
        val owner = kotlinx.coroutines.flow.MutableStateFlow<String?>("alice")
        state.activate("alice")
        val uses = mutableListOf<String>()
        val wallet = com.paper.sudoku.data.repository.SightWallet(file.resolveSibling("${file.name}-marks"),
            repository, owner, scope) { uid, path, body ->
            if (path == "/sight/balance") org.json.JSONObject().put("uid", uid).put("balance", 3)
                .put("revision", 1).put("welcome", true).put("saturday", false)
            else {
                uses.add(body.getString("use"))
                if (uses.size == 1) throw com.paper.sudoku.data.championship.ContestError("TIMEOUT")
                org.json.JSONObject(body.toString()).put("uid", uid).put("balance", 2).put("revision", 2)
            }
        }
        wallet.refresh("alice")
        val nonce = repository.sightRequest("alice")
        repository.updateLocal("alice") { viewed("gift", nonce) }
        wallet.refresh("alice")
        assertFalse(repository.updates.first().unread("gift"))
        assertTrue(repository.updates.first().unread("eye"))
        val operation = UUID.randomUUID()
        assertTrue(wallet.consume("alice", "attempt", operation))
        assertEquals(listOf(operation.toString(), operation.toString()), uses)
        assertTrue(wallet.assisted("alice", "attempt"))
        owner.value = "bob"
        assertFalse(wallet.assisted("bob", "attempt"))
        assertFalse(wallet.consume("alice", "attempt", UUID.randomUUID()))
        assertFalse(wallet.consume("bob", "attempt", UUID.randomUUID()))
        wallet.eraseAccount("alice")
        assertFalse(wallet.assisted("alice", "attempt"))
    }

    @Test fun durableUnreadChildrenAndAccountIsolation() = runBlocking {
        state.activate("alice")
        repository.updateLocal("alice") { put("game:MINI", "a").put("award:HEX", "one").put("contest", "week") }
        val reopened = SettingsRepository(dataStore, partitionState = state)
        assertTrue(reopened.updates.first().profile)
        assertFalse(reopened.updates.first().visible(false).global)
        repository.updateLocal("alice") { viewed("game:MINI", "a").put("game:MINI", "a") }
        assertFalse(reopened.updates.first().any("game:"))
        assertTrue(reopened.updates.first().profile)
        state.activate("bob")
        assertFalse(reopened.updates.first().profile)
        state.activate(PartitionIds.GUEST)
        assertFalse(reopened.updates.first().global)
        state.activate("alice")
        assertTrue(reopened.updates.first().global)
    }

    @After
    fun tearDown() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun `deleted owner cannot be recreated by a late Vault callback`() = runBlocking {
        repository.setPlayerName("Guest")
        state.activate("uid_other")
        repository.setPlayerName("Other")
        state.activate("uid")
        repository.beginGuestClaim("uid")
        repository.setPlayerName("Deleted")
        repository.grantChallengeVaultPurchaseFor("uid")
        state.retire("uid")
        repository.eraseAccount("uid")
        repository.grantChallengeVaultPurchaseFor("uid")
        state.activate("uid")
        assertEquals("Guest", repository.playerProfile.first().name)
        assertFalse(dataStore.data.first().asMap().keys.any { PartitionIds.ownerOfKey(it.name) == "uid" &&
            !it.name.startsWith("p_uid_other_") })
        assertNull(repository.beginGuestClaim("another"))
        state.activate("uid_other")
        assertEquals("Other", repository.playerProfile.first().name)
    }

    @Test
    fun `settings and avatars are isolated per account`() = runBlocking {
        state.activate("uid-a")
        repository.setPlayerName("Ada")
        repository.setPlayerAvatar("avatar-1")
        repository.setSoundEnabled(false)
        repository.setHighlightMistakes(false)
        repository.setMistakeLimit(5)

        state.activate("uid-b")
        assertEquals(PlayerProfile.DEFAULT_NAME, repository.playerProfile.first().name)
        assertEquals(PlayerProfile.DEFAULT_AVATAR_ID, repository.playerProfile.first().avatarId)
        assertTrue(repository.settings.first().soundEnabled)
        assertTrue(repository.settings.first().highlightMistakes)
        assertEquals(3, repository.settings.first().mistakeLimit)

        state.activate("uid-a")
        assertEquals("Ada", repository.playerProfile.first().name)
        assertEquals("avatar-1", repository.playerProfile.first().avatarId)
        assertFalse(repository.settings.first().soundEnabled)
        assertFalse(repository.settings.first().highlightMistakes)
        assertEquals(5, repository.settings.first().mistakeLimit)
    }

    @Test
    fun `signing in leaves guest profile and settings in the guest partition`() = runBlocking {
        state.activate(null)
        repository.setPlayerName("Guest")
        repository.setHapticsEnabled(false)

        state.activate("uid-a")
        repository.setPlayerName("Ada")

        state.activate(null)
        assertEquals("Guest", repository.playerProfile.first().name)
        assertFalse(repository.settings.first().hapticsEnabled)
        state.activate("uid-a")
        assertEquals("Ada", repository.playerProfile.first().name)
        assertTrue(repository.settings.first().hapticsEnabled)
    }

    @Test
    fun `google identity in one account never leaks into another`() = runBlocking {
        state.activate("uid-a")
        repository.applyGoogleIdentity("uid-a", "Grace", "https://example.com/a.png")

        state.activate("uid-b")
        assertEquals(PlayerProfile.DEFAULT_NAME, repository.playerProfile.first().name)
        assertNull(repository.playerProfile.first().photoUrl)

        state.activate("uid-a")
        assertEquals("Grace", repository.playerProfile.first().name)
        assertEquals("https://example.com/a.png", repository.playerProfile.first().photoUrl)
    }

    @Test
    fun `explicit guest import copies without moving or overwriting account data`() = runBlocking {
        state.activate(null)
        repository.setPlayerName("Guest")
        repository.setSoundEnabled(false)
        repository.setPlayerAvatar("guest-avatar")
        repository.mergeUnlockedAchievements(setOf("first-win"))

        state.activate("uid-a")
        repository.setPlayerName("Account name")
        repository.setSoundEnabled(true)

        repository.copyPartition(PartitionIds.GUEST, "uid-a")

        assertEquals("Account name", repository.playerProfile.first().name)
        assertEquals("guest-avatar", repository.playerProfile.first().avatarId)
        assertTrue(repository.settings.first().soundEnabled)
        assertTrue(repository.unlockedAchievementIds.first().contains("first-win"))

        state.activate(null)
        assertEquals("Guest", repository.playerProfile.first().name)
        assertEquals("guest-avatar", repository.playerProfile.first().avatarId)
        assertFalse(repository.settings.first().soundEnabled)
        assertTrue(repository.unlockedAchievementIds.first().contains("first-win"))
    }

    @Test
    fun `guest import decision is remembered only for that account`() = runBlocking {
        state.activate("uid-a")
        assertFalse(repository.guestImportResolved("uid-a"))
        repository.markGuestImportResolved("uid-a")
        assertTrue(repository.guestImportResolved("uid-a"))
        assertFalse(repository.guestImportResolved("uid-b"))
    }

    @Test
    fun `pending cloud reset is stored per account`() = runBlocking {
        state.activate("uid-a")
        repository.markPending("uid-a")
        assertEquals("uid-a", repository.pendingUid())

        state.activate("uid-b")
        assertNull(repository.pendingUid())
        assertNull(repository.pendingCloudResetUid.first())

        state.activate("uid-a")
        assertEquals("uid-a", repository.pendingUid())
    }

    @Test
    fun `legacy data is assigned to the last signed in google uid`() = runBlocking {
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("google_uid")] = "uid-legacy"
            prefs[stringPreferencesKey("player_name")] = "Legacy player"
        }

        val migration = repository.migrateLegacyPartitions()
        assertEquals("uid-legacy", migration?.ownerUid)

        state.activate("uid-legacy")
        assertEquals("Legacy player", repository.playerProfile.first().name)

        state.activate("uid-other")
        assertEquals(PlayerProfile.DEFAULT_NAME, repository.playerProfile.first().name)

        state.activate(null)
        assertEquals(PlayerProfile.DEFAULT_NAME, repository.playerProfile.first().name)

        // Migration is one-shot and never repeats.
        assertNull(repository.migrateLegacyPartitions())
    }

    @Test
    fun `legacy data without an account stays in the guest partition`() = runBlocking {
        dataStore.edit { prefs ->
            prefs[stringPreferencesKey("player_name")] = "Guest legacy"
        }

        val migration = repository.migrateLegacyPartitions()
        assertEquals(PartitionIds.GUEST, migration?.ownerUid)
        state.activate(null)
        assertEquals("Guest legacy", repository.playerProfile.first().name)

        state.activate("uid-a")
        assertEquals(PlayerProfile.DEFAULT_NAME, repository.playerProfile.first().name)
    }

    @Test
    fun `a process restart selects the persisted account partition`() = runBlocking {
        state.activate("uid-a")
        repository.setPlayerName("Ada")
        state.activate("uid-b")
        repository.setPlayerName("Grace")

        // Simulated cold start: same file, partition resolved from persisted auth.
        val restartedState = PartitionState("uid-b", initiallyReady = true)
        val restarted = SettingsRepository(dataStore, partitionState = restartedState)
        assertEquals("Grace", restarted.playerProfile.first().name)

        restartedState.activate(null)
        assertEquals(PlayerProfile.DEFAULT_NAME, restarted.playerProfile.first().name)
    }
}
