package com.paper.sudoku.presentation.global

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.paper.sudoku.data.championship.Event
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.domain.championship.ChampionshipWeek
import com.paper.sudoku.domain.championship.Round
import com.paper.sudoku.presentation.components.ChampionshipMedalArtwork
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
internal fun ChampionshipInformation(
    modifier: Modifier,
    onBack: () -> Unit,
    extra: @Composable () -> Unit = {},
    connected: Boolean = false,
    event: Event? = null,
    registration: (@Composable () -> Unit)? = null
) {
    val colors = LocalSudokuColors.current
    val zone = ZoneId.systemDefault()
    val week = ChampionshipWeek.preview(Instant.now())
    val format = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm z").withZone(zone)
    LazyColumn(
        modifier.fillMaxSize().paperTexture(colors),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(17.dp)
    ) {
        item {
            QuietActionButton(if (connected || registration == null) "← Back to Global" else "← Back to panel", onClick = onBack)
            ChampionshipLandingHero(event)
            extra()
            registration?.let { it() }
        }

        item { PrizeShowcase() }

        item {
            EditorialHeading("The championship format", "Four rounds. One official score.")
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Round.entries.forEachIndexed { index, round -> RoundFormatCard(index + 1, round) }
            }
        }

        item {
            EditorialHeading("The week at a glance", "All official schedule times are India Standard Time.")
            ScheduleTimeline(
                listOf(
                    "MON · 08:00" to "Registration opens",
                    "SAT · 08:00" to "Competition begins",
                    "SAT · 22:00" to "Global competition close",
                    "SUNDAY" to "Submission validation",
                    "MON · 08:00" to "Scheduled results publication"
                ),
                event?.let { listOf<Instant?>(it.registrationOpens, it.opens, it.closes, null, it.publishedAt) }
                    ?: emptyList()
            )
            if (event == null) {
                Text(
                    "The exact event date and live countdown appear only after the official service confirms the event.",
                    style = PaperTypography.bodySmall, color = colors.inkSecondary
                )
            } else if (zone != ZoneId.of("Asia/Kolkata")) {
                Text("This event · ${event.id} · displayed in ${zone.id}",
                    style = PaperTypography.bodySmall, color = colors.inkSecondary)
            }
        }

        item { ScoringEditorial() }

        item {
            EditorialHeading("How places are decided", "Official rankings follow these tie-breaks in order.")
            NumberedRule(1, "Highest championship score")
            NumberedRule(2, "Lowest combined solving time")
            NumberedRule(3, "Earliest final accepted submission")
            EditorialNote("After the global close, entries are validated on Sunday. Results are scheduled for Monday at 08:00 IST; a result is official only after server publication.")
        }

        item {
            EditorialHeading("Competition rules", "Fair play, clear deadlines and one final answer.")
            RuleSection("01 · ENTRY & ELIGIBILITY",
                "Sign in, join Global and register once per week. Registration is first come, first served and closes at the official Saturday 22:00 IST deadline.",
                "Registration locks your public name, time zone and closing time. Joining late does not add time. Withdrawing or leaving Global ends the weekly entry.",
                "Already registered participants keep access if remaining capacity reaches zero.")
            RuleSection("02 · ROUND TIMERS",
                "Start and submit online. Each round has its own server-authoritative timer. The timer continues while you leave the puzzle; spare time cannot be transferred to another round.",
                "New rounds cannot start after the global closing deadline. An already-started round remains governed by its own round timer and official event rules.")
            RuleSection("03 · SUBMISSIONS",
                "Fill all 81 cells and submit one final grid. The timer continues until the server receives the submission.",
                "Once accepted, an answer is permanently locked. Correct submissions earn base points and a time-based speed bonus. Incorrect or expired grids earn zero for that round.")
            RuleSection("04 · PERMITTED PLAY",
                "Manual pencil notes are welcome. Hints, automatic notes and solving assistance are not available in competition.",
                "Play fairly: one account per participant and no external solver or collaboration.")
            RuleSection("05 · QUALIFICATION & AWARDS",
                "To qualify for a podium, complete all four rounds and pass official validation. Incomplete or unranked entries receive no podium reward.",
                "Only officially published top-three results award championship credits and medals. Advertised prizes are not earned rewards until publication.")
        }
    }
}

