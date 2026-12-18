package paper.server

import com.google.auth.oauth2.ServiceAccountCredentials
import com.paper.sudoku.domain.model.BoardGeometry
import kotlinx.serialization.json.*
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration

private fun digest(value: String) = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

internal fun interface PlayVerifier {
    fun verify(product: String, token: String, account: String)
}

/** Dedicated Publisher identity. Never send Firebase credentials to Play. */
internal class Publisher(file: Path) : PlayVerifier {
    private val credentials = Files.newInputStream(file).use { ServiceAccountCredentials.fromStream(it) }
        .also { require(it.tokenServerUri.toString() == "https://oauth2.googleapis.com/token") }
        .createScoped(listOf("https://www.googleapis.com/auth/androidpublisher"))
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()

    override fun verify(product: String, token: String, account: String) {
        credentials.refreshIfExpired()
        val url = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/" +
            "com.paper.sudoku/purchases/products/$product/tokens/${URLEncoder.encode(token, Charsets.UTF_8)}"
        val request = HttpRequest.newBuilder(URI(url)).timeout(Duration.ofSeconds(15))
            .header("Authorization", "Bearer ${checkNotNull(credentials.accessToken).tokenValue}").build()
        val response = client.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200)
        verifyReceipt(Json.parseToJsonElement(response.body()).jsonObject, product, account)
    }
}

internal fun verifyReceipt(data: JsonObject, product: String, account: String) {
    ensure(data["purchaseState"]?.jsonPrimitive?.int == 0 &&
        data["consumptionState"]?.jsonPrimitive?.int == 0 &&
        data["obfuscatedExternalAccountId"]?.jsonPrimitive?.content == account &&
        (data["quantity"]?.jsonPrimitive?.int ?: 1) == 1 &&
        (data["productId"]?.jsonPrimitive?.content ?: product) == product, 409, "INVALID_PURCHASE")
}

/** The debit and immutable result commit together. An unacknowledged result is
 * discoverable even after reinstall; no session or backup writer owns this data. */
internal class Pencils(private val db: Database, private val clock: Clock, private val play: PlayVerifier?) {
    private val packs = mapOf("fast_pencil_5" to 5L, "fast_pencil_10" to 10L, "fast_pencil_20" to 20L)
    private val operationId = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
    private val hash = Regex("[a-f0-9]{64}")

    private fun change(uid: String, id: String? = null,
                       edit: (Transaction, Fields, Fields?, Long) -> Pair<Fields, Fields>): Fields = db.atomic { tx ->
        user(uid)
        if (id != null) ensure(operationId.matches(id), 400, "INVALID_USE")
        val path = "pencilWallets/$uid"
        val current = tx.get(path)?.data?.versioned()
        val wallet = current ?: record("free" to 5L, "paid" to 0L, "paidDebt" to 0L, "revision" to 0L,
            "lease" to "", "until" to 0L, "delivery" to "")
        val now = clock.millis()
        val expired = wallet.text("lease").takeIf { it.isNotEmpty() && wallet.number("until") <= now }
        val paths = listOfNotNull(id, expired).distinct().map { "$path/operations/$it" }
        val rows = if (paths.isEmpty()) emptyMap() else tx.read(paths)
        val old = rows["$path/operations/$id"]?.data?.versioned()
        val available = if (expired == null) wallet else wallet + ("lease" to "")
        val operation = if (expired != null && expired == id) old?.plus("status" to "EXPIRED") else old
        val (next, reply) = edit(tx, available, operation, now)
        val saved = if (next != wallet) next + ("revision" to Math.incrementExact(wallet.number("revision"))) else next
        // Firestore requires all reads (including purchase deduplication) before writes.
        if (expired != null && rows["$path/operations/$expired"]?.data?.get("status") == "RESERVED") {
            tx.update("$path/operations/$expired", mapOf("status" to "EXPIRED", "finalizedAt" to now,
                "resultRevision" to saved.number("revision")))
        }
        if (saved != current) tx.set(path, saved)
        saved.filterKeys { it in setOf("free", "paid", "revision") } + reply +
            mapOf("uid" to uid, "paidDebt" to (saved["paidDebt"] ?: 0L),
                "busy" to saved.text("lease").isNotEmpty(), "shop" to (play != null),
                "delivery" to (saved["delivery"] ?: ""))
    }

    fun balance(uid: String) = change(uid) { _, w, _, _ -> w to emptyMap() }

