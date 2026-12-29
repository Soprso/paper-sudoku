package com.paper.sudoku.presentation.home

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.media.SoundPool
import android.os.Looper
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.paper.sudoku.data.repository.*
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.FeedbackController
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h1000dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RewardSheetTest {
    private fun nodes(n: SemanticsNode): List<SemanticsNode> = listOf(n) + n.children.flatMap(::nodes)

    @Test fun frameClockAndSoundPreferences() {
        val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = host.get()
        val fx = FeedbackController(activity, activity.window.decorView)
        val pool = shadowOf(ReflectionHelpers.getField<SoundPool>(fx, "soundPool"))
        val samples = listOf(R.raw.gift_shake, R.raw.gift_open, R.raw.gift_reveal, R.raw.gift_collect,
            R.raw.gift_tick, R.raw.gift_streak, R.raw.gift_gold)
        try {
            fx.prepareGifts()
            samples.forEach { pool.notifyResourceLoaded(it, true) }
            for ((rate, day, sound) in listOf(Triple(60, 1, true), Triple(120, 7, true), Triple(90, 7, false))) {
                val receipt = LoginReceipt("test", day, day, day/7, day,
                    List(7) { if (it == 6) LoginGift(3,2) else LoginGift(1,0) }, 0, 0, true, (1 shl day) - 1)
                var frames = 0L
                val clock = object : MonotonicFrameClock {
                    override suspend fun <R> withFrameNanos(onFrame: (Long) -> R) =
                        onFrame(frames++ * 1_000_000_000L / rate)
                }
                val motion = Animatable(0f)
                val before = samples.map { pool.getResourcePlaybacks(it).size }
                runBlocking(clock) {
                    motion.openGift(receipt, fx) { AppSettings(soundEnabled = sound, hapticsEnabled = false) }
                }
                assertEquals(1f, motion.value, 0f)
                assertTrue(frames in (rate * 2L)..(rate * 3L))
                val played = samples.mapIndexed { i, sample -> pool.getResourcePlaybacks(sample).size - before[i] }
                assertEquals(when {
                    !sound -> List(7) { 0 }
                    day == 7 -> listOf(1, 1, 0, 2, 3, 1, 1)
                    else -> listOf(1, 1, 1, 1, 1, 0, 0)
                }, played)
                fx.stopGifts()
            }
        } finally {
            fx.release()
            host.pause().stop().destroy()
        }
    }

    @Test fun calendarConfirmationAndPendingStates() {
        val gifts = listOf(LoginGift(1,0), LoginGift(0,1), LoginGift(1,1), LoginGift(2,0),
            LoginGift(0,2), LoginGift(2,1), LoginGift(3,2))
        for (day in listOf(0, 1, 2, 3, 7)) {
            val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            // Drive these sampled frames independently of the window's choreographer:
            // a draw alone can refresh Canvas layers without recomposing the counters.
            val clock = BroadcastFrameClock()
            val scope = CoroutineScope(Dispatchers.Unconfined + clock)
            val recomposer = Recomposer(scope.coroutineContext)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            var time = 0L
            fun advanceFrames() {
                repeat(24) {
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    time += 16_666_667L
                    clock.sendFrame(time)
                }
            }
            try {
                val view = ComposeView(host.get())
                view.setParentCompositionContext(recomposer)
                host.get().setContentView(view)
                val receipt = if (day == 0) null else LoginReceipt("alice", day, 8, 1, 20, gifts,
                    1893456000000L, SystemClock.elapsedRealtime() + 1000000L, day == 7,
                    if (day == 2) 0 else (1 shl day) - 1)
                var tapped = 0
                val status = if (receipt == null) LoginStatus.RETRY else LoginStatus.CONFIRMED
                val motion = mutableFloatStateOf(if (day == 7) 0f else 1f)
                var visible = false
                view.setContent {
                    CompositionLocalProvider(LocalDensity provides if (day == 0) Density(822f / 320, 1.5f) else Density(2f)) {
                        PaperSudokuTheme(if (day == 7 || day == 1) ThemeMode.DARK else ThemeMode.LIGHT) {
                            Surface(color = LocalSudokuColors.current.paperElevated, contentColor = LocalSudokuColors.current.ink) {
                                RewardSheet(LoginState("alice", status, receipt), "Waiting for confirmation",
                                    ConsumableBalances(13, 8), Modifier, { motion.floatValue }, {}, {}, {}, { visible = it },
                                    ConsumableBalances(10,6)) { tapped++ }
                            }
                        }
                    }
                }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
                advanceFrames()
                assertTrue("Chest is in view", visible)
                if (day == 7) for (frame in listOf(.12f, .39f, .59f, .81f, 1f)) {
                    motion.floatValue = frame
                    advanceFrames()
                    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
                    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    view.draw(Canvas(bitmap))
                    val file = File("build/reports/login/golden-$frame.png")
                    file.parentFile?.mkdirs()
                    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                }
                val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner.unmergedRootSemanticsNode
                val texts = nodes(root).flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
                assertTrue("Inventory did not settle: $texts", texts.containsAll(listOf("×13", "×8")))
                assertTrue(texts.contains("Day 7 · Golden chest"))
                assertEquals(if (day == 2) 0 else day, texts.count { it.startsWith("Claimed") })
                assertEquals(0, tapped)
                assertEquals(day == 2, texts.contains("Collect Reward"))
                if (day == 2) {
                    assertTrue(texts.containsAll(listOf("Available", "Expired")))
                    val button = nodes((view.getChildAt(0) as ViewRootForTest).semanticsOwner.rootSemanticsNode)
                        .single { node -> node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == "Collect Reward" } == true }
                    button.config[SemanticsActions.OnClick].action!!.invoke()
                    assertEquals(1, tapped)
                }
                assertFalse(texts.contains("Available ✓"))
                assertEquals(7 - day, texts.count { it == "Upcoming" })
                assertEquals(day == 0, texts.contains("Retry"))
                assertEquals(day == 7, texts.contains("Golden chest claimed!"))
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                val file = File("build/reports/login/day-$day.png")
                file.parentFile?.mkdirs()
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally {
                recomposer.cancel()
                scope.cancel()
                host.pause().stop().destroy()
            }
        }
    }
}