@Composable
private fun ChampionshipLandingHero(event: Event?) {
    val colors = LocalSudokuColors.current
    val dark = ChampionshipPalette.midnight
    PaperCard(
        Modifier.fillMaxWidth(),
        containerColor = dark,
        borderColor = ChampionshipPalette.antiqueGold,
        contentPadding = PaddingValues(18.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                ChampionshipTrophyArtwork(Modifier.fillMaxWidth().height(164.dp))
            }
            Text("THE WEEKLY TOURNAMENT", style = PaperTypography.labelLarge,
                color = ChampionshipPalette.gold)
            Text("SATURDAY\nCHAMPIONSHIP", style = PaperTypography.headlineLarge,
                color = Color.White)
            Text("Four puzzles. One champion.", style = PaperTypography.titleLarge,
                color = ChampionshipPalette.champagne)
            Row(verticalAlignment = Alignment.CenterVertically) {
                PaperCard(containerColor = ChampionshipPalette.gold, contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp)) {
                    Text(event?.phase?.title?.uppercase() ?: "OFFICIAL WEEKLY EVENT",
                        style = PaperTypography.labelSmall, color = dark)
                }
                Spacer(Modifier.width(10.dp))
                Text(event?.id ?: "FREE ENTRY · GLOBAL COMPETITION",
                    style = PaperTypography.bodySmall, color = ChampionshipPalette.silver)
            }
            if (event != null) {
                val target = when (event.phase) {
                    com.paper.sudoku.data.championship.Phase.UPCOMING -> event.registrationOpens
                    com.paper.sudoku.data.championship.Phase.REGISTRATION -> event.opens
                    com.paper.sudoku.data.championship.Phase.PLAYING -> event.closes
                    com.paper.sudoku.data.championship.Phase.VALIDATION,
                    com.paper.sudoku.data.championship.Phase.PUBLISHED -> event.publishedAt
                    else -> null
                }
                Text("EVENT DATE  ·  ${event.opens.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy"))}",
                    style = PaperTypography.labelSmall, color = ChampionshipPalette.silver)
                if (target != null) ChampionshipCountdown(target, event.serverNow, when (event.phase) {
                    com.paper.sudoku.data.championship.Phase.UPCOMING -> "Registration opens in"
                    com.paper.sudoku.data.championship.Phase.REGISTRATION -> "Competition begins in"
                    com.paper.sudoku.data.championship.Phase.PLAYING -> "Global close in"
                    else -> "Results publication"
                })
            } else {
                Text("A free weekly test of skill, speed and composure.",
                    style = PaperTypography.bodyMedium, color = colors.inkFaint)
            }
        }
    }
}

