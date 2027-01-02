package com.paper.sudoku.presentation.global

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.paper.sudoku.presentation.profile.CompetitiveAvatar
import com.paper.sudoku.presentation.profile.validAvatarId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paper.sudoku.R
import com.paper.sudoku.domain.achievements.*
import com.paper.sudoku.domain.global.Standing
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.rememberFeedbackController

private val ivory = Color(0xFFFFF8EA)
private val gold = Color(0xFFFFDA87)
private val midnight = Color(0xFF181733)
private fun metal(place: Long) = when (place) {
    1L -> gold
    2L -> Color(0xFFDDEAFF)
    3L -> Color(0xFFFFB990)
    else -> Color(0xFFCEBDF9)
}

@Composable
internal fun GradeEmblem(rank: PlayerRank, modifier: Modifier, locked: Boolean = false) {
    val image = when (rank) {
        PlayerRank.E -> R.drawable.grade_e
        PlayerRank.D -> R.drawable.grade_d
        PlayerRank.C -> R.drawable.grade_c
        PlayerRank.B -> R.drawable.grade_b
        PlayerRank.A -> R.drawable.grade_a
        PlayerRank.S -> R.drawable.grade_s
    }
    Image(painterResource(image), "Grade ${rank.letter}, ${rank.title}", modifier, alpha = if (locked) .52f else 1f)
}

/** Local preview for the personal rank card, never a public grant. */
internal class ArenaPortrait private constructor(private val memberId: String, private val avatarId: String) {
    fun forPlayer(publicId: String) = avatarId.takeIf { publicId == memberId }

    companion object {
        fun resolve(uid: String?, memberId: String?, owned: Pair<String, com.paper.sudoku.domain.model.PlayerProfile>?): ArenaPortrait? {
            if (owned == null || owned.first != uid || memberId.isNullOrBlank()) return null
            return validAvatarId(owned.second.avatarId)?.let { ArenaPortrait(memberId, it) }
        }
    }
}

@Composable
internal fun RankPortrait(row: Standing, portrait: ArenaPortrait?, modifier: Modifier) {
    val rim = metal(row.rank)
    val edge = when (row.rank) {
        1L -> Color(0xFFAF6016)
        2L -> Color(0xFF637DA3)
        3L -> Color(0xFF994828)
        else -> Color(0xFF64518A)
    }
    val frame = Brush.linearGradient(listOf(edge, rim, ivory, edge, rim, ivory, edge))
    val face = portrait?.forPlayer(row.player.id) ?: row.player.avatarId
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides rim) {
        CompetitiveAvatar(face, row.player.name, modifier.background(frame, CircleShape)
            .padding(if (row.rank <= 3) 4.dp else 2.dp).background(midnight, CircleShape).padding(2.dp)
            .clip(CircleShape).background(Brush.verticalGradient(listOf(Color(0xFF534578), midnight))))
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.glint(x: Float, y: Float, r: Float, alpha: Float) {
    val light = ivory.copy(alpha)
    drawLine(light, Offset(x - r, y), Offset(x + r, y), 1.dp.toPx())
    drawLine(light, Offset(x, y - r * 1.4f), Offset(x, y + r * 1.4f), 1.dp.toPx())
    drawCircle(gold.copy(alpha * .42f), r * .5f, Offset(x, y))
}

@Composable
internal fun RoyalPanel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Brush.linearGradient(listOf(
        Color(0xFF493B79), midnight, Color(0xFF32295C)))).drawWithCache {
        val center = Offset(size.width * .87f, size.height * .22f)
        val halo = Brush.radialGradient(listOf(gold.copy(.18f), Color.Transparent), center, size.width * .4f)
        val ring = androidx.compose.ui.graphics.drawscope.Stroke(.8.dp.toPx())
        onDrawBehind {
            drawRect(halo)
            repeat(4) { drawCircle(gold.copy(.09f), size.width * (.17f + it * .064f), center, style = ring) }
            repeat(17) { i ->
                val x = size.width * ((i * .618f + .08f) % 1f)
                val y = size.height * ((i * .413f + .07f) % 1f)
                if (i % 4 == 0) glint(x, y, 2.5.dp.toPx(), .42f)
                else drawCircle(ivory.copy(.3f), .8.dp.toPx(), Offset(x, y))
            }
        }
    }.border(1.5.dp, Brush.linearGradient(listOf(gold, ivory, Color(0xFF8473AD), gold)), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp), content = content)
}

@Composable
private fun IlluminatedGrade(rank: PlayerRank, modifier: Modifier) {
    val light = remember(rank) { Animatable(0f) }
    LaunchedEffect(rank) { light.animateTo(1f, tween(1150, 160, easing = LinearEasing)) }
    GradeEmblem(rank, modifier.drawWithCache {
        val glow = Brush.radialGradient(listOf(gold, Color.Transparent))
        onDrawWithContent {
            val pulse = kotlin.math.sin(light.value * Math.PI).toFloat().coerceIn(0f, 1f)
            drawCircle(glow, alpha = .22f + .45f * pulse)
            drawContent()
            glint(size.width * .79f, size.height * .21f, (2 + pulse * 5).dp.toPx(), .4f + .6f * pulse)
        }
    })
}