    private fun calculate(input: String): String {
        val geometry = BoardGeometry.entries.singleOrNull { it.indices.count() * 5 == input.length }
            ?: throw Rejected(400, "INVALID_BOARD")
        val result = try {
            geometry.pencilResult(input)
        } catch (_: IllegalArgumentException) {
            throw Rejected(400, "INVALID_BOARD")
        }
        ensure(result != input, 409, "NO_CANDIDATES")
        return result
    }

    fun reserve(uid: String, id: String, revision: Long, attempt: String, board: String, input: String): Fields {
        ensure(hash.matches(attempt) && board == digest(input), 400, "INVALID_BOARD")
        val result = calculate(input)
        return change(uid, id) { tx, w, previous, now ->
            val binding = record("uid" to uid, "use" to id, "attempt" to attempt, "board" to board,
                "input" to input, "result" to result, "walletRevision" to revision)
            val reply = mapOf("use" to id, "outcome" to "RESERVED")
            if (previous != null) {
                ensure(previous["status"] == "RESERVED" && w.text("lease") == id &&
                    binding.all { (k, v) -> previous[k] == v }, 409, "OPERATION_REUSED")
                return@change w to reply
            }
            ensure(w.number("revision") == revision && w.text("lease").isEmpty() &&
                (w["delivery"] ?: "") == "", 409, "STALE")
            ensure(w.number("free") + w.number("paid") > 0, 409, "EMPTY")
            val until = now + 300_000L
            tx.create("pencilWallets/$uid/operations/$id", binding + mapOf("createdAt" to now,
                "expiresAt" to until, "status" to "RESERVED",
                "bucket" to if (w.number("free") > 0) "free" else "paid"))
            (w + mapOf("lease" to id, "until" to until)) to reply
        }
    }

    fun finish(uid: String, id: String, commit: Boolean) = change(uid, id) { tx, w, op, now ->
        fun reply(status: String): Fields = mapOf("use" to id, "outcome" to status)
        if (op == null) return@change w to reply("UNKNOWN_OPERATION")
        val receipt = op.filterKeys { it in setOf("attempt", "board", "input", "result", "bucket", "resultRevision", "deliveredAt") }
        when (op.text("status")) {
            "COMMITTED" -> return@change w to (reply("ALREADY_COMMITTED") + receipt)
            "EXPIRED", "CANCELLED" -> return@change w to reply(op.text("status"))
            "RESERVED" -> check(w.text("lease") == id && op.number("expiresAt") > now)
            else -> error("Invalid ledger state")
        }
        val status = if (commit) "COMMITTED" else "CANCELLED"
        val stamp = mapOf("status" to status, "finalizedAt" to now,
            "resultRevision" to Math.incrementExact(w.number("revision")))
        tx.update("pencilWallets/$uid/operations/$id", stamp)
        val cleared = w + ("lease" to "")
        if (!commit) return@change cleared to reply(status)
        val bucket = op.text("bucket")
        check(w.number(bucket) > 0)
        (cleared + mapOf(bucket to w.number(bucket) - 1, "delivery" to id)) to (reply(status) + receipt + stamp)
    }

    fun delivered(uid: String, id: String) = change(uid, id) { tx, w, op, now ->
        if (op == null || op["status"] != "COMMITTED") throw Rejected(409, "NOT_COMMITTED")
        val previous = op["deliveredAt"] as? Long
        val next = if (previous == null) {
            ensure(w["delivery"] == id, 409, "DELIVERY_MISMATCH")
            tx.update("pencilWallets/$uid/operations/$id", mapOf("deliveredAt" to now))
            w + ("delivery" to "")
        } else {
            ensure(w["delivery"] != id, 409, "DELIVERY_MISMATCH")
            w
        }
        next to mapOf("use" to id, "outcome" to "DELIVERED", "deliveredAt" to (previous ?: now),
            "attempt" to op.text("attempt"), "board" to op.text("board"))
    }

