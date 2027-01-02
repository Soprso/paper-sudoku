package com.paper.sudoku.global

import com.paper.sudoku.data.cloud.LeaderboardStore
import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.Standing
import com.paper.sudoku.presentation.global.GlobalViewModel
import com.paper.sudoku.presentation.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GlobalViewModelTest {
    private val members = mutableMapOf<String, PublicPlayer>()
    private val cursors = mutableListOf<String?>()
    private var offline = false
    private var edits = 0
    private var pending: CompletableDeferred<Unit>? = null
    private var deniedAttempts = 0
    private var denyRefresh = false
    private val vm = GlobalViewModel(object : LeaderboardStore {
        override suspend fun memberId(uid: String) = members[uid]?.id
        override suspend fun shareAvatar(uid: String, expectedMember: String, avatarId: String?) {
            val previous = members.getValue(uid)
            check(!offline && previous.id == expectedMember)
            pending?.await()
            edits++
            members[uid] = previous.copy(avatarId = avatarId)
        }
        override suspend fun publish(uid: String, alias: String?): String? {
            if (denyRefresh) {
                deniedAttempts++
                throw com.google.firebase.firestore.FirebaseFirestoreException("Denied",
                    com.google.firebase.firestore.FirebaseFirestoreException.Code.PERMISSION_DENIED)
            }
            if (alias != null) members[uid] = PublicPlayer("opaque", alias, 2000, emptyList())
            return memberId(uid)
        }
        override suspend fun withdraw(uid: String) {
            check(!offline)
            members.remove(uid)
        }
        override suspend fun standing(id: String) =
            members.values.find { it.id == id }?.let { Standing(it, 1) }
        override suspend fun page(after: PublicPlayer?): List<PublicPlayer> {
            cursors.add(after?.id)
            return if (after == null) listOf(members.values.first()) +
                (1..24).map { PublicPlayer("p$it", "Friend", 1000, emptyList()) }
            else listOf(PublicPlayer("p25", "Friend", 1000, emptyList()))
        }
    })

    @Before fun setup() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun deniedRefreshPreservesRankingsAndRequiresManualRetry() {
        vm.load("one", Routes.LEADERBOARDS, null)
        vm.join("one", "Fox")
        val previous = vm.state
        denyRefresh = true
        vm.load("one", Routes.LEADERBOARDS, null, retry = true)
        assertEquals(1, deniedAttempts)
        assertNull(vm.state.error)
        assertNotNull(vm.state.refreshNotice)
        assertFalse(vm.state.loading)
        assertEquals(previous.rows, vm.state.rows)
        assertEquals(previous.standing, vm.state.standing)
        denyRefresh = false
        vm.load("one", Routes.LEADERBOARDS, null, retry = true)
        assertEquals(previous, vm.state)
    }

    @Test fun switchingAccountsWhileSharingDropsPendingUiUpdate() {
        vm.load("one", Routes.LEADERBOARDS, null)
        vm.join("one", "Fox")
        val result = CompletableDeferred<Unit>()
        pending = result
        vm.setAvatar("one", "opaque", "bunny")
        assertTrue(vm.state.loading)
        vm.load("two", Routes.LEADERBOARDS, null)
        result.complete(Unit)
        assertEquals("two", vm.state.owner)
        assertFalse(vm.state.loading)
        assertNull(vm.state.standing)
        assertNull(vm.state.avatarNotice)
        assertTrue(vm.state.rows.isEmpty())
    }

    @Test fun avatarConsentRequiresCurrentMemberAndAcknowledgement() {
        vm.load("one", Routes.LEADERBOARDS, null)
        vm.join("one", "Fox")
        val initial = vm.state.rows
        vm.setAvatar("two", "opaque", "fox")
        vm.setAvatar("one", "old", "fox")
        vm.setAvatar("one", "opaque", "unsupported")
        assertEquals(0, edits)
        offline = true
        vm.setAvatar("one", "opaque", "girl")
        assertNotNull(vm.state.avatarNotice)
        assertNull(vm.state.error)
        assertNull(vm.state.standing!!.player.avatarId)
        offline = false
        vm.setAvatar("one", "opaque", "girl")
        vm.setAvatar("one", "opaque", "girl")
        assertEquals(1, edits)
        assertEquals("girl", vm.state.standing!!.player.avatarId)
        assertEquals("girl", vm.state.rows.first().player.avatarId)
        assertEquals(initial.drop(1), vm.state.rows.drop(1))
        vm.setAvatar("one", "opaque", null)
        assertEquals(initial, vm.state.rows)
        assertEquals(1, cursors.size)
        vm.leave("one")
        vm.setAvatar("one", "opaque", "fox")
        assertEquals(2, edits)
    }

    @Test fun explicitJoinCursorAndServerConfirmedWithdrawal() {
        vm.load("one", Routes.LEADERBOARDS, null)
        assertTrue(cursors.isEmpty())
        assertNull(vm.state.member)
        vm.join("one", "Fox")
        assertTrue(vm.state.more)
        vm.next("one")
        assertEquals(listOf(null, "p24"), cursors)
        assertEquals(2L, vm.state.rows.last().rank)
        assertFalse(vm.state.more)
        offline = true
        vm.leave("one")
        assertNotNull(vm.state.error)
        assertNotNull(vm.state.member)
        offline = false
        vm.leave("one")
        vm.load("one", Routes.LEADERBOARDS, null, retry = true)
        assertNull(vm.state.member)
        assertTrue(vm.state.rows.isEmpty())
        vm.join("one", "Paper")
        assertEquals(2000, vm.state.standing?.player?.score)
    }

    @Test fun deletedTargetAndAccountSwitchClearPreviousData() {
        vm.load("one", Routes.LEADERBOARDS, null)
        vm.join("one", "Fox")
        vm.load("one", Routes.PUBLIC_PLAYER_PROFILE, "deleted")
        assertNull(vm.state.standing)
        vm.load("two", Routes.LEADERBOARDS, null)
        assertTrue(vm.state.rows.isEmpty())
        assertNull(vm.state.member)
        vm.join("one", "Stale request")
        assertEquals("Fox", members["one"]?.name)
        vm.load(null, Routes.GLOBAL, null)
        assertNull(vm.state.owner)
    }

    @Test fun previewReusesPageAndMilestonesRequireAnImprovement() {
        vm.load("one", Routes.GLOBAL, null)
        vm.join("one", "Fox")
        vm.load("one", Routes.GLOBAL, null)
        vm.load("one", Routes.LEADERBOARDS, null)
        assertEquals(1, cursors.size)
        val rank = requireNotNull(vm.state.standing)
        assertFalse(vm.reachedMilestone(rank.copy(rank = 4)))
        assertTrue(vm.reachedMilestone(rank))
        assertFalse(vm.reachedMilestone(rank))
        vm.leave("one")
        assertTrue(vm.state.rows.isEmpty())
    }
}