@Composable
internal fun PlayerHeader(standing: Standing, portrait: ArenaPortrait?) {
    val player = standing.player
    val rank = RankProgress.from(player.score)
    val fraction = remember(player.id) { Animatable(0f) }
    LaunchedEffect(player.id) { fraction.animateTo(1f, tween(670)) }
    RoyalPanel {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = maxWidth < 290.dp || androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RankPortrait(standing, portrait, Modifier.size(if (compact) 56.dp else 76.dp))
                Column(Modifier.weight(1f)) {
                    Text("Global #${standing.rank}", color = gold, style = PaperTypography.labelLarge)
                    Text(player.name, style = PaperTypography.titleLarge, color = ivory, fontWeight = FontWeight.Bold)
                }
                IlluminatedGrade(rank.rank, Modifier.size(if (compact) 46.dp else 67.dp))
            }
        }
        PointsCounter(player.score, fraction)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${rank.rank.letter}  ·  ${rank.rank.title}", Modifier.weight(1f), style = PaperTypography.labelLarge, color = gold)
            Text(rank.nextRank?.let { "${rank.pointsToNext.points()} to ${it.letter}" } ?: "Highest grade",
                style = PaperTypography.bodySmall, color = ivory)
        }
        Box(Modifier.fillMaxWidth().height(7.dp).clip(CircleShape).background(ivory.copy(.15f))) {
            Spacer(Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(0f, .5f)
                scaleX = rank.progress * fraction.value
            }.background(Brush.horizontalGradient(listOf(Color(0xFFD89942), gold, ivory)), CircleShape))
        }
    }
}

@Composable
private fun PointsCounter(score: Int, fraction: Animatable<Float, AnimationVector1D>) {
    val shown = (score * fraction.value.toDouble()).toInt()
    val spoken = remember(score) { "${score.points()} lifetime points" }
    Text(androidx.compose.ui.text.buildAnnotatedString {
        withStyle(PaperTypography.headlineMedium.toSpanStyle().copy(fontWeight = FontWeight.Bold, color = gold)) {
            append(shown.points())
        }
        append("  lifetime points")
    }, Modifier.clearAndSetSemantics { contentDescription = spoken }, color = ivory,
        style = PaperTypography.labelLarge.copy(lineHeight = PaperTypography.headlineMedium.lineHeight))
}

