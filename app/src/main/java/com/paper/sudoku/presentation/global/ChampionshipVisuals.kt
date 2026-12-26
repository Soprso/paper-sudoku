package com.paper.sudoku.presentation.global

import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.paperEntrance
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.paper.sudoku.data.championship.Event
import com.paper.sudoku.data.championship.Phase
import com.paper.sudoku.domain.championship.ChampionshipMedal
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import java.time.Duration
import java.time.Instant

internal object ChampionshipPalette {
    val gold = Color(0xFFD6B875)
    val antiqueGold = Color(0xFFA98745)
    val champagne = Color(0xFFF3E5C3)
    val silver = Color(0xFFBFC8D4)
    val bronze = Color(0xFFB77C50)
    val midnight = Color(0xFF18212F)
}

@Composable
internal fun ChampionshipCountdown(
    target: Instant,
    serverNow: Instant,
    label: String,
    modifier: Modifier = Modifier
) {
    val anchor = remember(target, serverNow) { SystemClock.elapsedRealtime() }
    var elapsed by remember(target, serverNow) { mutableLongStateOf(anchor) }
    LaunchedEffect(target, serverNow) {
        while (true) {
            elapsed = SystemClock.elapsedRealtime()
            if (target.toEpochMilli() - serverNow.toEpochMilli() - (elapsed - anchor) <= 0) break
            kotlinx.coroutines.delay(1000)
        }
    }
    val remaining = (target.toEpochMilli() - serverNow.toEpochMilli() -
        (elapsed - anchor)).coerceAtLeast(0)
    val seconds = (remaining / 1000).toInt()
    val days = seconds / 86400
    val hours = seconds / 3600 % 24
    val minutes = seconds / 60 % 60
    val secs = seconds % 60
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label.uppercase(), style = PaperTypography.labelSmall,
            color = LocalSudokuColors.current.inkSecondary)
        AnimatedContent(targetState = seconds, label = "championship countdown") { currentSeconds ->
            val currentDays = currentSeconds / 86400
            val currentHours = currentSeconds / 3600 % 24
            val currentMinutes = currentSeconds / 60 % 60
            val currentSecs = currentSeconds % 60
            Text(if (currentDays > 0) "%02d  %02d:%02d:%02d".format(
                currentDays, currentHours, currentMinutes, currentSecs)
                else "%02d:%02d:%02d".format(currentHours, currentMinutes, currentSecs),
                style = PaperTypography.headlineMedium, color = ChampionshipPalette.gold)
        }
        Text(if (days > 0) "days   hours   min   sec" else "hours   min   sec",
            style = PaperTypography.labelSmall, color = LocalSudokuColors.current.inkFaint)
    }
}

@Composable
internal fun ChampionshipSeatProgress(event: Event, onDark: Boolean = false) {
    val colors = LocalSudokuColors.current
    val progress by animateFloatAsState(
        (event.reservedSeats.toFloat() / event.capacity.toFloat()).coerceIn(0f, 1f),
        label = "seat progress"
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${event.reservedSeats} / ${event.capacity} seats reserved",
                style = PaperTypography.titleMedium,
                color = if (onDark) Color.White else colors.ink)
            Text(if (event.soldOut) "REGISTRATION FULL" else "${event.remainingSeats} remaining",
                style = PaperTypography.labelLarge,
                color = if (event.soldOut) colors.error else ChampionshipPalette.antiqueGold)
        }
        LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().height(8.dp)
            .clip(RoundedCornerShape(8.dp)), color = ChampionshipPalette.gold)
        Text("FREE ENTRY · FIRST COME, FIRST SERVED", style = PaperTypography.labelSmall,
            color = if (onDark) ChampionshipPalette.silver else colors.inkSecondary)
    }
}

@Composable
internal fun ChampionshipStatusCard(title: String, body: String, modifier: Modifier = Modifier) {
    PaperCard(modifier.fillMaxWidth(), cornerRadius = 10.dp, containerColor = LocalSudokuColors.current.paperElevated,
        borderColor = ChampionshipPalette.antiqueGold, contentPadding = PaddingValues(14.dp)) {
        Text(title, style = PaperTypography.titleMedium, color = ChampionshipPalette.antiqueGold)
        Spacer(Modifier.height(4.dp))
        Text(body, style = PaperTypography.bodyMedium, color = LocalSudokuColors.current.inkSecondary)
    }
}

