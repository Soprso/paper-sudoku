package com.paper.sudoku.presentation.battle

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import com.paper.sudoku.domain.game.ScoreEvent
import com.paper.sudoku.domain.game.ScoreEventType
import com.paper.sudoku.presentation.components.paperEntrance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.battle.*
import com.paper.sudoku.domain.model.*
import com.paper.sudoku.presentation.components.SudokuBoard
import com.paper.sudoku.presentation.game.*
import com.paper.sudoku.presentation.game.studio.LocalBoardShape
import com.paper.sudoku.presentation.profile.Track
import com.paper.sudoku.presentation.theme.*
import com.paper.sudoku.util.FeedbackController
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow

@Composable
private fun Competitor(person: PlayerProfile, run: Run, total: Int, modifier: Modifier,
                       rival: Boolean, compact: Boolean, leading: Boolean, open: () -> Unit) {
    val colors = LocalSudokuColors.current
    val tint = if (rival) colors.accent else violet(colors.isDark)
    val shape = RoundedCornerShape(18.dp)
    val outline by animateColorAsState(tint.copy(if (leading) .76f else .18f), tween(320), label = "Lead")
    val gap = if (compact) 5.dp else 9.dp
    Column(modifier.clip(shape).background(colors.paperElevated)
        .background(Brush.linearGradient(listOf(tint.copy(.12f), tint.copy(.02f))))
        .border(1.dp, outline, shape)
        .clickable(role = Role.Button, onClickLabel = "View profile", onClick = open)
        .padding(horizontal = gap + 2.dp, vertical = gap), verticalArrangement = Arrangement.spacedBy(gap)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            Box {
                BattleAvatar(person.avatarId, Modifier.size(if (compact) 36.dp else 48.dp)
                    .border(2.dp, outline, CircleShape).padding(3.dp), person.name)
                androidx.compose.animation.AnimatedVisibility(leading, Modifier.align(Alignment.BottomEnd),
                    enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut()) {
                    Icon(Icons.Outlined.EmojiEvents, "Leading", Modifier.size(18.dp)
                        .background(colors.paperElevated, CircleShape).padding(1.dp), tint = tint)
                }
            }
            Column(Modifier.weight(1f)) {
                Text(person.name.ifBlank { if (rival) "Opponent" else "You" },
                    style = PaperTypography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                AnimatedContent(run.score, transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInVertically(tween(220)) { direction * it / 2 } + fadeIn(tween(160))) togetherWith
                        (slideOutVertically(tween(150)) { -direction * it / 2 } + fadeOut(tween(120)))
                }, label = "Score") {
                    Text("$it", style = if (compact) PaperTypography.titleLarge else PaperTypography.headlineSmall,
                        fontWeight = FontWeight.Bold, maxLines = 1, color = if (it < 0) colors.error else tint)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.weight(1f).progressSemantics(run.correct.toFloat() / total)) {
                Track(run.correct.toFloat() / total, tint)
            }
            Text(if (run.done) "Solved" else "${run.correct}/$total", style = PaperTypography.labelSmall,
                color = if (run.done) colors.correct else colors.inkSecondary)
        }
    }
}

internal fun battleTime(seconds: Long) = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

