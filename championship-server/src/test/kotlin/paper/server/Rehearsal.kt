package paper.server

import com.google.cloud.firestore.Firestore
import com.google.cloud.firestore.FirestoreOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.cloud.FirestoreClient
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.domain.engine.SudokuSolver
import com.paper.sudoku.domain.model.SudokuBoard
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.*
import java.time.ZoneId
import java.util.UUID

// Even list/reconcile and synthetic Global projections stay inside this single run.
internal class RunDatabase(private val db: Database) : Database {
    private val root = "championshipRehearsals/test-${UUID.randomUUID()}"
    init {
        println("Disposable subtree: $root")
        db.atomic { it.create(root, record("purpose" to "phase3d")) }
        check(db.read(root).required()["purpose"] == "phase3d")
        println("Rehearsal marker confirmed")
    }
    private fun scoped(path: String): String {
        require(path.split('/').none { it.isBlank() || it == "." || it == ".." })
        return "$root/$path"
    }
    override fun read(path: String) = db.read(scoped(path))
    override fun list(collection: String, after: String?, pending: Boolean?, limit: Int) =
        db.list(scoped(collection), after, pending, limit)
    override fun <T> atomic(operation: (Transaction) -> T) = db.atomic { tx ->
        operation(object : Transaction {
            override fun read(paths: List<String>) = tx.read(paths.map(::scoped))
                .mapKeys { it.key.removePrefix("$root/") }
            override fun create(path: String, fields: Fields) = tx.create(scoped(path), fields)
            override fun set(path: String, fields: Fields) = tx.set(scoped(path), fields)
            override fun update(path: String, fields: Fields) = tx.update(scoped(path), fields)
        })
    }
}

fun main(args: Array<String>) {
    when (args.single()) {
        "emulator" -> {
            val tokens = listOf("solverA", "solverB")
            val identity = Identity { if (it in tokens) it else throw Rejected(401, "UNAUTHENTICATED") }
            FirestoreOptions.newBuilder().setProjectId("demo-paper-sudoku")
                .setEmulatorHost("127.0.0.1:18787").build().service.use {
                    rehearse(it, identity, tokens, Membership(ByteArray(32)))
            }
        }
        "staging" -> stagingCheck(writes = true) { settings, app, directory ->
            val auth = FirebaseAuth.getInstance(app)
            val tokens = verifiedTestTokens(auth, directory)
            FirestoreClient.getFirestore(app).use {
                rehearse(it, FirebaseIdentity(auth), tokens, Membership(settings.bindingKey))
            }
        }
        else -> error("Expected emulator or staging")
    }
}

