package com.paper.sudoku.presentation.shop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.presentation.components.MiniSudokuIllustration
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PaperPill
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.util.rememberFeedbackController

/** The two internal sections of the unified Shop screen. */
private enum class ShopTab(val label: String, val icon: ImageVector) {
    THEMES("Themes", Icons.Outlined.Palette),
    PUZZLES("Puzzles", Icons.Outlined.GridView)
}

/**
 * The Shop: one bottom-navigation destination that gathers the theme gallery
 * and the puzzle collection behind two lightweight internal tabs.
 *
 * The Puzzles tab shows a single collection folder; the full puzzle grid lives
 * on the dedicated collection screen so the Shop stays calm and organised.
 */
@Composable
fun PuzzleShopScreen(
    modifier: Modifier = Modifier,
    settings: AppSettings = AppSettings(),
    state: PuzzleShopUiState = PuzzleShopUiState(),
    onOpenCollection: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    val puzzleCount = state.totalPuzzles
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(ShopTab.THEMES.ordinal) }
    val selectedTab = ShopTab.entries[selectedTabIndex]

    // Each tab keeps its own scroll position across switches.
    val themesListState = rememberLazyListState()
    val puzzlesListState = rememberLazyListState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .paperTexture(colors)
    ) {
        ShopHeader()

        ShopTabBar(
            selected = selectedTab,
            onSelect = { tab ->
                if (tab != selectedTab) {
                    feedback.soft(settings.soundEnabled, settings.hapticsEnabled)
                    selectedTabIndex = tab.ordinal
                }
            }
        )

        Crossfade(
            targetState = selectedTab,
            animationSpec = tween(durationMillis = 200),
            label = "shop-tab-content",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { tab ->
            when (tab) {
                ShopTab.THEMES -> ThemeGallery(
                    state = themesListState,
                    modifier = Modifier.fillMaxSize()
                )

                ShopTab.PUZZLES -> PuzzleCollections(
                    puzzleCount = puzzleCount,
                    completedCount = state.completedCount,
                    state = puzzlesListState,
                    onOpenCollection = {
                        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                        onOpenCollection()
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ShopHeader() {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 18.dp, end = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = "Shop",
                style = PaperTypography.headlineLarge,
                color = colors.ink
            )
            Text(
                text = "Papers and puzzles for your next page.",
                style = PaperTypography.bodyMedium,
                color = colors.inkSecondary
            )
        }
        MiniSudokuIllustration(
            difficulty = Difficulty.HARD,
            modifier = Modifier.size(50.dp),
            animate = false
        )
    }
}

/**
 * A compact segmented tab control shaped from the same paper surfaces as the
 * rest of the app: a soft tray, with the selected segment lifting onto a
 * brighter sheet.
 */
@Composable
private fun ShopTabBar(
    selected: ShopTab,
    onSelect: (ShopTab) -> Unit
) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, top = 14.dp, end = 24.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(colors.paperSecondary)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        ShopTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val segmentColor by animateColorAsState(
                targetValue = if (isSelected) colors.paperElevated else Color.Transparent,
                animationSpec = tween(durationMillis = 180),
                label = "shop-tab-segment"
            )
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) colors.border else Color.Transparent,
                animationSpec = tween(durationMillis = 180),
                label = "shop-tab-border"
            )
            val contentColor by animateColorAsState(
                targetValue = if (isSelected) colors.ink else colors.inkSecondary,
                animationSpec = tween(durationMillis = 180),
                label = "shop-tab-ink"
            )
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(shape)
                    .background(segmentColor)
                    .border(1.dp, borderColor, shape)
                    .selectable(
                        selected = isSelected,
                        role = Role.Tab,
                        onClick = { onSelect(tab) }
                    )
                    .padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    text = tab.label,
                    style = PaperTypography.labelLarge.copy(
                        fontSize = opticalSp(14f, OpticalTier.Label),
                        lineHeight = opticalSp(18f, OpticalTier.Label),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * The Puzzles tab: one designed collection folder that opens the full,
 * unchanged 24-board grid on its own screen.
 */
@Composable
private fun PuzzleCollections(
    puzzleCount: Int,
    completedCount: Int,
    state: LazyListState,
    onOpenCollection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    LazyColumn(
        modifier = modifier,
        state = state,
        contentPadding = PaddingValues(start = 24.dp, top = 16.dp, end = 24.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Puzzles",
                    style = PaperTypography.headlineMedium,
                    color = colors.ink
                )
                Text(
                    text = "Handpicked challenges for Sudoku lovers.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
            }
        }

        item {
            SectionLabel("Collection")
        }

        item {
            ChallengeVaultCard(
                puzzleCount = puzzleCount,
                completedCount = completedCount,
                onClick = onOpenCollection
            )
        }
    }
}

@Composable
private fun ChallengeVaultCard(
    puzzleCount: Int,
    completedCount: Int,
    onClick: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.98f else 1f,
        animationSpec = tween(120),
        label = "vault-card-scale"
    )

    PaperCard(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentPadding = PaddingValues(16.dp),
        containerColor = colors.paperElevated,
        borderColor = colors.sageAccent.copy(alpha = 0.55f),
        cornerRadius = 22.dp
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChallengeVaultArt(Modifier.size(82.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "The Challenge Vault",
                    style = PaperTypography.titleLarge,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Hard & Diabolical Sudoku challenges",
                    style = PaperTypography.bodySmall.copy(
                        fontSize = opticalSp(12.5f, OpticalTier.Body),
                        lineHeight = opticalSp(16f, OpticalTier.Body)
                    ),
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "A handpicked collection of challenging Sudoku boards designed " +
                        "to test your logical thinking and advanced solving techniques.",
                    style = PaperTypography.bodySmall.copy(
                        fontSize = opticalSp(11.5f, OpticalTier.Body),
                        lineHeight = opticalSp(15f, OpticalTier.Body)
                    ),
                    color = colors.inkSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(9.dp))
                PaperPill(
                    text = "$puzzleCount Puzzles",
                    containerColor = colors.sageAccentSoft,
                    contentColor = colors.correct
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$completedCount of $puzzleCount completed",
                    style = PaperTypography.labelSmall.copy(
                        fontSize = opticalSp(10f, OpticalTier.Label)
                    ),
                    color = colors.inkFaint,
                    maxLines = 1
                )
            }
            Spacer(Modifier.width(6.dp))
            Column(
                modifier = Modifier.align(Alignment.Top),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PremiumCrownBadge()
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(colors.paperSecondary, RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ArrowForward,
                        contentDescription = "Open The Challenge Vault",
                        tint = colors.inkSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * A small antique-gold crown identity badge for the premium collection.
 *
 * The crown is drawn rather than iconified so its three peaks and soft band
 * match the hand-drawn paper language elsewhere in the app. It is decorative:
 * it never changes access, availability or pricing.
 */
@Composable
private fun PremiumCrownBadge(modifier: Modifier = Modifier) {
    val antiqueGold = Color(0xFFAD7D25)
    val goldWash = Color(0xFFF9EFD4)
    val goldBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFFF3D17A), Color(0xFFC08A2B))
    )
    val jewel = Color(0xFFFFF4C9)

    Box(
        modifier = modifier
            .size(28.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(goldWash)
            .border(1.dp, antiqueGold.copy(alpha = 0.55f), CircleShape)
            .semantics { contentDescription = "Premium collection" },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(17.dp)) {
            val w = size.width
            val h = size.height

            val crown = Path().apply {
                moveTo(w * 0.14f, h * 0.68f)
                lineTo(w * 0.10f, h * 0.28f)
                lineTo(w * 0.34f, h * 0.50f)
                lineTo(w * 0.50f, h * 0.18f)
                lineTo(w * 0.66f, h * 0.50f)
                lineTo(w * 0.90f, h * 0.28f)
                lineTo(w * 0.86f, h * 0.68f)
                close()
            }
            drawPath(path = crown, brush = goldBrush)

            // Solid base band, like the rim of a small paper crown.
            drawRoundRect(
                brush = goldBrush,
                topLeft = Offset(w * 0.12f, h * 0.65f),
                size = Size(w * 0.76f, h * 0.18f),
                cornerRadius = CornerRadius(w * 0.045f)
            )

            // Three tiny jewels on the peaks.
            listOf(
                0.10f to 0.28f,
                0.50f to 0.16f,
                0.90f to 0.28f
            ).forEach { (x, y) ->
                drawCircle(
                    color = jewel,
                    radius = w * 0.035f,
                    center = Offset(w * x, h * y)
                )
            }
        }
    }
}

/**
 * A hand-drawn paper folder with a little puzzle sheet peeking out, drawn from
 * the same sage and ivory palette as the rest of the app.
 */
@Composable
private fun ChallengeVaultArt(modifier: Modifier = Modifier) {
    val colors = LocalSudokuColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.sageAccentSoft)
            .border(1.dp, colors.sageAccent.copy(alpha = 0.55f), RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(50.dp)) {
            val w = size.width
            val h = size.height

            // Folder back panel and tab.
            drawRoundRect(
                color = colors.sageAccent.copy(alpha = 0.45f),
                topLeft = Offset(w * 0.06f, h * 0.22f),
                size = Size(w * 0.88f, h * 0.66f),
                cornerRadius = CornerRadius(w * 0.10f)
            )
            drawRoundRect(
                color = colors.sageAccent.copy(alpha = 0.45f),
                topLeft = Offset(w * 0.14f, h * 0.12f),
                size = Size(w * 0.38f, h * 0.20f),
                cornerRadius = CornerRadius(w * 0.08f)
            )

            // A puzzle sheet peeking from the folder.
            drawRoundRect(
                color = colors.paperElevated,
                topLeft = Offset(w * 0.22f, h * 0.10f),
                size = Size(w * 0.56f, h * 0.54f),
                cornerRadius = CornerRadius(w * 0.05f)
            )
            val gridLeft = w * 0.30f
            val gridTop = h * 0.17f
            val gridWidth = w * 0.40f
            val gridHeight = h * 0.38f
            for (i in 0..3) {
                drawLine(
                    color = colors.lineThin,
                    start = Offset(gridLeft + gridWidth * i / 3f, gridTop),
                    end = Offset(gridLeft + gridWidth * i / 3f, gridTop + gridHeight),
                    strokeWidth = 0.6.dp.toPx()
                )
                drawLine(
                    color = colors.lineThin,
                    start = Offset(gridLeft, gridTop + gridHeight * i / 3f),
                    end = Offset(gridLeft + gridWidth, gridTop + gridHeight * i / 3f),
                    strokeWidth = 0.6.dp.toPx()
                )
            }
            drawCircle(
                color = colors.correct.copy(alpha = 0.65f),
                radius = w * 0.025f,
                center = Offset(gridLeft + gridWidth * 0.5f, gridTop + gridHeight * 0.5f)
            )

            // Folder front flap.
            drawRoundRect(
                color = colors.paperElevated,
                topLeft = Offset(w * 0.06f, h * 0.46f),
                size = Size(w * 0.88f, h * 0.44f),
                cornerRadius = CornerRadius(w * 0.10f)
            )
            drawRoundRect(
                color = colors.sageAccent,
                topLeft = Offset(w * 0.06f, h * 0.46f),
                size = Size(w * 0.88f, h * 0.44f),
                cornerRadius = CornerRadius(w * 0.10f),
                style = Stroke(width = 1.dp.toPx())
            )
            drawLine(
                color = colors.sageAccent.copy(alpha = 0.75f),
                start = Offset(w * 0.22f, h * 0.68f),
                end = Offset(w * 0.62f, h * 0.68f),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}
