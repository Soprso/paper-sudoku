package com.paper.sudoku.presentation.home

import android.animation.ValueAnimator
import android.os.SystemClock
import android.text.format.DateFormat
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
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.paper.sudoku.R
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.repository.*
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.game.sightEye
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.FeedbackController
import com.paper.sudoku.util.rememberFeedbackController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Date
import java.util.Locale
import kotlin.math.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DailyRewardsCard(app: SudokuApplication, login: DailyLogin, uid: String?, settings: AppSettings,
                              signIn: () -> Unit) {
    val state by login.state.collectAsStateWithLifecycle()
    val active by app.partitionState.active.collectAsStateWithLifecycle()
    val own = state.takeIf { it.uid == uid && uid == active } ?: LoginState(uid)
    val receipt = own.receipt
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    var open by rememberSaveable(uid) { mutableStateOf(false) }
    val message = when {
        uid == null -> "Sign in for daily gifts"
        own.status == LoginStatus.COLLECTING -> "Confirming collection…"
        receipt != null && !receipt.claimed -> "Day ${receipt.index + 1} · Reward available"
        receipt != null -> "${receipt.streak}-day streak · Claimed"
        own.status == LoginStatus.OFFLINE -> "Offline · Reconnect to check in"
        own.status == LoginStatus.RETRY -> "Waiting for confirmation"
        else -> "Checking today’s gift…"
    }
    RewardCard(own, message, open) {
        feedback.soft(settings.soundEnabled, settings.hapticsEnabled)
        if (settings.soundEnabled && (own.unopened || receipt?.claimed != true)) feedback.prepareGifts()
        open = true
    }
    if (!open) return
    com.paper.sudoku.util.ModalCue()
    ModalBottomSheet(onDismissRequest = { open = false }, sheetState = rememberModalBottomSheetState(true),
        contentWindowInsets = { WindowInsets.safeDrawing },
        containerColor = colors.paperElevated, contentColor = colors.ink) {
        val inventory = app.consumables?.collectAsStateWithLifecycle(null)?.value
            ?.takeIf { it.first == uid && active == uid }?.second
        val motion = remember(receipt?.uid, receipt?.reset, receipt?.claimed) { Animatable(if (own.unopened) 0f else 1f) }
        var baseline by remember(uid, receipt?.reset) { mutableStateOf<ConsumableBalances?>(null) }
        val latest by rememberUpdatedState(settings)
        val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
        var visible by remember { mutableStateOf(false) }
        val playing = visible && lifecycle == Lifecycle.State.RESUMED
        DisposableEffect(playing, feedback, receipt) {
            onDispose { feedback.stopGifts() }
        }
        LaunchedEffect(receipt, playing) {
            if (!playing || receipt == null) {
                if (!own.unopened) motion.snapTo(1f)
                return@LaunchedEffect
            }
            if (!login.beginPresentation(receipt) || !ValueAnimator.areAnimatorsEnabled()) {
                motion.snapTo(1f)
                return@LaunchedEffect
            }
            delay(180)
            motion.openGift(receipt, feedback) { latest }
        }
        RewardSheet(own, message, inventory, Modifier.widthIn(max = 600.dp).align(Alignment.CenterHorizontally),
            { motion.value }, { open = false }, signIn, login::retry, { visible = it }, baseline) { offer ->
                baseline = inventory
                feedback.soft(false, settings.hapticsEnabled)
                app.applicationScope.launch { login.collect(offer) }
            }
    }
}

@Composable
internal fun RewardCard(state: LoginState, message: String, open: Boolean, click: () -> Unit) {
    val receipt = state.receipt
    val gold = HomeTone.Gold.foreground()
    val colors = LocalSudokuColors.current
    val available = receipt?.claimed == false
    val glow = homeLight(battle = false, fresh = available, enabled = !open,
        tint = if (receipt?.index == 6) Color(0xFFFFAE24) else Color(0xFFE9B257))
    HomeCard(HomeTone.Gold, Modifier.fillMaxWidth().then(glow.frame).clickable(role = Role.Button,
        onClickLabel = "View daily rewards", onClick = click), PaddingValues(horizontal = 12.dp, vertical = 9.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GiftChest(Modifier.size(46.dp).graphicsLayer {
                if (available) {
                    scaleX = 1f + .065f * glow.pulse()
                    scaleY = scaleX
                    rotationZ = -5f * glow.pulse()
                }
            }, golden = receipt?.index == 6) { if (receipt?.claimed == true) 1f else 0f }
            Column(Modifier.weight(1f)) {
                Text("Daily Rewards", style = PaperTypography.titleSmall, color = gold)
                Text(message, style = PaperTypography.bodySmall, color = colors.ink)
            }
            if (receipt != null && LocalDensity.current.fontScale <= 1.15f) {
                GiftIcons(receipt.gifts[receipt.index])
            }
            Icon(Icons.Outlined.ExpandMore, null, tint = gold)
        }
    }
}

