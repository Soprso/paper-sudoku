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

    @Test fun routesProtectOwnersAndRejectUnknownFieldsAndTestEvents() = testApplication {
        val f = Fixture()
        application { api(f.events, auth) }
        val root = "/v1/weeks/${f.id}"
        assertEquals(200, client.get("/health").status.value)
        assertEquals(200, client.get("/ready").status.value)
        val public = client.get("/v1/weeks/current").bodyAsText()
        assertTrue(public.contains(f.paper.version))
        assertFalse(public.contains("clues"))
        assertEquals(401, client.get("$root/me").status.value)
        assertEquals(401, client.get("$root/me") { bearerAuth("invalid") }.status.value)
        assertEquals(400, client.get("/v1/weeks/test-2026-12-19").status.value)
        assertEquals(404, client.post("/v1/admin/settle") { bearerAuth("token-a") }.status.value)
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
}