@Composable
internal fun Arena(vm: BattleViewModel, settings: AppSettings, feedback: FeedbackController,
    foreground: Boolean, finalSweep: (Boolean) -> Unit, surrender: () -> Unit) {
    val colors = LocalSudokuColors.current
    val context = LocalContext.current
    val board = requireNotNull(vm.engine)
    val effects = rememberCompletionEffects(board)
    val audible by rememberUpdatedState(foreground && settings.soundEnabled)
    var inspecting by remember { mutableStateOf<Boolean?>(null) }
    fun inspect(rival: Boolean) {
        feedback.soft(false, settings.hapticsEnabled)
        feedback.battleTick(audible, 1.15f)
        inspecting = rival
    }
    inspecting?.let { rival ->
        if (vm.stage == Stage.ACTIVE) PlayerSheet(vm, rival) { inspecting = null }
    }
    val seen = remember(board) { mutableSetOf<String>() }
    // There are at most 27 section closures per player, even under rapid input.
    val events = remember(board) { MutableSharedFlow<LineCompletionEvent>(extraBufferCapacity = 27) }
    LaunchedEffect(board, foreground) {
        if (!foreground) {
            effects.flourish = null
            return@LaunchedEffect
        }
        events.collect { event ->
            event.takeUnseen(seen)?.let { accepted ->
                effects.play(accepted, feedback, { audible }) { finalSweep(false) }
            }
        }
    }
    var mistake by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val error = mistake?.first
    LaunchedEffect(mistake) {
        if (mistake != null) { delay(620); mistake = null }
    }
    val cells = remember(vm.mine, vm.notes, error) {
        board.grid(vm.mine).mapIndexed { i, digit ->
            val given = board.clues[i] != '0'
            SudokuCell(i / 9, i % 9, digit.digitToInt(), given, locked = !given && digit != '0',
                isError = error == i, notes = if (digit == '0') vm.notes[i].orEmpty() else emptySet())
        }
    }
    val state = GameUiState(isLoading = false, cells = cells, selectedIndex = vm.selected,
        highlightedNumber = vm.selected?.let { cells[it].value } ?: 0, pencilMode = vm.pencil, canUndo = vm.canUndo)
    val locked: () -> Unit = { Toast.makeText(context, BATTLE_LOCK, Toast.LENGTH_SHORT).show() }
    BoxWithConstraints(Modifier.fillMaxSize().paperEntrance()) {
        val sizing = gameplaySizing(maxWidth, maxHeight)
        val landscape = maxWidth > maxHeight
        val compact = landscape || maxHeight - maxWidth < 340.dp || maxWidth < 320.dp ||
            androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
        val header = @Composable {
            val sec = (vm.remaining + 999)/1000
            val clockInk by animateColorAsState(if (sec <= 20) colors.error else colors.ink, label = "Time warning")
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (vm.held > 0) Icon(Icons.Outlined.EmojiEvents, "Prize pool", Modifier.size(21.dp), tint = colors.hint)
                    Text(if (vm.held > 0) "${vm.held * 2} pts" else "Practice",
                        style = PaperTypography.labelLarge, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Row(Modifier.background(clockInk.copy(.07f), CircleShape).padding(horizontal = 12.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Outlined.Timer, "Time left", Modifier.size(19.dp), tint = clockInk)
                    Text(battleTime(sec), style = PaperTypography.titleLarge.copy(fontFeatureSettings = "tnum"),
                        color = clockInk, fontWeight = FontWeight.Bold)
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    if (vm.stage != Stage.ACTIVE) TextButton({ finalSweep(false) }) { Text("Skip") }
                    else if (compact) IconButton(surrender) { Icon(Icons.Outlined.Flag, "Surrender", tint = colors.error) }
                    else TextButton(surrender, contentPadding = PaddingValues(2.dp)) {
                        Icon(Icons.Outlined.Flag, null, Modifier.size(17.dp), tint = colors.error)
                        Text(" Surrender", color = colors.error, style = PaperTypography.labelMedium)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Competitor(vm.profile, vm.mine, board.total, Modifier.weight(1f), false, compact,
                    leading = vm.mine.score > vm.other.score) { inspect(false) }
                Competitor(vm.opponent, vm.other, board.total, Modifier.weight(1f), true, compact,
                    leading = vm.other.score > vm.mine.score) { inspect(true) }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = if (compact) 2.dp else 7.dp), contentAlignment = Alignment.Center) {
                    val lead = vm.mine.score - vm.other.score
                    val status = when {
                        vm.disconnected -> "Reconnecting"
                        vm.mine.done -> "Solved ✓ Waiting"
                        vm.other.done -> "Opponent solved"
                        vm.quiet && vm.skill == null -> "No recent moves"
                        board.total - vm.mine.correct <= 3 -> "Almost there!"
                        sec <= 30 -> "Final stretch!"
                        vm.mine.sequence == 0 && vm.other.sequence == 0 ->
                            if (vm.skill == null) "Online player" else "Computer opponent"
                        lead == 0 -> "Neck and neck"
                        lead > 0 -> "Leading by $lead"
                        lead >= -25 -> "Just ${-lead} behind · Within reach!"
                        else -> "${board.total - vm.mine.correct} to go · One cell at a time"
                    }
                    Crossfade(status, animationSpec = tween(200), label = "Match feedback") {
                        Text(it, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = PaperTypography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (lead > 0) violet(colors.isDark) else colors.inkSecondary)
                    }
                }
            if (vm.message.isNotBlank()) TextButton(vm::retry, enabled = !vm.busy) { Text(vm.message) }
        }
        val grid = @Composable { modifier: Modifier ->
            BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
                val side = with(androidx.compose.ui.platform.LocalDensity.current) {
                    (minOf(constraints.maxWidth, constraints.maxHeight) / 9 * 9).toDp()
                }
                Box(Modifier.size(side)) {
                    CompositionLocalProvider(LocalBoardShape provides RectangleShape) {
                        SudokuBoard(cells, state.selectedIndex, state.highlightedNumber, settings.highlightMatchingNumbers,
                            settings.highlightMistakes, false, setOfNotNull(error), emptySet(), onCellClick = vm::select,
                            lineGlow = effects.glow, lineScale = effects.scale, manualEntry = vm.selected,
                            scorePopups = effects.popups,
                            onScorePopupFinished = { id -> effects.popups.removeAll { it.id == id } })
                    }
                    effects.flourish?.let { BoardFlourish(it) }
                    mistake?.let { move -> key(move) { MistakeStamp(move.first) } }
                }
            }
        }
        val controls = @Composable {
            ToolsRow(state, vm::undoNote, vm::erase, vm::toggleNotes, locked, sizing, locked,
                SightAction("🔒", locked), battle = true)
            Spacer(Modifier.height(8.dp))
            NumberPad(state, { digit ->
                val change = vm.number(digit, settings.autoRemoveConflictingNotes)
                if (change != 0) {
                    val index = requireNotNull(vm.selected)
                    if (change < 0) {
                        mistake = index to vm.mine.sequence
                        feedback.battleTick(audible, .58f)
                        feedback.error(audible, settings.hapticsEnabled)
                    } else {
                        mistake = null
                        feedback.correctEntry(audible)
                        if (vm.mine.done) feedback.success(audible, settings.hapticsEnabled)
                        else feedback.tap(audible, settings.hapticsEnabled)
                        effects.show(ScoreEvent("entry:$index", "battle", 10, ScoreEventType.CORRECT_ENTRY, sourceCell = index))
                        if (change > 10) {
                            val event = battleCompletion("battle", index, board.grid(vm.mine), vm.mine.done)
                            if (event.celebrateBoard) finalSweep(true)
                            events.tryEmit(event)
                        }
                    }
                } else if (vm.pencil) feedback.soft(settings.soundEnabled, settings.hapticsEnabled)
            }, sizing)
        }
        if (landscape) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            grid(Modifier.weight(1f).fillMaxHeight())
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { header(); controls() }
        } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            header(); grid(Modifier.weight(1f).fillMaxWidth()); Spacer(Modifier.height(8.dp)); controls()
        }
    }
}

@Composable private fun MistakeStamp(index: Int) {
    val colors = LocalSudokuColors.current
    val ink = colors.error
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(580, easing = LinearEasing)) }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.layout { measurable, bounds ->
            val stamp = measurable.measure(bounds)
            val cell = bounds.maxWidth / 9
            val x = (index % 9 * cell + (cell - stamp.width) / 2).coerceIn(0, bounds.maxWidth - stamp.width)
            val row = index / 9
            val y = if (row < 4) (row + 1) * cell else row * cell - stamp.height
            layout(bounds.maxWidth, bounds.maxHeight) {
                stamp.place(x, y.coerceIn(0, bounds.maxHeight - stamp.height))
            }
        }.graphicsLayer {
            val p = progress.value
            translationY = (if (index < 36) 1 else -1) * 8.dp.toPx() * p
            scaleX = .92f + .08f * (p * 6).coerceAtMost(1f)
            scaleY = scaleX
        }.background(colors.paperElevated, RoundedCornerShape(12.dp))
            .border(1.dp, ink, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 3.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("−20", style = PaperTypography.titleMedium, color = ink, fontWeight = FontWeight.Bold)
        }
    }
}
