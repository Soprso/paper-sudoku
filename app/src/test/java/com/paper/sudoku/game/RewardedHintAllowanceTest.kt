package com.paper.sudoku.game

import com.paper.sudoku.domain.game.RewardedHintAllowance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused checks for the hint allowance: three free hints per attempt, a
 * confirmed reward banking exactly one bonus hint, cancellation, failures and
 * duplicate prevention. The UI copy is derived from these snapshots, so these
 * tests also pin the counter behaviour.
 */
class RewardedHintAllowanceTest {

    private val allowance = RewardedHintAllowance()

    @Test
    fun threeFreeHintsAreAvailablePerAttempt() {
        assertFalse(allowance.requiresReward(hintsUsed = 0))
        assertFalse(allowance.requiresReward(hintsUsed = 1))
        assertFalse(allowance.requiresReward(hintsUsed = 2))
        assertTrue(allowance.requiresReward(hintsUsed = 3))
        assertTrue(allowance.requiresReward(hintsUsed = 4))

        assertEquals(3, allowance.freeHintsRemaining(hintsUsed = 0))
        assertEquals(2, allowance.freeHintsRemaining(hintsUsed = 1))
        assertEquals(1, allowance.freeHintsRemaining(hintsUsed = 2))
        assertEquals(0, allowance.freeHintsRemaining(hintsUsed = 3))
        assertEquals(0, allowance.freeHintsRemaining(hintsUsed = 9))
    }

    @Test
    fun snapshotTracksEachConsumedFreeHint() {
        // A fresh attempt starts with three free hints and no bonus.
        allowance.snapshot(hintsUsed = 0).let {
            assertEquals(3, it.freeHintsRemaining)
            assertEquals(0, it.bonusHintsAvailable)
            assertFalse(it.requiresReward)
        }
        // First consumed hint: two remaining.
        allowance.snapshot(hintsUsed = 1).let {
            assertEquals(2, it.freeHintsRemaining)
            assertFalse(it.requiresReward)
        }
        // Second consumed hint: one remaining.
        allowance.snapshot(hintsUsed = 2).let {
            assertEquals(1, it.freeHintsRemaining)
            assertFalse(it.requiresReward)
        }
        // Third consumed hint: the ad unlock state.
        allowance.snapshot(hintsUsed = 3).let {
            assertEquals(0, it.freeHintsRemaining)
            assertTrue(it.requiresReward)
        }
    }

    @Test
    fun freshAttemptRestoresThreeFreeHints() {
        assertTrue(allowance.beginAd())
        assertFalse(allowance.onRewardEarned())
        assertTrue(allowance.onAdClosed())
        assertTrue(allowance.consumeBonusHint())

        allowance.reset()

        allowance.snapshot(hintsUsed = 0).let {
            assertEquals(3, it.freeHintsRemaining)
            assertEquals(0, it.bonusHintsAvailable)
            assertFalse(it.requiresReward)
        }
    }

    @Test
    fun earnedRewardBanksOneBonusHint() {
        assertTrue(allowance.beginAd())

        // The SDK reward callback arrives while the ad is still on screen.
        assertFalse(allowance.onRewardEarned())
        // The pending hint resumes only once the ad has closed.
        assertTrue(allowance.onAdClosed())

        // The reward is now banked and shown as one bonus hint even though the
        // free allowance is spent.
        allowance.snapshot(hintsUsed = 3).let {
            assertEquals(1, it.bonusHintsAvailable)
            assertTrue(it.hasBonusHint)
            assertFalse(it.requiresReward)
        }
        assertFalse(allowance.requiresReward(hintsUsed = 3))

        // Consuming the bonus returns to the ad-unlock state.
        assertTrue(allowance.consumeBonusHint())
        assertTrue(allowance.requiresReward(hintsUsed = 3))
        assertEquals(0, allowance.snapshot(3).bonusHintsAvailable)
    }

    @Test
    fun lateRewardAfterDismissalStillBanksTheBonus() {
        assertTrue(allowance.beginAd())
        // Dismissal is delivered before the reward callback.
        assertFalse(allowance.onAdClosed())
        // The SDK still confirms the reward: this must bank the bonus.
        assertTrue(allowance.onRewardEarned())
        assertEquals(1, allowance.snapshot(3).bonusHintsAvailable)
    }

    @Test
    fun dismissingWithoutRewardGrantsNothing() {
        assertTrue(allowance.beginAd())
        assertFalse(allowance.onAdClosed())

        // A duplicate dismissal must not grant anything either.
        assertFalse(allowance.onAdClosed())
        assertEquals(0, allowance.snapshot(3).bonusHintsAvailable)
        assertTrue(allowance.requiresReward(hintsUsed = 3))
    }

    @Test
    fun failedAdsGrantNothing() {
        assertTrue(allowance.beginAd())
        allowance.onAdFailed()

        assertFalse(allowance.onRewardEarned())
        assertFalse(allowance.onAdClosed())
        assertEquals(0, allowance.snapshot(3).bonusHintsAvailable)
        assertTrue(allowance.requiresReward(hintsUsed = 3))

        // Failure must not wedge the offer: a retry starts a new session.
        assertTrue(allowance.beginAd())
    }

    @Test
    fun duplicateRewardCallbacksNeverBankMoreThanOneBonus() {
        assertTrue(allowance.beginAd())
        assertFalse(allowance.onRewardEarned())
        // Every repeated callback is ignored and never stacks a second bonus.
        assertFalse(allowance.onRewardEarned())
        assertFalse(allowance.onRewardEarned())
        assertEquals(1, allowance.snapshot(3).bonusHintsAvailable)

        assertTrue(allowance.onAdClosed())
        // Callbacks delivered after completion are ignored too.
        assertFalse(allowance.onRewardEarned())
        assertFalse(allowance.onAdClosed())
        assertEquals(1, allowance.snapshot(3).bonusHintsAvailable)
    }

    @Test
    fun consumingTheBonusNeverAffectsTheFreeAllowance() {
        // Even with free hints left, an earned bonus is banked and spent first.
        assertTrue(allowance.beginAd())
        assertFalse(allowance.onRewardEarned())
        assertTrue(allowance.onAdClosed())
        assertEquals(2, allowance.snapshot(hintsUsed = 1).freeHintsRemaining)

        assertTrue(allowance.consumeBonusHint())
        allowance.snapshot(hintsUsed = 1).let {
            assertEquals(2, it.freeHintsRemaining)
            assertEquals(0, it.bonusHintsAvailable)
        }
        // A second consumption has nothing to spend.
        assertFalse(allowance.consumeBonusHint())
    }

    @Test
    fun secondAdCannotStartWhileOneIsActive() {
        assertTrue(allowance.beginAd())
        assertFalse(allowance.beginAd())
    }

    @Test
    fun cancelledOfferDoesNotConsumeAHint() {
        // Declining the offer never calls beginAd(), so the persisted hint
        // count and the allowance are untouched.
        assertTrue(allowance.requiresReward(hintsUsed = 3))
        assertEquals(0, allowance.snapshot(3).freeHintsRemaining)
        assertEquals(0, allowance.snapshot(3).bonusHintsAvailable)
    }
}
