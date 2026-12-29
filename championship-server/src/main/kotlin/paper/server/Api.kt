package paper.server

import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.bodylimit.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import java.time.Instant
import java.time.Clock
import java.util.concurrent.TimeUnit

internal fun interface Identity {
    fun verify(token: String): String
    fun principal(token: String) = Principal(verify(token), null, 0)
}

/** Instance protection, not a distributed quota. Never trust a client forwarding header. */
internal class Limits(private val minute: () -> Long = { TimeUnit.NANOSECONDS.toMinutes(System.nanoTime()) }) {
    private var window = minute()
    private val counts = mutableMapOf<String, Int>()
    @Synchronized fun take(bucket: String, maximum: Int) {
        val time = minute()
        if (time != window) { counts.clear(); window = time }
        val count = counts.getOrDefault(bucket, 0)
        ensure(count < maximum, 429, "RATE_LIMIT")
        counts[bucket] = count + 1
    }
}

// 1.2.0 accepts only free/paid receipts and checks that free <= 5.
// Project non-starter stock together for those readers only. The persisted
// debit bucket, refund accounting and purchase ledger always stay distinct.
private fun Fields.legacyPencilView(): Fields {
    val extra = this["earned"] as? Long ?: 0L
    val stock = if (extra == 0L) this - "earned"
        else (this - "earned") + ("paid" to Math.addExact(number("paid"), extra))
    return if (stock["bucket"] == "earned") stock + ("bucket" to "paid") else stock
}

private fun json(value: Any): JsonElement = when (value) {
    is Map<*, *> -> buildJsonObject { value.forEach { (k, v) -> put(k as String, json(checkNotNull(v))) } }
    is List<*> -> buildJsonArray { value.forEach { add(json(checkNotNull(it))) } }
    is Boolean -> JsonPrimitive(value)
    is Number -> JsonPrimitive(value)
    is String -> JsonPrimitive(value)
    else -> error("Missing explicit DTO")
}

private suspend fun ApplicationCall.reply(data: Fields, status: Int = 200) {
    response.header(HttpHeaders.CacheControl, "no-store")
    respondText(json(data + ("api" to 1)).toString(), ContentType.Application.Json, HttpStatusCode.fromValue(status))
}

private suspend fun ApplicationCall.payload(names: List<String>): JsonObject {
    if (request.httpMethod == HttpMethod.Get) return JsonObject(emptyMap())
    ensure(request.contentType().withoutParameters() == ContentType.Application.Json, 415, "JSON_REQUIRED")
    val raw = receiveText()
    val obj = try { Json.parseToJsonElement(raw) as? JsonObject }
        catch (_: SerializationException) { null } ?: throw Rejected(400, "INVALID_BODY")
    ensure(obj.keys == names.toSet() && obj.all { (k, v) ->
        v is JsonPrimitive && v !is JsonNull &&
            if (k in setOf("revision", "quantity", "occurredAtMillis", "expiresAtMillis", "deadline", "entryPoints", "expectedDay"))
                !v.isString && v.longOrNull != null else v.isString
    }, 400, "INVALID_BODY")
    return obj
}

private class Request(val call: RoutingCall, val body: JsonObject, val actor: Principal, val at: Instant, val events: Events) {
    val uid get() = actor.uid
    val id get() = call.pathParameters["id"] ?: throw Rejected(400, "INVALID_EVENT")
    val player by lazy { events.participation(id, uid, at) }
    val slot get() = Round.entries.firstOrNull { it.name == call.pathParameters["slot"] }
        ?: throw Rejected(400, "INVALID_ROUND")
    val after get() = call.request.queryParameters["after"]?.also { week(it) }
    fun field(name: String) = body.getValue(name).jsonPrimitive.content
}