internal suspend fun Animatable<Float, AnimationVector1D>.openGift(receipt: LoginReceipt,
        feedback: FeedbackController, settings: () -> AppSettings) {
    val gift = receipt.gifts[receipt.index]
    val golden = receipt.index == 6
    feedback.gift(R.raw.gift_shake, settings().soundEnabled, .18f)
    var last = 0f
    animateTo(1f, tween(if (golden) 2850 else 2260, easing = LinearEasing)) {
        fun crossing(at: Float) = last < at && value >= at
        val prefs = settings()
        if (crossing(.18f)) {
            feedback.gift(R.raw.gift_open, prefs.soundEnabled)
            feedback.soft(false, prefs.hapticsEnabled)
        }
        if (crossing(.30f)) feedback.gift(if (golden) R.raw.gift_gold else R.raw.gift_reveal, prefs.soundEnabled,
            if (golden) .36f else .21f)
        if (gift.pencils > 0 && crossing(.71f)) feedback.gift(R.raw.gift_collect, prefs.soundEnabled, .2f, .9f)
        if (gift.sights > 0 && crossing(.765f)) feedback.gift(R.raw.gift_collect, prefs.soundEnabled, .2f, 1.16f)
        if (crossing(.79f)) feedback.soft(false, prefs.hapticsEnabled)
        val ticks = max(gift.pencils, gift.sights).coerceAtMost(3)
        for (i in 0 until ticks) if (crossing(.8f + i * .04f))
            feedback.gift(R.raw.gift_tick, prefs.soundEnabled, .13f, 1f + i * .11f)
        if (crossing(.92f) && (golden || receipt.streak % 3 == 0)) {
            feedback.gift(R.raw.gift_streak, prefs.soundEnabled, .21f, if (golden) 1.2f else 1f)
            feedback.success(false, prefs.hapticsEnabled)
        }
        last = value
    }
}

@Composable
internal fun RewardSheet(own: LoginState, message: String, inventory: ConsumableBalances?, modifier: Modifier,
                         motion: () -> Float, close: () -> Unit, signIn: () -> Unit, retry: () -> Unit,
                         visibility: (Boolean) -> Unit = {}, baseline: ConsumableBalances? = null,
                         collect: (LoginReceipt) -> Unit) {
        val receipt = own.receipt
        val daySeven = receipt?.index == 6
        val colors = LocalSudokuColors.current
        val gold = HomeTone.Gold.foreground()
        val anchors = remember { GiftAnchors() }
        val gift = receipt?.let { it.gifts[it.index] }
        Box(modifier.onGloballyPositioned { anchors.origin = it.positionInRoot() }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Daily Rewards", Modifier.weight(1f), style = PaperTypography.headlineSmall)
                IconButton(close) { Icon(Icons.Outlined.Close, "Close rewards") }
            }
            val panel = RoundedCornerShape(20.dp)
            Row(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(gold.copy(if (daySeven) .29f else .17f),
                gold.copy(.04f))), panel).border(1.dp, gold.copy(.23f), panel).padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GiftChest(Modifier.size(if (daySeven) 86.dp else 72.dp)
                    .onVisibilityChanged(minFractionVisible = .3f) { visibility(it) }
                    .onGloballyPositioned {
                        anchors.chest = it.positionInRoot() + Offset(it.size.width * .5f, it.size.height * .4f)
                    }, daySeven) {
                    if (receipt?.claimed == true) motion() else 0f
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    GiftBanner(receipt, message, motion)
                    if (gift != null) {
                        Column(Modifier.graphicsLayer {
                            val t = (motion() / .5f).coerceIn(0f, 1f)
                            alpha = t
                            translationY = (1 - t) * 16.dp.toPx()
                        }) {
                            if (gift.pencils > 0) ToolCount(true, gift.pencils.toString())
                            if (gift.sights > 0) ToolCount(false, gift.sights.toString())
                        }
                    } else if (own.uid == null) {
                        TextButton({ close(); signIn() }) { Text("Sign in") }
                    } else if (own.status == LoginStatus.CHECKING) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else if (own.status == LoginStatus.RETRY) TextButton(retry) { Text("Retry") }
                }
            }
            if (receipt != null) {
                if (!receipt.claimed) {
                    val collecting = own.status == LoginStatus.COLLECTING
                    Button({ collect(receipt) }, Modifier.fillMaxWidth().heightIn(min = 50.dp),
                        enabled = own.status == LoginStatus.CONFIRMED,
                        colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = colors.paper)) {
                        if (collecting) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(if (collecting) "Confirming…" else "Collect Reward")
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    listOf("Streak" to receipt.streak, "Longest" to receipt.longest, "Cycles" to receipt.cycles,
                        "Login days" to receipt.days).forEach { (label, value) ->
                        Column(Modifier.weight(1f).semantics(mergeDescendants = true) {},
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$value", style = PaperTypography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(label, style = PaperTypography.labelSmall, color = colors.inkSecondary)
                        }
                    }
                }
                Countdown(receipt)
            }
            Text(if (receipt == null) "Seven-day preview" else "Your seven days", style = PaperTypography.titleMedium)
            Calendar(receipt)
            Text("Visit online each day to keep your streak. Collect before reset or today’s gift expires. Gifts repeat after Day 7. Missing a visit resets your streak, not your inventory.",
                style = PaperTypography.bodySmall, color = colors.inkSecondary)
            if (own.uid != null) {
                HorizontalDivider(color = colors.border)
                Text("Available in your inventory", style = PaperTypography.titleMedium)
                Column(Modifier.graphicsLayer {
                    val bounce = if (receipt == null) 0f else sin(PI * ((motion() - .42f) / .58f).coerceIn(0f, 1f)).toFloat()
                    scaleX = 1f + bounce * .025f
                    scaleY = scaleX
                }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InventoryCount(true, inventory?.pencils, baseline?.pencils, gift?.pencils ?: 0, motion, anchors)
                    InventoryCount(false, inventory?.sights?.toLong(), baseline?.sights?.toLong(), gift?.sights ?: 0, motion, anchors)
                }
            }
        }
        if (gift != null && receipt?.claimed == true) {
            if (gift.pencils > 0) FlyingTool(anchors, true, motion)
            if (gift.sights > 0) FlyingTool(anchors, false, motion)
        }
        }
}

