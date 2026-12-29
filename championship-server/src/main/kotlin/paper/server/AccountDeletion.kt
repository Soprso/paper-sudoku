package paper.server

import java.time.Clock
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal data class Principal(val uid: String, val googleSubject: String?, val authenticatedAt: Long) {
    fun recent(clock: Clock = Clock.systemUTC()): Principal {
        ensure(!googleSubject.isNullOrBlank() && authenticatedAt > 0 &&
            clock.instant().epochSecond - authenticatedAt in 0..300, 403, "REAUTHENTICATE")
        return this
    }
}

internal class PurchaseIdentity(private val key: ByteArray) {
    init { require(key.size >= 32) }
    fun fingerprint(subject: String): String {
        return fingerprint("vault-google-v1", subject)
    }
    fun pencil(actor: Principal): String? =
        actor.googleSubject?.takeIf { it.isNotBlank() }?.let { fingerprint("pencil-google-v1", it) }
    fun sight(subject: String) = fingerprint("future-sight-welcome-v1", subject)

    private fun fingerprint(domain: String, subject: String): String {
        require(subject.isNotBlank())
        return Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal("$domain:$subject".toByteArray()).joinToString("") { "%02x".format(it) }
        }
    }
}

internal fun playOwner(uid: String) = tokenDigest("paper-sudoku:$uid")
internal fun Transaction.requireOpen(uid: String) {
    ensure(get("accountClosures/$uid") == null && get("closedPurchasers/${playOwner(uid)}") == null,
        409, "ACCOUNT_CLOSED")
}

/** The Firebase user is removed only after all destructive Firestore work has
 * succeeded. The accountClosures document fences championship mutations and
 * every stage can be replayed after losing a process or a reply. */