@Composable
internal fun ChampionshipTrophyArtwork(modifier: Modifier) {
    Canvas(modifier) {
        val gold = ChampionshipPalette.gold
        val champagne = ChampionshipPalette.champagne
        val shadow = ChampionshipPalette.antiqueGold
        val c = Offset(size.width / 2f, size.height * .49f)
        val unit = size.minDimension / 190f

        // Delicate symmetrical laurel branches framing the central cup.
        for (side in listOf(-1f, 1f)) {
            val branch = Path().apply {
                moveTo(c.x + side * 61 * unit, c.y + 58 * unit)
                cubicTo(c.x + side * 82 * unit, c.y + 22 * unit,
                    c.x + side * 82 * unit, c.y - 22 * unit,
                    c.x + side * 54 * unit, c.y - 55 * unit)
            }
            drawPath(branch, gold, style = Stroke(2.2f * unit))
            repeat(6) { i ->
                val y = c.y + (40 - i * 17) * unit
                val x = c.x + side * (65 - kotlin.math.abs(40 - i * 17) * .3f) * unit
                drawOval(gold, Offset(x - side * 8 * unit, y - 3 * unit),
                    Size(16 * unit, 6 * unit))
                drawLine(shadow, Offset(x - side * 5 * unit, y),
                    Offset(x + side * 5 * unit, y), 0.8f * unit)
            }
        }

        // Cup handles, layered bowl, stem and weighted plinth.
        drawArc(gold, 70f, 220f, false,
            Offset(c.x - 61 * unit, c.y - 23 * unit), Size(34 * unit, 42 * unit),
            style = Stroke(5 * unit))
        drawArc(gold, -110f, 220f, false,
            Offset(c.x + 27 * unit, c.y - 23 * unit), Size(34 * unit, 42 * unit),
            style = Stroke(5 * unit))
        val bowl = Path().apply {
            moveTo(c.x - 35 * unit, c.y - 36 * unit)
            lineTo(c.x + 35 * unit, c.y - 36 * unit)
            cubicTo(c.x + 32 * unit, c.y - 4 * unit,
                c.x + 20 * unit, c.y + 17 * unit, c.x + 8 * unit, c.y + 20 * unit)
            lineTo(c.x + 8 * unit, c.y + 32 * unit)
            lineTo(c.x + 20 * unit, c.y + 36 * unit)
            lineTo(c.x + 20 * unit, c.y + 40 * unit)
            lineTo(c.x - 20 * unit, c.y + 40 * unit)
            lineTo(c.x - 20 * unit, c.y + 36 * unit)
            lineTo(c.x - 8 * unit, c.y + 32 * unit)
            lineTo(c.x - 8 * unit, c.y + 20 * unit)
            cubicTo(c.x - 20 * unit, c.y + 17 * unit,
                c.x - 32 * unit, c.y - 4 * unit, c.x - 35 * unit, c.y - 36 * unit)
            close()
        }
        drawPath(bowl, gold)
        drawLine(champagne, Offset(c.x - 28 * unit, c.y - 29 * unit),
            Offset(c.x - 17 * unit, c.y + 10 * unit), 2.2f * unit)
        drawLine(shadow, Offset(c.x + 28 * unit, c.y - 29 * unit),
            Offset(c.x + 16 * unit, c.y + 10 * unit), 2.2f * unit)
        drawRect(shadow, Offset(c.x - 20 * unit, c.y + 42 * unit), Size(40 * unit, 5 * unit))
        drawRoundRect(gold, Offset(c.x - 32 * unit, c.y + 48 * unit),
            Size(64 * unit, 12 * unit),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(3 * unit))
        drawLine(champagne, Offset(c.x - 22 * unit, c.y + 51 * unit),
            Offset(c.x + 22 * unit, c.y + 51 * unit), 1.2f * unit)
    }
}

@Composable
private fun PrizeShowcase() {
    val colors = LocalSudokuColors.current
    EditorialHeading("The podium", "Advertised prizes · credited only after official publication.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.Bottom) {
        PrizeColumn(ChampionshipMedal.SILVER, "SECOND", "5,000", Modifier.weight(1f))
        PrizeColumn(ChampionshipMedal.GOLD, "FIRST", "10,000", Modifier.weight(1.12f), prominent = true)
        PrizeColumn(ChampionshipMedal.BRONZE, "THIRD", "2,500", Modifier.weight(1f))
    }
    Text("Championship credits and collectible medals are awarded only to officially published podium finishers.",
        style = PaperTypography.bodySmall, color = colors.inkSecondary)
}

@Composable
private fun PrizeColumn(
    medal: ChampionshipMedal,
    place: String,
    credits: String,
    modifier: Modifier,
    prominent: Boolean = false
) {
    val bg = if (prominent) ChampionshipPalette.midnight else LocalSudokuColors.current.paperElevated
    val fg = if (prominent) Color.White else LocalSudokuColors.current.ink
    PaperCard(modifier, containerColor = bg,
        borderColor = if (prominent) ChampionshipPalette.gold else LocalSudokuColors.current.border,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            ChampionshipMedalArtwork(medal, unlocked = true, modifier = Modifier.size(if (prominent) 66.dp else 54.dp), showLock = false)
            Text(place, style = PaperTypography.labelSmall, color = if (prominent) ChampionshipPalette.gold else ChampionshipPalette.antiqueGold)
            Text("$credits", style = PaperTypography.titleMedium, color = fg)
            Text("credits", style = PaperTypography.labelSmall, color = if (prominent) ChampionshipPalette.silver else LocalSudokuColors.current.inkSecondary)
        }
    }
}

@Composable
private fun RoundFormatCard(number: Int, round: Round) {
    val colors = LocalSudokuColors.current
    PaperCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("%02d".format(number), style = PaperTypography.headlineSmall,
                color = ChampionshipPalette.antiqueGold)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(round.difficulty.toString().uppercase(), style = PaperTypography.labelLarge,
                    color = difficultyColor(round.difficulty))
                Text(round.label, style = PaperTypography.titleMedium, color = colors.ink)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${round.minutes} MIN", style = PaperTypography.labelLarge, color = colors.ink)
                Text("${round.base} base points", style = PaperTypography.bodySmall, color = colors.inkSecondary)
            }
        }
    }
}

