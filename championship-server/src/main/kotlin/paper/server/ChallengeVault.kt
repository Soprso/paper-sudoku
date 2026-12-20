package paper.server

import java.security.MessageDigest
import java.time.Clock

private const val VAULT_PRODUCT = "challenge_vault_unlock"

private fun tokenDigest(value: String) = MessageDigest.getInstance("SHA-256")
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
    private val play: PlayVerifier?
) {
    fun redeem(uid: String, token: String): Fields {
        ensure(token.isNotBlank() && token.length <= 3072, 400, "INVALID_PURCHASE")
        val owner = tokenDigest("paper-sudoku:$uid")
        val receiptPath = "challengeVaultReceipts/${tokenDigest(token)}"
        // Re-verify even when the receipt is already recorded. This keeps a
        // successful online restoration check capable of rejecting a revoked
        // or refunded Play purchase; the local offline cache remains usable
        // until an online reconciliation is possible.
        (play ?: throw Rejected(503, "VERIFICATION_NOT_CONFIGURED"))
            .verify(VAULT_PRODUCT, token, owner)

        return db.atomic { tx ->
            val receipt = tx.get(receiptPath)?.data?.versioned()
            val entitlementPath = "challengeVaultEntitlements/$uid"
            val entitlement = tx.get(entitlementPath)?.data?.versioned()
            if (receipt != null) {
                ensure(
                    receipt["uid"] == uid &&
                        receipt["owner"] == owner &&
                        receipt["product"] == VAULT_PRODUCT,
                    409,
                    "INVALID_PURCHASE"
                )
                ensure(entitlement?.get("uid") == uid, 409, "INVALID_ENTITLEMENT")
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
                )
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
