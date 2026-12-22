package paper.server

import com.google.cloud.firestore.FieldValue
import java.security.SecureRandom
import java.time.Clock
import java.util.Base64

private val skins = setOf("sakura_blossom", "royal_amethyst", "cyber_neon")
private val wallpapers = setOf("snowy_aurora", "ivory_marble", "sumi_e_sun", "bamboo_mist",
    "sakura_gate", "violet_nebula", "christmas_glow")
private const val SESSIONS = "cosmeticRewardSessions"
private const val RECEIPTS = "cosmeticRewardTransactions"
private const val SESSION_MS = 15 * 60_000L
private const val DELIVERY_MS = 24 * 60 * 60_000L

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

    fun begin(uid: String, cosmeticId: String): Fields {
        ensure(grantsEnabled, 404, "NOT_FOUND")
        ensure(uid != "guest" && (cosmeticId in skins || cosmeticId in wallpapers), 400, "INVALID_COSMETIC")
        val nonce = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(32).also(random::nextBytes))
        val issued = clock.millis()
        return db.atomic { tx ->
            tx.requireOpen(uid)
            val doc = tx.get(path(uid))?.data.orEmpty()
            val category = if (cosmeticId in skins) "skins" else "wallpapers"
            if (cosmeticId in (doc[category] as? List<*>).orEmpty()) {
                return@atomic mapOf("alreadyUnlocked" to true)
            }
            tx.create("$SESSIONS/${tokenDigest(nonce)}", record(
                "uid" to uid, "cosmeticId" to cosmeticId, "unit" to unit,
                "issued" to issued, "expires" to issued + SESSION_MS
            ))
            mapOf("alreadyUnlocked" to false, "sessionId" to nonce, "adUnit" to unit, "expiresAt" to issued + SESSION_MS)
        }
    }

    fun verifySsv(rawQuery: String) {
        val reward = when (val callback = verifyAdMob(rawQuery, unit, keys)) {
            is VerifiedSsv.Probe -> {
                ensure(verificationEnabled, 404, "NOT_FOUND")
                ensure(clock.millis() - callback.time in -60_000L..300_000L, 410, "PROBE_EXPIRED")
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
