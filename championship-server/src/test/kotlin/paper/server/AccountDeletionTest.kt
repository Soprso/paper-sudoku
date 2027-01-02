package paper.server

import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import org.junit.Assert.*
import org.junit.Test

class AccountDeletionTest {
    private val f = Fixture()
    private val db = f.db
    private val key = PurchaseIdentity(ByteArray(32) { 8 })
    private val alice = Principal("alice", "google-1", f.clock.instant().epochSecond)
    private val ticket = "a".repeat(64)
    private val deletion = AccountDeletion(db, f.clock, false) { check(it == "alice") }

    @Test fun sweepFailureDoesNotBlockPaginatedPendingWork() {
        var fail = true
        val store = object : Database by db {
            override fun closurePage(scan: ClosureScan, after: String?, limit: Int): List<String> {
                if (scan == ClosureScan.SWEEP && fail) error("maintenance unavailable")
                return db.closurePage(scan, after, limit)
            }
        }
        val removed = mutableListOf<String>()
        val worker = AccountDeletion(store, f.clock, false) { removed.add(it) }
        val owners = (1..101).map { "owner$it" }
        owners.forEach { worker.begin(alice.copy(uid = it), it, ticket) }
        worker.resume()
        assertEquals(owners.sorted(), removed)
        assertTrue(owners.all { worker.status(ticket, it)["stage"] == "DONE" })
        fail = false
        f.clock.time = f.clock.time.plusSeconds(31 * 86400L)
        worker.resume()
        assertTrue(owners.all { db.read("accountClosures/$it") == null })
        assertEquals(owners.size, removed.size)
    }

    @Test fun keepsReservedSeatsAcrossEventPageBoundary() {
        val roots = (1L..51L).map { event(f.week.saturday.plusWeeks(it).toString()) }
        db.atomic { tx ->
            roots.forEach { tx.create(it, record("roster" to listOf("bob", "alice"))) }
        }
        deletion.begin(alice, "alice", ticket)
        deletion.resume()
        assertEquals("DONE", deletion.status(ticket, "alice")["stage"])
        assertTrue(roots.all {
            db.read(it)!!.data.roster() == listOf("bob", championshipTombstone(it.substringAfterLast('/'), "alice"))
        })
    }

    @Test fun rejectsUnauthenticatedStaleAndSubstitutedTargets() = testApplication {
        val identity = object : Identity {
            override fun verify(token: String) = "alice"
            override fun principal(token: String) = if (token == "fresh") alice
                else alice.copy(authenticatedAt = alice.authenticatedAt - 301)
        }
        application { api(f.events, identity, saturdayChampionshipEnabled = false, deletion = deletion, identities = key) }
        suspend fun post(token: String?, uid: String) = client.post("/v1/account/delete") {
            token?.let { bearerAuth(it) }
            contentType(ContentType.Application.Json)
            setBody("""{"expectedUid":"$uid","ticket":"$ticket"}""")
        }.status.value
        assertEquals(401, post(null, "alice"))
        assertEquals(403, post("old", "alice"))
        assertEquals(403, post("fresh", "bob"))
        assertNull(db.read("accountClosures/alice"))
        assertEquals(200, post("fresh", "alice"))
        assertEquals(200, post("fresh", "alice"))
        assertNull(db.read("accountClosures/bob"))
    }

