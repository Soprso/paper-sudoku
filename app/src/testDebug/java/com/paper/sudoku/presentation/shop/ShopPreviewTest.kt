package com.paper.sudoku.presentation.shop

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import com.paper.sudoku.R
import com.paper.sudoku.data.repository.PencilPack
import com.paper.sudoku.data.repository.ConsumableBalances
import com.paper.sudoku.data.repository.LoginGift
import com.paper.sudoku.data.repository.LoginReceipt
import com.paper.sudoku.data.repository.LoginState
import com.paper.sudoku.data.repository.LoginStatus
import com.paper.sudoku.presentation.home.RewardCard
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.theme.PaperSudokuTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration
import kotlinx.coroutines.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h830dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShopPreviewTest {
    private fun nodes(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::nodes)

    @Test fun navigationAndAvailability() {
        check(PencilPack.entries.map { it.count } == listOf(5, 10, 20))
        for ((theme, width, scale) in listOf(Triple(ThemeMode.LIGHT, 411, 1f), Triple(ThemeMode.DARK, 411, 1f),
            Triple(ThemeMode.LIGHT, 360, 1f), Triple(ThemeMode.DARK, 320, 1.6f))) {
            val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
            val view = ComposeView(controller.get())
            val clock = BroadcastFrameClock()
            val scope = CoroutineScope(Dispatchers.Unconfined + clock)
            val recomposer = Recomposer(scope.coroutineContext)
            scope.launch { recomposer.runRecomposeAndApplyChanges() }
            view.setParentCompositionContext(recomposer)
            var frame = 0L
            controller.get().setContentView(view)
            var opens = 0
            var rewards = 0
            var stock by mutableStateOf(ConsumableBalances(5L, 3))
            var state by mutableStateOf(PuzzleShopUiState(isLoading = false))
            var notice by mutableStateOf<String?>(null)
            view.setContent {
                CompositionLocalProvider(LocalDensity provides Density(822f / width, scale)) {
                    PaperSudokuTheme(theme) {
                        Box(Modifier.fillMaxSize()) {
                            Image(painterResource(if (theme == ThemeMode.LIGHT) R.drawable.matte_ivory else R.drawable.matte_midnight),
                                null, Modifier.matchParentSize(), contentScale = ContentScale.FillBounds)
                            PuzzleShopScreen(settings = AppSettings(soundEnabled = false, hapticsEnabled = false), state = state,
                                inventory = {
                                    InventoryShelf(stock, true, AppSettings(soundEnabled = false, hapticsEnabled = false), {}, {}) {
                                        val offer = LoginReceipt("test", 1, 8, 1, 20, List(7) { LoginGift(1,0) },
                                            1893456000000L, 10000, false, 0)
                                        RewardCard(LoginState("test", LoginStatus.CONFIRMED, offer),
                                            "Day 1 · Reward available", false) { rewards++ }
                                    }
                                },
                                items = { PencilShelf(null, true, false, emptyMap(), null, notice, true, {}, {}, {}) {
                                    error("Unavailable product")
                                } }, onOpenCollection = { opens++ }, onBuyVault = { error("No purchase expected") })
                        }
                    }
                }
            }
            fun settle() {
                repeat(36) {
                    androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                    clock.sendFrame(++frame * 16_666_667L)
                }
                shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(550))
            }
            fun capture(page: String) {
                val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(bitmap))
                val file = File("build/reports/shop/$theme-$width-$page.png")
                file.parentFile?.mkdirs()
                file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bitmap.recycle()
            }
            settle()
            val root = (view.getChildAt(0) as ViewRootForTest).semanticsOwner
            fun named(name: String) = nodes(root.rootSemanticsNode).first { node ->
                node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
            }
            fun click(name: String) {
                val action = nodes(root.rootSemanticsNode).first { node ->
                    SemanticsActions.OnClick in node.config &&
                        node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == name } == true
                }
                check(action.config[SemanticsActions.OnClick].action?.invoke() == true)
                settle()
            }
            capture("Items")
            if (width == 411) {
                for (pack in PencilPack.entries) named("${pack.count} Fast Pencils")
                check(nodes(root.rootSemanticsNode).count { SemanticsProperties.Disabled in it.config } == 3)
                notice = "Payment pending. Pencils arrive after verification."
                settle()
                named(checkNotNull(notice))
            }
            if (width == 411) {
                named("Locked · One-time purchase")
                state = state.copy(vaultPurchased = true)
                settle()
                click("Open collection")
                check(opens == 1)
            }
            click("Inventory")
            capture("Inventory")
            named("Fast Pencil")
            named("Future Sight")
            named("5")
            click("Daily Rewards")
            check(rewards == 1)
            stock = ConsumableBalances(6L, 2)
            settle()
            named("6")
            named("2")
            click("Shop")
            named("Fast Pencil")
            recomposer.cancel()
            scope.cancel()
            controller.pause().stop().destroy()
        }
    }
}