private fun rehearse(store: Firestore, identity: Identity, tokens: List<String>, membership: Membership) {
    val (a, b) = tokens
    val players = tokens.map { identity.verify(it).also { uid -> user(uid) } }
    val alice = players.first()
    val podium = players + "syntheticThird"
    val roster = podium + listOf("syntheticIncomplete", "syntheticWithdrawal")
    check(roster.distinct().size == roster.size)
    val db = RunDatabase(FirestoreDatabase(store))
    val week = week("2099-01-03")
    val clock = TestClock(week.opens.minusSeconds(3600))
    fun restart() = Events(db, membership, clock)
    val events = restart()
    events.reconcile()
    val id = week.id
    val paper = checkNotNull(events.read(id))
    val root = "/v1/weeks/$id"
    val easy = "$root/rounds/EASY_1"
    val zone = "Asia/Kolkata"
    val registration = """{"zone":"$zone","version":"${paper.version}"}"""
    fun answer(slot: Round) = SudokuSolver.solve(
        SudokuBoard.fromGridString(paper.archiveGrids().getValue(slot))
    )!!.toGridString()
    val body = """{"grid":"${answer(Round.EASY_1)}"}"""
    fun player(uid: String) = events.participation(id, uid, clock.time)
    fun publicId(uid: String) = "StagePlayer" + roster.indexOf(uid).toString().padStart(9, '0')
    fun join(uid: String) = db.atomic { tx ->
        val name = "Test ${roster.indexOf(uid)}"
        tx.create(member(uid), mapOf("id" to publicId(uid), "name" to name))
        tx.create("globalPlayers/${publicId(uid)}", mapOf("score" to 1234L, "name" to name, "badges" to emptyList<String>()))
        tx.create("${user(uid)}/meta/statistics", mapOf("totalScore" to 1234L))
    }
    suspend fun ApplicationTestBuilder.call(path: String, token: String = a, payload: String? = null,
                                             status: Int = 200, key: String? = null): JsonObject {
        val response = client.request(path) {
            bearerAuth(token)
            if (payload != null) {
                method = if (path.endsWith("/draft")) HttpMethod.Put else HttpMethod.Post
                contentType(ContentType.Application.Json)
                setBody(payload)
            }
            if (key != null) header("Idempotency-Key", key)
        }
        val json = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        check(response.status.value == status) { "$path: ${response.status.value} ${json["error"]}" }
        return json
    }
    testApplication {
        application { api(events, identity) }
        call("/health")
        call("/ready")
        call("$root/me", "invalid", status = 401)
        call("$root/register", a, registration, 403)
        roster.forEach(::join)
        val entry = call("$root/register", a, registration)
        check(entry["closes"]!!.jsonPrimitive.long == week.closeIn(ZoneId.of(zone)).toEpochMilli())
        call("$root/register", a, registration.replace(zone, "Europe/Paris"), 409)
        call("$root/me", b, status = 404)
        call("$root/register", b, registration)
        clock.time = week.opens
        val clues = call("$easy/start", a, "{}")["clues"]!!.jsonPrimitive.content
        val draft = """{"grid":"$clues","revision":0,"notes":"${"0".repeat(729)}"}"""
        call("$easy/draft", a, draft)
        check(call("$easy/draft", a, draft, 409)["error"] == JsonPrimitive("STALE_DRAFT"))
    }
    testApplication {
        val fresh = restart()
        application { api(fresh, identity) }
        check(fresh.read(id)?.version == paper.version)
        val me = call("$root/me")
        check(me["zone"] == JsonPrimitive(zone))
        val timer = me["rounds"]!!.jsonArray.first().jsonObject
        check(timer["draft"]!!.jsonObject["revision"] == JsonPrimitive(1))
        check(timer["deadline"] == call("$easy/start", a, "{}")["deadline"])
        // Commit, discard the response, then recover using a new Ktor application.
        client.post("$easy/submit") {
            bearerAuth(a)
            contentType(ContentType.Application.Json)
            header("Idempotency-Key", KEY)
            setBody(body)
        }.bodyAsChannel().cancel(null)
    }
    testApplication {
        application { api(restart(), identity) }
        val receipt = call("$easy/receipt")
        check(receipt["correct"] == JsonPrimitive(true))
        check(receipt == call("$easy/submit", a, body, key = KEY))
        call("$easy/start", b, "{}")
        check(call("$easy/receipt", b, status = 404)["error"] == JsonPrimitive("NO_RECEIPT"))
        val statuses = coroutineScope {
            (1..2).map { n -> async {
                client.post("$easy/submit") {
                    bearerAuth(b)
                    contentType(ContentType.Application.Json)
                    header("Idempotency-Key", KEY + n)
                    setBody(body)
                }.status.value
            } }.awaitAll()
        }
        check(statuses.sorted() == listOf(200, 409))
        for (token in tokens) for (slot in Round.entries.drop(1)) {
            val path = "$root/rounds/$slot"
            call("$path/start", token, "{}")
            check(call("$path/submit", token, """{"grid":"${answer(slot)}"}""", key = KEY)["correct"] == JsonPrimitive(true))
        }
    }
    roster.drop(2).forEach { player(it).register(zone, paper.version) }
    Round.entries.forEach {
        player(podium.last()).start(it)
        player(podium.last()).submit(it, answer(it), KEY)
    }
    val partial = roster[3]
    val blank = player(partial).start(Round.EASY_1).text("clues").indexOf('0')
    val wrong = answer(Round.EASY_1).toCharArray().apply { this[blank] = if (this[blank] == '1') '2' else '1' }
    check(player(partial).submit(Round.EASY_1, wrong.concatToString(), KEY)["correct"] == false)
    player(partial).start(Round.MEDIUM)
    player(roster.last()).withdraw()
    fun rejected(code: String, block: () -> Unit) {
        check((runCatching(block).exceptionOrNull() as? Rejected)?.code == code)
    }
    rejected("ALREADY_ENTERED") { player(roster.last()).register(zone, paper.version) }
    clock.time = week.opens.plusSeconds(900)
    rejected("ATTEMPT_REJECTED") { player(partial).submit(Round.MEDIUM, answer(Round.MEDIUM), KEY) }
    clock.time = paper.validationAt
    restart().reconcile()
    check(db.read("${event(id)}/private/validation") != null && db.read(creditsPath(alice)) == null)
    rejected("NOT_PUBLISHED") { events.history.results(id, alice, clock.time, false, 0) }
    clock.time = week.resultsAt
    restart().reconcile()
    val expected = podium.sortedBy { db.read("${event(id)}/registrations/$it").required().text("binding") }
    val rewards = Publication(db, membership, paper, clock.time).publish()
    check(rewards.map { it.uid } == expected && rewards.map { it.points } == listOf(10000, 5000, 2500))
    check(db.read(creditsPath(partial)) == null)
    testApplication {
        application { api(restart(), identity) }
        val rows = call("$root/results")["results"]!!.jsonArray
        check(rows.size == 3 && rows.all { it.jsonObject.keys == setOf("position", "name", "mine", "totalCents", "activeMillis", "reward") })
        check(call("/v1/history")["events"]!!.jsonArray.single() == JsonPrimitive(id))
        check(call("/v1/me/medals")["items"]!!.jsonArray.size == 1)
        check(call("/v1/me/credits")["items"]!!.jsonArray.size == 1)
    }
    // Second week: repeat the winner, replay settlement and check cumulative projections.
    val next = checkNotNull(restart().read(week.saturday.plusWeeks(1).toString()))
    clock.time = next.week.opens
    val winner = expected.first()
    val repeat = events.participation(next.eventId, winner, clock.time)
    repeat.register(zone, next.version)
    Round.entries.forEach {
        val grid = repeat.start(it).text("clues")
        repeat.submit(it, SudokuSolver.solve(SudokuBoard.fromGridString(grid))!!.toGridString(), KEY)
    }
    clock.time = next.week.resultsAt
    restart().reconcile()
    Publication(db, membership, next, clock.time).publish()
    check(db.list("championships", pending = false) == listOf(next.eventId, id))
    for (award in rewards) {
        val uid = award.uid
        val total = award.points + if (uid == winner) 10000L else 0L
        check(db.read(creditsPath(uid)).required()["total"] == total)
        check(db.read(summaryPath(uid)).required()["total"] == total)
        check(db.read("${user(uid)}/meta/statistics")!!.data["totalScore"] == 1234L)
        check(db.read("globalPlayers/${publicId(uid)}")!!.data["score"] == 1234L + total)
        val ids = if (uid == winner) listOf(next.eventId, id) else listOf(id)
        check(db.list("${creditsPath(uid)}/events") == ids)
        check(db.list("${user(uid)}/championshipMedals") == ids)
        if (uid == winner) {
            for (medals in listOf(true, false)) {
                val older = restart().history.awards(uid, next.eventId, medals)["items"] as List<*>
                check((older.single() as Map<*, *>)["eventId"] == id)
            }
        }
        ids.forEach { eventId ->
            val medal = db.read("${user(uid)}/championshipMedals/$eventId")!!.data
            check(medal.keys == setOf("place", "awardedAt") && medal.int("place") == award.position)
            check(db.read("globalMedals/${publicId(uid)}/events/$eventId")!!.data == medal)
        }
    }
    println("Two-week isolated rehearsal passed")
}