internal class AccountDeletion(
    private val db: Database,
    private val clock: Clock,
    private val dispatch: Boolean = true,
    private val authClock: Clock = clock,
    private val deleteAuth: (String) -> Unit
) {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val ticketPattern = Regex("[0-9a-f]{64}")
    private fun job(uid: String) = "accountClosures/$uid"
    private fun proof(uid: String, hash: String) = "closureProofs/${tokenDigest("$hash:$uid")}"
    private var lastSweep = 0L

    fun start() {
        executor.scheduleWithFixedDelay({
            runCatching { resume() }.onFailure { failure("worker", it) }
        }, 0, 120, TimeUnit.SECONDS)
    }

    fun stop() = executor.shutdownNow()

    internal fun resume() {
        runCatching {
            scan(ClosureScan.PENDING) { uid ->
                runCatching { process(uid) }.onFailure { failure("cleanup", it) }
            }
        }.onFailure { failure("pending_scan", it) }
        if (clock.millis() - lastSweep < TimeUnit.DAYS.toMillis(1)) return
        runCatching {
            scan(ClosureScan.SWEEP) { uid ->
                db.atomic { tx ->
                    val data = tx.get(job(uid))?.data ?: return@atomic
                    if (data["stage"] == "DONE" && clock.millis() - data.number("finished") > TimeUnit.DAYS.toMillis(30)) {
                        tx.delete(job(uid))
                    }
                }
            }
            lastSweep = clock.millis()
        }.onFailure { failure("maintenance", it) }
    }

    private fun failure(operation: String, error: Throwable) {
        val causes = generateSequence(error) { it.cause }.take(12).toList()
        val code = causes.filterIsInstance<com.google.api.gax.rpc.ApiException>().firstOrNull()
            ?.statusCode?.code?.name ?: causes.last().javaClass.simpleName
        log("closure_retry", operation, code)
    }

    private fun scan(scan: ClosureScan, visit: (String) -> Unit) {
        var after: String? = null
        do {
            val page = db.closurePage(scan, after, 50)
            page.forEach(visit)
            after = page.lastOrNull()
        } while (page.size == 50)
    }

    fun begin(actor: Principal, expectedUid: String, ticket: String): Fields {
        // Re-authentication freshness is real-time security, not competition time.
        val uid = actor.recent(authClock).uid
        user(uid)
        ensure(uid == expectedUid && uid != "guest", 403, "IDENTITY_MISMATCH")
        ensure(ticketPattern.matches(ticket), 400, "INVALID_TICKET")
        val hash = tokenDigest(ticket)
        val result = db.atomic { tx ->
            val previous = tx.get(job(uid))?.data
            if (previous != null) {
                ensure(previous["ticket"] == hash, 409, "DELETION_IN_PROGRESS")
                return@atomic previous.text("stage")
            }
            tx.requireOpen(uid)
            val wallet = tx.get("pencilWallets/$uid")?.data
            val delivery = (wallet?.get("delivery") as? String).orEmpty()
            val operation = if (delivery.isEmpty()) null else tx.get("pencilWallets/$uid/operations/$delivery")?.data
            val paid = wallet?.number("paid") ?: 0L
            val debt = wallet?.get("paidDebt") as? Long ?: 0L
            val held = operation?.get("bucket") == "paid"
            // Never infer purchase identity from whoever requests deletion. Only
            // Publisher-verified credits (or an earlier verified recovery) pin it.
            val purchaser = wallet?.get("purchaser") as? String
            val owner = playOwner(uid)
            // A late verified Play event can precede the first wallet creation.
            tx.create("closedPurchasers/${playOwner(uid)}", record("closed" to clock.millis()))
            tx.delete("pencilBeneficiaries/$owner")
            if (paid > 0 || debt > 0 || held || purchaser != null) {
                tx.create("pencilSettlements/$owner", record(
                    "paid" to paid, "debt" to debt, "undeliveredPaid" to held, "at" to clock.millis(),
                    "released" to false) + (purchaser?.let { mapOf("purchaser" to it) } ?: emptyMap()))
            }
            tx.create(job(uid), record("ticket" to hash, "stage" to "FROZEN", "pending" to true))
            "FROZEN"
        }
        if (dispatch && result != "DONE") executor.execute {
            runCatching { process(uid) }.onFailure { failure("cleanup", it) }
        }
        return mapOf("stage" to result, "uid" to uid)
    }

    // Read-only bearer capability. It cannot create a job or initiate a retry.
    fun status(ticket: String, expectedUid: String): Fields {
        ensure(ticketPattern.matches(ticket), 400, "INVALID_TICKET")
        user(expectedUid)
        val hash = tokenDigest(ticket)
        val data = db.read(job(expectedUid))?.data
        val stage = when {
            data?.get("ticket") == hash -> data.text("stage")
            db.read(proof(expectedUid, hash)) != null -> "DONE"
            else -> throw Rejected(404, "UNKNOWN_TICKET")
        }
        return mapOf("stage" to stage, "uid" to expectedUid)
    }

    private fun advance(uid: String, from: String, to: String) = db.atomic { tx ->
        val state = tx.get(job(uid))?.data
        if (state?.get("stage") == from) {
            // Offline devices can finish cleanup after the UID-bearing job expires.
            if (to == "DONE") {
                val path = "pencilSettlements/${playOwner(uid)}"
                if (tx.get(path) != null) tx.update(path, mapOf("released" to true))
                tx.create(proof(uid, state.text("ticket")), record("done" to true))
            }
            tx.update(job(uid), mapOf("stage" to to, "pending" to (to != "DONE"), "finished" to clock.millis()))
        }
    }

    internal fun process(uid: String) {
        user(uid)
        if (db.read(job(uid))?.data?.get("stage") == "FROZEN") {
            val cleanup = db.read(job(uid))?.data?.get("cleanup") as? String
            if (cleanup == null) {
                runCatching { eraseChampionship(uid) }.onFailure { failure("event_cleanup", it) }.getOrThrow()
                checkpoint(uid, "CHAMPIONSHIP")
            }
            if ((db.read(job(uid))?.data?.get("cleanup") as? String) == "CHAMPIONSHIP") {
                val id = db.read(member(uid))?.data?.text("id")
                if (id != null) {
                    check(id.matches(Regex("[a-zA-Z0-9]{20}")))
                    // Keep the binding until its public projection is gone.
                    db.eraseTree("globalMedals/$id")
                    db.atomic { tx ->
                        if (tx.get(member(uid))?.data?.get("id") == id) {
                            tx.delete("globalPlayers/$id")
                            tx.delete(member(uid))
                        }
                    }
                }
                checkpoint(uid, "MEMBER")
            }
            if ((db.read(job(uid))?.data?.get("cleanup") as? String) == "MEMBER") {
                minimizeReceipts(uid)
                checkpoint(uid, "RECEIPTS")
            }
            if ((db.read(job(uid))?.data?.get("cleanup") as? String) == "RECEIPTS") {
                // Disconnect the UID before deleting Auth. Staged receipts cannot
                // authorize either normal redemption or a transfer.
                drain("challengeVaultReceipts", uid) { row ->
                    record("product" to row.text("product"), "owner" to row.text("owner"),
                        "closing" to playOwner(uid)) + row.filterKeys { it == "purchaser" }
                }
                db.eraseTree("challengeVaultEntitlements/$uid")
                checkpoint(uid, "VAULT")
            }
            if ((db.read(job(uid))?.data?.get("cleanup") as? String) == "VAULT") {
                db.eraseTree("pencilWallets/$uid")
                db.eraseTree("sightWallets/$uid")
                Battles(db, Clock.systemUTC()).erase(uid)
                CosmeticEntitlements.clear(db, uid)
                db.eraseTree(user(uid))
                checkpoint(uid, "ACCOUNT")
            }
            if ((db.read(job(uid))?.data?.get("cleanup") as? String) == "ACCOUNT") {
                advance(uid, "FROZEN", "AUTH")
            }
        }
        if (db.read(job(uid))?.data?.get("stage") == "AUTH") {
            deleteAuth(uid) // USER_NOT_FOUND is the only successful no-op.
            advance(uid, "AUTH", "RELEASE")
        }
        if (db.read(job(uid))?.data?.get("stage") == "RELEASE") {
            // Never make a receipt recoverable before confirmed Auth removal.
            drain("challengeVaultReceipts", playOwner(uid), "closing") { row ->
                row.minus("closing") + ("deleted" to true)
            }
            advance(uid, "RELEASE", "DONE")
        }
    }

    private fun checkpoint(uid: String, value: String) {
        db.atomic { tx ->
            if (tx.get(job(uid))?.data?.get("stage") == "FROZEN") {
                tx.update(job(uid), mapOf("cleanup" to value))
            }
        }
    }

    private fun drain(collection: String, value: String, field: String = "uid", transform: (Fields) -> Fields) {
        while (true) {
            val ids = db.matching(collection, field, value)
            if (ids.isEmpty()) return
            for (id in ids) db.atomic { tx ->
                val path = "$collection/$id"
                val data = tx.get(path)?.data ?: return@atomic
                if (data[field] == value) tx.set(path, transform(data))
            }
        }
    }

    private fun minimizeReceipts(uid: String) {
        for (collection in listOf("pencilReceipts", "pencilRefunds", "pencilRefundsByToken", "pencilRefundNonces")) {
            drain(collection, uid) { row ->
                record("closed" to true, "at" to clock.millis()) + row.filterKeys {
                    it in setOf("pack", "product", "quantity", "refunded", "tokenHash", "status", "expiresAt", "owner")
                }
            }
        }
    }

    private fun eraseChampionship(uid: String) {
        scan(ClosureScan.EVENTS) { id ->
            if (!id.matches(Regex("\\d{4}-\\d{2}-\\d{2}"))) return@scan
            val root = event(id)
            db.atomic { tx ->
                val validation = "$root/private/validation"
                val settlement = "$root/private/settlement"
                val registration = "$root/registrations/$uid"
                val attempt = "$root/attempts/$uid"
                val drafts = "$root/drafts/$uid"
                val docs = tx.read(listOf(root, validation, settlement, registration, attempt, drafts))
                val meta = docs[root]?.data ?: return@atomic
                val roster = meta.roster()
                if (docs[settlement] != null) {
                    // Publication won the race. Keep the sealed ranking and
                    // reward accounting, but replace the participant with a
                    // stable non-identifying tombstone.
                    val tombstone = championshipTombstone(id, uid)
                    val rows = docs[settlement]!!.data["rows"] as? List<*> ?: emptyList<Any>()
                    val anonymized = rows.map { row ->
                        if ((row as? Map<*, *>)?.get("uid") == uid) {
                            @Suppress("UNCHECKED_CAST")
                            (row as Map<String, Any>) - setOf("name", "binding") +
                                ("uid" to tombstone)
                        } else row
                    }
                    tx.update(settlement, mapOf("rows" to anonymized))
                    if (uid in roster) tx.update(root, mapOf("roster" to roster.map {
                        if (it == uid) tombstone else it
                    }))
                    if (docs[validation] != null) tx.delete(validation)
                    if (docs[registration] != null) tx.delete(registration)
                } else {
                    // The closure fence wins over a pending event. Keep the
                    // seat tombstone so capacity is never released, withdraw
                    // the registration and remove playable evidence.
                    val tombstone = championshipTombstone(id, uid)
                    if (uid in roster) tx.update(root, mapOf("roster" to roster.map {
                        if (it == uid) tombstone else it
                    }))
                    if (docs[registration] != null) {
                        val tombstoneRegistration = docs[registration]!!.data +
                            ("uid" to tombstone) + ("name" to "Deleted participant") +
                            ("zone" to "UTC") + ("withdrawn" to true) +
                            ("withdrawnAt" to clock.millis())
                        tx.create("$root/registrations/$tombstone", tombstoneRegistration)
                        tx.delete(registration)
                    }
                    if (docs[validation] != null) {
                        val rows = docs[validation]!!.data["rows"] as? List<*> ?: emptyList<Any>()
                        val kept = rows.filterNot { (it as? Map<*, *>)?.get("uid") == uid }
                        tx.update(validation, mapOf("rows" to kept))
                    }
                }
                if (docs[attempt] != null) tx.delete(attempt)
                if (docs[drafts] != null) tx.delete(drafts)
            }
        }
    }
}
