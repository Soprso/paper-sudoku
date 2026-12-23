package paper.server

import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.*
import io.ktor.http.*
import io.ktor.server.testing.*
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

class CosmeticEntitlementsTest {
    private val f = Fixture()
    private val pair = KeyPairGenerator.getInstance("EC").apply {
        initialize(ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    private val keys = GoogleSsvKeySource().parse(
        """{"keys":[{"keyId":3335741209,"base64":"${Base64.getEncoder().encodeToString(pair.public.encoded)}"}]}"""
    )
    private val marker = "paper_sudoku_ssv_verification_v1"
    private fun service(grants: Boolean = true, verification: Boolean = false) =
        CosmeticEntitlements(f.db, f.clock, "1234567890", grants, verification) { keys[it] }
    private val path = "users/alice/cosmetics/entitlements"
    private fun start(id: String, uid: String = "alice") = service().begin(uid, id).text("sessionId")
    private fun signed(nonce: String, transaction: String = "a".repeat(32), unit: String = "1234567890") =
        sign("ad_network=1953547073528090325&ad_unit=$unit&custom_data=$nonce&reward_amount=1" +
            "&reward_item=cosmetic&timestamp=${f.clock.millis()}&transaction_id=$transaction&user_id=a%2Bb")

    private fun sign(content: String): String {
        val sig = Signature.getInstance("SHA256withECDSA").run {
            initSign(pair.private)
            update(content.toByteArray())
            Base64.getUrlEncoder().withoutPadding().encodeToString(sign())
        }
        return "$content&signature=$sig&key_id=3335741209"
    }

    @Test fun `verification only accepts signed probes without requiring reward fields`() = testApplication {
        val verifier = service(grants = false, verification = true)
        application { api(f.events, Identity { "alice" }, saturdayChampionshipEnabled = false, cosmetics = verifier) }
        // A real pending session can outlive a switch to verification-only mode.
        val nonce = start("cyber_neon")
        val before = f.db.docs.toMap()
        val endpoint = "/v1/cosmetics/ssv?"
        val probe = sign("custom_data=$marker&transaction_id=console-test")
        assertEquals(200, client.get(endpoint + probe).status.value)
        assertEquals(400, client.get(endpoint + "custom_data=$marker").status.value)
        assertEquals(400, client.get(endpoint + sign("custom_data=$marker&custom_data=$nonce")).status.value)
        assertEquals(401, client.get(endpoint + signed(nonce).replace(nonce, marker)).status.value)
        assertEquals(200, client.get(endpoint + signed(marker, unit = "9999999999")).status.value)
        assertEquals(400, client.get(endpoint + signed(nonce, unit = "9999999999")).status.value)
        assertEquals(400, client.get(endpoint + signed(marker + "x")).status.value)
        assertEquals(404, client.get(endpoint + signed(nonce)).status.value)
        assertEquals(404, client.post("/v1/cosmetics/reward-session").status.value)
        assertThrows(Rejected::class.java) { verifier.begin("alice", "sakura_gate") }
        assertEquals(before, f.db.docs)
    }

    @Test fun `probe never consumes a transaction or grants when rewards are enabled`() {
        val nonce = start("cyber_neon")
        val before = f.db.docs.toMap()
        val probe = signed(marker, unit = "9999999999")
        assertThrows(Rejected::class.java) { service().verifySsv(probe) }
        val both = service(verification = true)
        repeat(2) { both.verifySsv(probe) }
        val wrongUnit = assertThrows(Rejected::class.java) { both.verifySsv(signed(nonce, unit = "9999999999")) }
        assertEquals("UNEXPECTED_REWARD", wrongUnit.code)
        val badTransaction = assertThrows(Rejected::class.java) { both.verifySsv(signed(nonce, "console-test")) }
        assertEquals("INVALID_SSV", badTransaction.code)
        assertEquals(before, f.db.docs)
        both.verifySsv(signed(nonce)) // Same transaction ID, now a valid reward.
        assertEquals(listOf("cyber_neon"), f.db.read(path)!!.data["skins"])
    }

    @Test fun `raw query is verified before any grant and the authenticated caller controls no UID`() = testApplication {
        application { api(f.events, Identity { "alice" }, saturdayChampionshipEnabled = false, cosmetics = service()) }
        val endpoint = "/v1/cosmetics/reward-session"
        assertEquals(401, client.post(endpoint).status.value)
        assertEquals(400, client.post(endpoint) {
            bearerAuth("a")
            contentType(ContentType.Application.Json)
            setBody("""{"uid":"bob","cosmeticId":"cyber_neon"}""")
        }.status.value)
        assertThrows(Rejected::class.java) { start("original_paper") }
        val response = client.post(endpoint) {
            bearerAuth("a")
            contentType(ContentType.Application.Json)
            setBody("""{"cosmeticId":"cyber_neon"}""")
        }
        assertEquals(200, response.status.value)
        val session = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        val nonce = session.getValue("sessionId").jsonPrimitive.content
        assertEquals("1234567890", session.getValue("adUnit").jsonPrimitive.content)
        assertEquals(900_000L, session.getValue("expiresAt").jsonPrimitive.long -
            session.getValue("serverNow").jsonPrimitive.long)
        val callback = signed(nonce)
        assertThrows(Rejected::class.java) { service().verifySsv(callback.replace("a%2Bb", "a+b")) }
        assertThrows(Rejected::class.java) { service().verifySsv(signed(nonce, unit = "9876543210")) }
        assertThrows(Rejected::class.java) { service().verifySsv(callback + "&custom_data=$nonce") }
        assertNull(f.db.read(path))
        assertEquals(200, client.get("/v1/cosmetics/ssv?$callback").status.value)
        assertEquals(listOf("cyber_neon"), f.db.read(path)!!.data["skins"])
    }

    @Test fun `default configuration exposes neither reward route`() = testApplication {
        application { api(f.events, Identity { "alice" }, saturdayChampionshipEnabled = false) }
        assertEquals(404, client.post("/v1/cosmetics/reward-session").status.value)
        assertEquals(404, client.get("/v1/cosmetics/ssv").status.value)
        assertTrue(f.db.matching("cosmeticRewardSessions", "uid", "alice").isEmpty())
    }

    @Test fun `competing starts reuse one unchanged session and cannot exceed three active slots`() {
        var winner = ""
        f.db.conflict = { winner = start("cyber_neon") }
        val retry = start("cyber_neon")
        assertEquals(winner, retry)
        val snapshot = f.db.docs.toMap()
        f.clock.time = f.clock.time.plusSeconds(600)
        val reused = service().begin("alice", "cyber_neon")
        assertEquals(winner, reused["sessionId"])
        assertEquals(300_000L, reused.number("expiresAt") - f.clock.millis())
        assertEquals(snapshot, f.db.docs)
        start("sakura_gate")
        f.db.conflict = { start("bamboo_mist") }
        val blocked = assertThrows(Rejected::class.java) { start("ivory_marble") }
        assertEquals(429, blocked.status)
        assertEquals("ACTIVE_SESSION_LIMIT", blocked.code)
        assertEquals(3, f.db.matching("cosmeticRewardSessions", "uid", "alice").size)
        assertNotEquals(winner, start("cyber_neon", "bob"))
        service().verifySsv(signed(winner))
        start("ivory_marble") // Successful consumption releases a slot immediately.
        assertEquals(3, f.db.matching("cosmeticRewardSessions", "uid", "alice").size)
    }

    @Test fun `rolling budget survives restarts and concurrent creation at the daily boundary`() {
        val first = f.clock.time
        repeat(11) {
            start("cyber_neon")
            f.clock.time = f.clock.time.plusSeconds(900)
        }
        var last = ""
        f.db.conflict = { last = start("sakura_gate") }
        val blocked = assertThrows(Rejected::class.java) { start("cyber_neon") }
        assertEquals("DAILY_SESSION_LIMIT", blocked.code)
        assertEquals(429, blocked.status)
        assertEquals(last, start("sakura_gate"))
        assertEquals(12, f.db.matching("cosmeticRewardSessions", "uid", "alice").size)
        f.clock.time = first.plusSeconds(86399)
        assertThrows(Rejected::class.java) { start("cyber_neon") }
        f.clock.time = first.plusSeconds(86400)
        start("cyber_neon")
        assertThrows(Rejected::class.java) { start("bamboo_mist") }
    }

    @Test fun `cleanup retains delayed grants through the inclusive deadline and never deletes receipts`() {
        val first = start("cyber_neon")
        val abandoned = start("bamboo_mist")
        f.clock.time = f.clock.time.plusSeconds(850)
        assertEquals("SESSION_EXPIRING", assertThrows(Rejected::class.java) { start("cyber_neon") }.code)
        f.clock.time = f.clock.time.plusSeconds(50)
        val delayed = signed(first)
        assertNotEquals(first, start("cyber_neon"))
        f.clock.time = f.clock.time.plusSeconds(86400)
        start("sakura_gate", "bob") // Triggers cleanup for inactive owners too.
        service().verifySsv(delayed)
        assertEquals(listOf("cyber_neon"), f.db.read(path)!!.data["skins"])
        val abandonedPath = "cosmeticRewardSessions/${tokenDigest(abandoned)}"
        assertNotNull(f.db.read(abandonedPath))
        f.clock.time = f.clock.time.plusSeconds(1)
        start("ivory_marble", "bob")
        assertNull(f.db.read(abandonedPath))
        service().verifySsv(delayed)
        assertEquals(1, f.db.matching("cosmeticRewardTransactions", "uid", "alice").size)
    }

    @Test fun `delivery survives restart and conflicts without replaying a transaction or a session`() {
        val one = start("sakura_blossom")
        val two = start("sakura_gate")
        val callback = signed(one)
        val other = signed(two, "b".repeat(32))
        f.clock.time = f.clock.time.plusSeconds(3600)
        service().verifySsv(callback)
        service().verifySsv(callback)
        assertEquals(true, service().begin("alice", "sakura_blossom")["alreadyUnlocked"])
        assertThrows(Rejected::class.java) { service().verifySsv(signed(two)) }
        assertThrows(Rejected::class.java) { service().verifySsv(signed(one, "c".repeat(32))) }
        assertThrows(Rejected::class.java) { service().verifySsv(signed(two, "d".repeat(32))) }
        f.db.conflict = {
            f.db.atomic { it.update(path, mapOf("skins" to listOf("sakura_blossom", "cyber_neon"))) }
        }
        service().verifySsv(other)
        assertEquals(setOf("cyber_neon", "sakura_blossom"), (f.db.read(path)!!.data["skins"] as List<*>).toSet())
        assertEquals(listOf("sakura_gate"), f.db.read(path)!!.data["wallpapers"])
        assertEquals(2, f.db.matching("cosmeticRewardTransactions", "uid", "alice").size)
    }

    @Test fun `closure freezes new sessions and removes both pending and processed records`() {
        val granted = signed(start("bamboo_mist"))
        service().verifySsv(granted)
        val delayed = signed(start("cyber_neon"), "b".repeat(32))
        val other = signed(start("royal_amethyst", "bob"), "c".repeat(32))
        val deletion = AccountDeletion(f.db, f.clock, false) {}
        deletion.begin(Principal("alice", "google", f.clock.instant().epochSecond), "alice", "a".repeat(64))
        assertThrows(Rejected::class.java) { service().verifySsv(delayed) }
        assertThrows(Rejected::class.java) { start("cyber_neon") }
        deletion.process("alice")
        assertThrows(Rejected::class.java) { service().verifySsv(granted) }
        assertThrows(Rejected::class.java) { service().verifySsv(delayed) }
        assertNull(f.db.read(path))
        assertNull(f.db.read("users/alice/cosmetics/rewardBudget"))
        assertNotNull(f.db.read("users/bob/cosmetics/rewardBudget"))
        assertTrue(f.db.matching("cosmeticRewardSessions", "uid", "alice").isEmpty())
        assertTrue(f.db.matching("cosmeticRewardTransactions", "uid", "alice").isEmpty())
        service().verifySsv(other)
        assertNotNull(f.db.read("users/bob/cosmetics/entitlements"))
    }
}
