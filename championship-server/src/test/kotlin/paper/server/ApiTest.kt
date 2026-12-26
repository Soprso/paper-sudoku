package paper.server

import com.paper.sudoku.domain.championship.Round
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.util.Base64

class ApiTest {
    private val auth = Identity { token ->
        when (token) {
            "token-a" -> "alice"
            "token-b" -> "bob"
            else -> throw Rejected(401, "UNAUTHENTICATED")
        }
    }

    @Test fun disabledChampionshipFailsClosedWithExplicitServerStatus() = testApplication {
        val f = Fixture()
        application { api(f.events, auth, saturdayChampionshipEnabled = false) }
        val response = client.get("/v1/weeks/current")
        assertEquals(503, response.status.value)
        assertTrue(response.bodyAsText().contains("CHAMPIONSHIP_DISABLED"))
    }

    @Test fun sightIsAuthenticatedAndIndependentOfSaturday() = testApplication {
        val identity = object : Identity {
            override fun verify(token: String) = auth.verify(token)
            override fun principal(token: String) = Principal(verify(token), "google-a", 0)
        }
        application { api(Fixture().events, identity, saturdayChampionshipEnabled = false,
            identities = PurchaseIdentity(ByteArray(32) { 7 })) }
        suspend fun post(action: String, body: String) = client.post("/v1/sight/$action") {
            bearerAuth("token-a")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(401, client.post("/v1/sight/use").status.value)
        val id = java.util.UUID.randomUUID()
        assertEquals(400, post("balance", """{"request":"$id","balance":99}""").status.value)
        val gift = Json.parseToJsonElement(post("balance", """{"request":"$id"}""").bodyAsText()).jsonObject
        assertEquals("3", gift.getValue("balance").jsonPrimitive.content)
        assertFalse(gift.getValue("saturday").jsonPrimitive.boolean)
        val body = """{"use":"$id","revision":1,"attempt":"${"a".repeat(64)}"}"""
        repeat(2) { assertTrue(post("use", body).bodyAsText().contains("\"balance\":2")) }
    }

    @Test fun inventoryUsesVerifiedOwnerAndNeverAcceptsClientBalances() = testApplication {
        val f = Fixture()
        application { api(f.events, auth) }
        suspend fun post(action: String, body: String, token: String = "token-a") =
            client.post("/v1/pencils$action") {
                bearerAuth(token)
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        assertEquals(401, client.post("/v1/pencils").status.value)
        assertEquals(400, post("", """{"uid":"bob","free":100}""").status.value)
        val initial = Json.parseToJsonElement(post("", "{}").bodyAsText()).jsonObject
        assertEquals("5", initial.getValue("free").jsonPrimitive.content)
        assertEquals("false", initial.getValue("shop").jsonPrimitive.content)
        val id = java.util.UUID.randomUUID()
        assertEquals(200, post("/reserve", """{"use":"$id","revision":0,"attempt":"${"a".repeat(64)}","board":"${fingerprint("0".repeat(180))}","input":"${"0".repeat(180)}"}""").status.value)
        val body = """{"use":"$id"}"""
        assertTrue(post("/commit", body, "token-b").bodyAsText().contains("\"free\":5"))
        assertTrue(post("/commit", body).bodyAsText().contains("\"free\":4"))
        assertEquals(503, post("/redeem", """{"product":"fast_pencil_5","token":"fake"}""").status.value)
    }

    @Test fun routesProtectOwnersAndRejectUnknownFieldsAndTestEvents() = testApplication {
        val f = Fixture()
        application { api(f.events, auth) }
        val root = "/v1/weeks/${f.id}"
        assertEquals(200, client.get("/health").status.value)
        assertEquals(200, client.get("/ready").status.value)
        val public = client.get("/v1/weeks/current").bodyAsText()
        assertTrue(public.contains("\"eventId\""))
        assertTrue(public.contains("\"status\""))
        assertFalse(public.contains("clues"))
        assertEquals(401, client.get("$root/me").status.value)
        assertEquals(401, client.get("$root/me") { bearerAuth("invalid") }.status.value)
        assertEquals(400, client.get("/v1/weeks/test-2026-12-19").status.value)
        assertEquals(404, client.post("/v1/admin/settle") { bearerAuth("token-a") }.status.value)
        f.clock.time = f.week.registrationOpens
        suspend fun register(body: String) = client.post("$root/register") {
            bearerAuth("token-a")
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        val fields = """"zone":"Asia/Kolkata","version":"${f.paper.version}""""
        assertEquals(400, register("""{$fields,"uid":"bob"}""").status.value)
        assertEquals(400, register("not-json").status.value)
        assertEquals(413, register("a".repeat(8000)).status.value)
        assertEquals(200, register("{$fields}").status.value)
        assertEquals(409, register("{$fields}").status.value)
        assertEquals(404, client.get("$root/me?uid=alice") { bearerAuth("token-b") }.status.value)
        assertEquals(404, client.get("$root/results") { bearerAuth("token-a") }.status.value)
        assertFalse(client.get("$root/me") { bearerAuth("token-a") }.bodyAsText().contains("binding"))
    }

    @Test fun disabledChampionshipRoutesFailClosedButVaultAndPencilsRemainAvailable() = testApplication {
        val f = Fixture()
        application { api(f.events, auth, saturdayChampionshipEnabled = false) }

        assertEquals(200, client.get("/health").status.value)
        val disabled = client.get("/v1/weeks/current")
        assertEquals(503, disabled.status.value)
        assertTrue(disabled.bodyAsText().contains("CHAMPIONSHIP_DISABLED"))
        assertEquals(
            200,
            client.post("/v1/pencils") {
                bearerAuth("token-a")
                contentType(ContentType.Application.Json)
                setBody("{}")
            }.status.value
        )
        assertEquals(
            503,
            client.post("/v1/challenge-vault/redeem") {
                bearerAuth("token-a")
                contentType(ContentType.Application.Json)
                setBody("""{"token":"test-token"}""")
            }.status.value
        )
    }

    @Test fun receiptResponseExposesNoAnswerOrPrivateIdentity() = testApplication {
        val f = Fixture()
        f.register()
        f.clock.time = f.week.opens
        application { api(f.events, auth) }
        val path = "/v1/weeks/${f.id}/rounds/EASY_1"
        suspend fun post(action: String, body: String, key: String? = null) = client.post("$path/$action") {
            bearerAuth("token-a")
            contentType(ContentType.Application.Json)
            if (key != null) header("Idempotency-Key", key)
            setBody(body)
        }
        assertEquals(200, post("start", "{}").status.value)
        val pending = client.get("$path/receipt") { bearerAuth("token-a") }
        assertEquals(404, pending.status.value)
        assertEquals("NO_RECEIPT", Json.parseToJsonElement(pending.bodyAsText()).jsonObject["error"]?.jsonPrimitive?.content)
        val answer = f.answer(Round.EASY_1)
        val body = """{"grid":"$answer"}"""
        assertEquals(400, post("submit", body).status.value)
        assertEquals(400, post("submit", """{"grid":"$answer","score":500}""", KEY).status.value)
        val receipt = post("submit", body, KEY).bodyAsText()
        val fields = Json.parseToJsonElement(receipt).jsonObject
        assertEquals(3000, fields.getValue("totalCents").jsonPrimitive.int)
        assertEquals(setOf("round","correct","submitted","remainingSeconds","baseCents","bonusCents",
            "totalCents","api","serverNow"), fields.keys)
        assertEquals(receipt, client.get("$path/receipt") { bearerAuth("token-a") }.bodyAsText())
        assertFalse(client.get("/v1/weeks/${f.id}/me") { bearerAuth("token-a") }.bodyAsText().contains(answer))
        assertEquals(404, client.get("$path/receipt") { bearerAuth("token-b") }.status.value)
    }

    @Test fun limitedBucketsExpireAndEnvironmentsFailClosed() {
        var minute = 1L
        val limits = Limits { minute }
        limits.take("alice", 1)
        assertEquals(429, assertThrows(Rejected::class.java) { limits.take("alice", 1) }.status)
        minute++
        limits.take("alice", 1)
        val env = mapOf("CHAMPIONSHIP_ENV" to "production", "FIREBASE_PROJECT_ID" to "prod-project",
            "PRODUCTION_PROJECT_ID" to "prod-project", "GOOGLE_APPLICATION_CREDENTIALS" to "unused",
            "MEMBERSHIP_BINDING_KEY" to Base64.getEncoder().encodeToString(ByteArray(32)))
        assertEquals(8080, Settings(env).port)
        assertThrows(IllegalArgumentException::class.java) { Settings(env + ("CHAMPIONSHIP_ENV" to "development")) }
        assertThrows(IllegalArgumentException::class.java) { Settings(env + ("FIRESTORE_EMULATOR_HOST" to "test")) }
        assertThrows(IllegalArgumentException::class.java) { Settings(env + ("FIREBASE_PROJECT_ID" to "dev-project")) }
        assertThrows(IllegalArgumentException::class.java) {
            Settings(env + mapOf("CHAMPIONSHIP_ENV" to "development", "FIREBASE_PROJECT_ID" to "sudoku-5469d"))
        }
    }

    @Test fun playVoidEndpointFailsClosedAndRateLimitsWithoutLoggingSecrets() = testApplication {
        val f = Fixture()
        var enabled = false
        val relay = object : AuthenticatedPlayVoidAdapter {
            override fun normalize(
                authorization: String?, expectedAudience: String, expectedProject: String,
                expectedServiceAccount: String, envelope: PlayVoidEnvelope
            ): PlayVoidEvent {
                if (!enabled) throw Rejected(503, "VERIFICATION_NOT_CONFIGURED")
                ensure(authorization == "Bearer relay", 401, "UNAUTHENTICATED")
                return PlayVoidEvent(
                    envelope.eventId, "alice", envelope.product, envelope.purchaseToken,
                    envelope.reason, envelope.signature, 1, envelope.packageName,
                    envelope.nonce, envelope.occurredAtMillis, envelope.expiresAtMillis
                )
            }
        }
        val accepted = PlayVoidReconciler(Pencils(f.db, f.clock, null), PlayVoidVerifier { })
        application { api(f.events, auth, playVoid = accepted, playRelay = relay) }
        val body = """{"eventId":"event-1234","packageName":"com.paper.sudoku","product":"fast_pencil_5","token":"opaque-token","reason":"VOID","signature":"bad","nonce":"nonce-123456789012","occurredAtMillis":1000000,"expiresAtMillis":1060000}"""
        val missing = client.post("/internal/play/void") {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        assertEquals(503, missing.status.value)
        assertFalse(missing.bodyAsText().contains("opaque-token"))
        enabled = true
        // The rejected configuration request still consumes one instance
        // bucket slot; 29 accepted requests fill the remaining capacity.
        repeat(29) { index ->
            val response = client.post("/internal/play/void") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, "Bearer relay")
                setBody(body.replace("event-1234", "event-$index-1234")
                    .replace("nonce-123456789012", "nonce-$index-123456789012"))
            }
            assertEquals(200, response.status.value)
        }
        val limited = client.post("/internal/play/void") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer relay")
            setBody(body.replace("event-1234", "event-over-limit")
                .replace("nonce-123456789012", "nonce-over-limit-1234"))
        }
        assertEquals(429, limited.status.value)
    }

    @Test fun playVoidEndpointRejectsOversizedRequests() = testApplication {
        val f = Fixture()
        val relay = object : AuthenticatedPlayVoidAdapter {
            override fun normalize(
                authorization: String?, expectedAudience: String, expectedProject: String,
                expectedServiceAccount: String, envelope: PlayVoidEnvelope
            ): PlayVoidEvent = throw Rejected(401, "UNAUTHENTICATED")
        }
        val accepted = PlayVoidReconciler(Pencils(f.db, f.clock, null), PlayVoidVerifier { })
        application { api(f.events, auth, playVoid = accepted, playRelay = relay) }
        val oversized = buildString {
            append("""{"eventId":"event-1234","packageName":"com.paper.sudoku","product":"fast_pencil_5","token":"""")
            append("x".repeat(5_000))
            append("""","reason":"VOID","signature":"bad","nonce":"nonce-123456789012","occurredAtMillis":1000000,"expiresAtMillis":1060000}""")
        }
        val response = client.post("/internal/play/void") {
            contentType(ContentType.Application.Json)
            setBody(oversized)
        }
        assertEquals(413, response.status.value)
        assertFalse(response.bodyAsText().contains("x".repeat(100)))
    }
}
