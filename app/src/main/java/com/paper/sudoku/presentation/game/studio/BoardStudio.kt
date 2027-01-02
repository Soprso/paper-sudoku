package com.paper.sudoku.presentation.game.studio

import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.PaperDialogShape
import com.paper.sudoku.presentation.components.paperSelection
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.BoardGeometry
import androidx.compose.animation.animateColorAsState
import com.paper.sudoku.util.LocalUiAudio
import com.paper.sudoku.util.Cue
import com.paper.sudoku.domain.model.BoardShape
import com.paper.sudoku.domain.model.BoardStudioPreferences
import com.paper.sudoku.domain.model.BoardWallpaper
import com.paper.sudoku.presentation.game.GameViewModel
import com.paper.sudoku.presentation.game.RewardedHintAdManager
import com.paper.sudoku.presentation.theme.HandwrittenFamily
import com.paper.sudoku.presentation.theme.LocalDifficultyColors
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

private val roundedBoard = RoundedCornerShape(16.dp)
internal val LocalBoardShape = compositionLocalOf<Shape> { roundedBoard }

@Composable
internal fun BoardStudioHost(viewModel: GameViewModel, game: @Composable (RewardedHintAdManager) -> Unit) {
    val context = LocalContext.current.applicationContext
    val ads = remember(context) { RewardedHintAdManager(context) }
    DisposableEffect(ads) {
        ads.preload()
        onDispose { ads.release() }
    }
    val owner by viewModel.studioOwner.collectAsStateWithLifecycle()
    val cached by viewModel.boardStudio.collectAsStateWithLifecycle()
    val prefs = cached.takeIf { it.owner == owner } ?: BoardStudioPreferences(owner = owner)
    val open by viewModel.boardStudioOpen.collectAsStateWithLifecycle()
    val theme = LocalSudokuColors.current
    val palette = BoardSkinRegistry[prefs.skin].resolve(theme.isDark)
    CompositionLocalProvider(
        LocalBoardWallpaper provides prefs.wallpaper,
        LocalBoardShape provides if (prefs.shape == BoardShape.SQUARE) RectangleShape else roundedBoard,
        LocalBoardPalette provides palette,
        LocalSudokuColors provides palette.colors,
        LocalDifficultyColors provides palette.difficulty
    ) { game(ads) }
    if (open) key(owner) {
        val gameState by viewModel.state.collectAsStateWithLifecycle()
        val client = (context as SudokuApplication).cosmetics
        val guest = owner == PartitionIds.GUEST
        val cosmeticAds = remember(context) {
            if (guest) ads else RewardedHintAdManager(context, BuildConfig.COSMETIC_AD_UNIT_ID)
        }
        DisposableEffect(cosmeticAds) {
            if (!guest) cosmeticAds.preload()
            onDispose { if (!guest) cosmeticAds.release() }
        }
        val scope = rememberCoroutineScope()
        val notice by viewModel.boardStudioNotice.collectAsStateWithLifecycle()
        val earned by viewModel.earnedSkins.collectAsStateWithLifecycle()
        val earnedWallpapers by viewModel.earnedWallpapers.collectAsStateWithLifecycle()
        val success by viewModel.wallpaperUnlocked.collectAsStateWithLifecycle(minActiveState = Lifecycle.State.RESUMED)
        LaunchedEffect(success) {
            val id = success ?: return@LaunchedEffect
            delay(2600)
            viewModel.clearWallpaperSuccess(id)
        }
        val activity = LocalActivity.current
        val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
        fun watch(purpose: RewardedHintAdManager.Purpose) {
            scope.launch {
                viewModel.showCosmetic(owner, purpose, client, cosmeticAds.ready()) { callbacks, nonce ->
                    if (lifecycle.currentState == Lifecycle.State.RESUMED)
                        cosmeticAds.show(activity, callbacks, nonce)
                    else callbacks.onFailed()
                }
            }
        }
        var offer by rememberSaveable { mutableStateOf<BoardSkinId?>(null) }
        var wallpaperOffer by rememberSaveable { mutableStateOf<BoardWallpaper?>(null) }
        val available = if (guest) prefs.copy(unlocked = prefs.unlocked + earned,
            unlockedWallpapers = prefs.unlockedWallpapers + earnedWallpapers) else prefs
        BoardStudioSelector(available, notice, success?.takeIf { it in available.unlockedWallpapers }, { id ->
            if (id.storageKey in prefs.verifying) viewModel.retryVerification(client)
            else if (available.locked(id)) offer = id else viewModel.selectBoardSkin(id)
        }, viewModel::selectBoardShape, { id ->
            if (id.storageKey in prefs.verifying) viewModel.retryVerification(client)
            else if (available.locked(id)) wallpaperOffer = id else viewModel.selectBoardWallpaper(id)
        }, viewModel::closeBoardStudio, gameState.geometry)
        wallpaperOffer?.takeIf { available.locked(it) }?.let { id ->
            LaunchedEffect(id) { cosmeticAds.prepareForOffer() }
            WallpaperUnlockDialog(id, cancel = { wallpaperOffer = null }) {
                wallpaperOffer = null
                watch(RewardedHintAdManager.Purpose.Wallpaper(id))
            }
        }
        offer?.takeIf { available.locked(it) }?.let { id ->
            LaunchedEffect(id) { cosmeticAds.prepareForOffer() }
            AlertDialog(shape = PaperDialogShape,
                onDismissRequest = { offer = null },
                title = { Text("Unlock ${BoardSkinRegistry[id].name}") },
                text = { Text("Watch one short rewarded ad to unlock this board skin.") },
                confirmButton = {
                    TextButton(shape = SmallActionShape, onClick = {
                        offer = null
                        watch(RewardedHintAdManager.Purpose.Skin(id))
                    }) { Text("Watch Ad") }
                },
                dismissButton = { TextButton(shape = SmallActionShape, onClick = { offer = null }) { Text("Not Now") } }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BoardStudioSelector(
    prefs: BoardStudioPreferences, notice: String?, success: BoardWallpaper?, select: (BoardSkinId) -> Unit,
    selectShape: (BoardShape) -> Unit, selectWallpaper: (BoardWallpaper) -> Unit, close: () -> Unit,
    geometry: BoardGeometry
) {
    val theme = LocalSudokuColors.current
    val window = LocalWindowInfo.current.containerSize
    val wide = window.width > window.height
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val content = @Composable {
        Column(Modifier.fillMaxWidth().fillMaxHeight(if (wide) 1f else .85f)) {
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Board Studio", Modifier.weight(1f), style = PaperTypography.headlineLarge, color = theme.ink)
                IconButton(onClick = close) { Icon(Icons.Outlined.Close, "Close Board Studio", tint = theme.ink) }
            }
            TabRow(selectedTabIndex = tab, containerColor = theme.paper, contentColor = theme.accent) {
                listOf("Board Skins", "Board Shape", "Board Wallpapers").forEachIndexed { index, title ->
                    Tab(selected = tab == index, onClick = { tab = index },
                        modifier = Modifier.heightIn(min = 48.dp),
                        selectedContentColor = theme.accent, unselectedContentColor = theme.inkSecondary) {
                        Text(title, Modifier.padding(vertical = 8.dp, horizontal = 2.dp),
                            style = PaperTypography.titleSmall, textAlign = TextAlign.Center)
                    }
                }
            }
            if (notice != null) Text(notice, Modifier.padding(horizontal = 16.dp), color = theme.error)
            if (prefs.verifying.isNotEmpty()) Text("Verifying your reward… You can keep playing.",
                Modifier.padding(horizontal = 16.dp), color = theme.ink)
            if (success != null) WallpaperSuccess(success)
            when (tab) {
                0 -> SkinGrid(prefs, wide, geometry, select)
                1 -> ShapeGrid(prefs, geometry, selectShape)
                else -> WallpaperGrid(prefs, wide, selectWallpaper)
            }
        }
    }
    com.paper.sudoku.util.ModalCue()
    if (wide) {
        Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(
                modifier = Modifier.safeDrawingPadding().padding(12.dp).widthIn(max = 820.dp),
                shape = PaperDialogShape, color = theme.paper, content = content
            )
        }
    } else {
        ModalBottomSheet(
            onDismissRequest = close,
            contentWindowInsets = { WindowInsets.safeDrawing },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = theme.paper
        ) { content() }
    }
}

@Composable
private fun ShapeGrid(prefs: BoardStudioPreferences, geometry: BoardGeometry, select: (BoardShape) -> Unit) {
    val palette = BoardSkinRegistry[prefs.skin].resolve(LocalSudokuColors.current.isDark)
    val c = palette.colors
    LazyVerticalGrid(
        columns = GridCells.Fixed(2), contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.widthIn(max = 460.dp).fillMaxSize()
    ) {
        items(BoardShape.entries, key = { it.storageKey }) { option ->
            val selected = prefs.shape == option
            val card = RoundedCornerShape(16.dp)
            val rounded = option == BoardShape.ROUNDED
            Column(
                Modifier.clip(card).background(c.paper)
                    .border(if (selected) 2.dp else 1.dp, if (selected) c.accent else c.border, card)
                    .selectable(selected, role = Role.RadioButton) { select(option) }.padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (rounded) "Rounded Board" else "Square Board", Modifier.weight(1f),
                        style = PaperTypography.titleSmall, color = c.ink)
                    Icon(if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        null, Modifier.size(19.dp), tint = if (selected) c.accent else c.lineThick)
                }
                Spacer(Modifier.height(10.dp))
                BoardSample(palette, if (rounded) RoundedCornerShape(6.dp) else RectangleShape, geometry)
            }
        }
    }
}

