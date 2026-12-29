package com.paper.sudoku.presentation.shop

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.repository.ConsumableBalances
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.game.sightEye
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.home.DailyRewardsCard
import com.paper.sudoku.presentation.home.homeLight
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.rememberFeedbackController
import java.text.NumberFormat

private enum class Item(
    val title: String, val art: ImageVector, val description: String, val usage: String,
    val quantity: (ConsumableBalances) -> Long?, val color: (Boolean) -> Color
) {
    Pencil("Fast Pencil", Icons.Outlined.AutoFixHigh,
        "Fill missing candidate notes across the board in one tap.",
        "Choose Fast Pencil on the puzzle toolbar. One use adds candidates, keeping your existing notes. You still solve each cell.",
        { it.pencils }, { dark -> if (dark) Color(0xFF74DBB4) else Color(0xFF146A50) }),
    Sight("Future Sight", sightEye,
        "See the entire solution for three seconds.",
        "Choose Future Sight and confirm Reveal. One use counts as assistance and the timer keeps running.",
        { it.sights?.toLong() }, ::violet)
}

@Composable
private fun balances(app: SudokuApplication, uid: String?): ConsumableBalances? {
    val active by app.partitionState.active.collectAsStateWithLifecycle()
    return app.consumables?.collectAsStateWithLifecycle(null)?.value
        ?.takeIf { it.first == uid && uid == active }?.second
}

@Composable
internal fun InventorySummary(app: SudokuApplication, uid: String?) {
    val stock = balances(app, uid) ?: return
    val c = LocalSudokuColors.current
    Row(Modifier.fillMaxWidth().background(c.paperElevated, RoundedCornerShape(14.dp)).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Inventory", Modifier.weight(1f), style = PaperTypography.titleSmall, color = c.ink)
        for (item in Item.entries) {
            val value = item.quantity(stock)?.toString() ?: "—"
            val ink = item.color(c.isDark)
            Row(Modifier.clearAndSetSemantics { contentDescription = "${item.title}: $value" },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(item.art, null, Modifier.size(20.dp), ink)
                Text(value, style = PaperTypography.titleMedium, color = ink)
            }
        }
    }
}

@Composable
internal fun Inventory(app: SudokuApplication, uid: String?, settings: AppSettings, signIn: () -> Unit) {
    val login = app.dailyLogin
    fun sync() {
        if (uid != null) {
            if (login == null) app.refreshConsumables(uid) else login.retry()
        }
    }
    LaunchedEffect(uid) { sync() }
    key(uid) {
        InventoryShelf(balances(app, uid), uid != null, settings, ::sync, signIn) {
            if (login != null) DailyRewardsCard(app, login, uid, settings, signIn)
        }
    }
}

@Composable
internal fun InventoryShelf(stock: ConsumableBalances?, signedIn: Boolean, settings: AppSettings,
                            sync: () -> Unit, signIn: () -> Unit, rewards: @Composable () -> Unit) {
    val c = LocalSudokuColors.current
    val fx = rememberFeedbackController()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        rewards()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Your tools", Modifier.weight(1f).semantics { heading() }, style = PaperTypography.titleLarge, color = c.ink)
            if (signedIn) IconButton({
                fx.soft(false, settings.hapticsEnabled)
                sync()
            }) { Icon(Icons.Outlined.Refresh, "Refresh inventory", tint = c.accent) }
            else TextButton(signIn) { Text("Sign in") }
        }
        if (!signedIn) ShopNotice("Sign in to see your items and collect daily rewards.")
        else if (stock == null || Item.entries.any { it.quantity(stock) == null })
            ShopNotice("An unavailable balance shows as —. Check your connection and refresh.")
        for (item in Item.entries) {
            ItemCard(item, stock?.let(item.quantity)) {
                fx.soft(false, settings.hapticsEnabled)
                fx.battleTick(settings.soundEnabled, if (item == Item.Pencil) 1.08f else 1.32f)
            }
        }
        Text("Use one item at a time in supported puzzles. Assistance stays locked in Battle.",
            style = PaperTypography.bodySmall, color = c.inkSecondary)
    }
}

@Composable
private fun ItemCard(item: Item, quantity: Long?, tap: () -> Unit) {
    val c = LocalSudokuColors.current
    val ink = item.color(c.isDark)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val light = homeLight(battle = false, tint = ink)
    val format = remember { NumberFormat.getIntegerInstance() }
    val shape = RoundedCornerShape(10.dp)
    Surface(Modifier.fillMaxWidth().then(light.frame).semantics {
        stateDescription = if (expanded) "Expanded" else "Collapsed"
    }.clickable(role = Role.Button, onClickLabel = if (expanded) "Hide usage" else "Show usage") {
        expanded = !expanded
        tap()
    }, shape = shape, color = c.paperElevated, contentColor = c.ink) {
        Column(Modifier.background(Brush.linearGradient(listOf(ink.copy(.13f), Color.Transparent, ink.copy(.05f))))
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.size(68.dp).drawWithCache {
                    val r = size.minDimension / 2
                    val glow = Brush.radialGradient(listOf(ink.copy(.29f), ink.copy(.04f)))
                    val ring = Stroke(1.2.dp.toPx(), cap = StrokeCap.Round)
                    val sparks = listOf(Offset(.08f,.19f), Offset(.81f,.05f), Offset(.94f,.76f), Offset(.2f,.93f))
                    onDrawBehind {
                        drawCircle(glow)
                        drawCircle(ink.copy(.35f), r * .84f, style = ring)
                        drawArc(ink.copy(.6f), -66f, 87f, false, style = ring)
                        drawArc(ink.copy(.6f), 108f, 89f, false, style = ring)
                        sparks.forEachIndexed { n, pos ->
                            val at = pos * size.width
                            val length = (if (n % 2 == 0) 3f else 2f) * density * (1f + light.pulse())
                            val h = Offset(length, 0f)
                            val v = Offset(0f, length * 1.25f)
                            drawLine(ink, at - h, at + h, density)
                            drawLine(ink, at - v, at + v, density)
                        }
                    }
                }, contentAlignment = Alignment.Center) {
                    Icon(item.art, null, Modifier.size(34.dp).graphicsLayer {
                        translationY = -2.dp.toPx() * light.pulse()
                    }, ink)
                }
                Column(Modifier.weight(1f)) {
                    Text(item.title, style = PaperTypography.titleMedium, color = ink, fontWeight = FontWeight.Bold)
                    AnimatedContent(quantity, transitionSpec = {
                        val direction = if ((targetState ?: 0) > (initialState ?: 0)) 1 else -1
                        (fadeIn() + slideInVertically { direction * it / 2 }) togetherWith
                            (fadeOut() + slideOutVertically { -direction * it / 2 })
                    }, label = "Tool balance") {
                        Text(it?.let { n -> format.format(n) } ?: "—", style = PaperTypography.headlineMedium,
                            fontWeight = FontWeight.Bold, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    }
                    Text("Available", style = PaperTypography.labelMedium, color = c.inkSecondary)
                }
            }
            Text(item.description, style = PaperTypography.bodyMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("How to use", Modifier.weight(1f), color = ink, style = PaperTypography.labelLarge)
                val angle by animateFloatAsState(if (expanded) 180f else 0f, tween(180), label = "Details")
                Icon(Icons.Outlined.ExpandMore, null, Modifier.graphicsLayer { rotationZ = angle }, tint = ink)
            }
            AnimatedVisibility(expanded) {
                Text(item.usage, style = PaperTypography.bodyMedium, color = c.inkSecondary)
            }
        }
    }
}
