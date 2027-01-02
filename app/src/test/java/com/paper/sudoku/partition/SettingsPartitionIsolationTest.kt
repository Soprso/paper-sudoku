package com.paper.sudoku.partition

import com.paper.sudoku.presentation.battle.*
import com.paper.sudoku.domain.battle.*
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
import com.paper.sudoku.presentation.global.ArenaPortrait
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

    @Test fun competitivePortraitFollowsSelectionButNeverCrossesAccountsOrPublicIds() = runBlocking {
        state.activate("alice")
        repository.setPlayerAvatar("bear")
        val previous = repository.ownedProfile.first()
        assertEquals("dragon", ArenaPortrait.resolve("alice", "member", previous)?.forPlayer("member"))
        repository.setPlayerAvatar("bunny")
        val current = repository.ownedProfile.first()
        val portrait = requireNotNull(ArenaPortrait.resolve("alice", "member", current))
        assertEquals("bunny", portrait.forPlayer("member"))
        assertNull(portrait.forPlayer("other"))
        assertNull(ArenaPortrait.resolve("alice", null, current))
        repository.setPlayerAvatar("unknown")
        assertNull(ArenaPortrait.resolve("alice", "member", repository.ownedProfile.first()))
        state.activate("bob")
        assertNull(ArenaPortrait.resolve("bob", "member", current))
        assertNull(ArenaPortrait.resolve("alice", "member", repository.ownedProfile.first()))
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

    @Test fun cancelledRevealsAdvanceWithoutChangingPointsOrRecords() = runBlocking {
        val owner = "cancel"
        state.activate(owner)
        val seen = mutableListOf<Rival>()
        repeat(3 * Rival.entries.size) { index ->
            val repo = SettingsRepository(dataStore, partitionState = state)
            val draw = org.json.JSONObject(repo.battleData.first().second).drawComputer()
            seen.add(draw.rival)
            repo.reserveComputer(owner, draw, org.json.JSONObject().put("id", "draw-$index"), 1000)
            repo.cancelComputer(owner, "draw-$index", confirmed = false)
            assertEquals(0L, repo.lifetimeCredits(owner))
            assertFalse(repo.updates.first().profile)
            assertFalse(org.json.JSONObject(repo.battleData.first().second).has("computer"))
        }
        seen.chunked(Rival.entries.size).forEach { assertEquals(Rival.entries.toSet(), it.toSet()) }
        assertTrue(seen.zipWithNext().none { (a, b) -> a == b })
    }

    @Test fun confirmedCancellationChargesOnlyOnceWithoutRecordingDefeat() = runBlocking {
        val owner = "cancel-fee"
        state.activate(owner)
        suspend fun saved() = org.json.JSONObject(repository.battleData.first().second)
        suspend fun start(id: String, balance: Int) = repository.reserveComputer(owner, saved().drawComputer(),
            org.json.JSONObject().put("id", id), balance)
        start("free", 99)
        repository.cancelComputer(owner, "free", true)
        assertFalse(repository.updates.first().profile)
        assertEquals(0L, repository.lifetimeCredits(owner))
        start("confirmed", 100)
        repeat(2) { repository.cancelComputer(owner, "confirmed", true) }
        assertEquals(-5L, repository.lifetimeCredits(owner))
        assertFalse(saved().has("computer"))
        assertFalse(saved().has("session"))
        assertTrue(repository.updates.first().unread("score"))
        assertFalse(repository.updates.first().any("battle:"))
        repository.updateLocal(owner) { viewed("score", "confirmed") }
        start("started", 100)
        repository.cancelComputer(owner, "confirmed", true)
        assertFalse(repository.updates.first().profile)
        repository.completeComputer(owner, "started", "Rival", Run(), Run(), Outcome.LOSS, "SURRENDER", lifetimeBefore = 100)
        repository.cancelComputer(owner, "started", true)
        assertEquals(-105L, repository.lifetimeCredits(owner))
        assertEquals(1L, saved().stats("computer").countOf("LOSS"))
        val stats = mapOf("creditRevision" to 1L, "confirmedTotal" to -5L, "cancelledId" to "online")
        repository.cacheOnline(owner, stats)
        assertEquals(-110L, repository.lifetimeCredits(owner))
        assertEquals("online", repository.updates.first().value("score"))
        repository.updateLocal(owner) { viewed("score", "online") }
        repository.cacheOnline(owner, stats)
        assertFalse(repository.updates.first().unread("score"))
        assertEquals(0L, saved().stats("online").countOf("played"))
    }

    @Test fun oldPinnedDrawIsSkippedEvenAtCycleBoundary() {
        val root = org.json.JSONObject().put("rotation", "Nora,Kai,Maya").put("drawSeed", 42L)
        assertEquals(listOf(Rival.Kai, Rival.Maya) + Rival.entries.filter { it.expansion },
            root.drawComputer().order.sortedBy { it.ordinal })
        root.put("rotation", "Nora")
        repeat(30) {
            val draw = root.drawComputer()
            assertTrue(draw.rival != Rival.Nora)
            assertEquals(Rival.entries.toSet(), draw.order.toSet())
        }
    }

    @Test fun freePracticeAfterCancellationDoesNotAdvanceTwice() = runBlocking {
        val owner = "rotation"
        state.activate(owner)
        suspend fun saved() = org.json.JSONObject(repository.battleData.first().second)
        val draw = saved().drawComputer()
        assertEquals(Rival.entries.toSet(), draw.order.toSet())
        fun session() = org.json.JSONObject().put("id", "draw")
        repository.reserveComputer(owner, draw, session(), 100)
        assertEquals(100L, saved().getJSONObject("session").getLong("held"))
        repository.editBattle(owner) { it.remove("session") }
        val next = saved().drawComputer()
        assertEquals(draw.order.drop(1), next.order)
        assertFalse(repository.updates.first().profile)
        repository.reserveComputer(owner, next, session(), 24)
        val rival = next.rival
        repeat(2) { repository.completeComputer(owner, "draw", rival.name, Run(correct=3), Run(), Outcome.WIN,
            "TIME", rival.person.avatarId, rival, 24) }
        assertEquals(next.order.drop(1), saved().drawComputer().order)
        assertEquals(0L, repository.lifetimeCredits(owner))
        assertFalse(repository.updates.first().unread("score"))
        assertEquals(1L, saved().stats("computer").countOf("played"))
    }

    @Test fun upgradeMixesNewRivalsIntoUnfinishedBagWithoutResettingOldRecords() = runBlocking {
        val owner = "legacy"
        state.activate(owner)
        repository.editBattle(owner) {
            it.put("rotation", "Milo,Theo").put("lastReveal", "Nora")
                .put("computer", org.json.JSONObject("""{"rivals":{"Nora":{"WIN":4}}}"""))
        }
        suspend fun saved() = org.json.JSONObject(repository.battleData.first().second)
        val draw = saved().drawComputer()
        assertEquals(12, draw.order.size)
        assertEquals(setOf(Rival.Milo, Rival.Theo), draw.order.filterNot { it.expansion }.toSet())
        repository.reserveComputer(owner, draw, org.json.JSONObject().put("id", "upgrade"), 1000)
        repository.cancelComputer(owner, "upgrade", false)
        assertEquals(draw.order.drop(1), saved().drawComputer().order)
        val stats = saved().stats("computer")
        assertEquals(4L, stats.against(Rival.Nora).countOf("WIN"))
        for (rival in Rival.entries.filter { it.expansion }) assertEquals(0L, stats.against(rival).countOf("WIN"))
    }

    @Test fun portraitsMatchAllStableKeysAndTiers() {
        val original = "Milo Nora Kai Ivy Leo Zara Theo Maya Ren Nova".split(' ')
        val additions = "aiko rafi sienna omar jun freya elias tessa amara luca".split(' ')
        assertEquals(original + additions, Rival.entries.map { it.id })
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        for ((i, rival) in Rival.entries.withIndex()) {
            assertEquals(rival, rivalForAvatar(rival.person.avatarId))
            assertEquals("battle_${rival.id.lowercase()}", resources.getResourceEntryName(rival.portrait.image))
            val tier = when (rival.name) {
                "Milo", "Nora", "Kai", "Aiko", "Sienna", "Luca" -> Skill.Beginner
                "Maya", "Ren", "Nova", "Jun", "Elias", "Amara" -> Skill.Advanced
                else -> Skill.Intermediate
            }
            assertEquals(tier, rival.skill)
            assertEquals(i >= 10, rival.portrait.approach != null)
            assertTrue(rival.portrait.greeting.isNotBlank() && rival.portrait.style.isNotBlank())
        }
        assertNull(rivalForAvatar("fox"))
    }

    @Test fun threeCompleteRotationsSurviveRetriesRestartsAndOwnerSwitches() = runBlocking {
        val owner = "rotation-a"
        state.activate(owner)
        var repo = repository
        suspend fun saved() = org.json.JSONObject(repo.battleData.first().second)
        val sequence = mutableListOf<Rival>()
        repeat(3 * Rival.entries.size) { index ->
            val draw = saved().drawComputer()
            val rival = draw.rival
            sequence.add(rival)
            assertEquals(rival, Rival.entries.single { it.reelSlot(rival, reelDistance(REEL_STOP)) == 0f })
            val id = "game-$index"
            repo.reserveComputer(owner, draw, org.json.JSONObject().put("id", id), 1000)
            val snapshot = saved().getJSONObject("session")
            assertEquals(rival.id, snapshot.getString("character"))
            assertEquals(rival.skill.name, snapshot.getString("skill"))
            assertEquals(draw.seed, snapshot.getLong("seed"))
            if (index == 5) {
                state.activate("rotation-b")
                val other = saved().drawComputer()
                repo.reserveComputer("rotation-b", other, org.json.JSONObject().put("id", "other"), 0)
                state.activate(owner)
                repo = SettingsRepository(dataStore, partitionState = state)
                val restored = saved().getJSONObject("session")
                assertEquals(draw.rival.id, restored.getString("character"))
                assertEquals(draw.seed, restored.getLong("seed"))
                assertEquals(draw.order.drop(1), saved().drawComputer().order)
            }
            repeat(2) {
                repo.completeComputer(owner, id, "stale", Run(), Run(), Outcome.DRAW, "TIME", lifetimeBefore = 1000)
            }
            val stats = saved().stats("computer")
            assertEquals(index + 1L, stats.countOf("played"))
            assertEquals(rival.name, stats.history().first()["name"])
            assertEquals(rival.person.avatarId, stats.history().first()["avatar"])
            assertFalse(saved().has("drawSeed"))
        }
        sequence.chunked(Rival.entries.size).forEach { assertEquals(Rival.entries.toSet(), it.toSet()) }
        assertTrue(sequence.zipWithNext().none { (a, b) -> a == b })
        for (rival in Rival.entries) assertEquals(3L, saved().stats("computer").against(rival).countOf("DRAW"))
        state.activate("rotation-b")
        assertEquals("other", saved().getJSONObject("session").getString("id"))
    }

    @Test fun prizeAndPerformanceReachProfileOnceAcrossReplayAndRestart() = runBlocking {
        val owner = "winner"
        state.activate(owner)
        val draw = org.json.JSONObject().drawComputer()
        repository.reserveComputer(owner, draw, org.json.JSONObject().put("id", "round"), 9500)
        repeat(2) {
            repository.completeComputer(owner, "round", draw.rival.name,
                Run(correct = 41, mistakes = 1, bonus = 135), Run(correct = 35), Outcome.WIN,
                "TIME", lifetimeBefore = 9500)
        }
        val repo = SettingsRepository(dataStore, partitionState = state)
        val row = org.json.JSONObject(repo.battleData.first().second).stats("computer").history().single()
        assertEquals(525L, row.countOf("performance"))
        assertEquals(725L, row.countOf("payout"))
        assertEquals(625L, repo.lifetimeCredits(owner))
        assertEquals("round", repo.updates.first().value("score"))
        assertTrue(repo.updates.first().unread("rank"))
        state.activate("other")
        assertEquals(0L, repo.lifetimeCredits("other"))
    }

    @Test fun battlePersistenceIsolationAndDeletion() = runBlocking {
        state.activate("battle-a")
        repository.editBattle("battle-a") { it.put("session", org.json.JSONObject().put("id", "match").put("held", 25)) }
        repeat(2) { repository.completeComputer("battle-a", "match", "Milo", Run(correct=7), Run(), Outcome.WIN, "TIME",
            Rival.Milo.person.avatarId, Rival.Milo, 9990) }
        assertEquals(25L, repository.lifetimeCredits("battle-a"))
        assertTrue(repository.updates.first().unread("rank"))
        // An unrelated 10-point gameplay gain keeps this player at Apprentice after the loss.
        repository.editBattle("battle-a") { it.put("session", org.json.JSONObject().put("id", "rematch").put("held", 25)) }
        repository.completeComputer("battle-a", "rematch", "Ivy", Run(), Run(correct=1), Outcome.LOSS, "TIME",
            Rival.Ivy.person.avatarId, Rival.Ivy, 10025)
        repository.cacheOnline("battle-a", mapOf("played" to 2L, "WIN" to 2L))
        repository.cacheOnline("battle-a", mapOf("played" to 1L, "WIN" to 1L))
        val reopened = SettingsRepository(dataStore, partitionState = state)
        assertEquals(0L, reopened.lifetimeCredits("battle-a"))
        val pending = reopened.updates.first()
        assertTrue(pending.profile)
        assertTrue(pending.unread("rank"))
        assertEquals("match", pending.value("battle:computer:best"))
        assertEquals("rematch", pending.value("battle:computer:result"))
        reopened.updateLocal("battle-a") { viewed("score", "match") }
        assertTrue(reopened.updates.first().unread("score"))
        reopened.updateLocal("battle-a") {
            viewed("score", "rematch").viewed("rank", "1")
                .viewed("battle:computer:result", "rematch").viewed("battle:computer:best", "match")
        }
        assertFalse(reopened.updates.first().profile)
        val data = org.json.JSONObject(reopened.battleData.first().second)
        assertEquals(1L, data.stats("computer").countOf("WIN"))
        assertEquals(2L, data.stats("online").countOf("WIN"))
        assertEquals(2, data.stats("computer").history().size)
        assertEquals(1L, data.stats("computer").against(Rival.Milo).countOf("WIN"))
        assertEquals(0L, data.stats("computer").against(Rival.Milo).countOf("LOSS"))
        assertEquals(1L, data.stats("computer").against(Rival.Ivy).countOf("LOSS"))
        val official = emptyMap<String, Any>().settle("online", "Other", Run(), Run(), Outcome.LOSS,
            "TIME", held = CONTRIBUTION) + mapOf("played" to 3L, "confirmedTotal" to -25L)
        repeat(2) { reopened.cacheOnline("battle-a", official) }
        assertEquals(-25L, reopened.lifetimeCredits("battle-a", 0L to 2L))
        assertTrue(reopened.updates.first().unread("battle:online:result"))
        reopened.updateLocal("battle-a") { viewed("battle:online:result", "online") }
        reopened.cacheOnline("battle-a", official)
        assertFalse(reopened.updates.first().unread("battle:online:result"))
        state.activate("battle-b")
        assertFalse(reopened.updates.first().profile)
        assertEquals(0L, reopened.lifetimeCredits("battle-b"))
        assertEquals("{}", reopened.battleData.first().second)
        state.activate(PartitionIds.GUEST)
        assertEquals("{}", reopened.battleData.first().second)
        state.retire("battle-a")
        repository.eraseAccount("battle-a")
        repository.cacheOnline("battle-a", mapOf("points" to 300L))
        assertFalse(dataStore.data.first().asMap().keys.any { it.name == "p_battle-a_battle_v1" })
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
