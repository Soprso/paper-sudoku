package paper.server

import java.security.MessageDigest
import java.time.Clock

private const val VAULT_PRODUCT = "challenge_vault_unlock"

internal fun tokenDigest(value: String) = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

/**
 * Permanent, account-scoped entitlement for the non-consumable Vault product.
 *
 * Verification happens before the Firestore transaction, exactly like the
 * existing Pencil receipt flow. The transaction then atomically records the
 * token digest and entitlement, making repeated callbacks idempotent without
 * storing the opaque Play token.
 */
internal class ChallengeVault(
    private val db: Database,
    private val clock: Clock,
    private val play: PlayVerifier?,
    private val identities: PurchaseIdentity? = null,
    private val authClock: Clock = clock
) {
    fun redeem(uid: String, token: String, actor: Principal? = null, recover: Boolean = false): Fields {
        ensure(token.isNotBlank() && token.length <= 3072, 400, "INVALID_PURCHASE")
        ensure(actor == null || actor.uid == uid, 403, "IDENTITY_MISMATCH")
        val fingerprint = actor?.googleSubject?.let { identities?.fingerprint(it) }
        val receiptPath = "challengeVaultReceipts/${tokenDigest(token)}"
        val before = db.read(receiptPath)
        val prior = before?.data
        val recovering = prior?.get("deleted") == true
        if (recovering) {
            ensure(recover && fingerprint != null && fingerprint == prior?.get("purchaser"),
                409, "REVIEW_REQUIRED")
            checkNotNull(actor).recent(authClock)
        } else if (prior != null) {
            ensure(prior["uid"] == uid, 409, "INVALID_PURCHASE")
        } else {
            ensure(!recover, 409, "REVIEW_REQUIRED")
        }
        val owner = prior?.text("owner") ?: playOwner(uid)
        // Re-verify even when the receipt is already recorded. This keeps a
        // successful online restoration check capable of rejecting a revoked
        // or refunded Play purchase; the local offline cache remains usable
        // until an online reconciliation is possible.
        (play ?: throw Rejected(503, "VERIFICATION_NOT_CONFIGURED"))
            .verify(VAULT_PRODUCT, token, owner)

        return db.atomic { tx ->
            tx.requireOpen(uid)
            val current = tx.get(receiptPath)
            ensure(current == before, 409, "RETRY_RECEIPT")
            val receipt = current?.data?.versioned()
            val entitlementPath = "challengeVaultEntitlements/$uid"
            val entitlement = tx.get(entitlementPath)?.data?.versioned()
            if (recovering) {
                ensure(entitlement == null && receipt?.get("product") == VAULT_PRODUCT &&
                    "uid" !in checkNotNull(receipt), 409, "INVALID_ENTITLEMENT")
                tx.set(receiptPath, checkNotNull(receipt).minus("deleted") + ("uid" to uid))
                tx.create(entitlementPath, record("uid" to uid, "product" to VAULT_PRODUCT,
                    "unlockedAt" to clock.millis()))
                return@atomic mapOf("uid" to uid, "product" to VAULT_PRODUCT,
                    "unlocked" to true, "outcome" to "RECOVERED")
            }
            if (receipt != null) {
                ensure(
                    receipt["uid"] == uid &&
                        receipt["owner"] == owner &&
                        receipt["product"] == VAULT_PRODUCT,
                    409,
                    "INVALID_PURCHASE"
                )
                ensure(entitlement?.get("uid") == uid, 409, "INVALID_ENTITLEMENT")
                // Explicit proof while the original account still exists, never
                // ordinary purchase polling or an attempt from a replacement UID.
                if (recover && receipt["purchaser"] == null) {
                    ensure(fingerprint != null && owner == playOwner(uid) &&
                        receipt["createdAt"] is Long && entitlement?.get("product") == VAULT_PRODUCT,
                        409, "REVIEW_REQUIRED")
                    checkNotNull(actor).recent(authClock)
                    tx.update(receiptPath, mapOf("purchaser" to checkNotNull(fingerprint)))
                }
                return@atomic mapOf(
                    "uid" to uid,
                    "product" to VAULT_PRODUCT,
                    "unlocked" to true,
                    "outcome" to "ALREADY_UNLOCKED"
                )
            }

            tx.create(
                receiptPath,
                record(
                    "uid" to uid,
                    "owner" to owner,
                    "product" to VAULT_PRODUCT,
                    "createdAt" to clock.millis()
                ) + (fingerprint?.let { mapOf("purchaser" to it) } ?: emptyMap())
            )
            if (entitlement == null) {
                tx.create(
                    entitlementPath,
                    record(
                        "uid" to uid,
                        "product" to VAULT_PRODUCT,
                        "unlockedAt" to clock.millis()
                    )
                )
            } else {
                ensure(entitlement["uid"] == uid, 409, "INVALID_ENTITLEMENT")
            }
            mapOf(
                "uid" to uid,
                "product" to VAULT_PRODUCT,
                "unlocked" to true,
                "outcome" to "UNLOCKED"
            )
        }
    }
}