internal fun Application.api(
    events: Events,
    auth: Identity,
    wake: () -> Unit = {},
    play: PlayVerifier? = null,
    playVoid: PlayVoidReconciler? = null,
    playRelay: AuthenticatedPlayVoidAdapter? = null,
    playAudience: String = "",
    playProject: String = "",
    playServiceAccount: String = "",
    saturdayChampionshipEnabled: Boolean = true,
    deletion: AccountDeletion? = null,
    identities: PurchaseIdentity? = null,
    battleEnabled: Boolean = false,
    cosmetics: CosmeticEntitlements? = null
) {
    val authClock = Clock.systemUTC()
    val rewards = DailyRewards(events.db)
    val pencils = Pencils(events.db, events.clock, play, identities, authClock)
    val sight = FutureSight(events.db, authClock, identities)
    val challengeVault = ChallengeVault(events.db, events.clock, play, identities, authClock)
    install(RequestBodyLimit) { bodyLimit { 4096L } }
    install(StatusPages) {
        exception<Throwable> { call, failure ->
            if (failure is CancellationException || failure is Error) throw failure
            val problem = when (failure) {
                is Rejected -> failure
                is PayloadTooLargeException -> Rejected(413, "BODY_TOO_LARGE")
                is BadRequestException -> Rejected(400, "INVALID_BODY")
                else -> Rejected(503, "UNAVAILABLE")
            }
            if (problem.status >= 500) log("request_failed", problem.code, failure.javaClass.simpleName)
            call.reply(mapOf("error" to problem.code), problem.status)
        }
        status(HttpStatusCode.NotFound) { call, _ -> call.reply(mapOf("error" to "NOT_FOUND"), 404) }
    }
    val limits = Limits()
    val capacity = Semaphore(16)
    val readiness = Readiness(events.db)
    routing {
        if (cosmetics != null) get("/v1/cosmetics/ssv") {
            limits.take("ssv", 300)
            ensure(capacity.tryAcquire(), 503, "BUSY")
            try {
                val raw = call.request.uri.substringAfter('?', "")
                withContext(Dispatchers.IO) { cosmetics.verifySsv(raw) }
                call.reply(mapOf("accepted" to true))
            } finally {
                capacity.release()
            }
        }
        route("/internal/play/void") {
            post {
                limits.take("play-void", 30)
                val body = call.payload(listOf(
                    "eventId", "packageName", "product", "token", "reason",
                    "signature", "nonce", "occurredAtMillis", "expiresAtMillis"
                ))
                val relay = playRelay ?: throw Rejected(503, "VERIFICATION_NOT_CONFIGURED")
                val reconciler = playVoid ?: throw Rejected(404, "NOT_CONFIGURED")
                val event = relay.normalize(
                    call.request.headers[HttpHeaders.Authorization],
                    playAudience, playProject, playServiceAccount,
                    PlayVoidEnvelope(
                    body["eventId"]!!.jsonPrimitive.content,
                    body["packageName"]!!.jsonPrimitive.content,
                    body["product"]!!.jsonPrimitive.content,
                    body["token"]!!.jsonPrimitive.content,
                    body["reason"]!!.jsonPrimitive.content,
                    body["signature"]!!.jsonPrimitive.content,
                    body["nonce"]!!.jsonPrimitive.content,
                    body["occurredAtMillis"]!!.jsonPrimitive.long,
                    body["expiresAtMillis"]!!.jsonPrimitive.long
                    )
                )
                call.reply(reconciler.accept(event))
            }
        }
        get("/health") { call.reply(mapOf("alive" to true)) }
        get("/ready") {
            withContext(Dispatchers.IO) { readiness.verify() }
            call.reply(mapOf("ready" to true))
        }
        route("/v1") {
            fun endpoint(path: String, method: HttpMethod = HttpMethod.Get, vararg fields: String,
                         guest: Boolean = false, operation: Request.() -> Fields) {
                route(path, method) {
                    handle {
                        val start = System.nanoTime()
                        limits.take("all", 600)
                        if (guest) limits.take("public", 100)
                        ensure(capacity.tryAcquire(), 503, "BUSY")
                        try {
                            val token = if (guest) "" else {
                                val bearer = call.request.headers.getAll(HttpHeaders.Authorization)?.singleOrNull()
                                ensure(bearer != null && bearer.startsWith("Bearer ") && bearer.length in 8..8192,
                                    401, "UNAUTHENTICATED")
                                checkNotNull(bearer).substring(7)
                            }
                            val body = withTimeoutOrNull(8000) { call.payload(fields.toList()) }
                                ?: throw Rejected(408, "BODY_TIMEOUT")
                            // The complete payload is present. Keep this one server time for all retries.
                            val dailyVisit = path.startsWith("rewards/")
                            val arrival = if (dailyVisit) authClock.instant() else events.clock.instant()
                            val output = withContext(Dispatchers.IO) {
                                val actor = if (guest) Principal("", null, 0) else auth.principal(token).also {
                                    user(it.uid)
                                    limits.take("uid:${it.uid}", 40)
                                    if (path.endsWith("results")) limits.take("pages:${it.uid}", 6)
                                }
                                if (!dailyVisit && !path.startsWith("pencils") && !path.startsWith("sight/") && !path.startsWith("battle/")) wake()
                                Request(call, body, actor, arrival, events).operation()
                            }
                            val response = if (path.startsWith("pencils") && call.request.headers["X-Pencil-Buckets"] != "earned")
                                output.legacyPencilView() else output
                            call.reply(response + ("serverNow" to if (dailyVisit || path.startsWith("battle/")) authClock.millis() else events.clock.millis()))
                            log("http", path, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start).toString())
                        } finally { capacity.release() }
                    }
                }
            }
            if (battleEnabled) {
                val battles = Battles(events.db, authClock)
                endpoint("battle/state") {
                    battles.act(uid) + ("entryPoints" to com.paper.sudoku.domain.battle.CONTRIBUTION)
                }
                endpoint("battle/quick", HttpMethod.Post, "deadline", "revision", "name", "avatar") {
                    limits.take("battle-enter:$uid", 8)
                    battles.enter(uid, "quick", "", field("revision").toLong(), field("name"), field("avatar"),
                        field("deadline").toLongOrNull() ?: throw Rejected(400, "BAD_DEADLINE"))
                }
                endpoint("battle/enter", HttpMethod.Post, "kind", "code", "revision", "name", "avatar", "entryPoints") {
                    ensure(field("kind") in setOf("create", "join") &&
                        field("entryPoints").toLong() == com.paper.sudoku.domain.battle.CONTRIBUTION, 409, "UPDATE_REQUIRED")
                    limits.take("battle-enter:$uid", 8)
                    if (field("kind") == "join") limits.take("battle-code", 90)
                    battles.enter(uid, field("kind"), field("code"), field("revision").toLong(), field("name"), field("avatar"))
                }
                for (action in listOf("ready", "cancel", "withdraw", "surrender")) {
                    endpoint("battle/$action", HttpMethod.Post, "match") { battles.act(uid, action, field("match")) }
                }
                endpoint("battle/moves", HttpMethod.Post, "match", "revision", "moves") {
                    battles.act(uid, "moves", field("match"), field("revision").toIntOrNull()
                        ?: throw Rejected(400, "BAD_SEQUENCE"), field("moves"))
                }
            }
            // Distinct path: a new client must never contact an old auto-grant endpoint.
            endpoint("rewards/status", HttpMethod.Post) { rewards.visit(uid, at) }
            endpoint("rewards/collect", HttpMethod.Post, "expectedDay") {
                rewards.collect(uid, at, field("expectedDay").toLong())
            }
            endpoint("sight/balance", HttpMethod.Post, "request") {
                sight.balance(actor, field("request")) + ("saturday" to saturdayChampionshipEnabled)
            }
            endpoint("sight/use", HttpMethod.Post, "use", "revision", "attempt") {
                sight.use(actor, field("use"), field("revision").toLongOrNull()
                    ?: throw Rejected(400, "INVALID_USE"), field("attempt"))
            }
            endpoint("pencils", HttpMethod.Post) {
                if (deletion != null && identities != null && !actor.googleSubject.isNullOrBlank() &&
                    at.epochSecond - actor.authenticatedAt in 0..300) pencils.recover(actor)
                else pencils.balance(uid)
            }
            if (cosmetics?.grantsEnabled == true) endpoint("cosmetics/reward-session", HttpMethod.Post, "cosmeticId") {
                limits.take("cosmetics:$uid", 6)
                cosmetics.begin(uid, field("cosmeticId"))
            }
            endpoint("pencils/reserve", HttpMethod.Post, "use", "revision", "attempt", "board", "input") {
                pencils.reserve(uid, field("use"), field("revision").toLong(), field("attempt"), field("board"), field("input"))
            }
            endpoint("pencils/commit", HttpMethod.Post, "use") { pencils.finish(uid, field("use"), true) }
            endpoint("pencils/delivered", HttpMethod.Post, "use") { pencils.delivered(uid, field("use")) }
            endpoint("pencils/cancel", HttpMethod.Post, "use") { pencils.finish(uid, field("use"), false) }
            endpoint("pencils/redeem", HttpMethod.Post, "product", "token") {
                pencils.redeem(uid, field("product"), field("token"), actor)
            }
            endpoint("challenge-vault/redeem", HttpMethod.Post, "token") {
                challengeVault.redeem(uid, field("token"), actor)
            }
            if (deletion != null && identities != null) {
                endpoint("account/delete", HttpMethod.Post, "expectedUid", "ticket") {
                    deletion.begin(actor, field("expectedUid"), field("ticket"))
                }
                endpoint("account/status", HttpMethod.Post, "ticket", "expectedUid", guest = true) {
                    deletion.status(field("ticket"), field("expectedUid"))
                }
                endpoint("challenge-vault/recover", HttpMethod.Post, "token") {
                    challengeVault.redeem(uid, field("token"), actor, recover = true)
                }
            }
            if (!saturdayChampionshipEnabled) {
                // Keep the route namespace explicit for clients that already
                // contain Championship support. This is the server-side
                // emergency kill switch and remains fail-closed.
                route("weeks/{path...}") {
                    handle { throw Rejected(503, "CHAMPIONSHIP_DISABLED") }
                }
            }
            if (saturdayChampionshipEnabled) {
                endpoint("weeks/current", guest = true) {
                    events.status(ChampionshipWeek.preview(at).id, at)
                }
                endpoint("weeks/{id}", guest = true) { events.status(id, at) }
                endpoint("history") { mapOf("events" to events.db.list("championships", after, pending = false)) }
                endpoint("weeks/{id}/eligibility") { player.eligibility(call.request.queryParameters["zone"].orEmpty()) }
                endpoint("weeks/{id}/registration") { player.me(registrationOnly = true) }
                endpoint("weeks/{id}/register", HttpMethod.Post, "zone", "version") {
                    player.register(field("zone"), field("version"))
                }
                endpoint("weeks/{id}/withdraw", HttpMethod.Post) { player.withdraw() }
                endpoint("weeks/{id}/me") { player.me() }
                endpoint("weeks/{id}/rounds/{slot}/start", HttpMethod.Post) { player.start(slot) }
                endpoint("weeks/{id}/rounds/{slot}/draft", HttpMethod.Put, "grid", "revision", "notes") {
                    player.save(slot, field("grid"), field("revision").toLong(), field("notes"))
                }
                endpoint("weeks/{id}/rounds/{slot}/submit", HttpMethod.Post, "grid") {
                    player.submit(slot, field("grid"), call.request.headers.getAll("Idempotency-Key")?.singleOrNull().orEmpty())
                }
                endpoint("weeks/{id}/rounds/{slot}/receipt") { player.receipt(slot) }
                endpoint("weeks/{id}/results") {
                    val offset = (call.request.queryParameters["offset"] ?: "0").toIntOrNull()
                        ?.takeIf { it in 0..Settings.MAX_CHAMPIONSHIP_PARTICIPANT_LIMIT }
                        ?: throw Rejected(400, "INVALID_OFFSET")
                    events.history.results(id, uid, at, false, offset)
                }
                endpoint("weeks/{id}/results/me") { events.history.results(id, uid, at, true, 0) }
                endpoint("me/credits") { events.history.awards(uid, after, false) }
                endpoint("me/medals") { events.history.awards(uid, after, true) }
            }
        }
    }
}

private class Readiness(private val db: Database) {
    private var next = 0L
    private var ready = false
    @Synchronized fun verify() {
        if (System.currentTimeMillis() >= next) {
            ready = runCatching { db.read("championshipOps/readiness") }.isSuccess
            next = System.currentTimeMillis() + if (ready) 60_000 else 10_000
        }
        ensure(ready, 503, "UNAVAILABLE")
    }
}
