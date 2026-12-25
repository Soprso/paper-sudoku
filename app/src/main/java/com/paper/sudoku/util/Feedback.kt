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
 * Application UI interactions are silent; optional haptics remain. The sole
 * recurring application sound is [correctEntry], for an accepted correct manual
 * value. [reveal] accompanies the one-time original-clue number reveal on a
 * brand-new board.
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

    init {
        sampleId = soundPool.load(context, R.raw.correct_number_pop, 1)
        revealSampleId = soundPool.load(context, R.raw.paper_loading, 1)
        soundPool.setOnLoadCompleteListener { _, loadedId, status ->
            if (status != 0) return@setOnLoadCompleteListener
            if (loadedId == sampleId) ready = true
            if (loadedId == revealSampleId) revealReady = true
        }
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
     * A gentle clue-reveal flourish played once as the new-board clue reveal
     * begins. It complements the centre-outward animation and rings out over
     * the whole sequence. Respects the existing sound preference; never
     * overlaps because the SoundPool allows only one stream and it is not
     * looped.
     *
     * The [R.raw.paper_loading] asset is a ~1 s MP3 (48 kHz stereo) whose
     * decoded peak overshoots full scale (≈ +3 dBFS, RMS ≈ -11 dBFS). It is
     * therefore played at a reduced 0.30 so the perceived peak lands near
     * -7 dBFS: comfortably audible without clipping or distortion. No
     * pitch/speed/other effects are applied — the original character is kept.
     */
    fun reveal(sound: Boolean) {
        if (!sound || released || !revealReady) return
        runCatching {
            soundPool.play(revealSampleId, 0.30f, 0.30f, 1, 0, 1f)
        }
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
