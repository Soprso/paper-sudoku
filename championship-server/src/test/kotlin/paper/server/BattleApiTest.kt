package paper.server

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class BattleApiTest {
    private val identity = Identity { token ->
        if (token !in listOf("alice", "bob")) throw Rejected(401, "UNAUTHENTICATED")
        token
    }

    @Test fun offByDefault() = testApplication {
        application { api(Fixture().events, identity) }
        assertEquals(404, client.get("/v1/battle/state") { bearerAuth("alice") }.status.value)
    }

    @Test fun privateRoomsStaySeparateAndRequireCurrentTerms() = testApplication {
        application { api(Fixture().events, identity, battleEnabled = true) }
        suspend fun enter(uid: String, kind: String, code: String, points: Int) = client.post("/v1/battle/enter") {
            bearerAuth(uid)
            contentType(ContentType.Application.Json)
            setBody("""{"kind":"$kind","code":"$code","revision":0,"name":"Fox","avatar":"fox","entryPoints":$points}""")
        }
        assertEquals(409, enter("alice", "create", "", 25).status.value)
        val room = Json.parseToJsonElement(enter("alice", "create", "", 100).bodyAsText()).jsonObject
        assertEquals("WAITING", room.getValue("phase").jsonPrimitive.content)
        val code = room.getValue("code").jsonPrimitive.content
        val joined = Json.parseToJsonElement(enter("bob", "join", code, 100).bodyAsText()).jsonObject
        assertEquals(room["id"], joined["id"])
        assertEquals("READY", joined.getValue("phase").jsonPrimitive.content)
    }

    @Test fun independentFlagAndNoClientScores() = testApplication {
        application { api(Fixture().events, identity, battleEnabled = true, saturdayChampionshipEnabled = false) }
        assertEquals(503, client.get("/v1/weeks/current").status.value)
        assertEquals(401, client.get("/v1/battle/state").status.value)
        suspend fun call(uid: String, path: String, json: String) = client.post("/v1/battle/$path") {
            bearerAuth(uid)
            contentType(ContentType.Application.Json)
            setBody(json)
        }
        val request = """{"deadline":${System.currentTimeMillis()+5000},"revision":0,"name":"Fox","avatar":"fox"}"""
        fun parse(body: String) = Json.parseToJsonElement(body).jsonObject
        val a = parse(call("alice", "quick", request).bodyAsText())
        val b = parse(call("bob", "quick", request).bodyAsText())
        assertEquals(a["id"], b["id"])
        assertEquals("READY", b.getValue("phase").jsonPrimitive.content)
        val id = b.getValue("id")
        assertEquals(400, call("alice", "moves", """{"match":$id,"revision":0,"moves":"012","score":999}""").status.value)
        assertEquals(200, call("alice", "ready", """{"match":$id}""").status.value)
        val start = parse(call("bob", "ready", """{"match":$id}""").bodyAsText())
        assertEquals("PLAY", start.getValue("phase").jsonPrimitive.content)
        assertEquals(81, start.getValue("clues").jsonPrimitive.content.length)
        assertFalse("moves" in start.getValue("opponent").jsonObject)
        assertFalse("solution" in start)
    }
}
