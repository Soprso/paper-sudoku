package com.paper.sudoku.util

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paper.sudoku.R

internal enum class Cue(val sample: Int, val hold: Long) {
    Tap(R.raw.ui_tap, 75), Soft(R.raw.ui_soft, 70), Nav(R.raw.ui_nav, 135), Slide(R.raw.ui_slide, 150),
    Open(R.raw.ui_open, 185), Close(R.raw.ui_close, 165), Notice(R.raw.ui_notice, 340),
    Welcome(R.raw.ui_welcome, 590), Promotion(R.raw.ui_promotion, 850), Milestone(R.raw.ui_milestone, 630)
}

internal val LocalUiAudio = staticCompositionLocalOf<UiAudio?> { null }

/** One voice for the whole navigation host. Coalesce a button and its navigation event. */
internal class UiAudio(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
    private val loaded = mutableSetOf<Int>()
    init { pool.setOnLoadCompleteListener { _, id, status -> if (status == 0) loaded.add(id) } }
    private val ids = Cue.entries.associateWith { pool.load(context, it.sample, 1) }
    private var next = 0L
    private var stream = 0
    var enabled = false
        set(value) {
            if (field && !value) pool.stop(stream)
            field = value
        }
    fun play(cue: Cue) {
        val now = SystemClock.uptimeMillis()
        val id = ids.getValue(cue)
        if (!enabled || now < next || id !in loaded) return
        stream = pool.play(id, .25f, .25f, 1, 0, 1f)
        next = now + cue.hold
    }
    fun release() { enabled = false; pool.release() }
}

@Composable
internal fun rememberUiAudio(sound: Boolean): UiAudio {
    val context = LocalContext.current
    val audio = remember(context) { UiAudio(context) }
    val state by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    SideEffect { audio.enabled = sound && state == Lifecycle.State.RESUMED }
    DisposableEffect(audio) { onDispose { audio.release() } }
    return audio
}

@Composable
internal fun ModalCue(open: Cue = Cue.Open) {
    val audio = LocalUiAudio.current
    DisposableEffect(audio) {
        audio?.play(open)
        onDispose { audio?.play(Cue.Close) }
    }
}
