package com.paper.sudoku.presentation.shop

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.shop.ShopPuzzle
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PaperPill
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.components.SectionLabel
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.OpticalTier
import com.paper.sudoku.presentation.theme.PaperTypography
import com.paper.sudoku.presentation.theme.difficultyColor
import com.paper.sudoku.presentation.theme.opticalSp
import com.paper.sudoku.util.rememberFeedbackController

/**
 * The Challenge Vault: the full, unchanged Puzzle Shop collection.
 *
 * This screen is opened from the Shop's Puzzles tab and preserves the original
 * two-column cards, thumbnails, difficulty labels, technique tags and the
 * existing shop session loading path.
 */
@Composable
fun PuzzleCollectionScreen(
    modifier: Modifier = Modifier,
    settings: AppSettings = AppSettings(),
    state: PuzzleShopUiState = PuzzleShopUiState(),
    onBack: () -> Unit,
    onOpenPuzzle: (ShopPuzzle, Boolean) -> Unit,
    vaultPurchased: Boolean = false,
    vaultPrice: String? = null,
    purchaseMessage: String? = null,
    purchaseEnabled: Boolean = false,
    ownershipConflict: Boolean = false,
    onBuyVault: () -> Unit = {},
    onRestoreVault: () -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    val feedback = rememberFeedbackController()
    val puzzles = remember { ShopPuzzleCatalog.all }
    val visiblePuzzles = remember(vaultPurchased, state.grandfatheredPuzzleIds) {
        if (vaultPurchased) puzzles else puzzles.filter { it.id in state.grandfatheredPuzzleIds }
    }
    val listState = rememberLazyListState()
    var solvedChoicePuzzle by remember { mutableStateOf<ShopPuzzle?>(null) }
    var replayConfirmPuzzle by remember { mutableStateOf<ShopPuzzle?>(null) }
    var showPaywall by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .paperTexture(colors)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, top = 18.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(colors.paperSecondary)
                    .clickable {
                        feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                        onBack()
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.ArrowBack,
                    contentDescription = "Back to Shop",
                    tint = colors.ink,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "The Challenge Vault",
                    style = PaperTypography.headlineMedium,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Choose your next challenge.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                if (vaultPurchased) {
                    Text(
                        text = "Vault unlocked · available offline",
                        style = PaperTypography.labelSmall,
                        color = colors.correct
                    )
                }
            }
        }

        if (vaultPurchased || visiblePuzzles.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, top = 12.dp, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionLabel("All challenges", modifier = Modifier.weight(1f))
                Text(
                    text = "${state.completedCount} of ${state.totalPuzzles} completed",
                    style = PaperTypography.labelSmall,
                    color = if (state.totalPuzzles > 0 && state.completedCount == state.totalPuzzles) {
                        colors.correct
                    } else {
                        colors.inkFaint
                    }
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                state = listState,
                contentPadding = PaddingValues(start = 24.dp, top = 12.dp, end = 24.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(visiblePuzzles.chunked(2), key = { row -> row.joinToString("|") { it.id } }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        row.forEach { puzzle ->
                            ShopPuzzleCard(
                                puzzle = puzzle,
                                solved = puzzle.id in state.solvedPuzzleIds,
                                locked = false,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                                    if (puzzle.id in state.solvedPuzzleIds) {
                                        solvedChoicePuzzle = puzzle
                                    } else {
                                        onOpenPuzzle(puzzle, false)
                                    }
                                }
                            )
                        }
                        repeat(2 - row.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }

                item {
                    Text(
                        text = "Pick any page. Your progress is kept for each challenge.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkFaint,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    )
                }
            }
        } else {
            ChallengeVaultLockedCatalogue(onOpenPreview = { showPaywall = true })
        }
    }

    solvedChoicePuzzle?.let { puzzle ->
        SolvedPuzzleChoiceDialog(
            puzzle = puzzle,
            onReview = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                solvedChoicePuzzle = null
                onOpenPuzzle(puzzle, false)
            },
            onReplay = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                solvedChoicePuzzle = null
                replayConfirmPuzzle = puzzle
            },
            onDismiss = { solvedChoicePuzzle = null }
        )
    }

    replayConfirmPuzzle?.let { puzzle ->
        ReplayPuzzleDialog(
            onConfirm = {
                feedback.tap(settings.soundEnabled, settings.hapticsEnabled)
                replayConfirmPuzzle = null
                onOpenPuzzle(puzzle, true)
            },
            onDismiss = { replayConfirmPuzzle = null }
        )
    }

    if (showPaywall) {
        ChallengeVaultPaywall(
            price = vaultPrice,
            message = purchaseMessage,
            purchaseEnabled = purchaseEnabled,
            ownershipConflict = ownershipConflict,
            onBuy = {
                showPaywall = false
                onBuyVault()
            },
            onRestore = {
                showPaywall = false
                onRestoreVault()
            },
            onDismiss = { showPaywall = false }
        )
    }
}

