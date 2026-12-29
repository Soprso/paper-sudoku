package paper.server

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.OffsetDateTime
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class DailyRewardsTest {
    private val db = ContractStore()
    private val start = Instant.parse("2028-02-26T21:30:00Z")
    private fun visit(offset: Int, uid: String = "alice") =
        DailyRewards(db).visit(uid, start.plusSeconds(offset * 86400L))
    private fun collect(offset: Int, uid: String = "alice") =
        DailyRewards(db).collect(uid, start.plusSeconds(offset * 86400L), start.epochSecond / 86400 + offset)
    private fun balance(path: String, key: String) = db.read(path)?.data?.get(key) ?: 0L

    @Test fun twoFullCyclesLeapDayRestartAndGap() {
        val gifts = listOf(1 to 0, 0 to 1, 1 to 1, 2 to 0, 0 to 2, 2 to 1, 3 to 2)
        var p = 0L
        var s = 0L
        repeat(15) { i ->
            val offer = visit(i)
            assertEquals(false, offer["granted"])
            assertEquals(offer, visit(i))
            assertEquals(p, balance("pencilWallets/alice", "earned"))
            assertEquals(s, balance("sightWallets/alice", "balance"))
            val receipt = collect(i)
            p += gifts[i % 7].first
            s += gifts[i % 7].second
            assertEquals(true, receipt["granted"])
            assertEquals(receipt + ("granted" to false), visit(i))
            assertEquals(visit(i), collect(i))
            assertEquals(i + 1L, receipt["streak"])
            assertEquals((i + 1L) / 7, receipt["cycles"])
            assertEquals(p, balance("pencilWallets/alice", "earned"))
            assertEquals(s, balance("sightWallets/alice", "balance"))
        }
        val next = visit(16)
        assertEquals(1L, next["streak"])
        assertEquals(15L, next["longest"])
        assertEquals(2L, next["cycles"])
        assertEquals(16L, next["days"])
        assertEquals(p, balance("pencilWallets/alice", "earned"))
        assertEquals(s, balance("sightWallets/alice", "balance"))
        assertEquals(1L, visit(16, "bob")["days"])
        collect(16, "bob")
        assertEquals(1L, balance("pencilWallets/bob", "earned"))
    }

    @Test fun missedCollectionExpiresButDoesNotBreakStreakOrDebitAnyWallet() {
        val pencils = Pencils(db, TestClock(start), null)
        val before = pencils.balance("alice")
        assertEquals(5L, before.number("free"))
        assertThrows(Rejected::class.java) { collect(0) }
        val first = visit(0)
        assertEquals(before, pencils.balance("alice"))
        assertEquals(0L, first["claimedMask"])
        assertThrows(Rejected::class.java) {
            DailyRewards(db).collect("alice", Instant.ofEpochMilli(first.number("reset")), first.number("day"))
        }
        assertEquals(2L, visit(1)["streak"])
        assertEquals(2L, collect(1)["claimedMask"])
        assertEquals(before, pencils.balance("alice"))
        assertEquals(1L, balance("sightWallets/alice", "balance"))
        assertEquals(2L, visit(2)["claimedMask"])
        assertEquals(6L, collect(2)["claimedMask"])
        assertEquals(1L, pencils.balance("alice")["earned"])
        assertEquals(2L, balance("sightWallets/alice", "balance"))
    }

    @Test fun previousAutomaticCreditIsAlreadyClaimedEvenIfSpent() {
        val path = "sightWallets/alice/login/current"
        visit(0)
        db.atomic { tx ->
            val old = tx.get(path)!!.data - "claimedMask"
            tx.set(path, old)
            tx.set("pencilWallets/alice", initialPencilWallet() + ("earned" to 7L))
        }
        val before = db.docs.toMap()
        assertEquals(1L, visit(0)["claimedMask"])
        assertEquals(false, collect(0)["granted"])
        assertEquals(before, db.docs)
        assertEquals(1L, visit(1)["claimedMask"])
        assertEquals(3L, collect(1)["claimedMask"])
        assertEquals(7L, balance("pencilWallets/alice", "earned"))
    }

    @Test fun fivePencilsRemainFiveUntilCollectedAndReplayCannotRestoreSpentStock() {
        val pencils = Pencils(db, TestClock(start), PlayVerifier { _, _, _ -> })
        fun total(): Long {
            val w = pencils.balance("alice")
            return w.number("free") + w.number("paid") + (w["earned"] as? Long ?: 0L)
        }
        assertEquals(5L, total())
        repeat(3) { visit(0) }
        assertEquals(5L, total())
        collect(0)
        assertEquals(6L, total())
        val use = UUID.randomUUID().toString()
        val input = "0".repeat(180)
        pencils.reserve("alice", use, pencils.balance("alice").number("revision"),
            "a".repeat(64), fingerprint(input), input)
        pencils.finish("alice", use, true)
        pencils.delivered("alice", use)
        assertEquals(false, collect(0)["granted"])
        assertEquals(5L, total())
        repeat(2) { pencils.redeem("alice", "fast_pencil_5", "receipt") }
        assertEquals(10L, total())
        assertEquals(1L, pencils.balance("alice")["earned"])
    }

    @Test fun utcMidnightNotDeviceZoneOrDst() {
        val rewards = DailyRewards(db)
        fun at(local: String) = rewards.visit("alice", OffsetDateTime.parse(local).toInstant())
        val first = at("2027-03-14T16:00:00-07:00")
        assertEquals(Instant.parse("2027-03-15T00:00:00Z").toEpochMilli(), first["reset"])
        assertEquals(false, at("2027-03-15T05:29:59.999+05:30")["granted"])
        assertEquals(2L, at("2027-03-15T05:30:00+05:30")["streak"])
        assertThrows(Rejected::class.java) { at("2027-03-14T23:59:59Z") }
    }

    @Test fun simultaneousDevicesAndTransactionRetryGrantOnce() {
        visit(0); collect(0); visit(1); collect(1); visit(2)
        val pool = Executors.newFixedThreadPool(8)
        db.conflict = { visit(1, "bob") }
        try {
            val results = pool.invokeAll(List(24) { Callable { collect(2) } }).map { it.get() }
            assertEquals(1, results.count { it["granted"] == true })
            assertTrue(results.all { it["days"] == 3L })
            assertEquals(2L, balance("pencilWallets/alice", "earned"))
            assertEquals(2L, balance("sightWallets/alice", "balance"))
        } finally { pool.shutdownNow() }
    }

    @Test fun adminConfigIsValidatedAndCannotRewriteAReceipt() {
        fun configure(n: Long) = db.atomic {
            it.set("rewardConfig/daily", mapOf("pencils" to List(7) { n }, "sights" to List(7) { 2L }))
        }
        configure(4)
        val first = visit(0)
        configure(-1)
        assertEquals(first + ("granted" to false), visit(0))
        collect(0)
        assertThrows(IllegalStateException::class.java) { visit(1) }
        assertEquals(4L, balance("pencilWallets/alice", "earned"))
        assertEquals(2L, balance("sightWallets/alice", "balance"))
        configure(1)
        assertEquals(2L, visit(1)["days"])
        collect(1)
        assertEquals(5L, balance("pencilWallets/alice", "earned"))
        db.atomic { it.set("accountClosures/alice", record("pending" to true)) }
        assertThrows(Rejected::class.java) { visit(2) }
    }

    @Test fun existingWalletsWelcomeGiftsAndInFlightReservationsSurvive() {
        val clock = TestClock(start)
        val pencils = Pencils(db, clock, null)
        val sight = FutureSight(db, clock, PurchaseIdentity(ByteArray(32) { 4 }))
        val actor = Principal("alice", "google", 0)
        val request = UUID.randomUUID().toString()
        assertEquals(3L, sight.balance(actor, request)["balance"])
        db.atomic { it.set("pencilWallets/alice", initialPencilWallet() +
            mapOf("free" to 1L, "paid" to 8L, "earned" to 2L)) }
        fun reserve(): String {
            val id = UUID.randomUUID().toString()
            val input = "0".repeat(180)
            pencils.reserve("alice", id, pencils.balance("alice").number("revision"),
                "a".repeat(64), fingerprint(input), input)
            return id
        }
        val op = reserve()
        repeat(3) { visit(it); collect(it) }
        assertEquals(5L, sight.balance(actor, request)["balance"])
        val first = pencils.finish("alice", op, true)
        assertEquals("free", first["bucket"])
        assertEquals(4L, first["earned"])
        pencils.delivered("alice", op)
        val next = pencils.finish("alice", reserve(), true)
        assertEquals("earned", next["bucket"])
        assertEquals(3L, next["earned"])
        assertEquals(8L, next["paid"])
        repeat(2) { visit(it, "bob"); collect(it, "bob") }
        assertEquals(5L, pencils.balance("bob")["free"])
        assertEquals(4L, sight.balance(Principal("bob", "other", 0), request)["balance"])
    }

    @Test fun legacyReaderCanFinishAndRecoverAnEarnedPencilWithoutDebitingPurchases() = testApplication {
        val fixture = Fixture()
        application { api(fixture.events, Identity { "alice" }) }
        val path = "pencilWallets/alice"
        fixture.db.atomic { it.set(path, initialPencilWallet() +
            mapOf("free" to 0L, "earned" to 2L, "paid" to 3L)) }
        val id = UUID.randomUUID().toString()
        val input = "0".repeat(180)
        suspend fun call(action: String = "", body: String = "{}", modern: Boolean = false): JsonObject {
            val result = client.post("/v1/pencils$action") {
                bearerAuth("valid")
                if (modern) header("X-Pencil-Buckets", "earned")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            assertEquals(200, result.status.value)
            return Json.parseToJsonElement(result.bodyAsText()).jsonObject
        }
        assertEquals(5, call().getValue("paid").jsonPrimitive.int)
        call("/reserve", """{"use":"$id","revision":0,"attempt":"${"a".repeat(64)}","board":"${fingerprint(input)}","input":"$input"}""")
        val body = """{"use":"$id"}"""
        repeat(2) {
            val legacy = call("/commit", body)
            assertEquals("paid", legacy.getValue("bucket").jsonPrimitive.content)
            assertEquals(4, legacy.getValue("paid").jsonPrimitive.int)
            assertFalse("earned" in legacy)
        }
        val current = call("/commit", body, true)
        assertEquals("earned", current.getValue("bucket").jsonPrimitive.content)
        assertEquals(1, current.getValue("earned").jsonPrimitive.int)
        assertEquals(3L, fixture.db.read(path)!!.data["paid"])
    }

    @Test fun apiRequiresVerifiedIdentityAndRejectsClientDatesAmountsAndOwners() = testApplication {
        val fixture = Fixture()
        application { api(fixture.events, Identity { if (it == "valid") "alice" else throw Rejected(401, "UNAUTHENTICATED") }) }
        suspend fun post(token: String, json: String = "{}", action: String = "status") = client.post("/v1/rewards/$action") {
            bearerAuth(token); contentType(ContentType.Application.Json); setBody(json)
        }
        assertEquals(401, post("bad").status.value)
        for (field in listOf("uid", "day", "pencils", "streak"))
            assertEquals(400, post("valid", """{"$field":"fake"}""").status.value)
        assertNull(fixture.db.read("pencilWallets/alice"))
        val reply = Json.parseToJsonElement(post("valid").bodyAsText()).jsonObject
        assertEquals("alice", reply.getValue("uid").jsonPrimitive.content)
        assertEquals(false, reply.getValue("granted").jsonPrimitive.boolean)
        assertEquals(7, reply.getValue("sights").jsonArray.size)
        assertNull(fixture.db.read("pencilWallets/alice"))
        val body = """{"expectedDay":${reply.getValue("day")}}"""
        assertEquals(401, post("bad", body, "collect").status.value)
        assertEquals(400, post("valid", """{"expectedDay":1,"pencils":500}""", "collect").status.value)
        assertEquals(409, post("valid", """{"expectedDay":1}""", "collect").status.value)
        assertEquals(404, post("valid", action = "visit").status.value)
        repeat(2) { assertEquals(200, post("valid", body, "collect").status.value) }
        assertEquals(1L, fixture.db.read("pencilWallets/alice")!!.data["earned"])
    }
}
