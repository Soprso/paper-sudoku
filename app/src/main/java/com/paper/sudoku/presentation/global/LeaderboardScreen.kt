package com.paper.sudoku.presentation.global

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.domain.achievements.AchievementCatalog
import com.paper.sudoku.domain.achievements.PlayerRank
import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.Standing
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.navigation.Routes
import com.paper.sudoku.presentation.profile.AchievementBadge
import com.paper.sudoku.presentation.profile.ChampionshipMedals
import com.paper.sudoku.presentation.profile.achievementTier
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.util.rememberFeedbackController

private fun Number.points() = "%,d".format(this)

@Composable
internal fun GlobalDestination(
    app: SudokuApplication,
    route: String,
    playerId: String?,
    settings: AppSettings,
    modifier: Modifier,
    onProfile: () -> Unit,
    onOpen: (String) -> Unit,
    onBack: () -> Unit
) {
    val account by app.authRepository.currentAccount.collectAsStateWithLifecycle()
    val partition by app.cloudSync.activePartition.collectAsStateWithLifecycle()
    val sync by app.cloudSync.state.collectAsStateWithLifecycle()
    val online by app.connectivityMonitor.isOnline.collectAsStateWithLifecycle(app.connectivityMonitor.isCurrentlyOnline())
    val uid = account?.uid?.takeIf { it == partition }
    val synced = sync == CloudSyncState.FullySynchronized
    val vm: GlobalViewModel = viewModel()
    LaunchedEffect(uid, online, synced) {
        if (uid == null || online && (synced || vm.state.owner != uid || vm.state.error != null)) {
            vm.load(uid, route, playerId)
        }
    }
    val state = vm.state.takeIf { it.owner == uid } ?: GlobalState(loading = true)
    val status = when {
        account == null -> "Sign in from Profile to join the leaderboard."
        uid == null -> "Opening your account…"
        !online -> "You’re offline. Reconnect to see current rankings."
        state.loading -> "Checking the leaderboard…"
        state.error != null -> state.error
        else -> null
    }
    val standing = state.standing
    if (route == Routes.GLOBAL) {
        GlobalScreen(
            account != null, if (status == null) standing else null,
            status ?: standing?.let { "${it.player.name} · ${it.player.score.points()} lifetime points" }
                ?: "Open Leaderboards to choose a public name and join when you’re ready.",
            settings, onProfile, onOpen, modifier
        )
        return
    }
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    val profile = route == Routes.PUBLIC_PLAYER_PROFILE
    fun open(player: PublicPlayer) {
        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
        onOpen(Routes.publicPlayer(player.id))
    }
    LazyColumn(
        modifier.fillMaxSize().paperTexture(colors),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                QuietActionButton("← Back", onClick = onBack)
                if (uid != null && online) {
                    QuietActionButton("Refresh", enabled = !state.loading, onClick = {
                        vm.load(uid, route, playerId, retry = synced && !profile)
                    })
                }
            }
            Text(if (profile) "Player profile" else "Leaderboards",
                style = PaperTypography.headlineLarge, color = colors.ink)
            if (!profile) Text("Lifetime points · Equal scores share a rank.",
                style = PaperTypography.bodyMedium, color = colors.inkSecondary)
        }
        if (status != null) item {
            Text(status, color = colors.inkSecondary, style = PaperTypography.bodyMedium)
            if (account == null) QuietActionButton("Go to Profile", onClick = onProfile)
        }
        if (uid == null || !online) return@LazyColumn
        if (state.member == null) {
            if (status == null) item {
                if (profile) {
                    Text("Public profiles are available to leaderboard participants.", color = colors.ink)
                } else {
                    JoinCard(uid, synced, onRetry = { app.cloudSync.retry() }) { vm.join(uid, it) }
                }
            }
            return@LazyColumn
        }
        if (profile) {
            if (status == null) {
                if (standing == null) item {
                    Text("This player’s profile is no longer available.", color = colors.ink)
                } else {
                    item { PlayerHeader(standing) }
                    item { ChampionshipMedals(standing.player.id, public = true) }
                    item { SectionLabel("Badges acquired") }
                    val badges = AchievementCatalog.all.filter { it.id in standing.player.badges }
                    if (badges.isEmpty()) item {
                        Text("No puzzle badges yet.", style = PaperTypography.bodyMedium, color = colors.inkSecondary)
                    }
                    items(badges, key = { it.id }) { badge ->
                        PaperCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AchievementBadge(badge.icon, colors.accent, true, Modifier.size(48.dp), achievementTier(badge))
                                Spacer(Modifier.width(12.dp))
                                Text(badge.name, style = PaperTypography.titleMedium)
                            }
                        }
                    }
                }
            }
            return@LazyColumn
        }
        item {
            PaperCard(Modifier.fillMaxWidth().paperEntrance(), cornerRadius = 6.dp, containerColor = colors.sageAccentSoft,
                contentPadding = PaddingValues(14.dp)) {
                Column {
                    if (standing != null) {
                        Text("Your rank #${standing.rank}  ·  Grade ${standing.player.grade}",
                            style = PaperTypography.titleMedium)
                        Text("${standing.player.name} · ${standing.player.score.points()} points",
                            style = PaperTypography.bodyMedium)
                        QuietActionButton("My public profile", onClick = { open(standing.player) })
                    }
                    Text("Leaving removes your public profile and keeps your private progress.",
                        style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    QuietActionButton("Leave leaderboard", enabled = !state.loading, onClick = { vm.leave(uid) })
                }
            }
        }
        if (state.error != null) return@LazyColumn
        items(state.rows, key = { it.player.id }) { row ->
            val player = row.player
            val mine = player.id == state.member
            PaperCard(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { open(player) },
                containerColor = if (mine) colors.accentSoft else colors.paperElevated,
                contentPadding = PaddingValues(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("#${row.rank}", style = PaperTypography.titleMedium, color = colors.accent)
                    Column(Modifier.weight(1f)) {
                        Text(player.name + if (mine) " (you)" else "", style = PaperTypography.titleMedium)
                        Text("Grade ${player.grade}", style = PaperTypography.bodySmall, color = colors.inkSecondary)
                    }
                    Text(player.score.points(), style = PaperTypography.titleMedium)
                }
            }
        }
        if (!state.loading && state.rows.none { it.player.id != state.member }) item {
            Text("You’re first here! Other players will appear as they join.",
                style = PaperTypography.bodyMedium, color = colors.inkSecondary)
        }
        if (state.more) item {
            QuietActionButton("Load more", enabled = !state.loading, onClick = { vm.next(uid) })
        }
    }
}

