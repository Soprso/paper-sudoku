package paper.server

import java.time.Clock

/** Admin-only documents. No raw Google ID, puzzle data or UID in the retained gift marker. */
internal class FutureSight(private val db: Database, private val clock: Clock, private val keys: PurchaseIdentity?) {
    private val uuid = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

    private fun verify(actor: Principal, id: String): String {
        user(actor.uid)
        ensure(uuid.matches(id), 400, "INVALID_USE")
        val subject = actor.googleSubject?.takeIf { it.isNotBlank() } ?: throw Rejected(403, "GOOGLE_REQUIRED")
        return keys?.sight(subject) ?: throw Rejected(503, "NOT_CONFIGURED")
    }

    fun balance(actor: Principal, request: String): Fields {
        val marker = "sightWelcome/${verify(actor, request)}"
        val uid = actor.uid
        return db.atomic { tx ->
            tx.requireOpen(uid)
            val path = "sightWallets/$uid"
            val old = tx.get(path)?.data?.versioned()
            val wallet = old ?: record("balance" to 0L, "revision" to 0L)
            val next = if (wallet["checked"] == true) wallet else {
                val granted = tx.get(marker) == null
                if (granted) tx.create(marker, record("claimed" to true))
                wallet + mapOf("checked" to true, "giftRequest" to if (granted) request else "",
                    "balance" to Math.addExact(wallet.number("balance"), if (granted) 3L else 0L),
                    "revision" to Math.incrementExact(wallet.number("revision")))
            }
            if (next != old) tx.set(path, next)
            mapOf("uid" to uid, "balance" to next.number("balance"), "revision" to next.number("revision"),
                "welcome" to (next["giftRequest"] == request))
        }
    }

    fun use(actor: Principal, id: String, revision: Long, attempt: String): Fields {
        verify(actor, id)
        ensure(revision >= 0 && attempt.matches(Regex("[a-f0-9]{64}")), 400, "INVALID_USE")
        val uid = actor.uid
        val path = "sightWallets/$uid"
        val receipt = "$path/uses/$id"
        return db.atomic { tx ->
            tx.requireOpen(uid)
            val rows = tx.read(listOf(path, receipt))
            val wallet = rows[path]?.data?.versioned() ?: throw Rejected(409, "EMPTY")
            val prior = rows[receipt]?.data?.versioned()
            val now = clock.millis()
            if (prior != null) {
                ensure(prior["attempt"] == attempt && prior["revision"] == revision, 409, "OPERATION_REUSED")
                // Only the short in-flight retry window can recover an authorization.
                ensure(now - prior.number("at") in 0L..20_000L, 409, "EXPIRED")
            } else {
                ensure(wallet.number("balance") > 0, 409, "EMPTY")
                ensure(wallet.number("revision") == revision, 409, "STALE")
                tx.create(receipt, record("attempt" to attempt, "revision" to revision, "at" to now))
                tx.update(path, mapOf("balance" to wallet.number("balance") - 1,
                    "revision" to Math.incrementExact(revision)))
            }
            mapOf("uid" to uid, "use" to id, "attempt" to attempt,
                "balance" to wallet.number("balance") - if (prior == null) 1L else 0L,
                "revision" to if (prior == null) revision + 1 else wallet.number("revision"))
        }
    }
}