    fun redeem(uid: String, product: String, token: String): Fields {
        val count = packs[product] ?: throw Rejected(400, "UNKNOWN_PACK")
        ensure(token.isNotBlank() && token.length <= 3072, 400, "INVALID_PURCHASE")
        val receipt = "pencilReceipts/${digest(token)}"
        val owner = digest("paper-sudoku:$uid")
        val binding = record("owner" to owner, "uid" to uid, "pack" to product)
        // External I/O must not run inside Firestore's retryable callback.
        val needsVerification = db.read(receipt) == null
        if (needsVerification) {
            (play ?: throw Rejected(503, "SHOP_DISABLED")).verify(product, token, owner)
        }
        return change(uid) { tx, w, _, _ ->
            val previous = tx.get(receipt)
            val refundIndexPath = "pencilRefundsByToken/${digest(token)}"
            val refundIndex = tx.get(refundIndexPath)?.data?.versioned()
            if (refundIndex != null) {
                ensure(refundIndex["uid"] == uid && refundIndex["product"] == product &&
                    refundIndex["tokenHash"] == digest(token), 409, "INVALID_REFUND")
            }
            if (previous != null) {
                ensure(previous.data["owner"] == owner && previous.data["uid"] == uid &&
                    previous.data["pack"] == product, 409, "INVALID_PURCHASE")
                w to emptyMap()
            } else {
                check(needsVerification)
                val rawEvents = refundIndex?.get("events") as? Map<*, *> ?: emptyMap<Any, Any>()
                val pending = rawEvents.mapNotNull { (key, value) ->
                    val event = value as? Map<*, *> ?: throw Rejected(409, "INVALID_REFUND")
                    ensure(event["uid"] == uid && event["product"] == product &&
                        event["tokenHash"] == digest(token), 409, "INVALID_REFUND")
                    if (event["status"] != "PENDING") return@mapNotNull null
                    val quantity = (event["quantity"] as? Long) ?: 0L
                    ensure(quantity in 1..count, 409, "INVALID_REFUND")
                    key.toString() to quantity
                }
                val refunded = pending.sumOf { it.second }
                ensure(refunded <= count, 409, "REFUND_EXCEEDS_PURCHASE")
                val pendingDocs = if (pending.isEmpty()) emptyMap()
                else tx.read(pending.map { "pencilRefunds/${it.first}" })
                pending.forEach { (eventId, _) ->
                    val stored = pendingDocs["pencilRefunds/$eventId"]?.data
                    ensure(stored?.get("status") == "PENDING" && stored["uid"] == uid &&
                        stored["product"] == product && stored["tokenHash"] == digest(token) &&
                        stored["quantity"] == rawEvents[eventId].let { (it as Map<*, *>)["quantity"] },
                        409, "INVALID_REFUND")
                }
                tx.create(receipt, binding + mapOf("quantity" to count,
                    "refunded" to refunded, "creditedAt" to clock.millis()))
                if (pending.isNotEmpty()) {
                    pending.forEach { (eventId, _) ->
                        tx.update("pencilRefunds/$eventId", mapOf(
                            "status" to "APPLIED", "deducted" to 0L, "debt" to 0L,
                            "appliedAt" to clock.millis()))
                    }
                    val updatedEvents = rawEvents.mapValues { (eventId, value) ->
                        if (pending.any { it.first == eventId }) {
                            (value as Map<*, *>).toMap() + ("status" to "APPLIED")
                        } else value
                    }
                    tx.set(refundIndexPath, refundIndex!! + ("events" to updatedEvents))
                }
                val credited = count - refunded
                val debt = w.numberOrZero("paidDebt")
                val offset = minOf(debt, credited)
                (w + mapOf("paid" to Math.addExact(w.number("paid"), credited - offset),
                    "paidDebt" to (debt - offset))) to emptyMap()
            }
        }
    }