@Composable
private fun EditorialHeading(title: String, subtitle: String) {
    Column(Modifier.padding(top = 4.dp, bottom = 3.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = PaperTypography.headlineMedium, color = LocalSudokuColors.current.ink)
        Text(subtitle, style = PaperTypography.bodyMedium, color = LocalSudokuColors.current.inkSecondary)
    }
}

@Composable
private fun ScheduleTimeline(labels: List<Pair<String, String>>, instants: List<Instant?>) {
    val zone = ZoneId.systemDefault()
    val formatter = DateTimeFormatter.ofPattern("d MMM · HH:mm z").withZone(zone)
    Column {
        labels.forEachIndexed { index, (time, event) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Canvas(Modifier.size(18.dp)) {
                        drawCircle(ChampionshipPalette.antiqueGold, size.minDimension * .34f)
                        drawCircle(ChampionshipPalette.gold, size.minDimension * .16f)
                    }
                    if (index != labels.lastIndex) androidx.compose.foundation.Canvas(
                        Modifier.width(1.dp).height(36.dp)
                    ) { drawLine(ChampionshipPalette.antiqueGold.copy(alpha = .5f),
                        Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 1.dp.toPx()) }
                }
                Column(Modifier.padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(time, style = PaperTypography.labelLarge, color = ChampionshipPalette.antiqueGold)
                    Text(event, style = PaperTypography.titleMedium, color = LocalSudokuColors.current.ink)
                    instants.getOrNull(index)?.let { actual ->
                        Text(formatter.format(actual), style = PaperTypography.bodySmall,
                            color = LocalSudokuColors.current.inkSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ScoringEditorial() {
    val colors = LocalSudokuColors.current
    EditorialHeading("The scoring", "Speed rewards precision under pressure.")
    PaperCard(Modifier.fillMaxWidth(), containerColor = ChampionshipPalette.midnight,
        borderColor = ChampionshipPalette.antiqueGold, contentPadding = PaddingValues(16.dp)) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("MAXIMUM CHAMPIONSHIP POINTS", style = PaperTypography.labelLarge,
                color = ChampionshipPalette.gold)
            Text("200", style = PaperTypography.headlineLarge, color = ChampionshipPalette.champagne)
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.Top
            ) {
                Text("100 base points", Modifier.weight(1f), color = Color.White,
                    style = PaperTypography.titleMedium)
                Text("+", color = ChampionshipPalette.gold, style = PaperTypography.titleMedium)
                Text("Up to 100 speed bonus points", Modifier.weight(1f), color = Color.White,
                    style = PaperTypography.titleMedium)
            }
        }
    }
    EditorialNote("Speed bonus = base points × (time left ÷ time allowed). Puzzle score = base points + speed bonus. Save half the round time and earn half the base points again.")
    EditorialNote("Examples: Easy · 1:12 left → 15 + 1.80 = 16.80. Medium · 3:00 left → 30 + 6.00 = 36.00. Hard · 5:00 left → 40 + 8.00 = 48.00.")
    Text("Championship points are separate from lifetime credits. Official reward credits are shown only after results publish.",
        style = PaperTypography.bodySmall, color = colors.inkSecondary)
}

@Composable
private fun NumberedRule(number: Int, text: String) {
    val colors = LocalSudokuColors.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("%02d".format(number), style = PaperTypography.titleMedium,
            color = ChampionshipPalette.antiqueGold)
        Text(text, style = PaperTypography.bodyMedium, color = colors.ink)
    }
}

@Composable
private fun RuleSection(title: String, vararg lines: String) {
    val colors = LocalSudokuColors.current
    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = PaperTypography.labelLarge, color = ChampionshipPalette.antiqueGold)
        lines.forEach { Text(it, style = PaperTypography.bodyMedium, color = colors.ink) }
        androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(1.dp)) {
            drawLine(colors.border, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
        }
    }
}

@Composable
private fun EditorialNote(text: String) {
    Text(text, Modifier.padding(vertical = 3.dp), style = PaperTypography.bodyMedium,
        color = LocalSudokuColors.current.inkSecondary)
}
