package com.paper.sudoku.util

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import com.paper.sudoku.R

/**
 * Application UI interactions are silent; optional haptics remain. The main
 * recurring application sound is [correctEntry], for an accepted correct manual
 * value. [reveal] accompanies the one-time ink reveal on gameplay entry.
 */
class FeedbackController(
    private val context: Context,
    private val view: View
) {
    private val soundPool = SoundPool.Builder()
        // Permit quick consecutive correct entries to overlap instead of
        // stopping the preceding pop.
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        .build()

    private val sampleId: Int
    private val revealSampleId: Int
    @Volatile private var ready = false
    @Volatile private var revealReady = false
    private var revealStream = 0
    private val accents = mutableMapOf<Int, Int>()
    private var accentStream = 0

    fun prepareAccents() {
        if (released || accents.isNotEmpty()) return
        for (sample in listOf(R.raw.paper_pair, R.raw.paper_trio, R.raw.paper_glint)) {
            accents[sample] = soundPool.load(context, sample, 1)
        }
    }

    fun silenceAccent() {
        if (!released && accentStream != 0) soundPool.stop(accentStream)
        accentStream = 0
    }

    fun accent(sample: Int, sound: Boolean) {
        if (!sound || released) return
        val id = accents[sample] ?: return
        silenceAccent()
        accentStream = soundPool.play(id, .19f, .19f, 0, 0, 1f)
    }

    init {
        // Install the listener before asking SoundPool to decode cached samples.
        soundPool.setOnLoadCompleteListener { _, loadedId, status -> sampleLoaded(loadedId, status) }
        sampleId = soundPool.load(context, R.raw.correct_number_pop, 1)
        revealSampleId = soundPool.load(context, R.raw.paper_loading, 1)
    }

    private fun sampleLoaded(loadedId: Int, status: Int) {
        if (status != 0) return
        if (loadedId == sampleId) ready = true
        if (loadedId == revealSampleId) revealReady = true
    }

    /** A tactile click for primary interactions (navigation, cards, buttons). */
    fun tap(sound: Boolean, haptics: Boolean) {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** A gentler tap for secondary or quieter actions. */
    fun soft(sound: Boolean, haptics: Boolean) {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** A soft two-note chime for finishing a page. */
    fun success(sound: Boolean, haptics: Boolean) {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
    }

    /** Two quiet low thuds for a mistake. */
    fun error(sound: Boolean, haptics: Boolean) {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /**
     * The only recurring audible feedback: a tactile input tap for an accepted
     * correct manual entry. The [R.raw.correct_number_pop] asset is played
     * through the preloaded SoundPool at 0.40, so consecutive entries remain
     * responsive without changing the user's sound preference or volume
     * behavior.
     */
    fun correctEntry(sound: Boolean) {
        if (!sound || released || !ready) return
        runCatching {
            soundPool.play(sampleId, 0.40f, 0.40f, 1, 0, 1f)
        }
    }

    /**
     * Stop only the previous opening stream, leaving entry and wave pops intact.
     *
     * The [R.raw.paper_loading] asset is a ~1 s MP3 (48 kHz stereo) whose
     * decoded peak overshoots full scale (≈ +3 dBFS, RMS ≈ -11 dBFS). It is
     * therefore played at a reduced 0.30 so the perceived peak lands near
     * -7 dBFS: comfortably audible without clipping or distortion. No
     * pitch/speed/other effects are applied — the original character is kept.
     */
    fun reveal(sound: Boolean) {
        stopReveal()
        if (!sound || released || !revealReady) return
        revealStream = soundPool.play(revealSampleId, 0.30f, 0.30f, 1, 0, 1f)
    }

    fun stopReveal() {
        if (!released && revealStream != 0) soundPool.stop(revealStream)
        revealStream = 0
    }

    /** True once the reveal sample has finished loading into the SoundPool. */
    fun isRevealReady(): Boolean = revealReady

    private var released = false

    /** Releases the [SoundPool] and its audio resources. Idempotent. */
    fun release() {
        if (released) return
        released = true
        runCatching {
            soundPool.release()
        }
    }
}

@Composable
fun rememberFeedbackController(): FeedbackController {
    val context = LocalContext.current
    val view = LocalView.current
    val controller = remember(context, view) { FeedbackController(context, view) }
    DisposableEffect(controller) {
        onDispose { controller.release() }
    }
    return controller
}