@Composable
internal fun ChampionshipRegistrationCard(
    event: Event,
    registered: Boolean = false,
    alias: String? = null,
    onRegister: @Composable () -> Unit
) {
    PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, containerColor = ChampionshipPalette.midnight,
        borderColor = ChampionshipPalette.antiqueGold, contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (registered) {
                Text("SEAT RESERVED", style = PaperTypography.labelLarge,
                    color = ChampionshipPalette.gold)
                Text(listOfNotNull(event.id, alias).joinToString(" · "),
                    style = PaperTypography.bodyMedium, color = ChampionshipPalette.silver)
                ChampionshipCountdown(event.opens, event.serverNow, "Competition opens in")
                onRegister()
            } else {
                Text(if (event.soldOut) "REGISTRATION FULL" else "REGISTRATION OPEN",
                    style = PaperTypography.labelLarge, color = ChampionshipPalette.gold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${event.reservedSeats} reserved", style = PaperTypography.titleMedium,
                        color = Color.White)
                    Text("${event.remainingSeats} remaining", style = PaperTypography.bodyMedium,
                        color = ChampionshipPalette.silver)
                }
                ChampionshipSeatProgress(event, onDark = true)
                Text("FREE ENTRY · FIRST COME, FIRST SERVED",
                    style = PaperTypography.labelLarge, color = ChampionshipPalette.champagne)
                if (event.soldOut) {
                    ChampionshipActionButton("Registration full", {}, Modifier.fillMaxWidth(), enabled = false)
                } else onRegister()
            }
        }
    }
}

@Composable
internal fun ChampionshipActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 52.dp),
        enabled = enabled,
        shape = SmallActionShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = ChampionshipPalette.gold,
            contentColor = ChampionshipPalette.midnight,
            disabledContainerColor = ChampionshipPalette.gold.copy(alpha = .35f),
            disabledContentColor = ChampionshipPalette.midnight.copy(alpha = .65f)
        )
    ) {
        Text(text, style = PaperTypography.labelLarge)
    }
}

@Composable
internal fun ChampionshipRoundCard(
    number: Int,
    round: com.paper.sudoku.domain.championship.Round,
    status: String,
    action: String,
    enabled: Boolean,
    onClick: () -> Unit,
    prominent: Boolean = false
) {
    val colors = LocalSudokuColors.current
    PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, borderColor = if (prominent)
        ChampionshipPalette.antiqueGold else colors.border,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("%02d".format(number), style = PaperTypography.titleLarge,
                    color = ChampionshipPalette.antiqueGold)
                Column(Modifier.weight(1f)) {
                    Text(round.difficulty.toString().uppercase(), style = PaperTypography.labelSmall,
                        color = colors.inkSecondary)
                    Text(round.label, style = PaperTypography.titleMedium)
                }
                Text(status, style = PaperTypography.labelSmall,
                    color = if (prominent) ChampionshipPalette.antiqueGold else colors.inkSecondary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${round.minutes} minutes", style = PaperTypography.bodySmall,
                    color = colors.inkSecondary)
                Text("${round.base} base points", style = PaperTypography.bodySmall,
                    color = colors.inkSecondary)
            }
            PrimaryActionButton(action, onClick, Modifier.fillMaxWidth(), enabled = enabled)
        }
    }
}

@Composable
internal fun ChampionshipPaperHeader(
    eventDate: String,
    participant: String,
    closing: String,
    confirmed: Int,
    localPreview: Boolean = false
) {
    PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 10.dp, containerColor = ChampionshipPalette.midnight,
        borderColor = ChampionshipPalette.antiqueGold, contentPadding = PaddingValues(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Text(if (localPreview) "LOCAL SIMULATION · NOT OFFICIAL" else "SATURDAY CHAMPIONSHIP",
                style = PaperTypography.labelLarge, color = ChampionshipPalette.gold)
            Text("Official question paper", style = PaperTypography.headlineMedium,
                color = Color.White)
            Text("EVENT DATE · $eventDate", style = PaperTypography.bodyMedium,
                color = ChampionshipPalette.champagne)
            Text("PARTICIPANT · $participant", style = PaperTypography.labelSmall,
                color = ChampionshipPalette.silver)
            Text("GLOBAL CLOSING · $closing", style = PaperTypography.titleMedium,
                color = ChampionshipPalette.gold)
            Text("$confirmed of 4 submissions confirmed", style = PaperTypography.titleMedium,
                color = Color.White)
            LinearProgressIndicator({ confirmed.coerceIn(0, 4) / 4f },
                Modifier.fillMaxWidth().height(7.dp), color = ChampionshipPalette.gold)
        }
    }
}