@Composable
internal fun PlaceMedal(place: Long) {
    val tint = metal(place)
    Box(Modifier.size(30.dp).background(Brush.linearGradient(listOf(ivory, tint, lerp(tint, midnight, .22f))), CircleShape)
        .border(1.dp, midnight.copy(.46f), CircleShape).padding(3.dp)
        .border(1.dp, ivory.copy(.82f), CircleShape), contentAlignment = Alignment.Center) {
        Text("#$place", color = midnight, style = PaperTypography.labelSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Champion(row: Standing, open: () -> Unit) {
    Row(Modifier.fillMaxWidth().paperEntrance(70).clickable(role = Role.Button,
        onClickLabel = "Open public profile", onClick = open),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            RankPortrait(row, null, Modifier.padding(top = 14.dp).size(72.dp))
            Image(painterResource(R.drawable.regal_crown), null, Modifier.align(Alignment.TopCenter).size(32.dp))
            Box(Modifier.align(Alignment.BottomEnd)) { PlaceMedal(row.rank) }
        }
        Column(Modifier.weight(1f)) {
            SectionLabel("Champion", color = gold)
            Text(row.player.name, color = ivory, style = PaperTypography.titleLarge, fontWeight = FontWeight.Bold)
            Text("${row.player.score.points()} pts", color = gold, style = PaperTypography.titleMedium)
        }
        Text("›", color = gold, style = PaperTypography.headlineMedium)
    }
}

/** Foreshortened, fluted plinths: geometry and lighting follow the shared place, never the list index. */
private fun Modifier.plinth(metal: Color) = drawWithCache {
    val w = size.width
    val h = size.height
    val lip = 9.dp.toPx()
    val body = Path().apply {
        moveTo(w * .08f, lip); lineTo(w * .92f, lip); lineTo(w, h); lineTo(0f, h); close()
    }
    val dark = lerp(midnight, metal, .23f)
    val facets = Brush.horizontalGradient(listOf(dark, lerp(midnight, metal, .64f), dark,
        lerp(midnight, metal, .42f), dark, lerp(midnight, metal, .56f), dark))
    val surface = Brush.verticalGradient(listOf(ivory, metal, dark), 0f, 2f * lip)
    onDrawBehind {
        drawPath(body, facets)
        drawOval(surface, Offset(.04f * w, 0f), androidx.compose.ui.geometry.Size(w * .92f, lip * 2))
        drawLine(metal, Offset(0f, h), Offset(w, h), 3.dp.toPx())
    }
}

@Composable
internal fun Podium(rows: List<Standing>, onPlayer: (Standing) -> Unit) {
    val winners = remember(rows) { rows.takeWhile { it.rank <= 3 } }
    if (winners.isEmpty()) return
    val ordered = if (winners.map { it.rank } == listOf(1L, 2L, 3L))
        listOf(winners[1], winners[0], winners[2]) else winners
    RoyalPanel {
        if (rows.size == 1) {
            Champion(rows.first()) { onPlayer(rows.first()) }
            return@RoyalPanel
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val min = (88 * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)).dp
            val width = maxOf(min, (maxWidth - 10.dp) / minOf(3, ordered.size))
            LazyRow(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
                items(ordered, key = { it.player.id }) { row ->
                    val medal = metal(row.rank)
                    Column(Modifier.width(width).animateItem().paperEntrance(row.rank.toInt() * 65, 15f)
                        .clickable(role = Role.Button, onClickLabel = "Open public profile") { onPlayer(row) },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        if (row.rank == 1L) Image(painterResource(R.drawable.regal_crown), null, Modifier.size(31.dp))
                        RankPortrait(row, null, Modifier.size(if (row.rank == 1L) 72.dp else 60.dp))
                        Spacer(Modifier.height(4.dp))
                        Text(row.player.name, color = ivory, maxLines = 2, textAlign = TextAlign.Center,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = PaperTypography.labelLarge)
                        Text(row.player.score.points(), color = medal, style = PaperTypography.titleMedium,
                            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        val height by animateDpAsState((82 - 12 * row.rank.toInt()).dp, label = "Podium height")
                        Box(Modifier.fillMaxWidth().height(height).plinth(medal).padding(top = 12.dp),
                            contentAlignment = Alignment.Center) { PlaceMedal(row.rank) }
                    }
                }
            }
        }
        if (ordered.size > 3) Text("Swipe for shared places →", color = ivory, style = PaperTypography.labelSmall)
    }
}

@Composable
internal fun ArenaAction(label: String, modifier: Modifier = Modifier, action: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(modifier.clip(shape).background(Brush.linearGradient(listOf(Color(0xFF534386), midnight)))
        .border(1.dp, Color(0xFFCFA565), shape).clickable(role = Role.Button, onClick = action)
        .heightIn(min = 48.dp).padding(8.dp), contentAlignment = Alignment.Center) {
        Text(label, color = ivory, style = PaperTypography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun GlobalScreen(
    signedIn: Boolean, standing: Standing?, summary: String, rows: List<Standing>, settings: AppSettings,
    onProfile: () -> Unit, onOpen: (String) -> Unit, modifier: Modifier = Modifier, portrait: ArenaPortrait? = null
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    fun profile(row: Standing) {
        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
        onOpen(Routes.publicPlayer(row.player.id))
    }
    Column(modifier.fillMaxSize().paperTexture(colors).verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Royal Arena")
        Text("Global", style = PaperTypography.headlineLarge, color = colors.ink)
        if (standing != null) {
            PlayerHeader(standing, portrait)
            ArenaAction("My public profile  →", Modifier.fillMaxWidth()) { profile(standing) }
        } else {
            RoyalPanel {
                Image(painterResource(R.drawable.regal_crown), null, Modifier.size(48.dp))
                Text("Your global rank", style = PaperTypography.titleLarge, color = gold)
                Text(summary, style = PaperTypography.bodyMedium, color = ivory)
            }
            SectionLabel("Personal grades")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                PlayerRank.entries.forEach { GradeEmblem(it, Modifier.weight(1f).aspectRatio(1f)) }
            }
            if (!signedIn) QuietActionButton("Sign in from Profile", onClick = onProfile)
        }
        Text("Hall of Fame", style = PaperTypography.titleLarge, color = colors.ink)
        if (rows.isNotEmpty()) Podium(rows, ::profile)
        else Text("The highest lifetime scores share the podium. Equal scores earn the same place.",
            color = colors.inkSecondary, style = PaperTypography.bodyMedium)
        PrimaryActionButton("View leaderboard  →", { onOpen(Routes.LEADERBOARDS) }, Modifier.fillMaxWidth())
    }
}

@Composable
internal fun GlobalComingSoon(title: String, modifier: Modifier = Modifier, onBack: () -> Unit) {
    val colors = LocalSudokuColors.current
    Column(
        modifier.fillMaxSize().paperTexture(colors).verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(title, style = PaperTypography.headlineLarge, color = colors.ink)
        PaperCard(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Coming soon", style = PaperTypography.titleLarge)
                Text(
                    "This part of Global will open in a future update.",
                    style = PaperTypography.bodyMedium, color = colors.inkSecondary
                )
                QuietActionButton("← Back to Global", onClick = onBack)
            }
        }
    }
}