    @Test fun interruptionAndPurchaseRebinding() {
        var valid = true
        val play = PlayVerifier { _, _, owner -> ensure(valid && owner == playOwner("alice"), 409, "INVALID_PURCHASE") }
        val vault = ChallengeVault(db, f.clock, play, key)
        vault.redeem("alice", "vault", alice)
        val pencils = Pencils(db, f.clock, play)
        pencils.redeem("alice", "fast_pencil_5", "pack")
        val unrelated = db.read(member("bob"))
        val new = alice.copy(uid = "new")
        deletion.begin(alice, "alice", ticket)
        assertThrows(Rejected::class.java) { pencils.balance("alice") }
        fun refund() = pencils.voidPurchase("alice", "fast_pencil_5", "pack", "late-refund-00001", "refund")
        assertEquals("REFUNDED", refund()["outcome"])
        assertEquals("ALREADY_RECORDED", refund()["outcome"])
        assertThrows(Rejected::class.java) { vault.redeem("alice", "vault", alice) }
        val fail = AccountDeletion(db, f.clock, false) {
            check(db.read(member("alice")) == null && db.read("pencilWallets/alice") == null)
            throw IllegalStateException("offline")
        }
        assertThrows(IllegalStateException::class.java) { fail.process("alice") }
        assertEquals("AUTH", deletion.status(ticket, "alice")["stage"])
        assertTrue(db.docs.values.none { it.data["uid"] == "alice" })
        assertThrows(Rejected::class.java) { deletion.status(ticket, "bob") }
        assertThrows(Rejected::class.java) { vault.redeem("new", "vault", new, true) }
        deletion.resume()
        deletion.process("alice")
        assertEquals("DONE", deletion.status(ticket, "alice")["stage"])
        assertNull(db.read("pencilWallets/alice"))
        assertEquals(unrelated, db.read(member("bob")))
        assertEquals(4L, db.read("pencilSettlements/${playOwner("alice")}")!!.data["paid"])
        assertThrows(Rejected::class.java) { pencils.redeem("new", "fast_pencil_5", "pack") }
        assertThrows(Rejected::class.java) { vault.redeem("new", "vault", new.copy(googleSubject = "other"), true) }
        assertThrows(Rejected::class.java) { vault.redeem("new", "vault", new.copy(authenticatedAt = 0), true) }
        valid = false
        assertThrows(Rejected::class.java) { vault.redeem("new", "vault", new, true) }
        valid = true
        assertEquals("RECOVERED", vault.redeem("new", "vault", new, true)["outcome"])
        assertEquals("ALREADY_UNLOCKED", vault.redeem("new", "vault", new)["outcome"])
        assertThrows(Rejected::class.java) { vault.redeem("bob", "vault", new.copy(uid = "bob"), true) }
        assertEquals(1, db.docs.keys.count { it.startsWith("challengeVaultEntitlements/") })
        assertNull(db.read("users/new"))
        f.clock.time = f.clock.time.plusSeconds(31 * 86400L)
        deletion.resume()
        assertNull(db.read("accountClosures/alice"))
        assertEquals("DONE", deletion.status(ticket, "alice")["stage"])
        assertThrows(Rejected::class.java) { pencils.balance("alice") }
    }

    @Test fun legacyReceiptIsNotEnrolledByRestoringOrDeleting() {
        val vault = ChallengeVault(db, f.clock, PlayVerifier { _, _, _ -> }, key)
        vault.redeem("alice", "old")
        vault.redeem("alice", "old", alice)
        deletion.begin(alice, "alice", ticket)
        deletion.process("alice")
        assertThrows(Rejected::class.java) { vault.redeem("new", "old", alice.copy(uid = "new"), true) }
    }

    @Test fun verifiedLegacyUpgradeRequiresLiveOriginalOwnerAndFreshPlayProof() {
        var valid = false
        val vault = ChallengeVault(db, f.clock, PlayVerifier { _, _, owner ->
            ensure(valid && owner == playOwner("alice"), 409, "INVALID_PURCHASE")
        }, key)
        ChallengeVault(db, f.clock, PlayVerifier { _, _, _ -> }).redeem("alice", "legacy")
        assertThrows(Rejected::class.java) { vault.redeem("alice", "legacy", alice, true) }
        valid = true
        val replacement = alice.copy(uid = "new")
        assertThrows(Rejected::class.java) { vault.redeem("new", "legacy", replacement, true) }
        assertThrows(Rejected::class.java) { vault.redeem("alice", "legacy", alice.copy(authenticatedAt = 0), true) }
        vault.redeem("alice", "legacy", alice, true)
        deletion.begin(alice, "alice", ticket)
        deletion.process("alice")
        assertEquals("RECOVERED", vault.redeem("new", "legacy", replacement, true)["outcome"])
    }

