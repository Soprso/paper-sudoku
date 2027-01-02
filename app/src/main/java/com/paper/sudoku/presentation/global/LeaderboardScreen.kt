package com.paper.sudoku.presentation.global

import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.launch
import com.paper.sudoku.util.LocalUiAudio
import com.paper.sudoku.util.Cue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Switch
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.util.rememberFeedbackController

internal fun Number.points() = "%,d".format(this)

@Composable
internal fun GlobalDestination(
    app: SudokuApplication,
    route: String,
    playerId: String?,
    settings: AppSettings,
    modifier: Modifier,
    onProfile: () -> Unit,
    onOpen: (String) -> Unit,
    vm: GlobalViewModel,
    onBack: () -> Unit
) {
    val account by app.authRepository.currentAccount.collectAsStateWithLifecycle()
    val partition by app.cloudSync.activePartition.collectAsStateWithLifecycle()
    val sync by app.cloudSync.state.collectAsStateWithLifecycle()
    val online by app.connectivityMonitor.isOnline.collectAsStateWithLifecycle(app.connectivityMonitor.isCurrentlyOnline())
    val uid = account?.uid?.takeIf { it == partition }
    val synced = sync == CloudSyncState.FullySynchronized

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
    val owned by app.settingsRepository.ownedProfile.collectAsStateWithLifecycle(null)
    // The account and the publication are independently scoped. Never match by name or list position.
    val portrait = remember(uid, state.member, owned) { ArenaPortrait.resolve(uid, state.member, owned) }
    val standing = state.standing
    val audio = LocalUiAudio.current
    LaunchedEffect(standing, status) {
        if (status == null && standing != null && route != Routes.PUBLIC_PLAYER_PROFILE &&
            vm.reachedMilestone(standing)) audio?.play(Cue.Milestone)
    }
    if (route == Routes.GLOBAL) {
        GlobalScreen(
            account != null, if (status == null) standing else null,
            status ?: standing?.let { "${it.player.name} · ${it.player.score.points()} lifetime points" }
                ?: "Choose a public name on the leaderboard to join when you’re ready.",
            if (status == null) state.rows else emptyList(), settings, onProfile, onOpen, modifier, portrait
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
    val list = key(uid, state.member) { rememberLazyListState() }
    val scope = rememberCoroutineScope()
    LazyColumn(
        modifier.fillMaxSize().paperTexture(colors),
        state = list, contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
            Text(if (profile) "Player profile" else "Hall of Fame",
                style = PaperTypography.headlineLarge, color = colors.ink)
            state.refreshNotice?.let { Text(it, color = colors.inkSecondary, style = PaperTypography.bodySmall) }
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
                    item { Box(Modifier.paperEntrance(0, 12f)) { PlayerHeader(standing, null) } }
                    item { Box(Modifier.paperEntrance(70)) { ChampionshipMedals(standing.player.id, public = true) } }
                    item { SectionLabel("Badges acquired") }
                    val badges = AchievementCatalog.all.filter { it.id in standing.player.badges }
                    if (badges.isEmpty()) item {
                        Text("No puzzle badges yet.", style = PaperTypography.bodyMedium, color = colors.inkSecondary)
                    }
                    items(badges, key = { it.id }) { badge ->
                        PaperCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                AchievementBadge(badge.id, true, Modifier.size(48.dp))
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
            if (standing != null) {
                SectionLabel("Your standing")
                Spacer(Modifier.height(8.dp))
                PlayerHeader(standing, portrait)
                Spacer(Modifier.height(8.dp))
                val mine = state.rows.indexOfFirst { it.player.id == state.member }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArenaAction("My public profile", Modifier.weight(1f)) { open(standing.player) }
                    if (mine >= 0 && status == null) ArenaAction("Jump to my rank", Modifier.weight(1f)) {
                        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                        // Header, personal panel and podium precede the paged list.
                        scope.launch { list.animateScrollToItem(3 + mine) }
                    }
                }
            }
            var privacy by rememberSaveable(uid) { mutableStateOf(false) }
            QuietActionButton(if (privacy) "Hide privacy controls" else "Participation & privacy",
                onClick = { privacy = !privacy })
            if (privacy && com.paper.sudoku.BuildConfig.PUBLIC_AVATARS_ENABLED) {
                val selected = portrait?.forPlayer(state.member)
                val sharing = standing?.player?.avatarId != null
                val canEdit = !state.loading && standing != null && (sharing || (synced && selected != null))
                Row(Modifier.fillMaxWidth().toggleable(sharing, role = Role.Switch, enabled = canEdit) {
                    vm.setAvatar(uid, state.member, if (it) selected ?: return@toggleable else null)
                }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Show my bundled avatar", Modifier.weight(1f), color = colors.ink, style = PaperTypography.titleMedium)
                    Switch(checked = sharing, onCheckedChange = null, enabled = canEdit)
                }
                state.avatarNotice?.let { Text(it, color = colors.error, style = PaperTypography.bodySmall) }
                if (!sharing && !canEdit && !state.loading) Text("Select a character in Profile and finish syncing to share it.",
                    color = colors.inkSecondary, style = PaperTypography.bodySmall)
                Text("Share your selected character on Global, your public profile and with new Battle opponents. Your Google photo stays private. Your personal card always previews your selection.",
                    style = PaperTypography.bodySmall, color = colors.inkSecondary)
            }
            if (privacy) {
                Text("Participants see your public name, grade, points, rank and earned badges. Leaving removes your public profile and keeps your private progress.",
                    style = PaperTypography.bodySmall, color = colors.inkSecondary)
                QuietActionButton("Leave leaderboard", enabled = !state.loading, onClick = { vm.leave(uid) })
            }
        }
        if (state.error != null) return@LazyColumn
        item { Podium(state.rows) { open(it.player) } }
        items(state.rows, key = { it.player.id }) { row ->
            StandingRow(row, row.player.id == state.member, Modifier.animateItem()) { open(row.player) }
        }

        if (state.more) item {
            QuietActionButton("Load more", enabled = !state.loading, onClick = { vm.next(uid) })
        }
    }
}

@Composable
internal fun JoinCard(uid: String, synced: Boolean, onRetry: () -> Unit, onJoin: (String) -> Unit) {
    var alias by rememberSaveable(uid) { mutableStateOf("") }
    PaperCard(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Join the leaderboard", style = PaperTypography.titleLarge)
            Text("Other participants will see your public name, lifetime score, grade, rank and earned badges. You can leave at any time.",
                style = PaperTypography.bodyMedium)
            SectionLabel("Personal grades · lifetime points")
            PlayerRank.entries.chunked(3).forEach { grades ->
                Row(Modifier.fillMaxWidth()) {
                    grades.forEach { rank ->
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            GradeEmblem(rank, Modifier.size(46.dp))
                            Text(rank.minScore.points(), style = PaperTypography.bodySmall)
                        }
                    }
                }
            }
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
internal fun StandingRow(row: Standing, mine: Boolean, modifier: Modifier, open: () -> Unit) {
    val colors = LocalSudokuColors.current
    val player = row.player
    PaperCard(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .clickable(role = Role.Button, onClickLabel = "Open public profile", onClick = open),
        containerColor = if (mine) colors.sageAccentSoft else colors.paperElevated,
        borderColor = if (mine) colors.sageAccent else colors.border,
        cornerRadius = 16.dp, contentPadding = PaddingValues(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box {
                RankPortrait(row, null, Modifier.size(56.dp))
                if (row.rank <= 3) Box(Modifier.align(Alignment.BottomEnd).offset(7.dp, 8.dp)) {
                    PlaceMedal(row.rank)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(player.name + if (mine) " · You" else "", style = PaperTypography.titleMedium, fontWeight = FontWeight.Bold)
                Text("#${row.rank}  ·  ${player.score.points()} pts", style = PaperTypography.titleSmall,
                    color = if (mine) colors.sageAccent else colors.ink, fontWeight = FontWeight.SemiBold)
            }
            GradeEmblem(PlayerRank.forScore(player.score), Modifier.size(48.dp))
        }
    }
}
