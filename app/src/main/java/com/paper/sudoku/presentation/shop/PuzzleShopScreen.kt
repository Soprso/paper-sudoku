package com.paper.sudoku.presentation.shop

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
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

    val puzzlesListState = rememberScrollState()
    val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var showVaultPaywall by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .paperTexture(colors),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(Modifier.widthIn(max = 660.dp).fillMaxWidth()) {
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
        }
        Crossfade(
            targetState = selectedTab,
            animationSpec = tween(durationMillis = 200),
            label = "shop-tab-content",
            modifier = Modifier
                .widthIn(max = 660.dp).fillMaxWidth()
                .weight(1f)
        ) { tab ->
            when (tab) {
                ShopTab.ITEMS -> tabState.SaveableStateProvider("items") { items() }
                ShopTab.PUZZLES -> Column(
                    Modifier.fillMaxSize().verticalScroll(puzzlesListState).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VaultFeature(puzzleCount, state.completedCount, state.vaultPurchased, state.isLoading) {
                        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                        if (state.vaultPurchased) onOpenCollection() else showVaultPaywall = true
                    }
                    if (!showVaultPaywall && purchaseMessage != null) ShopNotice(purchaseMessage)
                }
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
    val c = LocalSudokuColors.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(44.dp).background(c.accentSoft, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Storefront, null, tint = c.accent)
        }
        Column {
            Text("Shop", Modifier.semantics { heading() }, style = PaperTypography.headlineSmall, color = c.ink)
            Text("Solving tools & curated puzzles", style = PaperTypography.bodySmall, color = c.inkSecondary)
        }
    }
}

@Composable
private fun ShopTabBar(selected: ShopTab, onSelect: (ShopTab) -> Unit) {
    val c = LocalSudokuColors.current
    val position by animateFloatAsState(selected.ordinal.toFloat(), tween(220), label = "Shop selection")
    BoxWithConstraints(Modifier.padding(horizontal = 16.dp).fillMaxWidth()
        .background(c.paperElevated, RoundedCornerShape(10.dp)).border(1.dp, c.border, RoundedCornerShape(10.dp))
        .padding(4.dp)) {
        val half = maxWidth / 2
        val icons = half >= 116.dp * LocalDensity.current.fontScale
        Box(Modifier.matchParentSize()) {
            Box(Modifier.offset(x = half * position).width(half).fillMaxHeight().background(c.accent, SmallActionShape))
        }
        Row(Modifier.selectableGroup()) {
            ShopTab.entries.forEach { tab ->
                val active = selected == tab
                val ink by animateColorAsState(if (active) c.onAccent else c.ink, tween(180), label = "Shop tab")
                Row(Modifier.weight(1f).clip(SmallActionShape).selectable(active, role = Role.Tab) { onSelect(tab) }
                    .heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center) {
                    if (icons) {
                        Icon(tab.icon, null, Modifier.size(19.dp), tint = ink)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(tab.label, style = PaperTypography.titleSmall, color = ink, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
