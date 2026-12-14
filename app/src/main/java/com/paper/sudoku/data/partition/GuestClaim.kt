package com.paper.sudoku.data.partition

/** Version of the guest ownership metadata written by this build. */
const val GUEST_CLAIM_VERSION = 1

/**
 * Non-account owner used only when pre-upgrade data proves that the guest
 * partition was already copied into more than one account. There is no single
 * rightful owner in that case, so every account is blocked from importing more
 * guest progress. Existing copies are left untouched.
 */
const val LEGACY_MULTI_CLAIM_OWNER = "legacy-multi-account-claim"

/**
 * Persistent ownership of the single signed-out guest partition.
 *
 * The guest partition is device state, not account state: it can only ever be
 * associated with one Google account. Once an account has imported it, every
 * other account is refused (see [ownerUid]) so the same progress can never be
 * copied into several accounts.
 *
 * [pending] is written before the import starts and [claimedAt] is only written
 * after the Room transaction and the DataStore copy have both completed. A
 * crash in between therefore leaves a resumable reservation, never a false
 * successful claim. The import itself is idempotent: guest rows keep their
 * owner/session uniqueness, so replaying a partially completed import cannot
 * count a record twice.
 *
 * [importedRecordCount] and [lastImportedAt] are the import checkpoint. They
 * are informational; correctness comes from the idempotent copy plus the
 * owner-scoped unique keys in Room.
 */
data class GuestClaim(
    val ownerUid: String,
    val claimedAt: Long? = null,
    val claimVersion: Int = GUEST_CLAIM_VERSION,
    val lastImportedAt: Long? = null,
    val importedRecordCount: Int = 0,
    val pending: Boolean = false
) {
    /** True only after the import committed and the claim was finalized. */
    val isClaimed: Boolean get() = claimedAt != null && !pending
}

/** Outcome of an explicit or automatic guest import attempt. */
enum class GuestImportResult {
    /** At least one guest record or preference was copied into the account. */
    IMPORTED,

    /** The account already had every guest record; the replay was a no-op. */
    NOTHING_NEW,

    /** Another Google account owns the guest partition; nothing was copied. */
    CLAIMED_BY_OTHER
}