    @Test fun recoverNetPaidOnceAndRouteLateRefunds() {
        val p = Pencils(db, f.clock, PlayVerifier { _, _, _ -> }, key)
        val sku = "fast_pencil_5"
        p.redeem("alice", sku, "one", alice)
        repeat(7) {
            val use = java.util.UUID.randomUUID().toString()
            val input = "0".repeat(180)
            p.reserve("alice", use, p.balance("alice").number("revision"), "a".repeat(64), tokenDigest(input), input)
            p.finish("alice", use, true)
            p.delivered("alice", use)
        }
        val next = alice.copy(uid = "next")
        deletion.begin(alice, "alice", ticket)
        assertEquals(0L, p.recover(next).number("paid"))
        deletion.process("alice")
        assertThrows(Rejected::class.java) { p.recover(next.copy(authenticatedAt = 0)) }
        assertEquals(0L, p.recover(next.copy(uid = "bob", googleSubject = "other")).number("paid"))
        db.conflict = { p.recover(next) }
        assertEquals(3L, p.recover(next).number("paid"))
        assertEquals(3L, p.recover(next).number("paid"))
        assertEquals(0L, p.recover(next.copy(uid = "another")).number("paid"))
        assertThrows(Rejected::class.java) { p.redeem("next", sku, "one", next) }
        fun refund() = p.voidPurchase("alice", sku, "one", "late-refund-00002", "refund", 5)
        assertEquals("REFUNDED", refund()["outcome"])
        assertEquals("ALREADY_RECORDED", refund()["outcome"])
        assertEquals(2L, p.balance("next").number("paidDebt"))
        assertEquals(5L, p.balance("next").number("free"))
        assertEquals(3L, p.redeem("next", sku, "two", next).number("paid"))
        assertNull(db.read("pencilWallets/alice"))
    }

    @Test fun disabledDeletionKeepsBothPurchaseRoutes() = testApplication {
        val identity = object : Identity {
            override fun verify(token: String) = "alice"
            override fun principal(token: String) = alice
        }
        application { api(f.events, identity, play = PlayVerifier { _, _, _ -> },
            saturdayChampionshipEnabled = false, identities = key) }
        suspend fun post(path: String, data: String) = client.post("/v1/$path") {
            bearerAuth("fake")
            contentType(ContentType.Application.Json)
            setBody(data)
        }.status.value
        assertEquals(404, post("account/delete", "{}"))
        assertEquals(200, post("pencils/redeem", """{"product":"fast_pencil_5","token":"fake-pack"}"""))
        assertEquals(200, post("challenge-vault/redeem", """{"token":"fake-vault"}"""))
        assertEquals(key.pencil(alice), db.read("pencilWallets/alice")!!.data["purchaser"])
    }

    @Test fun deletionRouteRemainsAvailableWhenChampionshipIsEnabled() = testApplication {
        application {
            api(f.events, object : Identity {
                override fun verify(token: String) = "alice"
                override fun principal(token: String) = alice
            }, saturdayChampionshipEnabled = true, deletion = deletion, identities = key)
        }
        val response = client.post("/v1/account/delete") {
            bearerAuth("fake")
            contentType(ContentType.Application.Json)
            setBody("""{"expectedUid":"alice","ticket":"$ticket"}""")
        }
        assertEquals(200, response.status.value)
        assertEquals("FROZEN", db.read("accountClosures/alice")!!.data["stage"])
    }

    @Test fun pendingChampionshipDeletionWithdrawsAndKeepsTheSeat() {
        f.clock.time = f.week.opens
        f.register()
        f.player().start(com.paper.sudoku.domain.championship.Round.EASY_1)
        f.player().submit(com.paper.sudoku.domain.championship.Round.EASY_1,
            f.answer(com.paper.sudoku.domain.championship.Round.EASY_1), KEY)
        deletion.begin(alice.copy(authenticatedAt = f.clock.instant().epochSecond),
            "alice", ticket)
        deletion.process("alice")

        val root = event(f.id)
        val tombstone = championshipTombstone(f.id, "alice")
        val registration = db.read("$root/registrations/$tombstone")!!.data
        assertEquals(true, registration["withdrawn"])
        assertEquals("Deleted participant", registration["name"])
        assertNull(db.read("$root/registrations/alice"))
        assertNull(db.read("$root/attempts/alice"))
        assertNull(db.read("$root/drafts/alice"))
        assertEquals(listOf(tombstone), db.read(root)!!.data.roster())
        assertEquals(1L, f.restart().status(f.id, f.clock.instant())["reservedSeats"])
        assertThrows(Rejected::class.java) {
            f.restart().participation(f.id, "alice", f.clock.instant()).start(
                com.paper.sudoku.domain.championship.Round.EASY_2)
        }
    }

