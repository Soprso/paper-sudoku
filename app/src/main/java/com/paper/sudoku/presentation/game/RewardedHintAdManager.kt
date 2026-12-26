package com.paper.sudoku.presentation.game

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.SudokuApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.BoardWallpaper

/**
 * Thin wrapper around the Google Mobile Ads rewarded-ad lifecycle.
 *
 * The app initialises Mobile Ads exactly once in [com.paper.sudoku.SudokuApplication].
 * This manager only loads, shows and reloads the rewarded ad. It holds the
 * application context for loading and receives the host [Activity] only when
 * the ad is actually shown.
 *
 * Debug uses Google's sample unit except for opt-in, test-device-only cosmetics.
 */
class RewardedHintAdManager(
    context: Context,
    private val adUnitId: String = BuildConfig.REWARDED_HINT_AD_UNIT_ID
) {

    sealed interface Purpose {
        data object Hint : Purpose
        data class Skin(val id: BoardSkinId) : Purpose
        data class Wallpaper(val id: BoardWallpaper) : Purpose
    }

    interface Callbacks {
        val purpose: Purpose
        /** The ad is now covering the screen; pause the game timer. */
        fun onShown()

        /** The SDK confirmed that the user earned the reward. */
        fun onReward()

        /** The ad closed; this always arrives after [onShown]. */
        fun onDismissed()

        /** The ad could not be loaded or displayed; nothing is granted. */
        fun onFailed()
    }

    private val appContext = context.applicationContext
    private var rewardedAd: RewardedAd? = null
    private var loadedAtMillis = 0L
    private var loading = false
    private var showing = false
    private var released = false

    /** Loads an ad if none is ready, also discarding one that has expired. */
    fun preload() {
        if (adUnitId.isBlank() || released || loading || showing) return
        // A restored game can request an ad before the first Home visit. Only
        // the ad request waits for SDK setup, never the activity or its UI.
        val app = appContext as? SudokuApplication
        if (app != null && !app.adsInitialization.isCompleted) {
            loading = true
            app.applicationScope.launch(Dispatchers.Main) {
                app.adsInitialization.join()
                loading = false
                if (!released) preload()
            }
            return
        }
        val current = rewardedAd
        if (current != null && !isExpired()) return
        if (current != null) {
            rewardedAd = null
            loadedAtMillis = 0L
        }
        val request = AdRequest.Builder().build()
        if (BuildConfig.DEBUG && adUnitId != BuildConfig.REWARDED_HINT_AD_UNIT_ID &&
            (!BuildConfig.COSMETIC_A015_INTEGRATION || adUnitId != BuildConfig.COSMETIC_AD_UNIT_ID ||
                !request.isTestDevice(appContext))) {
            Log.w(TAG, "Blocked dedicated rewarded ad outside SDK test mode")
            return
        }
        loading = true
        RewardedAd.load(
            appContext,
            adUnitId,
            request,
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    loading = false
                    if (released) return
                    rewardedAd = ad
                    loadedAtMillis = SystemClock.elapsedRealtime()
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    loading = false
                    rewardedAd = null
                    loadedAtMillis = 0L
                    Log.w(TAG, "Rewarded ad failed to load: ${error.message}")
                }
            }
        )
    }

    /** Called when the offer becomes visible, so a stale ad is replaced early. */
    fun prepareForOffer() {
        if (rewardedAd != null && isExpired()) {
            rewardedAd = null
            loadedAtMillis = 0L
        }
        preload()
    }

    fun ready() = !released && !showing && rewardedAd != null && !isExpired()

    /**
     * Shows the preloaded ad. If nothing usable is ready, [Callbacks.onFailed]
     * is invoked immediately and a fresh load starts for the next attempt.
     */
    fun show(activity: Activity?, callbacks: Callbacks, customData: String? = null) {
        val ad = rewardedAd
        if (released || showing || activity == null || activity.isFinishing || activity.isDestroyed ||
            ad == null || isExpired()) {
            callbacks.onFailed()
            preload()
            return
        }

        rewardedAd = null
        loadedAtMillis = 0L
        showing = true
        var rewardDelivered = false
        var terminal = false

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                callbacks.onShown()
            }

            override fun onAdDismissedFullScreenContent() {
                if (terminal) return
                terminal = true
                showing = false
                callbacks.onDismissed()
                preload()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                if (terminal) return
                terminal = true
                showing = false
                Log.w(TAG, "Rewarded ad failed to show: ${error.message}")
                callbacks.onFailed()
                preload()
            }
        }
        runCatching {
            if (customData != null) {
                check(callbacks.purpose != Purpose.Hint && adUnitId == BuildConfig.COSMETIC_AD_UNIT_ID)
                ad.setServerSideVerificationOptions(
                    ServerSideVerificationOptions.Builder().setCustomData(customData).build()
                )
            }
            ad.show(activity) {
                // The SDK may call the reward listener exactly once. Keep a
                // local guard as well so a duplicate callback can never grant
                // a second reward.
                if (!rewardDelivered) {
                    rewardDelivered = true
                    callbacks.onReward()
                }
            }
        }.onFailure { error ->
            if (!terminal) {
                terminal = true
                showing = false
                Log.w(TAG, "Rewarded ad could not be shown", error)
                callbacks.onFailed()
                preload()
            }
        }
    }

    /** Drops the cached ad when the gameplay screen leaves the composition. */
    fun release() {
        released = true
        if (!showing) {
            rewardedAd = null
            loadedAtMillis = 0L
        }
    }

    private fun isExpired(): Boolean =
        loadedAtMillis > 0L &&
            SystemClock.elapsedRealtime() - loadedAtMillis > MAX_AD_AGE_MILLIS

    private companion object {
        const val TAG = "RewardedHintAds"

        /**
         * Google serves ad content for a limited time. Reloading before the
         * documented one-hour window avoids showing an expired creative.
         */
        const val MAX_AD_AGE_MILLIS = 55 * 60 * 1000L
    }
}
