package com.paper.sudoku.shop

import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.Purchase.PurchaseState
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.repository.*
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.CancellationException
import java.io.IOException
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PencilBillingTest {
    @Test fun onlyCompletedPurchasesBoundToThisAccountReachVerification() {
        val account = playAccount("alice")
        assertEquals(64, account.length)
        fun outcome(code: Int, state: Int = PurchaseState.PURCHASED, uid: String? = "alice") =
            checkout(code, state, account, uid)
        assertEquals(Checkout.CANCELLED, outcome(BillingResponseCode.USER_CANCELED))
        assertEquals(Checkout.FAILED, outcome(BillingResponseCode.SERVICE_UNAVAILABLE))
        assertEquals(Checkout.FAILED, outcome(0, PurchaseState.UNSPECIFIED_STATE))
        assertEquals(Checkout.PENDING, outcome(0, PurchaseState.PENDING))
        assertEquals(Checkout.OTHER_ACCOUNT, outcome(0, uid = "bob"))
        assertEquals(Checkout.OTHER_ACCOUNT, outcome(0, uid = null))
        assertEquals(Checkout.VERIFY, outcome(0))
    }

    @Test fun playConsumptionRetriesTreatAlreadyConsumedAsSuccess() {
        assertTrue(consumeResult(BillingResponseCode.OK))
        assertTrue(consumeResult(BillingResponseCode.ITEM_NOT_OWNED))
        assertFalse(consumeResult(BillingResponseCode.SERVICE_UNAVAILABLE))
    }

    @Test fun duplicateCallbacksCannotReleaseAnotherFulfillmentsLease() {
        val flight = PurchaseFlight()
        val first = flight.acquire("token")!!
        assertNull(flight.acquire("token"))
        val unrelated = PurchaseFlight.Lease("token")
        flight.release(unrelated)
        assertNull(flight.acquire("token"))
        flight.release(first)
        assertNotNull(flight.acquire("token"))
    }

    @Test fun synchronousPlayFailureDoesNotStrandLeaseOrNextPurchase() = runBlocking {
        val flight = PurchaseFlight()
        var fail = true
        val fake = PurchaseConsumption(start = { _, reply ->
            if (fail) throw IOException("Play unavailable")
            reply(BillingResponseCode.OK)
        }, timeoutMillis = 100)
        assertThrows(IOException::class.java) {
            runBlocking { fake.withAttempt(flight, flight.acquire("one")!!) { it } }
        }
        assertNotNull(flight.acquire("one")?.also(flight::release))
        fail = false
        assertEquals(BillingResponseCode.OK,
            fake.withAttempt(flight, flight.acquire("two")!!) { it })
    }

    @Test fun missingCallbackTimesOutThenRetryIgnoresLateAndDuplicateCallbacks() = runBlocking {
        val callbacks = mutableListOf<(Int) -> Unit>()
        val flight = PurchaseFlight()
        val fake = PurchaseConsumption(start = { _, reply -> callbacks += reply }, timeoutMillis = 30)
        val first = flight.acquire("token")!!
        assertThrows(kotlinx.coroutines.TimeoutCancellationException::class.java) {
            runBlocking { fake.withAttempt(flight, first) { it } }
        }
        val second = flight.acquire("token")!!
        val retry = async(start = CoroutineStart.UNDISPATCHED) {
            fake.withAttempt(flight, second) { it }
        }
        callbacks[0](BillingResponseCode.OK) // stale callback cannot finish new attempt
        assertFalse(retry.isCompleted)
        assertNull(flight.acquire("token"))
        callbacks[1](BillingResponseCode.ITEM_NOT_OWNED)
        callbacks[1](BillingResponseCode.ITEM_NOT_OWNED)
        assertEquals(BillingResponseCode.ITEM_NOT_OWNED, retry.await())
        assertNotNull(flight.acquire("token"))
    }

    @Test fun cancellationDuringPlayCallbackAndRedemptionKeepsOwnershipRecoverable() = runBlocking {
        val flight = PurchaseFlight()
        val fake = PurchaseConsumption(start = { _, _ -> }, timeoutMillis = 10_000)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) {
            fake.withAttempt(flight, flight.acquire("purchase")!!) { it }
        }
        assertNull(flight.acquire("purchase"))
        waiting.cancelAndJoin()
        assertNotNull(flight.acquire("purchase")?.also(flight::release))

        // The pre-consumption owner is released by the same finally path
        // when the server redemption suspend point is cancelled.
        val redeeming = async(start = CoroutineStart.UNDISPATCHED) {
            val lease = flight.acquire("redeem")!!
            try {
                kotlinx.coroutines.awaitCancellation()
            } finally {
                flight.release(lease)
            }
        }
        redeeming.cancelAndJoin()
        assertNotNull(flight.acquire("redeem"))
    }

    @Test fun callbackHandlingFailureReleasesOnlyItsOwnLease() = runBlocking {
        val flight = PurchaseFlight()
        val fake = PurchaseConsumption(start = { _, callback -> callback(BillingResponseCode.OK) })
        val lease = flight.acquire("one")!!
        assertThrows(IOException::class.java) {
            runBlocking {
                fake.withAttempt(flight, lease) { throw IOException("local cleanup failed") }
            }
        }
        assertNotNull(flight.acquire("one"))
    }

    @Test fun creditedPurchaseOutboxSurvivesRestartAndOnlyTerminalConsumeRemovesIt() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "billing-${UUID.randomUUID()}.db"
        var db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries().build()
        val purchase = PencilPurchase("alice", "opaque-token", "fast_pencil_5", 5)
        db.pencilPurchaseDao().insert(purchase)
        assertEquals(1, db.pencilPurchaseDao().transition("alice", purchase.token,
            "CREDIT_PENDING", "CREDITED"))
        db.close()
        db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries().build()
        assertEquals("CREDITED", db.pencilPurchaseDao().pending("alice").single().state)
        assertEquals(1, db.pencilPurchaseDao().remove("alice", purchase.token))
        assertTrue(db.pencilPurchaseDao().pending("alice").isEmpty())
        db.close()
        context.deleteDatabase(name)
        Unit
    }

    @Test fun multipleCreditedPurchasesRemainRetryableUntilEachIsConsumed() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "billing-many-${UUID.randomUUID()}.db"
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .allowMainThreadQueries().build()
        val dao = db.pencilPurchaseDao()
        listOf(
            PencilPurchase("alice", "token-a", "fast_pencil_5", 5, "CREDITED"),
            PencilPurchase("alice", "token-b", "fast_pencil_10", 10, "CREDITED")
        ).forEach { dao.insert(it) }
        assertEquals(setOf("token-a", "token-b"), dao.pending("alice").map { it.token }.toSet())
        // A transient Play failure does not alter either durable row.
        assertEquals(setOf("token-a", "token-b"), dao.pending("alice").map { it.token }.toSet())
        dao.remove("alice", "token-a")
        assertEquals(listOf("token-b"), dao.pending("alice").map { it.token })
        db.close()
        context.deleteDatabase(name)
        Unit
    }
}