    @Test fun closureFenceExcludesParticipantFromValidationAndPublication() {
        f.clock.time = f.week.opens
        f.finish("alice")
        f.clock.time = f.paper.validationAt
        f.restart().reconcile()
        assertNotNull(db.read("${event(f.id)}/private/validation"))

        deletion.begin(alice.copy(authenticatedAt = f.clock.instant().epochSecond),
            "alice", ticket)
        f.clock.time = f.week.resultsAt
        f.restart().reconcile()

        val settlement = db.read("${event(f.id)}/private/settlement")!!.data
        assertTrue((settlement["rows"] as List<*>).isEmpty())
        assertNull(db.read(creditsPath("alice")))
    }

    @Test fun publishedChampionshipIsAnonymizedWithoutChangingSettlement() {
        f.clock.time = f.week.opens
        f.finish("alice")
        f.clock.time = f.week.resultsAt
        f.restart().reconcile()
        val before = db.read("${event(f.id)}/private/settlement")!!.data
        val original = (before["rows"] as List<*>).single() as Map<*, *>

        deletion.begin(alice.copy(authenticatedAt = f.clock.instant().epochSecond),
            "alice", ticket)
        deletion.process("alice")

        val after = db.read("${event(f.id)}/private/settlement")!!.data
        val row = (after["rows"] as List<*>).single() as Map<*, *>
        assertEquals(original["position"], row["position"])
        assertEquals(original["reward"], row["reward"])
        assertNotEquals("alice", row["uid"])
        assertFalse(row.containsKey("name"))
        assertFalse(row.containsKey("binding"))
        assertEquals(championshipTombstone(f.id, "alice"), row["uid"])
        assertEquals(listOf(championshipTombstone(f.id, "alice")),
            db.read(event(f.id))!!.data.roster())
        assertNull(db.read(creditsPath("alice")))
        assertNull(db.read(member("alice")))
        f.restart().reconcile()
        assertNull(db.read(creditsPath("alice")))
        assertEquals(championshipTombstone(f.id, "alice"),
            ((db.read("${event(f.id)}/private/settlement")!!.data["rows"] as List<*>)
                .single() as Map<*, *>)["uid"])
    }

    @Test fun cleansNestedAndHistoricalRowsWithoutTouchingAnotherMember() {
        val root = event(f.id)
        val id = db.read(member("alice"))!!.data.text("id")
        val keep = mapOf("uid" to "bob", "name" to "Otter")
        db.atomic { tx ->
            tx.update("globalPlayers/$id", mapOf("avatarId" to "dragon"))
            tx.update(root, mapOf("roster" to listOf("alice", "bob")))
            tx.create("$root/private/settlement", record("rows" to listOf(mapOf("uid" to "alice"), keep)))
            tx.create("$root/drafts/alice", record("draft" to "private"))
            tx.create("users/alice/fragment/a/nested/b", record("private" to true))
            tx.create("globalMedals/$id/events/${f.id}", record("place" to 1L))
        }
        deletion.begin(alice, "alice", ticket)
        deletion.resume()
        assertEquals("DONE", deletion.status(ticket, "alice")["stage"])
        assertEquals(listOf(championshipTombstone(f.id, "alice"), "bob"), db.read(root)!!.data.roster())
        val rows = db.read("$root/private/settlement")!!.data["rows"] as List<*>
        assertEquals(championshipTombstone(f.id, "alice"), (rows[0] as Map<*, *>)["uid"])
        assertEquals(keep, rows[1])
        assertNull(db.read("$root/drafts/alice"))
        assertNull(db.read("globalPlayers/$id"))
        assertTrue(db.docs.keys.none { it.startsWith("users/alice/") || it.startsWith("globalMedals/$id/") })
    }
}
