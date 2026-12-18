package paper.server

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.Base64
import java.util.UUID

internal fun fingerprint(input: String) = java.security.MessageDigest.getInstance("SHA-256")
    .digest(input.toByteArray()).joinToString("") { "%02x".format(it) }

class PencilsTest {
    private val db = ContractStore()
    private val clock = TestClock(Instant.EPOCH)
    private val play = PlayVerifier { _, token, _ -> check(token != "invalid") }
    private val store = Pencils(db, clock, play)
    private fun reserve(uid: String, id: String, revision: Long) = store.reserve(uid, id, revision,
        "a".repeat(64), fingerprint("0".repeat(180)), "0".repeat(180))
    private fun id() = UUID.randomUUID().toString()

    @Test fun serverBuildsRecoverableResultsForEveryGeometryAndRejectsNoOp() {
        for (size in listOf(6, 9, 16)) {
            val cells = size * size
            val input = "1" + "0".repeat(cells - 1) + "00000001" + "0000".repeat(cells - 2)
            val uid = "user$size"
            val use = id()
            fun reserveBoard(data: String) = store.reserve(uid, use, 0, "a".repeat(64), fingerprint(data), data)
            assertThrows(Rejected::class.java) { reserveBoard(input.dropLast(1)) }
            assertThrows(Rejected::class.java) { reserveBoard(input.replaceRange(cells, cells + 4, "0001")) }
            reserveBoard(input)
            val result = store.finish(uid, use, true).text("result")
            assertEquals(input.take(cells), result.take(cells))
            val notes = result.drop(cells).chunked(4).map { it.toInt(16) }
            assertEquals(0, notes[0])
            assertEquals((1 shl size) - 1, notes[1]) // manual conflicting 1 preserved
            assertEquals((1 shl size) - 2, notes[size])
            assertEquals("NO_CANDIDATES", assertThrows(Rejected::class.java) { reserveBoard(result) }.code)
        }
    }

    @Test fun firstSignInRetriesAndAccountSwitchAreIsolated() {
        db.conflict = { store.balance("a") }
        assertEquals(5L, store.balance("a").number("free"))
        val use = id()
        reserve("a", use, 0)
        store.finish("a", use, true)
        assertEquals(5L, store.balance("b").number("free"))
        assertEquals(4L, Pencils(db, clock, play).balance("a").number("free"))
    }

    @Test fun sharedFreeFirstNoDoubleSpendOrStaleOverwrite() {
        store.redeem("a", "fast_pencil_5", "receipt")
        repeat(10) { index ->
            val before = store.balance("a")
            val use = id()
            reserve("a", use, before.number("revision"))
            assertThrows(Rejected::class.java) { reserve("a", id(), before.number("revision")) }
            val result = store.finish("a", use, true)
            assertEquals("COMMITTED", result["outcome"])
            val duplicate = store.finish("a", use, true)
            assertEquals("ALREADY_COMMITTED", duplicate["outcome"])
            assertEquals(result["revision"], duplicate["revision"])
            store.delivered("a", use)
            assertEquals(maxOf(0L, 4L - index), result.number("free"))
            assertEquals(minOf(5L, 9L - index), result.number("paid"))
        }
        assertThrows(Rejected::class.java) { reserve("a", id(), store.balance("a").number("revision")) }
    }

    @Test fun failedSaveAndOrphanedLeaseNeverCharge() {
        val use = id()
        reserve("a", use, 0)
        assertEquals(5L, store.finish("a", use, false).number("free"))
        val abandoned = id()
        reserve("a", abandoned, 2)
        clock.time = clock.time.plusSeconds(301)
        assertEquals(5L, store.finish("a", abandoned, true).number("free"))
    }

    @Test fun permanentReceiptsAndOldOperationsCannotTouchNewLease() {
        val old = id()
        reserve("a", old, 0)
        reserve("a", old, 0)
        assertEquals("UNKNOWN_OPERATION", store.finish("b", old, true)["outcome"])
        assertEquals("CANCELLED", store.finish("a", old, false)["outcome"])
        assertThrows(Rejected::class.java) { reserve("a", old, 2) }
        val expired = id()
        reserve("a", expired, 2)
        clock.time = clock.time.plusSeconds(300)
        assertEquals("EXPIRED", store.finish("a", expired, true)["outcome"])
        val live = id()
        reserve("a", live, 4)
        assertEquals("EXPIRED", store.finish("a", expired, true)["outcome"])
        assertEquals("CANCELLED", store.finish("a", old, true)["outcome"])
        val committed = store.finish("a", live, true)
        assertEquals("free", committed["bucket"])
        assertEquals(live, store.balance("a")["delivery"])
        store.delivered("a", live)
        assertThrows(Rejected::class.java) { reserve("a", live, 7) }
        val newer = id()
        reserve("a", newer, 7)
        val retry = store.finish("a", live, true)
        assertEquals(committed["resultRevision"], retry["resultRevision"])
        assertEquals(true, retry["busy"])
        assertEquals(4L, retry["free"])
    }

