package paper.server

import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.Assert.*
import org.junit.Test

class FutureSightTest {
    private val db = ContractStore()
    private val clock = TestClock(Instant.EPOCH)
    private val keys = PurchaseIdentity(ByteArray(32) { 9 })
    private val wallet = FutureSight(db, clock, keys)
    private val actor = Principal("alpha", "provider-one", 0)
    private val attempt = "a".repeat(64)
    private fun id() = UUID.randomUUID().toString()
    private fun race(block: () -> Fields): List<Fields> {
        val pool = Executors.newFixedThreadPool(6)
        return try { pool.invokeAll(List(12) { Callable { block() } }).map { it.get() } }
        finally { pool.shutdownNow() }
    }

    @Test fun oneGrantAcrossConcurrentSignInsAndRecreation() {
        assertThrows(Rejected::class.java) { wallet.balance(actor.copy(googleSubject = null), id()) }
        val replies = race { wallet.balance(actor, id()) }
        assertEquals(1, replies.count { it["welcome"] == true })
        assertTrue(replies.all { it["balance"] == 3L })
        db.eraseTree("sightWallets/alpha")
        assertEquals(0L, wallet.balance(actor.copy(uid = "beta"), id())["balance"])
        assertEquals(3L, wallet.balance(Principal("other", "provider-two", 0), id())["balance"])
    }

    @Test fun retriesAndStaleClientsCannotDoubleCharge() {
        val request = id()
        assertEquals(wallet.balance(actor, request), wallet.balance(actor, request))
        val use = id()
        assertTrue(race { wallet.use(actor, use, 1, attempt) }.all { it["balance"] == 2L })
        assertThrows(Rejected::class.java) { wallet.use(actor, use, 1, "b".repeat(64)) }
        assertThrows(Rejected::class.java) { wallet.use(actor, id(), 1, attempt) }
        clock.time = clock.time.plusSeconds(25)
        assertThrows(Rejected::class.java) { wallet.use(actor, use, 1, attempt) }
        wallet.use(actor, id(), 2, attempt)
        wallet.use(actor, id(), 3, attempt)
        assertThrows(Rejected::class.java) { wallet.use(actor, id(), 4, attempt) }
        assertEquals(0L, wallet.balance(actor, id())["balance"])
    }

    @Test fun existingBalanceAndClosureFence() {
        db.atomic { it.create("sightWallets/alpha", record("balance" to 7L, "revision" to 5L)) }
        assertEquals(10L, wallet.balance(actor, id())["balance"])
        db.atomic { it.create("accountClosures/alpha", record("pending" to true)) }
        assertThrows(Rejected::class.java) { wallet.use(actor, id(), 6, attempt) }
        assertThrows(Rejected::class.java) { wallet.balance(actor, id()) }
    }
}
