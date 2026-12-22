package com.paper.sudoku.data.repository

/**
 * Account-partitioned access to the curated Challenge Vault.
 *
 * Ad unlocks are deliberately local entitlements. A reinstall cannot restore
 * them unless the app already has another supported local migration path.
 * Google Play ownership is the source of truth for the permanent entitlement;
 * the local flag is only the verified offline cache.
 */
data class ChallengeVaultAccess(
    val vaultPurchased: Boolean = false
) {
    fun canOpen(): Boolean = vaultPurchased
}

const val CHALLENGE_VAULT_PRODUCT_ID = "challenge_vault_unlock"
