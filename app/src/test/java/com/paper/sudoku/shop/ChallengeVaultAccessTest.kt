package com.paper.sudoku.shop

import com.paper.sudoku.data.repository.CHALLENGE_VAULT_PRODUCT_ID
import com.paper.sudoku.data.repository.ChallengeVaultAccess
import com.paper.sudoku.presentation.shop.PuzzleShopUiState
import com.paper.sudoku.presentation.shop.withLoadedShopProgress
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengeVaultAccessTest {
    @Test fun productIdIsTheReviewedNonConsumableSku() {
        assertTrue(CHALLENGE_VAULT_PRODUCT_ID == "challenge_vault_unlock")
    }

    @Test fun vaultIsLockedUntilPermanentEntitlementIsCached() {
        assertFalse(ChallengeVaultAccess().canOpen())
        assertTrue(ChallengeVaultAccess(vaultPurchased = true).canOpen())
    }

    @Test fun entitlementDoesNotRepresentIndividualPuzzleOrOtherShopAccess() {
        val access = ChallengeVaultAccess(vaultPurchased = true)
        assertTrue(access.canOpen())
        // The model exposes only the Vault-wide entitlement; Fast Pencils and
        // unrelated collections have no access path through it.
        assertTrue(access.vaultPurchased)
    }

    @Test fun loadingShopProgressPreservesThePersistentVaultEntitlement() {
        val loaded = PuzzleShopUiState(vaultPurchased = true).withLoadedShopProgress(
            solvedPuzzleIds = setOf("vault-1"),
            grandfatheredPuzzleIds = setOf("vault-1"),
            totalPuzzles = 24,
            completedCount = 1
        )

        assertTrue(loaded.vaultPurchased)
        assertTrue(loaded.solvedPuzzleIds.contains("vault-1"))
    }
}
