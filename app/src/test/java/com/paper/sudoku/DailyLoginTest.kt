package com.paper.sudoku

import android.app.Application
import com.paper.sudoku.data.championship.Reply
import com.paper.sudoku.data.repository.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DailyLoginTest {
    private val uid = MutableStateFlow<String?>("alice")
    private val partition = MutableStateFlow("alice")
    private val online = MutableStateFlow(true)
    private val refreshed = mutableListOf<String>()
    @Test fun inventoryOnlyProjectsActiveWalletAndSubtractsReservation() = runTest {
        val p = MutableStateFlow<PencilBalance?>(PencilBalance("alice", 3, 4, 8, true, false, earned = 6))
        val s = MutableStateFlow<SightBalance?>(SightBalance("alice", 7, 9))
        val balances = consumableBalances(uid, partition, p, s)
        assertEquals("alice" to ConsumableBalances(12, 7), balances.first())
        uid.value = "bob"
        assertNull(balances.first())
        partition.value = "bob"
        assertEquals("bob" to ConsumableBalances(null, null), balances.first())
        s.value = SightBalance("bob", 0, 1)
        assertEquals("bob" to ConsumableBalances(null, 0), balances.first())
    }
    private fun reply(owner: String, day: Int = 0, claimed: Boolean = true, granted: Boolean = false) = Reply(JSONObject("""{
        "uid":"$owner","day":$day,"reset":${(day+1)*86400000L},"granted":$granted,
        "claimedMask":${if (claimed) 1 shl day else 0},
        "streak":${day+1},"longest":${day+1},"days":${day+1},"cycles":0,
        "pencils":[1,0,1,2,0,2,3],"sights":[0,1,1,0,2,1,2]}"""), 86400000L*(day+1)-10000L, 0)

    @Test fun explicitCollectionSurvivesDuplicateTapsAndOpeningOnlyPresentsOnce() = runTest {
        var visits = 0
        var claims = 0
        val login = DailyLogin(uid, partition, online, {
            reply(it, visits++, claimed = false)
        }, { owner, day ->
            claims++
            delay(100)
            reply(owner, day.toInt(), granted = true)
        }, { refreshed.add(it) }, { currentTime })
        val job = launch { login.foreground() }
        runCurrent()
        val pending = login.state.value.receipt!!
        assertFalse(login.beginPresentation(pending))
        assertEquals(0, claims)
        repeat(5) { launch { login.collect(pending) } }
        runCurrent()
        assertEquals(LoginStatus.COLLECTING, login.state.value.status)
        assertFalse(login.state.value.receipt!!.claimed)
        advanceTimeBy(101)
        assertEquals(1, claims)
        val first = login.state.value.receipt!!
        assertTrue(first.claimed)
        assertTrue(login.beginPresentation(first))
        assertFalse(login.beginPresentation(first))
        assertFalse(login.state.value.unopened)
        assertEquals(first, login.state.value.receipt)
        job.cancelAndJoin()
        val back = launch { login.foreground() }
        runCurrent()
        assertFalse(login.beginPresentation(first))
        assertEquals(1, visits)
        assertEquals(listOf("alice", "alice", "alice"), refreshed)
        advanceTimeBy(10001)
        assertFalse(login.beginPresentation(first))
        val second = login.state.value.receipt!!
        assertFalse(second.claimed)
        assertFalse(login.beginPresentation(second))
        login.collect(pending)
        assertEquals(1, claims)
        assertEquals(2, visits)
        back.cancelAndJoin()
    }

    @Test fun ambiguousReplyRechecksStatusWithoutRetryingDebitOrChangingAccount() = runTest {
        var received = false
        var claims = 0
        val login = DailyLogin(uid, partition, online, {
            reply(it, claimed = received && it == "alice")
        }, { _, _ ->
            claims++
            received = true
            throw java.io.IOException()
        }, { refreshed.add(it) }, { currentTime })
        val job = launch { login.foreground() }
        runCurrent()
        val offer = login.state.value.receipt!!
        login.collect(offer)
        runCurrent()
        assertTrue(login.state.value.receipt!!.claimed)
        assertFalse(login.state.value.unopened)
        uid.value = "bob"
        partition.value = "bob"
        runCurrent()
        login.collect(offer)
        assertFalse(login.state.value.receipt!!.claimed)
        assertEquals(1, claims)
        job.cancelAndJoin()
    }

    @Test fun offlineColdStartLostReplyAndForegroundBoundary() = runTest {
        online.value = false
        var calls = 0
        val login = DailyLogin(uid, partition, online, {
            calls++
            if (calls == 1) throw java.io.IOException()
            reply(it, calls - 2)
        }, { _, _ -> error("Unexpected claim") }, { refreshed.add(it) }, { currentTime })
        val job = launch { login.foreground() }
        runCurrent()
        assertEquals(LoginStatus.OFFLINE, login.state.value.status)
        assertEquals(0, calls)
        online.value = true
        runCurrent()
        assertEquals(LoginStatus.RETRY, login.state.value.status)
        assertNull(login.state.value.receipt)
        advanceTimeBy(3001)
        assertEquals(1, login.state.value.receipt!!.streak)
        assertFalse(login.beginPresentation(login.state.value.receipt!!))
        assertEquals(listOf("alice"), refreshed)
        login.retry()
        runCurrent()
        assertEquals(2, calls)
        advanceTimeBy(10000)
        assertEquals(2, login.state.value.receipt!!.streak)
        job.cancelAndJoin()
        advanceTimeBy(20000)
        assertEquals(3, calls)
        val resumed = launch { login.foreground() }
        runCurrent()
        assertEquals(3, login.state.value.receipt!!.streak)
        resumed.cancelAndJoin()
    }

    @Test fun delayedOldIdentityCannotUpdateNewAccountOrGuest() = runTest {
        val login = DailyLogin(uid, partition, online, { owner ->
            if (owner == "alice") withContext(NonCancellable) { delay(500) }
            reply(owner)
        }, { _, _ -> error("Unexpected claim") }, { refreshed.add(it) }, { currentTime })
        val job = launch { login.foreground() }
        runCurrent()
        uid.value = "bob"
        advanceTimeBy(501)
        assertTrue(refreshed.isEmpty())
        partition.value = "bob"
        runCurrent()
        assertEquals(listOf("bob"), refreshed)
        assertEquals("bob", login.state.value.receipt!!.uid)
        uid.value = null
        runCurrent()
        assertNull(login.state.value.receipt)
        job.cancelAndJoin()
    }
}
