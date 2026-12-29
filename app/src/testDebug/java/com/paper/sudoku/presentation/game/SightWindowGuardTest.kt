package com.paper.sudoku.presentation.game

import android.app.Application
import android.app.Dialog
import android.os.Looper
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.*
import androidx.compose.ui.platform.ComposeView
import com.paper.sudoku.data.repository.SightReveal
import com.paper.sudoku.domain.model.BoardGeometry
import com.paper.sudoku.domain.model.SudokuCell
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SightWindowGuardTest {
    private val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    private val activity = controller.get()
    private val host = activity.window
    private fun Window.secure() = attributes.flags and FLAG_SECURE != 0
    private fun frame() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100))

    @After fun tearDown() { controller.pause().stop().destroy() }

    @Test fun neverClearsPreexistingProtection() {
        host.addFlags(FLAG_SECURE)
        val guard = SightWindowGuard(host)
        guard.close()
        guard.close()
        assertTrue(host.secure())
    }

    @Test fun oldDismissalCannotUnlockANewActivation() {
        val first = SightWindowGuard(host)
        val second = SightWindowGuard(host)
        first.close()
        first.close()
        assertTrue(host.secure())
        second.close()
        assertFalse(host.secure())
    }

    @Test fun bothWindowsMustBeSecureAndHostRemainsSecureUntilDetach() {
        val modal = Dialog(activity)
        val window = requireNotNull(modal.window)
        modal.show()
        frame()
        assertTrue(window.decorView.isAttachedToWindow)
        val guard = SightWindowGuard(host)
        assertFalse(guard.bind(window))
        window.addFlags(FLAG_SECURE)
        assertTrue(guard.bind(window))
        guard.close()
        assertFalse(guard.isProtected())
        assertTrue(host.secure())
        modal.dismiss()
        frame()
        assertTrue(window.secure())
        assertFalse(host.secure())
    }

    @Test fun composeDisposalDuringScanCancelsWithoutCharging() {
        var charges = 0
        val g = BoardGeometry.MINI
        val active = SightReveal(g, g.indices.map { it % g.size + 1 }) { charges++; true }
        val state = GameUiState(geometry = g, cells = g.indices.map { SudokuCell(g.row(it), g.col(it)) })
        val visible = mutableStateOf(true)
        val view = ComposeView(activity)
        // Drive the guard's second composition and disposal explicitly, keeping
        // the scan below its authorization frame even on a busy test runner.
        val clock = BroadcastFrameClock()
        val scope = CoroutineScope(Dispatchers.Unconfined + clock)
        val recomposer = Recomposer(scope.coroutineContext)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        view.setParentCompositionContext(recomposer)
        var time = 0L
        fun advance() {
            repeat(4) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                clock.sendFrame(++time * 16_666_667L)
            }
            frame()
        }
        activity.setContentView(view)
        assertFalse(host.secure())
        view.setContent {
            if (visible.value) SightDialog(host, active, state, activity.lifecycle, {}) {
                assertFalse("Secure dialog was rejected", it)
                visible.value = false
            }
        }
        advance()
        assertTrue(host.secure())
        val modal = requireNotNull(ShadowDialog.getLatestDialog())
        assertTrue(requireNotNull(modal.window).secure())
        visible.value = false
        advance()
        recomposer.cancel()
        scope.cancel()
        assertFalse(modal.isShowing)
        assertFalse(host.secure())
        assertEquals(0L, active.remaining { 0L })
        assertEquals(0, charges)
    }
}
