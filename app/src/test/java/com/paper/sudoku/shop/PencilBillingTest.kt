package com.paper.sudoku.shop

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.Purchase.PurchaseState
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.repository.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PencilBillingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "billing-${UUID.randomUUID()}.db"
    private fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name)
        .allowMainThreadQueries().build()
    private var db = open()
    private val dao get() = db.pencilPurchaseDao()
    private val row = PencilPurchase("alice", "token", "fast_pencil_5", 5)
    private var owner = "alice"
    private val noRedeem: suspend (String, String, String) -> Unit = { _, _, _ -> fail("Unexpected redemption") }
    private val noConsume: (String, (Int) -> Unit) -> Unit = { _, _ -> fail("Unexpected consumption") }

    @After fun close() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test fun onlyCompletedPurchasesBoundToThisAccountReachVerification() {
        val account = playAccount("alice")
        assertEquals(64, account.length)
        assertEquals(Checkout.FAILED, checkout(PurchaseState.UNSPECIFIED_STATE, account, owner))
        assertEquals(Checkout.PENDING, checkout(PurchaseState.PENDING, account, owner))
        assertEquals(Checkout.OTHER_ACCOUNT, checkout(PurchaseState.PURCHASED, account, "bob"))
        assertEquals(Checkout.OTHER_ACCOUNT, checkout(PurchaseState.PURCHASED, account, null))
        assertEquals(Checkout.VERIFY, checkout(PurchaseState.PURCHASED, account, owner))
    }

    @Test fun vaultOwnershipConflictRequiresAConcreteDifferentPlayOwner() {
        assertFalse(isVaultOwnershipConflict(null, "alice", "alice"))
        assertFalse(isVaultOwnershipConflict(playAccount("alice"), "alice", "alice"))
        assertFalse(isVaultOwnershipConflict(playAccount("bob"), "alice", "bob"))
        assertTrue(isVaultOwnershipConflict(playAccount("bob"), "alice", "alice"))
    }

    @Test fun duplicateAndRestartRetryConsumptionWithoutCreditingAgain() = runBlocking {
        dao.insert(row)
        var verified = false
        assertFalse(dao.fulfill(row, { owner }, { uid, product, token ->
            assertEquals(listOf("alice", "fast_pencil_5", "token"), listOf(uid, product, token))
            verified = true
        }, { _, reply ->
            assertTrue(verified)
            reply(BillingResponseCode.SERVICE_UNAVAILABLE)
        }))
        db.close()
        db = open()
        dao.insert(row)
        val retry = dao.pending(owner).single()
        assertEquals("CREDITED", retry.state)
        assertTrue(dao.fulfill(retry, { owner }, noRedeem, { _, reply -> reply(BillingResponseCode.OK) }))
        assertTrue(dao.pending(owner).isEmpty())
    }

    @Test fun failedVerificationCannotConsumeOrAdvanceTheRow() = runBlocking {
        dao.insert(row)
        try {
            dao.fulfill(row, { owner }, { _, _, _ -> throw IOException() }, noConsume)
            fail("Expected verification failure")
        } catch (_: IOException) { }
        assertEquals(row, dao.pending(owner).single())
    }

    @Test fun switchingAccountDuringRedemptionCannotConsumeForAnotherOwner() = runBlocking {
        dao.insert(row)
        assertFalse(dao.fulfill(row, { owner }, { _, _, _ -> owner = "bob" }, noConsume))
        assertTrue(dao.pending(owner).isEmpty())
        val credited = dao.pending("alice").single()
        assertEquals("CREDITED", credited.state)
        assertFalse(dao.fulfill(credited, { owner }, noRedeem, noConsume))
    }

    @Test fun synchronousPlayFailureLeavesOnlyFailedPurchaseForRetry() = runBlocking {
        val one = row.copy(state = "CREDITED")
        val two = one.copy(token = "second", product = "fast_pencil_20", quantity = 20)
        dao.insert(one)
        dao.insert(two)
        try {
            dao.fulfill(one, { owner }, noRedeem, { _, _ -> throw IOException() })
            fail("Expected Play failure")
        } catch (_: IOException) { }
        assertTrue(dao.fulfill(two, { owner }, noRedeem, { _, reply -> reply(BillingResponseCode.OK) }))
        assertEquals(listOf(one), dao.pending(owner))
    }

    @Test fun missingCallbackTimesOutThenRetryIgnoresStaleAndDuplicateResponses() = runBlocking {
        val credited = row.copy(state = "CREDITED")
        dao.insert(credited)
        lateinit var stale: (Int) -> Unit
        assertFalse(dao.fulfill(credited, { owner }, noRedeem, { _, reply -> stale = reply }, 30))
        assertEquals(credited, dao.pending(owner).single())
        assertFalse(dao.fulfill(credited, { owner }, noRedeem, { _, reply ->
            stale(BillingResponseCode.OK)
            reply(BillingResponseCode.SERVICE_UNAVAILABLE)
            reply(BillingResponseCode.OK)
        }))
        assertEquals(credited, dao.pending(owner).single())
        assertTrue(dao.fulfill(credited, { owner }, noRedeem, { _, reply -> reply(BillingResponseCode.ITEM_NOT_OWNED) }))
        assertTrue(dao.pending(owner).isEmpty())
    }

    @Test fun cancellationPreservesTheLastDurablePhase() = runBlocking {
        dao.insert(row)
        val redeeming = launch(start = CoroutineStart.UNDISPATCHED) {
            dao.fulfill(row, { owner }, { _, _, _ -> awaitCancellation() }, noConsume)
        }
        redeeming.cancelAndJoin()
        assertEquals(row, dao.pending(owner).single())
        val started = CompletableDeferred<Unit>()
        val consuming = launch {
            dao.fulfill(row, { owner }, { _, _, _ -> }, { _, _ -> started.complete(Unit) })
        }
        withTimeout(5000) { started.await() }
        consuming.cancelAndJoin()
        assertEquals("CREDITED", dao.pending(owner).single().state)
    }
}
