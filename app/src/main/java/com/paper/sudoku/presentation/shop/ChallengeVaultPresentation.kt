package com.paper.sudoku.presentation.shop

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.R
import com.paper.sudoku.domain.shop.ShopPuzzleCatalog
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

private val Gold = Color(0xFFF0D18E)
private val Purple = Color(0xFF29194A)

/** Keep the chest, excluding the baked-in Unlock banner even for owners. */
@Composable
private fun VaultArtwork(modifier: Modifier) {
    val image = ImageBitmap.imageResource(R.drawable.challenge_vault_icon)
    Canvas(modifier.background(Purple)) {
        val width = minOf(size.width, size.height * 1.6f)
        val left = (size.width - width) / 2
        drawImage(image, srcOffset = IntOffset(0, image.height / 20),
            srcSize = IntSize(image.width, (image.height * .61f).toInt()),
            dstOffset = IntOffset(left.toInt(), 0), dstSize = IntSize(width.toInt(), size.height.toInt()))
        drawRect(Brush.horizontalGradient(.12f to Purple, .24f to Color.Transparent,
            .76f to Color.Transparent, .88f to Purple, startX = left, endX = left + width))
        drawRect(Brush.verticalGradient(0f to Purple, .11f to Color.Transparent,
            .80f to Color.Transparent, 1f to Purple))
    }
}

@Composable
internal fun VaultFeature(count: Int, completed: Int, unlocked: Boolean, loading: Boolean, open: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val c = LocalSudokuColors.current
    val action = if (unlocked) "Open collection" else "Explore the Vault"
    Surface(Modifier.fillMaxWidth().paperEntrance().paperPress(pressed, .985f)
        .clickable(source, indication = null, role = Role.Button, onClickLabel = action, onClick = open),
        color = c.paperElevated, shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, Color(0xFFB99852))) {
        Column {
            Column(Modifier.fillMaxWidth().background(Purple).padding(top = 10.dp, bottom = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                VaultArtwork(Modifier.fillMaxWidth().heightIn(max = 196.dp).aspectRatio(1.95f))
                Text("The Challenge Vault", Modifier.padding(horizontal = 12.dp), color = Gold,
                    style = PaperTypography.headlineSmall, textAlign = TextAlign.Center)
                Text("$count curated Sudoku puzzles", Modifier.padding(horizontal = 12.dp),
                    style = PaperTypography.bodyMedium, color = Color.White, textAlign = TextAlign.Center)
            }
            Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Icon(if (unlocked) Icons.Outlined.CheckCircle else Icons.Outlined.Lock, null,
                        Modifier.size(19.dp), tint = if (unlocked) c.correct else c.inkSecondary)
                    Text(when {
                        loading -> "Loading collection…"
                        unlocked -> "Unlocked · Lifetime access"
                        else -> "Locked · One-time purchase"
                    }, style = PaperTypography.titleMedium, color = c.ink)
                }
                if (unlocked && !loading) {
                    Text("$completed of $count completed", style = PaperTypography.bodyMedium, color = c.inkSecondary)
                    LinearProgressIndicator(progress = { completed.toFloat() / count.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(), color = c.correct, trackColor = c.paperSecondary)
                }
                VaultBenefit("Unlimited replays and offline play")
                VaultBenefit(if (unlocked) "Future Vault additions included" else "Lifetime access, including future additions")
                Row(Modifier.fillMaxWidth().background(if (c.isDark) Gold else Purple, SmallActionShape)
                    .heightIn(min = 50.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    val ink = if (c.isDark) Purple else Gold
                    Text(action, Modifier.weight(1f, fill = false), style = PaperTypography.titleSmall, color = ink)
                    Icon(Icons.Outlined.ArrowForward, null, Modifier.size(18.dp), tint = ink)
                }
            }
        }
    }
}

@Composable
internal fun ChallengeVaultLockedCatalogue(onOpenPreview: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
        VaultFeature(ShopPuzzleCatalog.all.size, 0, false, false, onOpenPreview)
    }
}

@Composable
internal fun ChallengeVaultPaywall(
    price: String?, message: String?, purchaseEnabled: Boolean, ownershipConflict: Boolean = false,
    onBuy: () -> Unit, onRestore: () -> Unit, onDismiss: () -> Unit
) {
    val c = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperDialogCard(Modifier.fillMaxWidth(), contentPadding = PaddingValues(0.dp), borderColor = Gold) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                VaultArtwork(Modifier.fillMaxWidth().height(134.dp))
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("The Challenge Vault", style = PaperTypography.titleLarge, color = c.ink)
                    VaultBenefit("${ShopPuzzleCatalog.all.size} curated Sudoku puzzles")
                    VaultBenefit("Lifetime access with one purchase")
                    VaultBenefit("Future Vault additions included")
                    VaultBenefit("Unlimited replays and offline play")
                    HorizontalDivider(color = c.border)
                    Text("No subscription or recurring payment.", style = PaperTypography.bodySmall, color = c.inkSecondary)
                    if (ownershipConflict) {
                        Text("Purchase linked to another profile", style = PaperTypography.titleMedium, color = c.ink)
                        Text("This Google Play account already owns The Challenge Vault, but the purchase is linked to another Paper Sudoku profile. Please sign in to the original profile to access your collection.",
                            style = PaperTypography.bodyMedium, color = c.inkSecondary)
                        TextButton(onDismiss, Modifier.fillMaxWidth(), shape = SmallActionShape) { Text("Got it") }
                    } else {
                        message?.let { ShopNotice(it) }
                        if (purchaseEnabled && price != null) {
                            Button(onBuy, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = SmallActionShape) {
                                Text("Unlock forever · $price", textAlign = TextAlign.Center)
                            }
                        } else {
                            Text(if (price == null) "Price unavailable. Connect to Google Play and try again."
                                else "Purchases are temporarily unavailable. Please try again later.",
                                style = PaperTypography.bodyMedium, color = c.inkSecondary)
                        }
                        OutlinedButton(onRestore, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = SmallActionShape) {
                            Text("Restore purchases")
                        }
                        TextButton(onDismiss, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = SmallActionShape) { Text("Not now") }
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultBenefit(text: String) {
    val c = LocalSudokuColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = if (c.isDark) Gold else Color(0xFF865E18))
        Text(text, color = c.inkSecondary, style = PaperTypography.bodyMedium)
    }
}
