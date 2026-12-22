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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
    ITEMS("Items", Icons.Outlined.AutoFixHigh),
    PUZZLES("Puzzles", Icons.Outlined.GridView)
}

/**
 * The Shop: one bottom-navigation destination that gathers consumable items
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
    items: @Composable () -> Unit,
    onOpenCollection: () -> Unit,
    vaultPrice: String? = null,
    purchaseMessage: String? = null,
    purchaseEnabled: Boolean = false,
    ownershipConflict: Boolean = false,
    onBuyVault: () -> Unit = {},
    onRestoreVault: () -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    val puzzleCount = state.totalPuzzles
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(ShopTab.ITEMS.ordinal) }
    val selectedTab = ShopTab.entries[selectedTabIndex]

    // Each tab keeps its own scroll position across switches.
    val puzzlesListState = rememberLazyListState()
    var showVaultPaywall by rememberSaveable { mutableStateOf(false) }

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
                ShopTab.ITEMS -> items()
                ShopTab.PUZZLES -> PuzzleCollections(
                    puzzleCount = puzzleCount,
                    completedCount = state.completedCount,
                    vaultPurchased = state.vaultPurchased,
                    state = puzzlesListState,
                    onOpenCollection = {
                        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                        if (state.vaultPurchased) onOpenCollection() else showVaultPaywall = true
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    if (showVaultPaywall) {
        ChallengeVaultPaywall(
            price = vaultPrice,
            message = purchaseMessage,
            purchaseEnabled = purchaseEnabled,
            ownershipConflict = ownershipConflict,
            onBuy = {
                showVaultPaywall = false
                onBuyVault()
            },
            onRestore = {
                showVaultPaywall = false
                onRestoreVault()
            },
            onDismiss = { showVaultPaywall = false }
        )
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
                text = "Pencils and puzzles for your next page.",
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
    vaultPurchased: Boolean,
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
                vaultPurchased = vaultPurchased,
                onClick = onOpenCollection
            )
        }
    }
}

@Composable
private fun ChallengeVaultCard(
    puzzleCount: Int,
    completedCount: Int,
    vaultPurchased: Boolean,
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
        contentPadding = PaddingValues(14.dp),
        containerColor = if (colors.isDark) Color(0xFF21153B) else Color(0xFFFFFCF5),
        borderColor = Color(0xFFD9A62E).copy(alpha = if (vaultPurchased) 0.55f else 0.85f),
        cornerRadius = 22.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ChallengeVaultArtwork(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(156.dp)
            )
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "The Challenge Vault",
                        style = PaperTypography.titleLarge,
                        color = colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "24 handpicked Sudoku puzzles. One purchase. Endless challenges.",
                        style = PaperTypography.bodySmall.copy(
                            fontSize = opticalSp(12.5f, OpticalTier.Body),
                            lineHeight = opticalSp(16f, OpticalTier.Body)
                        ),
                        color = colors.inkSecondary,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                if (vaultPurchased) {
                    PaperPill(
                        text = "Unlocked",
                        containerColor = colors.correct.copy(alpha = 0.14f),
                        contentColor = colors.correct,
                        icon = Icons.Outlined.CheckCircle
                    )
                } else {
                    PaperPill(
                        text = "Premium",
                        containerColor = Color(0xFFF9EFD4),
                        contentColor = Color(0xFF805A12),
                        icon = Icons.Outlined.Lock
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (vaultPurchased) {
                        "Lifetime access · $completedCount of $puzzleCount completed"
                    } else {
                        "Lifetime access · Unlimited replays · Offline play"
                    },
                    style = PaperTypography.labelSmall,
                    color = colors.inkFaint,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.Outlined.ArrowForward,
                    contentDescription = if (vaultPurchased) "Enter The Challenge Vault" else "Explore The Challenge Vault",
                    tint = Color(0xFFD9A62E),
                    modifier = Modifier.size(20.dp)
                )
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
    val colors = LocalSudokuColors.current
    val antiqueGold = Color(0xFFAD7D25)
    val goldWash = if (colors.isDark) colors.hintWash else Color(0xFFF9EFD4)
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
