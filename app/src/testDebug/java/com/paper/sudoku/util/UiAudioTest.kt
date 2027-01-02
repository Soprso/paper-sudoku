package com.paper.sudoku.util

import android.app.Application
import android.media.SoundPool
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class UiAudioTest {
    @Test fun coalescesNavigationAndHonorsMuteBetweenInteractions() {
        val audio = UiAudio(ApplicationProvider.getApplicationContext())
        try {
            val pool = shadowOf(ReflectionHelpers.getField<SoundPool>(audio, "pool"))
            Cue.entries.forEach { pool.notifyResourceLoaded(it.sample, true) }
            audio.play(Cue.Tap)
            audio.enabled = true
            audio.play(Cue.Nav)
            audio.play(Cue.Slide)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            audio.play(Cue.Promotion)
            audio.enabled = false
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
            audio.play(Cue.Open)
            Cue.entries.forEach {
                val expected = if (it == Cue.Nav || it == Cue.Promotion) 1 else 0
                assertEquals(it.name, expected, pool.getResourcePlaybacks(it.sample).size)
            }
        } finally {
            audio.release()
        }
    }
}