@Composable
private fun ShopPuzzleCard(
    puzzle: ShopPuzzle,
    solved: Boolean,
    locked: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val tint = difficultyColor(puzzle.difficulty)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = tween(120),
        label = "shop-card-scale"
    )

    PaperCard(
        modifier = modifier
            .scale(scale)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
        contentPadding = PaddingValues(12.dp),
        containerColor = colors.paperElevated,
        cornerRadius = 18.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp)
            ) {
                PuzzleThumbnail(
                    grid = puzzle.grid,
                    accent = tint,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.paperSecondary)
                        .border(1.dp, colors.border, RoundedCornerShape(11.dp))
                )
                if (locked) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .background(colors.paperElevated, RoundedCornerShape(50))
                            .border(1.dp, colors.border, RoundedCornerShape(50))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Locked",
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "Premium",
                            style = PaperTypography.labelSmall,
                            color = colors.inkSecondary,
                            maxLines = 1
                        )
                    }
                } else if (solved) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(5.dp)
                            .background(colors.paperElevated, RoundedCornerShape(50))
                            .border(
                                1.dp,
                                colors.correct.copy(alpha = 0.45f),
                                RoundedCornerShape(50)
                            )
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = "Solved",
                            tint = colors.correct,
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = "Solved",
                            style = PaperTypography.labelSmall.copy(
                                fontSize = opticalSp(9f, OpticalTier.Label),
                                lineHeight = opticalSp(11f, OpticalTier.Label)
                            ),
                            color = colors.correct,
                            maxLines = 1
                        )
                    }
                }
            }
            Text(
                text = puzzle.title,
                style = PaperTypography.titleSmall.copy(
                    fontSize = opticalSp(15f, OpticalTier.Body),
                    lineHeight = opticalSp(19f, OpticalTier.Body)
                ),
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            PaperPill(
                text = puzzle.difficulty.displayName,
                containerColor = tint.copy(alpha = 0.13f),
                contentColor = tint
            )
            Text(
                text = puzzle.description,
                style = PaperTypography.bodySmall.copy(
                    fontSize = opticalSp(12f, OpticalTier.Body),
                    lineHeight = opticalSp(16f, OpticalTier.Body)
                ),
                color = colors.inkSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = puzzle.advancedTechniques.joinToString(" · ") { it.displayName },
                style = PaperTypography.labelSmall.copy(
                    fontSize = opticalSp(10f, OpticalTier.Label),
                    lineHeight = opticalSp(13f, OpticalTier.Label)
                ),
                color = colors.inkFaint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${puzzle.clues} clues",
                style = PaperTypography.labelSmall.copy(
                    fontSize = opticalSp(10f, OpticalTier.Label)
                ),
                color = colors.inkFaint
            )
        }
    }
}

/**
 * A miniature board drawn from the puzzle's real givens: one ink dot per
 * given, with the square box borders faintly ruled underneath. The pattern is
 * deterministic and unique per board.
 */
@Composable
private fun PuzzleThumbnail(
    grid: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val colors = LocalSudokuColors.current
    val lineColor = colors.lineThin
    val thickColor = colors.lineThick

    Canvas(modifier) {
        val cell = minOf(size.width, size.height) / 9f
        val boardSize = cell * 9f
        val left = (size.width - boardSize) / 2f
        val top = (size.height - boardSize) / 2f

        for (i in 0..9) {
            val isThick = i % 3 == 0
            val color = if (isThick) thickColor.copy(alpha = 0.55f) else lineColor.copy(alpha = 0.65f)
            val width = if (isThick) 1.3f.dp.toPx() else 0.7f.dp.toPx()
            drawLine(
                color = color,
                start = Offset(left + i * cell, top),
                end = Offset(left + i * cell, top + boardSize),
                strokeWidth = width
            )
            drawLine(
                color = color,
                start = Offset(left, top + i * cell),
                end = Offset(left + boardSize, top + i * cell),
                strokeWidth = width
            )
        }

        for (index in 0 until 81) {
            if (grid.getOrNull(index) == null || grid[index] == '0') continue
            val row = index / 9
            val col = index % 9
            drawCircle(
                color = accent.copy(alpha = 0.85f),
                radius = cell * 0.20f,
                center = Offset(
                    left + (col + 0.5f) * cell,
                    top + (row + 0.5f) * cell
                )
            )
        }

        drawRect(
            color = thickColor.copy(alpha = 0.75f),
            topLeft = Offset(left, top),
            size = androidx.compose.ui.geometry.Size(boardSize, boardSize),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

/**
 * Shown when a solved challenge is selected: the player can look back at the
 * finished page or deliberately start a fresh attempt.
 */
@Composable
private fun SolvedPuzzleChoiceDialog(
    puzzle: ShopPuzzle,
    onReview: () -> Unit,
    onReplay: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column {
                Text(
                    text = puzzle.title,
                    style = PaperTypography.titleLarge,
                    color = colors.ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "You've already completed this page. Review your finished " +
                        "board or replay it from the original givens.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = "Review completed puzzle",
                    onClick = onReview,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                QuietActionButton(
                    text = "Replay puzzle",
                    onClick = onReplay,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Confirms that replaying clears the saved attempt but keeps the solved record. */
@Composable
private fun ReplayPuzzleDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(22.dp)
        ) {
            Column {
                Text(
                    text = "Replay this puzzle?",
                    style = PaperTypography.titleLarge,
                    color = colors.ink
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Your previous attempt will be cleared so you can solve " +
                        "this puzzle again.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(20.dp))
                PrimaryActionButton(
                    text = "Clear & Replay",
                    onClick = onConfirm,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                QuietActionButton(
                    text = "Cancel",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