@Composable
private fun SkinGrid(prefs: BoardStudioPreferences, wide: Boolean, geometry: BoardGeometry, select: (BoardSkinId) -> Unit) {
    val theme = LocalSudokuColors.current
    val audio = LocalUiAudio.current
    LazyVerticalGrid(
        columns = if (wide) GridCells.Adaptive(142.dp) else GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("Personalize your Sudoku experience.", style = PaperTypography.bodyMedium, color = theme.ink)
                TextButton(shape = SmallActionShape, onClick = { select(BoardSkinId.CLASSIC) }) {
                    Icon(Icons.Outlined.Refresh, null, tint = theme.accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Restore Classic Paper", style = PaperTypography.labelMedium, color = theme.ink)
                }
            }
        }
        items(BoardSkinRegistry.skins, key = { it.id.storageKey }) { skin ->
            SkinCard(skin, theme.isDark, prefs.skin == skin.id, prefs.locked(skin.id),
                skin.id.storageKey in prefs.verifying, prefs.shape, geometry) {
                if (prefs.skin != skin.id) audio?.play(Cue.Soft)
                select(skin.id)
            }
        }
    }
}

@Composable
private fun SkinCard(skin: BoardSkin, dark: Boolean, selected: Boolean, locked: Boolean, verifying: Boolean,
                     boardShape: BoardShape, geometry: BoardGeometry, select: () -> Unit) {
    val palette = skin.resolve(dark)
    val c = palette.colors
    val shape = RoundedCornerShape(16.dp)
    val rim by animateColorAsState(if (selected) c.accent else c.border, label = "Skin selection")
    Column(
        Modifier.fillMaxWidth().paperSelection(selected).clip(shape).background(c.paper)
            .border(if (selected) 2.dp else 1.dp, rim, shape)
            .selectable(selected, role = Role.RadioButton, onClick = select).padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(skin.name, Modifier.weight(1f), color = c.ink, style = PaperTypography.titleSmall)
            Icon(
                when {
                    locked -> Icons.Outlined.Lock
                    selected -> Icons.Outlined.CheckCircle
                    else -> Icons.Outlined.RadioButtonUnchecked
                },
                null, tint = if (selected) c.accent else c.lineThick, modifier = Modifier.size(19.dp)
            )
        }
        if (locked) Text(if (verifying) "Check verification" else "Watch ad to unlock",
            style = PaperTypography.labelSmall, color = c.accent)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.clearAndSetSemantics {}, horizontalAlignment = Alignment.CenterHorizontally) {
            BoardSample(palette, if (palette.regions == null) null
                else if (boardShape == BoardShape.ROUNDED) RoundedCornerShape(6.dp) else RectangleShape, geometry)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                toolIcons.forEachIndexed { index, icon ->
                    val active = index == 2
                    val tint = when (index) {
                        1 -> c.error
                        2, 3 -> c.correct
                        4 -> c.hint
                        else -> c.ink
                    }
                    Icon(icon, null, tint = tint, modifier = Modifier.weight(1f).padding(1.dp)
                        .background(if (active) palette.toolActive else c.paperElevated, RoundedCornerShape(4.dp))
                        .padding(3.dp).size(13.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(6) { digit ->
                    Box(Modifier.weight(1f).background(palette.key, RoundedCornerShape(4.dp))
                        .border(.5.dp, palette.keyBorder, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                        Text("${digit + 1}", color = c.ink, style = PaperTypography.labelSmall, maxLines = 1)
                    }
                }
            }
        }
    }
}

private val toolIcons = listOf(Icons.Outlined.Undo, Icons.Outlined.Backspace, Icons.Outlined.Edit,
    Icons.Outlined.AutoFixHigh, Icons.Outlined.Lightbulb)
private const val sample = "103050050103204060060204305010010305"

/** A deterministic example in the current geometry. Never preview the player's solution. */
@Composable
internal fun BoardSample(palette: BoardPalette, outline: Shape? = null, geometry: BoardGeometry = BoardGeometry.MINI) {
    val c = palette.colors
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val font = HandwrittenFamily
    val g = if (palette.regions != null) geometry else BoardGeometry.MINI
    val focus = (g.size - 1) / 2
    val selected = focus * g.size + focus
    val preview = remember(g) {
        if (g == BoardGeometry.MINI) sample else g.indices.joinToString("") { i ->
            val x = g.col(i)
            val y = g.row(i)
            if (i != selected && (x * 5 + y * 3 + y / 2) % 9 < 5) "0"
            else g.symbol((y * g.boxWidth + y / g.boxHeight + x) % g.size + 1)
        }
    }
    val hint = preview.indexOfLast { it != '0' }
    Canvas(Modifier.widthIn(max = 146.dp).fillMaxWidth().aspectRatio(1f)
        .then(if (outline == null) Modifier else Modifier.clip(outline).border(1.dp, c.outerLine, outline))) {
        val cell = size.width / g.size
        val style = TextStyle(fontFamily = font, fontSize = (cell * .72f).toSp())
        drawRect(c.gridBackground)
        preview.forEachIndexed { i, digit ->
            val x = g.col(i)
            val y = g.row(i)
            val origin = Offset(x * cell, y * cell)
            val tone = palette.regions?.get(g, i) ?: c
            val fill = when {
                i == selected -> if (palette.regions != null) tone.matchingCell else tone.pinkAccentSoft
                palette.regions != null && i == hint -> tone.hintWash
                palette.regions != null && digit == preview[selected] -> tone.matchingNumberCell
                x == focus || y == focus || g.box(i) == g.box(selected) -> tone.relatedCell
                else -> tone.gridBackground
            }
            drawRect(fill, origin, Size(cell, cell))
            if (i == selected) drawRect(tone.pinkAccent, origin, Size(cell, cell), style = Stroke(1.5.dp.toPx()))
            if (digit != '0') {
                val layout = measurer.measure(digit.toString(), style)
                drawText(layout, when {
                    i == hint && palette.regions != null -> tone.hint
                    i == selected || i == 9 || i == 33 -> tone.userNumber
                    else -> tone.fixedClue
                },
                    origin + Offset((cell - layout.size.width) / 2, (cell - layout.size.height) / 2))
            }
        }
        if (palette.regions != null) {
            regionGrid(palette.regions, g, preview = true)
            return@Canvas
        }
        for (i in 1..5) {
            val p = cell * i
            drawLine(if (i == 3) c.lineThick else c.lineThin, Offset(p, 0f), Offset(p, size.height),
                if (i == 3) 1.dp.toPx() else .5.dp.toPx())
            drawLine(if (i % 2 == 0) c.lineThick else c.lineThin, Offset(0f, p), Offset(size.width, p),
                if (i % 2 == 0) 1.dp.toPx() else .5.dp.toPx())
        }
        drawRect(c.outerLine, style = Stroke(1.5.dp.toPx()))
    }
}
