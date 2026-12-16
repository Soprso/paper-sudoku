package com.paper.sudoku.global

import com.paper.sudoku.data.cloud.LeaderboardStore
import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.Standing
import com.paper.sudoku.presentation.global.GlobalViewModel
import com.paper.sudoku.presentation.navigation.Routes
import kotlinx.coroutines.Dispatchers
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
    private val vm = GlobalViewModel(object : LeaderboardStore {
        override suspend fun memberId(uid: String) = members[uid]?.id
        override suspend fun publish(uid: String, alias: String?): String? {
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
}
