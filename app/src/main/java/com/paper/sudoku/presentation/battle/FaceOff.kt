package com.paper.sudoku.presentation.battle

import android.animation.ValueAnimator
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.R
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.presentation.game.violet
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.FeedbackController
import kotlin.math.roundToInt
import kotlin.math.sin

/** All animation is a projection of the match clock, never a timer that starts the game. */
@Composable
internal fun FaceOff(vm: BattleViewModel, settings: AppSettings, feedback: FeedbackController,
                     foreground: Boolean, beat: Long) {
    val motion = remember(foreground) { ValueAnimator.areAnimatorsEnabled() }
    val finding = vm.finding
    val reel = vm.character?.takeIf { motion && !finding }
    val revealAt = if (reel != null) REEL_STOP else PORTRAIT_REVEAL
    val fundingAt = if (reel != null) 2_860L else 1_800L
    val fundedAt = if (reel != null) 4_230L else 3_900L
    val stake = if (finding) contribution(vm.rank?.score ?: 0) else vm.held
    val free = stake == 0L
    var elapsed by remember(finding) { mutableLongStateOf(if (finding) 0L else INTRO - vm.introRemaining) }
    val sound by rememberUpdatedState(settings.soundEnabled)
    val haptic by rememberUpdatedState(settings.hapticsEnabled)
    LaunchedEffect(foreground, reel, finding) {
        if (!foreground || finding) return@LaunchedEffect
        elapsed = INTRO - vm.introRemaining
        while (elapsed < REVEAL) {
            val last = elapsed
            withFrameMillis { elapsed = INTRO - vm.introRemaining }
            if (last < revealAt && elapsed >= revealAt) {
                feedback.accent(R.raw.paper_pair, sound)
                feedback.soft(false, haptic)
            } else if (reel != null && elapsed < REEL_STOP &&
                reelDistance(last).roundToInt() != reelDistance(elapsed).roundToInt()) {
                feedback.battleTick(sound, .77f + elapsed.toFloat() / REEL_STOP * .42f)
            }
            if (!free) {
                for (i in 0..4) {
                    val at = if (reel != null) fundingAt + 110 + i * 260 else 2000L + i * 360
                    if (last < at && elapsed >= at) feedback.battleTick(sound, .86f + i * .12f)
                }
                val glint = fundedAt + 130
                if (last < glint && elapsed >= glint) feedback.accent(R.raw.paper_glint, sound, 1.13f)
            }
        }
    }
    val density = LocalDensity.current
    val safe = WindowInsets.safeDrawing
    val height = LocalWindowInfo.current.containerSize.height - safe.getTop(density) - safe.getBottom(density)
    val compact = height < with(density) { 540.dp.roundToPx() }
    val progress = ((elapsed - fundingAt).toFloat() / (fundedAt - fundingAt)).coerceIn(0f, 1f)
    val colors = LocalSudokuColors.current
    val purple = violet(colors.isDark)
    val teal = if (colors.isDark) Color(0xFF87E1C7) else Color(0xFF176B57)
    val cpu = vm.skill != null
    val sent = (progress * stake).roundToInt()
    val revealed = elapsed >= revealAt
    if (revealed && foreground) SideEffect { vm.onOpponentRevealed() }
    val rival = if (cpu) COMPUTER_BALANCE else vm.rivalRank?.score
    val self = vm.openingBalance ?: vm.rank?.score
    val search = when {
        !finding -> null
        vm.drawing -> "Drawing rival…"
        vm.disconnected -> "Reconnecting…"
        vm.stage == Stage.READY -> "Player found"
        else -> "Searching…"
    }
    val disclosure = when {
        vm.drawing || cpu -> "Computer opponent"
        finding && vm.stage != Stage.READY -> "Looking for an online player"
        else -> "Online player"
    }
    Text(disclosure, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        style = PaperTypography.labelMedium, color = colors.inkSecondary, textAlign = TextAlign.Center)
    if (compact) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PlayerTicket(vm.profile, "You", self, sent, purple, true, stake, Modifier.weight(1f), true)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AnimatedContent(beat, label = "Compact countdown") { number ->
                    Text(if (number == 0L) "VS" else "$number", color = purple, fontWeight = FontWeight.Black,
                        fontSize = 34.sp, lineHeight = 42.sp, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                Text(if (free) "Free practice" else "Prize pool", style = PaperTypography.labelLarge)
                Text(if (free) "No pool" else "${sent * 2} pts", Modifier.background(Color(0xFF5226A6),
                    RoundedCornerShape(12.dp)).padding(10.dp), color = Color.White, style = PaperTypography.titleMedium)
            }
            PlayerTicket(vm.opponent, "Opponent", rival, sent, teal,
                revealed, stake, Modifier.weight(1f), true, reel, elapsed, search)
        }
        return
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (free) "FREE PRACTICE" else "HEAD TO HEAD", color = purple, letterSpacing = 3.sp,
            style = PaperTypography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PlayerTicket(vm.profile, "You", self, sent, purple, true, stake, Modifier.weight(1f))
            Box(Modifier.padding(horizontal = 4.dp).size(54.dp).graphicsLayer {
                rotationZ = -10f
                scaleX = 1f + .22f * sin(((elapsed - revealAt) / 420f).coerceIn(0f, 1f) * 3.14f)
                scaleY = scaleX
            }.background(Color(0xFFFFD471), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                Text("VS", fontSize = 25.sp, fontWeight = FontWeight.Black, color = Color(0xFF42294C))
            }
            PlayerTicket(vm.opponent, "Opponent", rival, sent, teal,
                revealed, stake, Modifier.weight(1f), reel = reel, elapsed = elapsed, search = search)
        }
        if (!free) {
            Canvas(Modifier.fillMaxWidth().height(48.dp)) {
                for (side in listOf(-1, 1)) {
                    val ink = if (side == -1) purple else teal
                    fun point(t: Float) = Offset(center.x + side * size.width * (.30f - .22f * t * t), size.height * t)
                    repeat(16) { drawCircle(ink.copy(.28f), 1.4.dp.toPx(), point(it / 15f)) }
                    repeat(9) { i ->
                        val t = progress * 3 - i * .25f
                        if (t > 0f && t < 1f) {
                            val p = point(t)
                            val r = (4 + 3 * sin(t * 3.14f)).dp.toPx()
                            rotate(side * t * 160, p) {
                                drawRect(ink, p - Offset(r, r), androidx.compose.ui.geometry.Size(2*r, 2*r))
                                drawCircle(Color.White, r * .36f, p)
                            }
                        }
                    }
                }
            }
            Box(Modifier.fillMaxWidth(.86f).graphicsLayer {
                scaleX = 1f + .055f * sin(((elapsed - fundedAt) / 460f).coerceIn(0f, 1f) * 3.14f)
                scaleY = scaleX
            }.background(Brush.linearGradient(listOf(Color(0xFF5226A6), Color(0xFF7646CE))), RoundedCornerShape(22.dp))
                .padding(vertical = 14.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize()) {
                    for (side in listOf(-1,1)) repeat(5) { i ->
                        val y = (i+1)*size.height/6
                        val x = center.x + side * size.width * .42f
                        drawCircle(Color.White.copy(.45f), 1.6.dp.toPx(), Offset(x,y))
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("PRIZE POOL", color = Color(0xFFFFE19A), letterSpacing = 2.sp, style = PaperTypography.labelLarge)
                    Text("${sent * 2} pts", fontSize = 38.sp, lineHeight = 46.sp, color = Color.White, fontWeight = FontWeight.Black)
                }
            }
        } else Text("No prize pool · Your score stays the same", textAlign = TextAlign.Center)
        AnimatedContent(beat, transitionSpec = {
            (scaleIn(tween(230), initialScale = 1.28f) + fadeIn(tween(150))) togetherWith
                (scaleOut(tween(140), targetScale = .7f) + fadeOut(tween(120)))
        }, label = "Battle countdown") { number ->
            Box(Modifier.fillMaxWidth().heightIn(min = 86.dp), contentAlignment = Alignment.Center) {
                if (number == 0L) Text(when {
                    finding -> if (free) "One puzzle · Five minutes" else "Winner takes the pool + board score"
                    !revealed -> if (cpu) "Drawing your rival…" else "Match found!"
                    vm.character != null -> "“${vm.character!!.portrait.greeting}”"
                    else -> "One puzzle · Five minutes"
                }, style = PaperTypography.titleMedium, textAlign = TextAlign.Center)
                else Text("$number", Modifier.background(purple.copy(.10f), CircleShape).sizeIn(minWidth = 82.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center,
                    color = purple, fontSize = 58.sp, lineHeight = 80.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PlayerTicket(player: PlayerProfile, label: String, score: Int?, sent: Int, ink: Color,
                         visible: Boolean, stake: Long, modifier: Modifier, compact: Boolean = false,
                         reel: Rival? = null, elapsed: Long = 0L, search: String? = null) {
    val diameter = if (compact) 60.dp else 84.dp
    val spacing = if (compact) 2.dp else 6.dp
    Column(modifier.background(ink.copy(.08f), RoundedCornerShape(20.dp))
        .padding(vertical = if (compact) 6.dp else 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing)) {
        Text(label, color = ink, style = PaperTypography.labelLarge)
        if (reel != null) {
            RivalRoulette(reel, elapsed, diameter, spacing, ink)
        } else {
            AnimatedContent(visible, transitionSpec = {
                (scaleIn(tween(280), initialScale = .55f) + fadeIn()) togetherWith fadeOut(tween(110))
            }, label = "Portrait reveal") { shown ->
                Box(Modifier.size(diameter).border(2.dp, ink, CircleShape).padding(5.dp), contentAlignment = Alignment.Center) {
                    if (search != null) {
                        CircularProgressIndicator(Modifier.fillMaxSize(), color = ink, strokeWidth = 3.dp)
                        Swords(Modifier.size(diameter * .45f))
                    } else if (shown) BattleAvatar(player.avatarId, Modifier.fillMaxSize(), player.name)
                    else Text("?", fontSize = 36.sp, color = ink, fontWeight = FontWeight.Bold)
                }
            }
            Text(search ?: if (visible) player.name.ifBlank { label } else "•••", style = PaperTypography.titleMedium,
                textAlign = TextAlign.Center, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(if (visible && score != null) "${(score - sent).scoreText()} pts" else "—",
            style = PaperTypography.titleMedium, fontWeight = FontWeight.Bold)
        if (stake > 0L) Text(if (sent == 0) "Entry · $stake pts" else "−$sent pts",
            color = ink, style = PaperTypography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
