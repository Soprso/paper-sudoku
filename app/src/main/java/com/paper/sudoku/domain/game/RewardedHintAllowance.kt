package com.paper.sudoku.domain.game

/**
 * Immutable snapshot of the hint allowance for presentation.
 *
 * The snapshot is produced only by [RewardedHintAllowance] so the hint area
 * never keeps a second, drifting counter of its own.
 */
data class HintAllowanceUi(
    val freeHintsRemaining: Int,
    val bonusHintsAvailable: Int
) {
    val hasBonusHint: Boolean get() = bonusHintsAvailable > 0
    val freeHintsExhausted: Boolean get() = freeHintsRemaining <= 0

    /** True when the next hint requires a rewarded ad. */
    val requiresReward: Boolean get() = freeHintsExhausted && !hasBonusHint
}

/**
 * The per-attempt hint allowance and the rewarded-ad handshake that unlocks
 * one extra hint request.
 *
 * This type is deliberately free of Android and ad-SDK dependencies so the
 * allowance, cancellation, failure and duplicate-callback rules are unit
 * testable. The UI shows the offer and the real ad; the view model forwards the
 * SDK callbacks here.
 *
 * The free allowance itself is not stored here. The game already persists
 * `hintsUsed` per attempt, so [freeHintsRemaining] simply compares that stored
 * count with the three free hints. A fresh puzzle or confirmed replay resets
 * the persisted count and therefore the free allowance too.
 *
 * A confirmed reward banks exactly one bonus hint. Banked hints are consumed
 * only when the corresponding hint is actually used, so merely opening or
 * stepping through an explanation never changes the allowance. Only one bonus
 * hint is ever banked at a time.
 *
 * Reward rules:
 * - a hint is never granted when the ad is dismissed without a reward;
 * - a hint is never granted when the ad fails to load or display;
 * - exactly one reward callback banks one bonus hint;
 * - later duplicate callbacks are ignored;
 * - a late reward callback after dismissal still banks the bonus hint, because
 *   only the SDK's earned-reward signal can authorise a hint.
 */
class RewardedHintAllowance(
    val freeHintLimit: Int = DEFAULT_FREE_HINTS,
    restoredBonus: Boolean = false
) {

    private enum class AdState {
        IDLE,
        /** The SDK is showing a rewarded ad. */
        SHOWING,
        /** The ad closed without a reward yet; a late callback may still grant. */
        CLOSED_WAITING_FOR_REWARD
    }

    private var adState = AdState.IDLE
    private var rewardGranted = false
    private var bonusHints = if (restoredBonus) 1 else 0

    /** Number of free hints still available for a persisted hint count. */
    fun freeHintsRemaining(hintsUsed: Int): Int =
        (freeHintLimit - hintsUsed).coerceAtLeast(0)

    /** The number of banked rewarded hints (always 0 or 1). */
    fun bonusHintsAvailable(): Int = bonusHints

    /** True when a rewarded ad is needed because nothing is left to spend. */
    fun requiresReward(hintsUsed: Int): Boolean =
        hintsUsed >= freeHintLimit && bonusHints <= 0

    /** The presentation snapshot for the current persisted hint count. */
    fun snapshot(hintsUsed: Int): HintAllowanceUi =
        HintAllowanceUi(
            freeHintsRemaining = freeHintsRemaining(hintsUsed),
            bonusHintsAvailable = bonusHints
        )

    /**
     * Opens a rewarded-ad session after the player explicitly opts in.
     *
     * Returns false when an ad session is already showing. A stale session that
     * was dismissed without a reward is discarded so the player can try again.
     */
    fun beginAd(): Boolean {
        if (adState == AdState.SHOWING) return false
        if (adState == AdState.CLOSED_WAITING_FOR_REWARD) {
            // The previous ad was dismissed before any reward arrived and the
            // player is starting a new offer: forget the stale session.
            resetAdSession()
        }
        adState = AdState.SHOWING
        rewardGranted = false
        return true
    }

    /**
     * Records the SDK's earned-reward callback.
     *
     * Returns true when this is the first valid reward and the ad has already
     * closed, meaning the pending hint can resume immediately. While the ad is
     * still on screen this returns false; [onAdClosed] will then return true.
     */
    fun onRewardEarned(): Boolean {
        if (adState != AdState.SHOWING && adState != AdState.CLOSED_WAITING_FOR_REWARD) {
            return false
        }
        if (rewardGranted) return false
        rewardGranted = true
        // Only one bonus hint is banked at a time; a duplicate callback is
        // already rejected above, so this can never stack.
        bonusHints = 1
        if (adState == AdState.CLOSED_WAITING_FOR_REWARD) {
            resetAdSession()
            return true
        }
        return false
    }

    /**
     * Records the ad closing.
     *
     * Returns true only when a reward was already received during this ad, so
     * the pending hint request may resume. Dismissing without a reward returns
     * false and grants nothing.
     */
    fun onAdClosed(): Boolean {
        if (adState == AdState.SHOWING) {
            if (rewardGranted) {
                resetAdSession()
                return true
            }
            // Keep the session briefly so an SDK callback delivered just after
            // dismissal can still authorise the reward it actually granted.
            adState = AdState.CLOSED_WAITING_FOR_REWARD
            return false
        }
        return false
    }

    /** Records a load/display failure; no hint may be granted. */
    fun onAdFailed() {
        resetAdSession()
    }

    /**
     * Spends one banked bonus hint. Returns true only when a bonus hint was
     * actually consumed, so a free hint never eats a reward that isn't there.
     */
    fun consumeBonusHint(): Boolean {
        if (bonusHints <= 0) return false
        bonusHints--
        return true
    }

    /** Clears any in-flight ad session and banked bonus, e.g. on a fresh attempt. */
    fun reset() {
        resetAdSession()
        bonusHints = 0
    }

    private fun resetAdSession() {
        adState = AdState.IDLE
        rewardGranted = false
    }

    companion object {
        const val DEFAULT_FREE_HINTS = 3
    }
}