@Composable
private fun GiftBanner(receipt: LoginReceipt?, message: String, motion: () -> Float) {
    val golden = receipt?.index == 6
    val gold = HomeTone.Gold.foreground()
    val opening by remember(motion) { derivedStateOf { motion() < .34f } }
    val label = when {
        receipt == null -> message
        !receipt.claimed -> if (golden) "Golden chest · Available" else "Today’s gift · Available"
        opening -> if (golden) "Day 7 · Golden chest" else "Today’s gift"
        golden -> "Golden chest claimed!"
        else -> "Today’s gift · Claimed"
    }
    Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite }.drawWithCache {
        val end = 7.dp.toPx()
        val shape = Path().apply {
            lineTo(size.width, 0f)
            lineTo(size.width - end, size.height / 2)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        val gradient = Brush.horizontalGradient(listOf(gold.copy(.18f), gold.copy(.07f)))
        onDrawBehind {
            drawPath(shape, gradient)
            drawRect(gold.copy(.72f), size = Size(2.dp.toPx(), size.height))
        }
    }.padding(start = 9.dp, end = 14.dp, top = 3.dp, bottom = 3.dp),
        style = PaperTypography.titleSmall, color = gold)
}

@Composable
private fun Countdown(receipt: LoginReceipt) {
    val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(receipt.reset))
    fun remaining() = (receipt.deadline - SystemClock.elapsedRealtime() + 999).coerceAtLeast(0) / 1000
    val seconds by produceState(remaining(), receipt.deadline) {
        do {
            value = remaining()
            delay(1000)
        } while (value > 0)
    }
    val left = String.format(Locale.getDefault(), "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    val label = if (receipt.claimed) "Next gift in" else "Expires in"
    Text("$label $left · Resets at $time", style = PaperTypography.labelLarge, color = HomeTone.Gold.foreground())
}

// Preview only. A verified receipt always supplies the actual server schedule.
private val preview = listOf(LoginGift(1, 0), LoginGift(0, 1), LoginGift(1, 1), LoginGift(2, 0),
    LoginGift(0, 2), LoginGift(2, 1), LoginGift(3, 2))