    @Test fun acknowledgementRetryCannotClearAnotherDeliveryOrInventProof() {
        val first = id()
        reserve("a", first, 0)
        store.finish("a", first, true)
        assertThrows(Rejected::class.java) { store.delivered("b", first) }
        val next = id()
        db.conflict = {
            store.delivered("a", first)
            clock.time = clock.time.plusSeconds(1)
            reserve("a", next, 3)
            store.finish("a", next, true)
        }
        val retry = store.delivered("a", first)
        assertEquals(0L, retry["deliveredAt"])
        assertEquals(next, retry["delivery"])
        assertEquals(3L, retry["free"])
        assertEquals(retry, store.delivered("a", first))
        val wallet = db.docs.getValue("pencilWallets/a")
        db.docs["pencilWallets/a"] = wallet.copy(data = wallet.data + ("delivery" to ""))
        assertEquals("DELIVERY_MISMATCH", assertThrows(Rejected::class.java) {
            store.delivered("a", next)
        }.code)
        assertFalse(db.docs.getValue("pencilWallets/a/operations/$next").data.containsKey("deliveredAt"))
    }

    @Test fun conflictingDeviceCannotDoubleReserveOrSpend() {
        val first = id()
        db.conflict = { reserve("a", first, 0) }
        assertThrows(Rejected::class.java) { reserve("a", id(), 0) }
        db.conflict = { store.finish("a", first, true) }
        assertEquals("ALREADY_COMMITTED", store.finish("a", first, true)["outcome"])
        assertEquals(4L, store.balance("a")["free"])
    }

    @Test fun verifiedReceiptGrantedOnceAcrossConflictReconciliationAndAccounts() {
        var total = 0L
        for (count in listOf(5, 10, 20)) {
            val sku = "fast_pencil_$count"
            val token = id()
            db.conflict = { store.redeem("a", sku, token) }
            total += count
            assertEquals(total, store.redeem("a", sku, token).number("paid"))
            // Client lost the reply before consume: no second grant or verification needed.
            assertEquals(total, Pencils(db, clock, null).redeem("a", sku, token).number("paid"))
            assertThrows(Rejected::class.java) { store.redeem("b", sku, token) }
        }
        assertThrows(IllegalStateException::class.java) { store.redeem("a", "fast_pencil_5", "invalid") }
        assertEquals(total, store.balance("a").number("paid"))
    }

    @Test fun publisherResponseMustBePaidUnconsumedAndBound() {
        fun receipt(state: Int, used: Int = 0, account: String = "owner") = buildJsonObject {
            put("purchaseState", state)
            put("consumptionState", used)
            put("obfuscatedExternalAccountId", account)
        }
        verifyReceipt(receipt(0), "fast_pencil_5", "owner")
        for (invalid in listOf(receipt(1), receipt(2), receipt(0, 1), receipt(0, account = "other"))) {
            assertThrows(Rejected::class.java) { verifyReceipt(invalid, "fast_pencil_5", "owner") }
        }
    }

    @Test fun refundsAreAuditedIdempotentAndNeverTakeFreeInventory() {
        val uid = "refund-${id()}"
        val token = "purchase-${id()}"
        store.redeem(uid, "fast_pencil_10", token)
        val before = store.balance(uid)
        assertEquals(10L, before.number("paid"))
        val first = store.voidPurchase(uid, "fast_pencil_10", token, "rtdn-${id()}", "USER_REFUND", 10)
        assertEquals("REFUNDED", first["outcome"])
        assertEquals(0L, first.number("paid"))
        assertEquals(5L, first.number("free"))
        assertEquals(0L, first.number("paidDebt"))
        val duplicate = store.voidPurchase(uid, "fast_pencil_10", token, first.text("event"), "USER_REFUND", 10)
        assertEquals("ALREADY_RECORDED", duplicate["outcome"])
        assertEquals(5L, duplicate.number("free"))
        assertEquals(0L, duplicate.number("paid"))
    }

