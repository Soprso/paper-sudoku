package paper.server

import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.championship.displayedLifetime
import com.paper.sudoku.domain.model.AvatarCatalog
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID

/** Private games are bounded, transactionally retired records. Each uid has one durable seat,
 * one owner-readable projection and at most one open game, including a waiting ticket. */
internal class Battles(private val db: Database, private val clock: Clock,
    private val generate: () -> String = { BattleScoringEngine.generate(SecureRandom().nextLong()) }) {
    private val rng = SecureRandom()
    private fun code() = buildString { repeat(6) { append("ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[rng.nextInt(32)]) } }
    private fun seat(uid: String) = "battleSeats/$uid"
    private fun game(id: String) = "battleGames/$id"
    private fun signal(uid: String) = "battleSignals/$uid"
    private fun index(code: String) = if (code.isEmpty()) "battleQueue/easy" else "battleCodes/$code"
    private fun Transaction.player(uid: String) = get(seat(uid))?.data ?: record("id" to "", "turn" to 0L,
        "stats" to emptyMap<String, Any>(), "phase" to "IDLE", "last" to "")
    private fun Data.idle() = this - "id" + ("id" to "")
    private fun Data.other(uid: String) = if (text("a") == uid) text("b") else text("a")
    private fun Data.side(uid: String) = if (text("a") == uid) "first" else "second"
    private fun Data.progress() = Run(text("moves"), int("correct"), int("mistakes"), number("finish"), countOf("bonus").toInt())
    private fun Data.view(uid: String): Fields {
        val rival = fields(side(other(uid)))
        return filterKeys { it in setOf("id", "rev", "phase", "expires", "start", "kind", "code", "held") } +
            mapOf("ready" to fields(side(uid)).getValue("ready"), "opponent" to (rival - "moves"))
    }
    private fun Data.response(uid: String, player: Fields): Fields = player + view(uid) + mapOf(
        "mine" to fields(side(uid)), "clues" to if (number("start") > 0) text("clues") else "")
    private fun Transaction.publish(g: Fields, uid: String, both: Boolean = true) {
        set(game(g.text("id")), g)
        if (both) set(signal(uid), g.view(uid))
        val other = g.other(uid)
        if (other.isNotEmpty()) set(signal(other), g.view(other))
    }

    private fun Transaction.balance(uid: String): Int {
        val baseline = "${user(uid)}/meta/statistics"
        val docs = read(listOf(baseline, summaryPath(uid)))
        return displayedLifetime(docs[baseline]?.data.orEmpty().countOf("totalScore").coerceAtLeast(0),
            docs[summaryPath(uid)]?.data.orEmpty().countOf("total"))
    }

    /** Resolve consent only when pairing. No profile reads, queued portraits or per-move lookups. */
    private fun Transaction.portraits(host: String, guest: String): Pair<String, String> {
        val members = read(listOf(member(host), member(guest)))
        fun path(uid: String) = (members[member(uid)]?.data?.get("id") as? String)
            ?.takeIf { it.matches(Regex("[A-Za-z0-9]{20}")) }?.let { "globalPlayers/$it" }
        val paths = listOfNotNull(path(host), path(guest)).distinct()
        val players = if (paths.isEmpty()) emptyMap() else read(paths)
        fun portrait(uid: String) = path(uid)?.let { AvatarCatalog.publicId(players[it]?.data?.get("avatarId")) }
            ?: "private"
        return portrait(host) to portrait(guest)
    }

    fun enter(uid: String, kind: String, invitation: String, turn: Long, name: String, avatar: String,
              deadline: Long = clock.millis() + SEARCH): Fields {
        user(uid)
        ensure(kind in setOf("quick", "create", "join") && name.length in 1..24 && name.isNotBlank() &&
            name.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() } &&
            avatar.matches(Regex("[a-zA-Z0-9_-]{1,48}")), 400, "INVALID_PLAYER")
        if (kind == "join") ensure(invitation.matches(Regex("[A-Z2-9]{6}")), 400, "INVALID_CODE")
        val key = when (kind) { "create" -> code(); "join" -> invitation; else -> "" }
        val id = UUID.randomUUID().toString()
        return db.atomic { tx ->
            tx.requireOpen(uid)
            val player = tx.player(uid)
            ensure(player.number("turn") == turn && player.text("id").isEmpty(), 409, "RESUME")
            val slot = tx.get(index(key))?.data
            val waiting = slot?.let { tx.get(game(it.text("id")))?.data }
            val now = clock.millis()
            if (kind == "quick") ensure(deadline > now && deadline <= now + SEARCH, 409, "SEARCH_ENDED")
            val available = waiting?.takeIf { it.number("expires") > now && it.text("b").isEmpty() &&
                it.countOf("entryPoints") == CONTRIBUTION }
            if (kind == "join") ensure(available != null, 404, "ROOM_UNAVAILABLE")
            if (kind == "create") ensure(available == null, 409, "TRY_AGAIN")
            val stats = player.fields("stats")
            val lifetime = tx.balance(uid)
            ensure(contribution(lifetime) > 0, 409, "LOW_SCORE")
            // Freeze a small public card at admission. No ID, recent games, or private account fields.
            val card = stats.filterKeys { it in setOf("played", "WIN", "LOSS", "DRAW", "best", "high", "streak") } +
                ("lifetime" to lifetime.toLong())
            val person = mapOf("name" to name, "avatar" to "private", "ready" to false, "moves" to "",
                "card" to card, "correct" to 0L, "mistakes" to 0L, "finish" to -1L, "bonus" to 0L)
            val next = if (available != null) {
                val host = available.text("a")
                ensure(host != uid && tx.player(host).text("id") == available.text("id"), 409, "ROOM_UNAVAILABLE")
                tx.requireOpen(host)
                val (firstAvatar, secondAvatar) = tx.portraits(host, uid)
                fun Fields.withPortrait(id: String) = this + mapOf("avatar" to id, "avatarShared" to (id != "private"))
                tx.delete(index(key))
                available + mapOf("b" to uid, "first" to available.fields("first").withPortrait(firstAvatar),
                    "second" to person.withPortrait(secondAvatar), "phase" to "READY", "rev" to 2L,
                    // No unconfirmed pair can outlive either search. Both ready messages
                    // must commit before this lease ends, including transaction retries.
                    "expires" to if (kind == "quick") minOf(deadline, available.number("expires")) else now + 90_000)
            } else {
                tx.set(index(key), mapOf("id" to id))
                record("a" to uid, "b" to "", "first" to person, "second" to (person + ("name" to "")),
                    "id" to id, "code" to key, "rev" to 1L, "start" to 0L, "kind" to kind, "entryPoints" to CONTRIBUTION,
                    "phase" to if (kind == "quick") "SEARCHING" else "WAITING",
                    "expires" to if (kind == "quick") deadline else now + ROOM)
            }
            val seated = player + mapOf("turn" to turn + 1, "id" to next.text("id"))
            tx.set(seat(uid), seated)
            tx.publish(next, uid)
            next.response(uid, seated)
        }
    }

    fun act(uid: String, action: String = "state", id: String = "", offset: Int = 0, moves: String = ""): Fields {
        user(uid)
        ensure(action in setOf("state", "ready", "cancel", "withdraw", "surrender", "moves"), 400, "BAD_ACTION")
        val puzzle by lazy(generate)
        return db.atomic { tx ->
            tx.requireOpen(uid)
            val p = tx.player(uid)
            val current = p.text("id")
            if (current.isEmpty()) return@atomic p
            ensure(action == "state" || id == current, 409, "RESUME")
            val g = checkNotNull(tx.get(game(current))).data
            check(uid == g["a"] || uid == g["b"])
            val now = clock.millis()
            val start = g.number("start")
            val expired = now >= g.number("expires")
            val side = g.side(uid)
            val me = g.fields(side)
            val ready = g.text("phase") == "READY"
            val rival = g.fields(g.side(g.other(uid)))
            var next = g
            when {
                expired && start == 0L -> return@atomic tx.close(g, uid, p, "EXPIRED")
                expired -> return@atomic tx.close(g, uid, p, "TIME")
                action in setOf("cancel", "withdraw") && (start == 0L || now < start) -> {
                    val revealed = start > 0 && now >= start - INTRO + PORTRAIT_REVEAL &&
                        g.countOf("held") > 0
                    // A late free request must never silently become a paid one.
                    ensure(!revealed || action == "withdraw", 409, "RESUME")
                    if (revealed) tx.requireOpen(g.other(uid))
                    return@atomic tx.close(g, uid, p, "CANCELLED", chargeCaller = revealed)
                }
                action == "surrender" && start > 0 && now >= start -> return@atomic tx.close(g, uid, p, "SURRENDER")
                action == "ready" && ready && me["ready"] != true -> {
                    if (g.countOf("entryPoints") != CONTRIBUTION) return@atomic tx.close(g, uid, p, "CANCELLED")
                    next = g + (side to (me + ("ready" to true)))
                    if (rival["ready"] == true) {
                        val clues = puzzle
                        // Each owner has exactly one exclusive seat. The game is the hold record
                        // for both owners; deleting it releases both holds even on cancellation.
                        val peer = g.other(uid)
                        tx.requireOpen(peer)
                        check(tx.player(peer)["id"] == current)
                        for (who in listOf(uid, peer)) {
                            val balance = tx.balance(who)
                            if (contribution(balance) == 0L) return@atomic tx.close(g, uid, p, "CANCELLED")
                            val key = g.side(who)
                            val person = next.fields(key)
                            next = next + (key to (person + ("card" to (person.fields("card") + ("lifetime" to balance.toLong())))))
                        }
                        val at = clock.millis() + INTRO
                        if (at - INTRO >= g.number("expires")) return@atomic tx.close(g, uid, p, "EXPIRED")
                        next = next + mapOf("held" to CONTRIBUTION, "clues" to clues, "start" to at,
                            "phase" to "PLAY", "expires" to at + DURATION)
                    }
                }
                action == "moves" && start > 0 && now >= start -> {
                    val old = me.progress()
                    val run = try { BattleScoringEngine(g.text("clues")).batch(old, offset, moves, now - start) }
                        catch (_: IllegalArgumentException) { throw Rejected(409, "INVALID_BATCH") }
                    if (old != run) next = g + (side to (me + mapOf("moves" to run.moves, "finish" to run.finish,
                        "correct" to run.correct.toLong(), "mistakes" to run.mistakes.toLong(), "bonus" to run.bonus.toLong())))
                    if (run.done && rival.progress().done) return@atomic tx.close(next, uid, p, "FINISHED")
                }
                action !in setOf("state", "ready") -> throw Rejected(409, "RESUME")
            }
            if (next !== g) {
                next = next + ("rev" to g.number("rev") + 1)
                tx.publish(next, uid, action != "moves")
            }
            next.response(uid, p)
        }
    }

    /** Retire both seats, award both results and remove private moves in the same commit. */
    private fun Transaction.close(g: Fields, uid: String, p: Fields, reason: String,
                                  chargeCaller: Boolean = false): Fields {
        val id = g.text("id")
        val peer = g.other(uid)
        val other = if (peer.isEmpty()) null else player(peer).also { check(it["id"] == id) }
        val mine = g.fields(g.side(uid))
        val rival = g.fields(g.side(peer))
        val result = when (reason) {
            "TIME", "FINISHED" -> BattleScoringEngine.result(mine.progress(), rival.progress())
            "SURRENDER" -> Outcome.LOSS
            else -> null
        }
        if (result != null) requireOpen(peer)
        if (other == null) {
            val path = index(g.text("code"))
            if (get(path)?.data?.get("id") == id) delete(path)
        }
        val awards = mutableMapOf<String, () -> Unit>()
        fun prepare(who: String, seatData: Fields, a: Fields, b: Fields, outcome: Outcome?): Fields {
            val phase = if (outcome == null) reason else "COMPLETED"
            val summary = mapOf("last" to id, "phase" to phase, "kind" to g.text("kind"))
            val stats = seatData.fields("stats")
            val held = g.countOf("held")
            val amount = when {
                outcome != null -> outcome.payout(held, a.progress()) - held
                chargeCaller && who == uid -> -CANCELLATION_FEE
                else -> null
            }
            // The projection can change without creating a played game.
            val revision = stats.countOf("creditRevision", stats.countOf("played")) + 1
            val credit = amount?.let { prepareCredit(who, it, revision) }
            val next = if (credit == null) stats else {
                val updatedStats = if (outcome == null) stats + ("cancelledId" to id)
                    else stats.settle(id, b.text("name"), a.progress(), b.progress(), outcome, reason,
                        g.number("start"), g.text("kind"), b.text("avatar"), held, b["avatarShared"] == true)
                updatedStats + mapOf("confirmedTotal" to credit.total, "creditRevision" to revision)
            }
            val updated = seatData.idle() + summary + ("stats" to next)
            awards[who] = {
                credit?.publish?.invoke()
                set(seat(who), updated)
                set(signal(who), summary + ("rev" to g.number("rev") + 1))
            }
            return updated
        }
        if (other != null) prepare(peer, other, rival, mine, result?.opposite())
        val response = prepare(uid, p, mine, rival, result)
        delete(game(id))
        awards.values.forEach { it() }
        return response
    }

    /** Reuse the existing read-only lifetime projection. Never rewrite gameplay or Saturday's ledger. */
    private class Credit(val total: Long, val publish: () -> Unit)

    private fun Transaction.prepareCredit(uid: String, amount: Long, played: Long): Credit {
        val baseline = "${user(uid)}/meta/statistics"
        val docs = read(listOf(summaryPath(uid), member(uid), baseline))
        val summary = docs[summaryPath(uid)]?.data.orEmpty()
        val score = docs[baseline]?.data?.get("totalScore") as? Long
        val total = Math.addExact(summary.countOf("total"), amount)
        val battle = Math.addExact(summary.countOf("battle"), amount)
        val publicId = docs[member(uid)]?.data?.get("id") as? String
        val path = publicId?.takeIf { it.matches(Regex("[a-zA-Z0-9]{20}")) }?.let { "globalPlayers/$it" }
        val published = path?.let { get(it) }
        return Credit(total) {
            set(summaryPath(uid), record("total" to total, "battle" to battle, "battlePlayed" to played))
            if (path != null && published != null && score != null && score >= 0) {
                update(path, mapOf("score" to displayedLifetime(score, total).toLong()))
            }
        }
    }

    fun erase(uid: String) {
        db.atomic { tx ->
            val p = tx.player(uid)
            if (p.text("id").isNotEmpty()) {
                val g = checkNotNull(tx.get(game(p.text("id")))).data
                tx.close(g, uid, p, "CANCELLED")
            }
        }
        db.eraseTree(seat(uid))
        db.eraseTree(signal(uid))
    }
}