@Composable
private fun Calendar(receipt: LoginReceipt?) {
    val gifts = receipt?.gifts ?: preview
    val current = receipt?.index ?: -1
    val c = LocalSudokuColors.current
    val gold = HomeTone.Gold.foreground()
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth.value / LocalDensity.current.fontScale < 190 -> 1
            maxWidth.value / LocalDensity.current.fontScale < 300 -> 2
            else -> 3
        }
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            for (line in (0..5).chunked(columns)) Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                for (i in line) {
                    val claimed = receipt?.collected(i) == true
                    val color = if (claimed) c.correct else if (i == current) gold else c.inkSecondary
                    val shape = RoundedCornerShape(14.dp)
                    Column(Modifier.weight(1f).background(color.copy(.07f), shape)
                        .border(1.dp, if (i == current) color else Color.Transparent, shape)
                        .semantics(mergeDescendants = true) {}.padding(vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Day ${i + 1}", style = PaperTypography.labelLarge)
                        GiftIcons(gifts[i])
                        Text(when {
                            claimed -> "Claimed ✓"
                            i == current -> "Available"
                            i < current -> "Expired"
                            else -> "Upcoming"
                        }, style = PaperTypography.labelSmall, color = color)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().background(gold.copy(.13f), RoundedCornerShape(14.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GiftChest(Modifier.size(38.dp), golden = true)
                Column(Modifier.weight(1f)) {
                    Text("Day 7 · Golden chest", style = PaperTypography.titleSmall, color = gold)
                    Text(when {
                        current != 6 -> "Upcoming"
                        receipt?.claimed != true -> "Available"
                        else -> "Claimed ✓"
                    }, style = PaperTypography.labelSmall)
                }
                GiftIcons(gifts.last())
            }
        }
    }
}

@Composable
private fun ToolCount(pencil: Boolean, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ToolIcon(pencil)
        Text(if (pencil) "Fast Pencil" else "Future Sight", Modifier.weight(1f), style = PaperTypography.bodyMedium)
        AnimatedContent(value, transitionSpec = {
            (fadeIn() + slideInVertically { it / 2 }) togetherWith (fadeOut() + slideOutVertically { -it / 2 })
        }, label = "Inventory balance") { Text("×$it", style = PaperTypography.titleMedium) }
    }
}

@Composable
private fun ToolIcon(pencil: Boolean) {
    val c = LocalSudokuColors.current
    Icon(if (pencil) Icons.Outlined.AutoFixHigh else sightEye, null, Modifier.size(18.dp),
        tint = if (pencil) c.correct else violet(c.isDark))
}

@Composable
private fun GiftIcons(gift: LoginGift) {
    Row(Modifier.clearAndSetSemantics {
        contentDescription = "${gift.pencils} Fast Pencil, ${gift.sights} Future Sight"
    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        if (gift.pencils > 0) {
            ToolIcon(true)
            Text("${gift.pencils}", style = PaperTypography.labelLarge)
        }
        if (gift.sights > 0) {
            ToolIcon(false)
            Text("${gift.sights}", style = PaperTypography.labelLarge)
        }
    }
}

@Composable
private fun InventoryCount(pencil: Boolean, total: Long?, baseline: Long?, amount: Int, motion: () -> Float, anchors: GiftAnchors) {
    val c = LocalSudokuColors.current
    val ink = if (pencil) c.correct else violet(c.isDark)
    val title = if (pencil) "Fast Pencil" else "Future Sight"
    val start = if (pencil) .71f else .765f
    val shown by remember(total, baseline, amount, motion) {
        derivedStateOf {
            total?.let {
                val delta = (it - (baseline ?: it)).coerceIn(0L, amount.toLong())
                val left = (delta * (1 - motion().between(start, .9f))).roundToLong()
                (it - left).coerceAtLeast(0).toString()
            } ?: "—"
        }
    }
    Row(Modifier.fillMaxWidth().clearAndSetSemantics {
        contentDescription = "$title: ${total ?: "Checking balance"}"
    }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ToolIcon(pencil)
        Text(title, Modifier.weight(1f), style = PaperTypography.bodyMedium)
        AnimatedContent(shown, modifier = anchors.target(pencil).graphicsLayer {
            val hit = if (amount == 0) 0f else sin(PI * motion().between(start, 1f)).toFloat()
            scaleX = 1f + hit * .15f
            scaleY = scaleX
        }.drawWithCache {
            val count = 8
            val rays = List(count) { i ->
                val angle = (i * 2 * PI / count).toFloat()
                Offset(cos(angle), sin(angle))
            }
            val line = 1.6.dp.toPx()
            onDrawBehind {
                val t = motion().between(start, start + .2f)
                if (amount > 0 && t > 0f && t < 1f) {
                    val alpha = sin(PI * t).toFloat()
                    for (ray in rays) {
                        val point = center + Offset(ray.x * center.x, ray.y * center.y) + ray * (t * 11.dp.toPx())
                        drawLine(ink.copy(alpha * .88f), point, point + ray * (alpha * 5.dp.toPx()), line, StrokeCap.Round)
                    }
                }
            }
        }.background(ink.copy(.11f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 2.dp),
            transitionSpec = {
                (fadeIn(tween(90)) + slideInVertically(tween(120)) { it }) togetherWith
                    (fadeOut(tween(80)) + slideOutVertically(tween(120)) { -it })
            }, label = "Collected item") {
            Text("×$it", color = ink, style = PaperTypography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
