package paper.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.time.Instant

class ChallengeVaultTest {
    private val clock = TestClock(Instant.parse("2026-12-20T00:00:00Z"))

    @Test
    fun verifiedPurchaseCreatesPermanentEntitlementAndIsIdempotent() {
        val db = ContractStore()
        val calls = mutableListOf<Pair<String, String>>()
        val verifier = PlayVerifier { product, token, account ->
            calls += product to account
            assertEquals("receipt-token", token)
        }
        val vault = ChallengeVault(db, clock, verifier)

        val first = vault.redeem("alice", "receipt-token")
        val second = vault.redeem("alice", "receipt-token")

        assertEquals("UNLOCKED", first["outcome"])
        assertEquals("ALREADY_UNLOCKED", second["outcome"])
        assertEquals(2, calls.size)
        assertEquals(true, db.docs["challengeVaultEntitlements/alice"]?.data?.get("uid") == "alice")
        assertEquals(2, db.docs.size)
    }

    @Test
    fun missingVerifierFailsClosedWithoutWritingEntitlement() {
        val db = ContractStore()
        val vault = ChallengeVault(db, clock, null)

        val error = assertThrows(Rejected::class.java) {
            vault.redeem("alice", "receipt-token")
        }

        assertEquals("VERIFICATION_NOT_CONFIGURED", error.code)
        assertEquals(0, db.docs.size)
    }

    @Test
    fun sameTokenCannotBeBoundToAnotherAccount() {
        val db = ContractStore()
        val vault = ChallengeVault(db, clock, PlayVerifier { _, _, _ -> })
        vault.redeem("alice", "receipt-token")

        assertThrows(Rejected::class.java) {
            vault.redeem("bob", "receipt-token")
        }
        assertEquals(1, db.docs.count { it.key.startsWith("challengeVaultEntitlements/") })
    }
}
