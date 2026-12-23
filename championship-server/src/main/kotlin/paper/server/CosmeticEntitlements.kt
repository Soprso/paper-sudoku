package paper.server

import com.google.cloud.firestore.FieldValue
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64
import java.util.concurrent.CancellationException

private val skins = setOf("sakura_blossom", "royal_amethyst", "cyber_neon")
private val wallpapers = setOf("snowy_aurora", "ivory_marble", "sumi_e_sun", "bamboo_mist",
    "sakura_gate", "violet_nebula", "christmas_glow")
private const val SESSIONS = "cosmeticRewardSessions"
private const val RECEIPTS = "cosmeticRewardTransactions"
private const val SESSION_MS = 15 * 60_000L
private const val DELIVERY_MS = 24 * 60 * 60_000L
private const val QUOTA_WINDOW_MS = 24 * 60 * 60_000L
private const val MAX_CREATIONS = 12
private const val MAX_ACTIVE = 3
private const val REUSE_MARGIN_MS = 120_000L

internal class CosmeticEntitlements(
    private val db: Database,
    private val clock: Clock,
    adUnit: String,
    val grantsEnabled: Boolean,
    private val verificationEnabled: Boolean,
    private val keys: SsvKeySource = GoogleSsvKeySource()
) {
    private val unit = adUnit.substringAfterLast('/')
    private val random = SecureRandom()
    private fun path(uid: String) = "${user(uid)}/cosmetics/entitlements"
    // Admin-only sibling, never part of the client-readable entitlement document.
    // The existing recursive account deletion removes it with the user tree.
    private fun budget(uid: String) = "${user(uid)}/cosmetics/rewardBudget"
    private fun response(nonce: String, expires: Long): Fields = mapOf(
        "alreadyUnlocked" to false, "sessionId" to nonce, "adUnit" to unit, "expiresAt" to expires
    )

    fun begin(uid: String, cosmeticId: String): Fields {
        ensure(grantsEnabled, 404, "NOT_FOUND")
        ensure(uid != "guest" && (cosmeticId in skins || cosmeticId in wallpapers), 400, "INVALID_COSMETIC")
        val nonce = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(32).also(random::nextBytes))
        val result = db.atomic { tx ->
            tx.requireOpen(uid)
            val doc = tx.get(path(uid))?.data.orEmpty()
            fun owned(id: String) = id in (doc[if (id in skins) "skins" else "wallpapers"] as? List<*>).orEmpty()
            if (owned(cosmeticId)) {
                return@atomic mapOf("alreadyUnlocked" to true)
            }
            // Every creation for this UID reads and replaces the same document.
            // Firestore retries a competing creation or grant against fresh state.
            val state = tx.get(budget(uid))?.data?.versioned()
            val issued = clock.millis()
            val history = (state?.getValue("issued") as List<*>?).orEmpty()
                .map { it as Long }.filter { it > issued - QUOTA_WINDOW_MS }
            @Suppress("UNCHECKED_CAST")
            val active = (state?.getValue("active") as List<Fields>?).orEmpty().filter {
                // Consuming a session always grants its item in the same transaction.
                it.number("expires") > issued && !owned(it.text("cosmeticId"))
            }
            val existing = active.firstOrNull { it["cosmeticId"] == cosmeticId && it["unit"] == unit }
            if (existing != null) {
                val expires = existing.number("expires")
                // Android requires >=60s remaining. Never extend the earning window.
                ensure(expires - issued >= REUSE_MARGIN_MS, 429, "SESSION_EXPIRING")
                return@atomic response(existing.text("nonce"), expires)
            }
            ensure(active.size < MAX_ACTIVE, 429, "ACTIVE_SESSION_LIMIT")
            ensure(history.size < MAX_CREATIONS, 429, "DAILY_SESSION_LIMIT")
            val slot = mapOf("cosmeticId" to cosmeticId, "unit" to unit,
                "nonce" to nonce, "expires" to issued + SESSION_MS)
            tx.set(budget(uid), record("issued" to history + issued, "active" to active + slot))
            tx.create("$SESSIONS/${tokenDigest(nonce)}", record(
                "uid" to uid, "cosmeticId" to cosmeticId, "unit" to unit,
                "issued" to issued, "expires" to issued + SESSION_MS
            ))
            response(nonce, issued + SESSION_MS)
        }
        if (result["sessionId"] == nonce) cleanIfDue()
        return result
    }

    // Traffic-driven housekeeping only. No timers, TTL billing or scans on retries.
    // A cold start may trigger one extra bounded query; quotas never depend on this.
    private var nextCleanup = 0L
    private var creations = 0

    private fun cleanIfDue() {
        val now = clock.millis()
        synchronized(this) {
            if (++creations < 32 && now < nextCleanup) return
            creations = 0
            nextCleanup = now + 15 * 60_000L
        }
        try {
            // Strict cutoff: even a reward earned at the last millisecond is deliverable.
            val expired = db.expiredCosmeticSessions(now - DELIVERY_MS, 40)
            if (expired.isNotEmpty()) {
                db.atomic { tx -> expired.forEach { tx.delete("$SESSIONS/$it") } }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (e: Exception) {
            // Never fail an already committed creation because best-effort cleanup failed.
            log("cleanup_failed", "cosmetic_sessions", e.javaClass.simpleName)
        }
    }

    fun verifySsv(rawQuery: String) {
        val reward = when (val callback = verifyAdMob(rawQuery, unit, keys)) {
            VerifiedSsv.Probe -> {
                ensure(verificationEnabled, 404, "NOT_FOUND")
                return // No Firestore access, even when grants are enabled.
            }
            is VerifiedSsv.Reward -> callback
        }
        ensure(grantsEnabled, 404, "NOT_FOUND")
        val sessionId = tokenDigest(reward.nonce)
        val sessionPath = "$SESSIONS/$sessionId"
        val receiptPath = "$RECEIPTS/${tokenDigest(reward.transaction)}"
        db.atomic { tx ->
            val docs = tx.read(listOf(sessionPath, receiptPath))
            val receipt = docs[receiptPath]?.data
            if (receipt != null) {
                ensure(receipt["session"] == sessionId, 409, "REPLAY")
                return@atomic // A lost HTTP acknowledgement must not grant twice.
            }
            val session = docs[sessionPath]?.data ?: throw Rejected(404, "UNKNOWN_SESSION")
            val uid = session.text("uid")
            val id = session.text("cosmeticId")
            ensure(session["unit"] == unit && (id in skins || id in wallpapers), 400, "INVALID_SESSION")
            // Validate the signed time of earning, not the Render delivery time.
            val now = clock.millis()
            ensure(reward.time in (session.number("issued") - 30_000)..session.number("expires") &&
                now - reward.time in -60_000L..DELIVERY_MS, 410, "REWARD_EXPIRED")
            tx.requireOpen(uid)
            val current = tx.get(path(uid))?.data.orEmpty()
            fun merged(field: String, add: Boolean): List<String> {
                val ids = (current[field] as? List<*>).orEmpty().filterIsInstance<String>().toMutableSet()
                if (add) ids.add(id)
                return ids.sorted()
            }
            tx.set(path(uid), mapOf(
                "schemaVersion" to 1L, "updatedAt" to FieldValue.serverTimestamp(),
                "skins" to merged("skins", id in skins), "wallpapers" to merged("wallpapers", id in wallpapers)
            ))
            tx.create(receiptPath, record("uid" to uid, "session" to sessionId))
            tx.delete(sessionPath)
        }
    }

    companion object {
        // Called after the deletion fence commits, even if rewards were subsequently disabled.
        // The existing recursive users/{uid} deletion covers the entitlement document.
        fun clear(db: Database, uid: String) {
            for (collection in listOf(SESSIONS, RECEIPTS)) {
                while (true) {
                    val ids = db.matching(collection, "uid", uid).take(100)
                    if (ids.isEmpty()) break
                    db.atomic { tx -> ids.forEach { tx.delete("$collection/$it") } }
                }
            }
        }
    }
}
