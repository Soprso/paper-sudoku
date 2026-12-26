package com.paper.sudoku.presentation.global

import com.paper.sudoku.presentation.components.LocalUpdates
import com.paper.sudoku.presentation.components.readOnView
import com.paper.sudoku.presentation.components.UpdateDot
import com.paper.sudoku.presentation.components.paperEntrance
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.MilitaryTech
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.global.Standing
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.util.rememberFeedbackController

internal data class GlobalCard(
    val route: String,
    val title: String,
    val description: String,
    val icon: ImageVector
)

internal val globalCards = listOf(
    GlobalCard(
        Routes.LEADERBOARDS, "Leaderboards",
        "See where you stand among Sudoku players worldwide.", Icons.Outlined.EmojiEvents
    ),
    GlobalCard(
        Routes.WEEKLY_CONTEST, "Weekly Contest",
        "Four puzzles. One weekly challenge. Prove your skills.", Icons.Outlined.CalendarMonth
    ),
    GlobalCard(
        Routes.TOURNAMENTS, "Tournaments",
        "Join special events and compete for recognition.", Icons.Outlined.MilitaryTech
    )
)

@Composable
internal fun GlobalScreen(
    signedIn: Boolean,
    standing: Standing?,
    summary: String,
    settings: AppSettings,
    onProfile: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    fun tap() = feedback.tap(settings.soundEnabled, settings.hapticsEnabled)

    Column(
        modifier.fillMaxSize().paperTexture(colors).verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Global 🌍", style = PaperTypography.headlineLarge, color = colors.ink)
            Text(
                "Your place to compete, climb and achieve.",
                style = PaperTypography.bodyMedium, color = colors.inkSecondary
            )
        }
        globalCards.forEach { card ->
            val wash = when (card.route) {
                Routes.LEADERBOARDS -> colors.hintWash
                Routes.WEEKLY_CONTEST -> colors.sageAccentSoft
                else -> colors.accentSoft
            }
            PaperCard(
                cornerRadius = 10.dp,
                modifier = Modifier.fillMaxWidth().paperEntrance().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) {
                    tap()
                    onOpen(card.route)
                },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        card.icon, contentDescription = null, tint = colors.ink,
                        modifier = Modifier.size(46.dp).background(wash, CircleShape).padding(9.dp)
                    )
                    Column(
                        Modifier.weight(1f).padding(start = 12.dp, end = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(card.title, style = PaperTypography.titleLarge, color = colors.ink)
                        Text(card.description, style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    }
                    UpdateDot(card.route == Routes.WEEKLY_CONTEST && LocalUpdates.current.global, "Weekly Contest")
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = colors.inkSecondary)
                }
            }
        }
        PaperCard(
            Modifier.fillMaxWidth(),
            containerColor = colors.sageAccentSoft,
            contentPadding = PaddingValues(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(standing?.let { "Rank #${it.rank}  ·  Grade ${it.player.grade}" }
                    ?: "Your global journey starts here.", style = PaperTypography.titleMedium)
                Text(
                    if (signedIn) summary
                    else "You’re welcome to explore as a guest. Sign in to join the leaderboard.",
                    style = PaperTypography.bodySmall, color = colors.inkSecondary
                )
                if (standing != null) {
                    QuietActionButton("View my public profile", onClick = {
                        tap()
                        onOpen(Routes.publicPlayer(standing.player.id))
                    })
                } else if (!signedIn) {
                    QuietActionButton("Sign in from Profile", onClick = {
                        tap()
                        onProfile()
                    }, modifier = Modifier.align(Alignment.CenterHorizontally))
                }
            }
        }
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
