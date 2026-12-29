package com.paper.sudoku.presentation.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paper.sudoku.presentation.battle.Swords
import com.paper.sudoku.presentation.components.paperPress
import com.paper.sudoku.presentation.theme.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun BattlePair(daily: DailyUi?, date: LocalDate, play: () -> Unit, battle: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val glow = homeLight(battle = true)
        for (right in listOf(false, true)) {
            val tone = if (right) HomeTone.Violet else HomeTone.Gold
            val source = remember { MutableInteractionSource() }
            val pressed by source.collectIsPressedAsState()
            HomeCard(tone, Modifier.weight(1f).fillMaxHeight().heightIn(min = 82.dp)
                .then(if (right) glow.frame else Modifier)
                .clickable(source, null, enabled = right || daily != null, role = Role.Button,
                    onClick = if (right) battle else play).paperPress(pressed, .983f), PaddingValues(10.dp)) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (right) { Swords(Modifier.size(19.dp)); Spacer(Modifier.width(6.dp)) }
                        Text(if (right) "Battle" else "Daily Challenge", style = PaperTypography.titleMedium)
                    }
                    Text(if (right) "Quick Match · Friends" else date.format(DateTimeFormatter.ofPattern("MMM d")) +
                        when { daily == null -> ""; daily.completed -> " · Solved ✓"; daily.inProgress -> " · ${(daily.progress * 100).toInt()}%";
                            else -> " · ${daily.difficulty.displayName}" }, style = PaperTypography.bodySmall, color = homeSupportingInk())
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(when { right -> "Play Now →"; daily == null -> "Loading…"; daily.completed -> "Review →";
                            daily.inProgress -> "Continue →"; else -> "Play →" }, Modifier.weight(1f),
                            style = PaperTypography.labelLarge, color = tone.foreground())
                        if (right) NewRibbon(glow.pulse)
                    }
                }
            }
        }
    }
}