@Composable
private fun JoinCard(uid: String, synced: Boolean, onRetry: () -> Unit, onJoin: (String) -> Unit) {
    var alias by rememberSaveable(uid) { mutableStateOf("") }
    PaperCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Join the leaderboard", style = PaperTypography.titleLarge)
            Text("Other participants will see your public name, lifetime score, grade, rank and earned badges. You can leave at any time.",
                style = PaperTypography.bodyMedium)
            Text("Grade starts at: " + PlayerRank.entries.joinToString(" · ") { "${it.letter} ${it.minScore.points()}" },
                style = PaperTypography.bodySmall)
            OutlinedTextField(
                value = alias, onValueChange = { alias = it.take(24) }, singleLine = true,
                label = { Text("Public name") }, modifier = Modifier.fillMaxWidth(),
                supportingText = { Text("Use a nickname, not contact details. Letters, numbers, spaces, ' - _") }
            )
            if (synced) {
                PrimaryActionButton("Join leaderboard", onClick = { onJoin(alias.trim()) },
                    enabled = PublicPlayer.validName(alias.trim()) && alias.trim() != uid)
            } else {
                Text("Finish syncing your account before joining. Check Profile for any import choices.",
                    style = PaperTypography.bodySmall)
                QuietActionButton("Retry sync", onClick = onRetry)
            }
        }
    }
}

@Composable
private fun PlayerHeader(standing: Standing) {
    val colors = LocalSudokuColors.current
    val player = standing.player
    PaperCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(60.dp).background(colors.sageAccentSoft, CircleShape), contentAlignment = Alignment.Center) {
                Text(player.name.take(1).uppercase(), style = PaperTypography.headlineMedium)
            }
            Text(player.name, style = PaperTypography.headlineMedium)
            Text("Global rank #${standing.rank}  ·  Grade ${player.grade}", style = PaperTypography.titleMedium)
            Text("${player.score.points()} lifetime points", style = PaperTypography.bodyMedium)
        }
    }
}