    /**
     * Applies one verified Play void/refund event. The event and purchase
     * records are permanent audit rows; a refund never touches `free`.
     * If paid inventory was already spent, the remainder becomes paidDebt and
     * offsets future paid credits rather than making the wallet negative.
     */
    fun voidPurchase(
        uid: String,
        product: String,
        token: String,
        eventId: String,
        reason: String,
        refundedQuantity: Long = 1L,
        nonce: String = eventId,
        occurredAtMillis: Long = 0L,
        expiresAtMillis: Long = 0L
    ): Fields {
        ensure(eventId.matches(Regex("[A-Za-z0-9._:-]{4,128}")), 400, "INVALID_EVENT")
        ensure(refundedQuantity > 0, 400, "INVALID_QUANTITY")
        val occurred = if (occurredAtMillis == 0L) clock.millis() else occurredAtMillis
        val expires = if (expiresAtMillis == 0L) occurred + 300_000L else expiresAtMillis
        ensure(nonce.matches(Regex("[A-Za-z0-9._:-]{16,128}")) &&
            expires > occurred, 400, "INVALID_EVENT")
        val packQuantity = packs[product] ?: throw Rejected(400, "UNKNOWN_PACK")
        val receiptPath = "pencilReceipts/${digest(token)}"
        val eventPath = "pencilRefunds/$eventId"
        val indexPath = "pencilRefundsByToken/${digest(token)}"
        val noncePath = "pencilRefundNonces/$nonce"
        return db.atomic { tx ->
            user(uid)
            val receipt = tx.get(receiptPath)?.data?.versioned()
            val walletPath = "pencilWallets/$uid"
            val current = tx.get(walletPath)?.data?.versioned()
            val wallet = current ?: record("free" to 5L, "paid" to 0L, "paidDebt" to 0L,
                "revision" to 0L, "lease" to "", "until" to 0L, "delivery" to "")
            val priorEvent = tx.get(eventPath)
            val index = tx.get(indexPath)?.data?.versioned()
            val priorNonce = tx.get(noncePath)
            if (priorEvent != null) {
                ensure(priorEvent.data["uid"] == uid && priorEvent.data["tokenHash"] == digest(token) &&
                    priorEvent.data["nonce"] == nonce, 409, "EVENT_REUSED")
                return@atomic wallet.filterKeys { it in setOf("free", "paid", "paidDebt", "revision") } +
                    mapOf("outcome" to "ALREADY_RECORDED", "event" to eventId)
            }
            val rawEvents = index?.get("events") as? Map<*, *> ?: emptyMap<Any, Any>()
            ensure(rawEvents[eventId] == null, 409, "EVENT_REUSED")
            ensure(priorNonce == null, 409, "NONCE_REUSED")
            val event = record("uid" to uid, "tokenHash" to digest(token), "product" to product,
                "quantity" to refundedQuantity, "deducted" to 0L, "debt" to 0L,
                "reason" to reason, "nonce" to nonce, "status" to if (receipt == null) "PENDING" else "APPLIED",
                "at" to occurred, "expiresAt" to expires)
            if (receipt == null) {
                ensure(refundedQuantity <= packQuantity, 409, "REFUND_EXCEEDS_PURCHASE")
                tx.create(eventPath, event)
                tx.create(noncePath, record("eventId" to eventId, "tokenHash" to digest(token),
                    "uid" to uid, "createdAt" to clock.millis()))
                val updated = rawEvents + (eventId to event)
                val indexData = (index ?: record("uid" to uid, "tokenHash" to digest(token),
                    "product" to product)) + ("events" to updated)
                if (index == null) tx.create(indexPath, indexData) else tx.set(indexPath, indexData)
                return@atomic wallet.filterKeys { it in setOf("free", "paid", "paidDebt", "revision") } +
                    mapOf("outcome" to "PENDING", "event" to eventId)
            }
            val ownedReceipt = checkNotNull(receipt)
            ensure(ownedReceipt["uid"] == uid && ownedReceipt["pack"] == product, 404, "PURCHASE_NOT_FOUND")
            val quantity = ownedReceipt.numberOrZero("quantity")
            val refunded = ownedReceipt.numberOrZero("refunded")
            val remaining = quantity - refunded
            ensure(refundedQuantity <= remaining, 409, "REFUND_EXCEEDS_PURCHASE")
            val available = wallet.number("paid")
            val deducted = minOf(available, refundedQuantity)
            val debt = refundedQuantity - deducted
            val next = wallet + mapOf(
                "paid" to available - deducted,
                "paidDebt" to Math.addExact(wallet.numberOrZero("paidDebt"), debt)
            )
            tx.update(receiptPath, mapOf("refunded" to refunded + refundedQuantity, "refundedAt" to clock.millis()))
            tx.create(eventPath, event + mapOf("deducted" to deducted, "debt" to debt))
            tx.create(noncePath, record("eventId" to eventId, "tokenHash" to digest(token),
                "uid" to uid, "createdAt" to clock.millis()))
            val updated = rawEvents + (eventId to (event + mapOf("deducted" to deducted, "debt" to debt)))
            val indexData = (index ?: record("uid" to uid, "tokenHash" to digest(token),
                "product" to product)) + ("events" to updated)
            if (index == null) tx.create(indexPath, indexData) else tx.set(indexPath, indexData)
            tx.set(walletPath, next + ("revision" to Math.incrementExact(wallet.number("revision"))))
            next.filterKeys { it in setOf("free", "paid", "paidDebt", "revision") } +
                mapOf("outcome" to "REFUNDED", "event" to eventId, "deducted" to deducted, "debt" to debt)
        }
    }

    private fun Fields.numberOrZero(key: String) = (this[key] as? Long) ?: 0L
}