    @Test fun refundAfterPaidUseCreatesDebtAndFutureCreditsRepayIt() {
        val uid = "debt-${id()}"
        val token = "purchase-${id()}"
        store.redeem(uid, "fast_pencil_5", token)
        repeat(10) {
            val wallet = store.balance(uid)
            val use = id()
            reserve(uid, use, wallet.number("revision"))
            store.finish(uid, use, true)
            store.delivered(uid, use)
        }
        val spent = store.balance(uid)
        assertEquals(0L, spent.number("free"))
        assertEquals(0L, spent.number("paid"))
        val refund = store.voidPurchase(uid, "fast_pencil_5", token, "void-${id()}", "VOIDED_PURCHASE", 5)
        assertEquals(5L, refund.number("paidDebt"))
        assertEquals(0L, refund.number("free"))
        assertEquals(0L, refund.number("paid"))
        val newToken = "purchase-${id()}"
        val credited = store.redeem(uid, "fast_pencil_5", newToken)
        assertEquals(0L, credited.number("paid"))
        assertEquals(0L, credited.number("paidDebt"))
        assertEquals(0L, credited.number("free"))
    }

    @Test fun refundEventsAndPurchasesAreAccountScopedAndAuthenticityIsChecked() {
        val token = "purchase-${id()}"
        store.redeem("refund-a", "fast_pencil_5", token)
        assertThrows(Rejected::class.java) {
            store.voidPurchase("refund-b", "fast_pencil_5", token, "event-${id()}", "VOID")
        }
        val secret = "test-secret".toByteArray()
        val reason = "VOIDED"
        val eventId = "signed-${id()}"
        val now = System.currentTimeMillis()
        val unsigned = PlayVoidEvent(eventId, "refund-a", "fast_pencil_5", token, reason,
            refundedQuantity = 1, occurredAtMillis = now, expiresAtMillis = now + 60_000,
            nonce = "nonce-${id()}")
        val signature = javax.crypto.Mac.getInstance("HmacSHA256").run {
            init(javax.crypto.spec.SecretKeySpec(secret, algorithm))
            java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                doFinal(canonicalPlayVoid(unsigned).also { })
            )
        }
        val reconciler = PlayVoidReconciler(store, HmacPlayVoidVerifier(secret, java.time.Clock.systemUTC()))
        assertEquals("REFUNDED", reconciler.accept(
            unsigned.copy(signature = signature)
        )["outcome"])
        assertThrows(Rejected::class.java) {
            reconciler.accept(unsigned.copy(eventId = "bad-${id()}", signature = "bad"))
        }
    }

    @Test fun notificationFreshnessNonceAndAdapterIdentityAreEnforced() {
        val clock = java.time.Clock.fixed(java.time.Instant.ofEpochMilli(1_000_000), java.time.ZoneOffset.UTC)
        val secret = "security-test".toByteArray()
        fun event(
            at: Long = clock.millis(), expiry: Long = at + 60_000,
            nonce: String = "nonce-${id()}"
        ) = PlayVoidEvent(id(), "alice", "fast_pencil_5", "token-${id()}", "VOID",
            packageName = "com.paper.sudoku", nonce = nonce, occurredAtMillis = at,
            expiresAtMillis = expiry)
        fun signed(e: PlayVoidEvent) = javax.crypto.Mac.getInstance("HmacSHA256").run {
            init(javax.crypto.spec.SecretKeySpec(secret, algorithm))
            Base64.getUrlEncoder().withoutPadding().encodeToString(
                doFinal(canonicalPlayVoid(e).also { })
            )
        }
        val verifier = HmacPlayVoidVerifier(secret, clock)
        verifier.verify(event().let { it.copy(signature = signed(it)) })
        assertThrows(Rejected::class.java) {
            val e = event(at = 900_000, expiry = 960_000)
            verifier.verify(e.copy(signature = signed(e)))
        }
        assertThrows(Rejected::class.java) {
            val e = event(at = 1_100_001, expiry = 1_160_001)
            verifier.verify(e.copy(signature = signed(e)))
        }
        assertThrows(Rejected::class.java) {
            verifier.verify(event().copy(signature = "invalid"))
        }
        val adapter = GooglePlayVoidAdapter(
            PubSubOidcAuthenticator { authorization, audience, project, account ->
                authorization == "Bearer oidc" && audience == "aud" &&
                    project == "project" && account == "relay@example"
            },
            PlayPurchaseIdentityVerifier { packageName, product, token ->
                assertEquals("com.paper.sudoku", packageName)
                VerifiedPlayVoidPurchase("alice", product, token, 2)
            }
        )
        val normalized = adapter.normalize(
            "Bearer oidc", "aud", "project", "relay@example",
            PlayVoidEnvelope("event-${id()}", "com.paper.sudoku", "fast_pencil_5",
                "token-${id()}", "VOID", "sig", "nonce-${id()}", clock.millis(),
                clock.millis() + 60_000)
        )
        assertEquals("alice", normalized.uid)
        assertEquals(2L, normalized.refundedQuantity)
        assertThrows(Rejected::class.java) {
            adapter.normalize("Bearer wrong", "aud", "project", "relay@example",
                PlayVoidEnvelope("event-${id()}", "com.paper.sudoku", "fast_pencil_5",
                    "token", "VOID", "sig", "nonce-${id()}", clock.millis(),
                    clock.millis() + 60_000))
        }
    }

    @Test fun refundNonceCannotBeReplayedAcrossDistinctEvents() {
        val uid = "nonce-owner-${id()}"
        val token = "nonce-token-${id()}"
        val nonce = "nonce-${id()}"
        val first = store.voidPurchase(uid, "fast_pencil_5", token, "event-${id()}",
            "VOID", 1, nonce, System.currentTimeMillis(), System.currentTimeMillis() + 60_000)
        assertEquals("PENDING", first["outcome"])
        assertThrows(Rejected::class.java) {
            store.voidPurchase(uid, "fast_pencil_5", token, "event-${id()}",
                "VOID", 1, nonce, System.currentTimeMillis(), System.currentTimeMillis() + 60_000)
        }
    }

    @Test fun refundCanArriveBeforeRedemptionAndIsAppliedExactlyOnce() {
        val uid = "out-of-order-${id()}"
        val token = "purchase-${id()}"
        val event = "early-${id()}"
        val pending = store.voidPurchase(uid, "fast_pencil_10", token, event, "VOIDED", 3)
        assertEquals("PENDING", pending["outcome"])
        val credited = store.redeem(uid, "fast_pencil_10", token)
        assertEquals(7L, credited.number("paid"))
        assertEquals("ALREADY_RECORDED",
            store.voidPurchase(uid, "fast_pencil_10", token, event, "VOIDED", 3)["outcome"])
        assertEquals(7L, store.balance(uid).number("paid"))
    }

    @Test fun partialRefundsCannotExceedOriginalQuantity() {
        val uid = "partial-${id()}"
        val token = "purchase-${id()}"
        store.redeem(uid, "fast_pencil_10", token)
        val first = store.voidPurchase(uid, "fast_pencil_10", token, "part-a-${id()}", "PARTIAL", 3)
        assertEquals(7L, first.number("paid"))
        val second = store.voidPurchase(uid, "fast_pencil_10", token, "part-b-${id()}", "PARTIAL", 7)
        assertEquals(0L, second.number("paid"))
        assertThrows(Rejected::class.java) {
            store.voidPurchase(uid, "fast_pencil_10", token, "part-c-${id()}", "PARTIAL", 1)
        }
        assertEquals(5L, store.balance(uid).number("free"))
        assertEquals(0L, store.balance(uid).number("paid"))
    }

    @Test fun concurrentRedemptionAndRefundConvergeThroughPendingInbox() {
        val uid = "race-${id()}"
        val token = "purchase-${id()}"
        db.conflict = {
            store.voidPurchase(uid, "fast_pencil_5", token, "race-event-${id()}", "VOIDED", 5)
        }
        val result = store.redeem(uid, "fast_pencil_5", token)
        assertEquals(0L, result.number("paid"))
        assertEquals(5L, result.number("free"))
        assertEquals(0L, store.balance(uid).number("paid"))
    }

    @Test fun pendingRefundIndexAndEachEventMustMatchRedeemingOwnerProductAndToken() {
        val uid = "owner-${id()}"
        val token = "purchase-${id()}"
        val event = "pending-${id()}"
        val hash = fingerprint(token)
        val indexPath = "pencilRefundsByToken/$hash"
        val eventPath = "pencilRefunds/$event"
        store.voidPurchase(uid, "fast_pencil_5", token, event, "VOID", 2)
        val originalIndex = db.docs.getValue(indexPath)
        val originalEvent = db.docs.getValue(eventPath)
        val originalWallet = store.balance(uid)
        fun rejects(indexChange: Fields = emptyMap(), eventChange: Fields = emptyMap()) {
            db.docs[indexPath] = originalIndex.copy(data = originalIndex.data + indexChange)
            db.docs[eventPath] = originalEvent.copy(data = originalEvent.data + eventChange)
            assertEquals("INVALID_REFUND", assertThrows(Rejected::class.java) {
                store.redeem(uid, "fast_pencil_5", token)
            }.code)
            assertEquals(originalWallet.number("paid"), store.balance(uid).number("paid"))
            assertNull(db.read("pencilReceipts/$hash"))
        }
        for (field in listOf("uid", "product", "tokenHash")) {
            rejects(indexChange = mapOf(field to "mismatch"))
            rejects(eventChange = mapOf(field to "mismatch"))
        }
        rejects(eventChange = mapOf("quantity" to 6L))
        rejects(eventChange = mapOf("quantity" to 1L)) // index and event must agree
        db.docs[indexPath] = originalIndex
        db.docs[eventPath] = originalEvent
        assertEquals(3L, store.redeem(uid, "fast_pencil_5", token).number("paid"))
        assertEquals(3L, store.redeem(uid, "fast_pencil_5", token).number("paid"))
    }
}
