package com.paper.sudoku.presentation.shop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.paper.sudoku.R
import com.paper.sudoku.presentation.components.PaperCard
import com.paper.sudoku.presentation.components.PaperPill
import com.paper.sudoku.presentation.components.PrimaryActionButton
import com.paper.sudoku.presentation.components.QuietActionButton
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

private val VaultGold = Color(0xFFD9A62E)
private val VaultGoldSoft = Color(0xFFF9EFD4)
private val VaultPurple = Color(0xFF24104F)

@Composable
internal fun ChallengeVaultArtwork(
    modifier: Modifier = Modifier,
    contentDescription: String? = "The Challenge Vault artwork"
) {
    BoxWithVaultBackground(modifier) {
        Image(
            painter = painterResource(R.drawable.challenge_vault_icon),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
internal fun ChallengeVaultLockedCatalogue(onOpenPreview: () -> Unit) {
    val colors = LocalSudokuColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ChallengeVaultArtwork(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "The Challenge Vault is locked",
            style = PaperTypography.titleLarge,
            color = colors.ink
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Unlock the premium collection to reveal its 24 handpicked challenges.",
            style = PaperTypography.bodyMedium,
            color = colors.inkSecondary
        )
        Spacer(Modifier.height(16.dp))
        PrimaryActionButton(
            text = "Explore the Vault",
            onClick = onOpenPreview,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun BoxWithVaultBackground(
    modifier: Modifier,
    content: @Composable () -> Unit
) {
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .shadow(4.dp, RoundedCornerShape(18.dp))
            .clip(RoundedCornerShape(18.dp))
            .background(VaultPurple)
            .border(1.dp, VaultGold.copy(alpha = 0.8f), RoundedCornerShape(18.dp))
            .padding(2.dp),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
internal fun ChallengeVaultPaywall(
    price: String?,
    message: String?,
    purchaseEnabled: Boolean,
    ownershipConflict: Boolean = false,
    onBuy: () -> Unit,
    onRestore: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSudokuColors.current
    Dialog(onDismissRequest = onDismiss) {
        PaperCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(18.dp),
            borderColor = VaultGold.copy(alpha = 0.72f),
            cornerRadius = 24.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ChallengeVaultArtwork(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                )
                Spacer(Modifier.height(14.dp))
                PaperPill(
                    text = "PREMIUM COLLECTION",
                    containerColor = VaultGoldSoft,
                    contentColor = Color(0xFF805A12)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "The Challenge Vault",
                    style = PaperTypography.headlineSmall,
                    color = colors.ink
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Ready for a greater challenge? Discover 24 carefully curated Sudoku puzzles " +
                        "designed to test your logic, patience and problem-solving skills.",
                    style = PaperTypography.bodyMedium,
                    color = colors.inkSecondary
                )
                Spacer(Modifier.height(12.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.paperSecondary, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    VaultBenefit("24 carefully curated Sudoku puzzles.")
                    VaultBenefit("Permanent access with one purchase.")
                    VaultBenefit("Future Vault additions included.")
                    VaultBenefit("Unlimited replays and offline play.")
                    VaultBenefit("No subscription or recurring payment.")
                }
                if (ownershipConflict) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Purchase linked to another profile",
                        style = PaperTypography.titleSmall,
                        color = VaultGold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "This Google Play account already owns The Challenge Vault, " +
                            "but the purchase is linked to another Paper Sudoku profile. " +
                            "Please sign in to the original profile to access your collection.",
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                } else message?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = it,
                        style = PaperTypography.bodySmall,
                        color = colors.inkSecondary
                    )
                }
                Spacer(Modifier.height(16.dp))
                if (ownershipConflict) {
                    QuietActionButton(
                        text = "Got it",
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    when {
                        purchaseEnabled && price != null -> {
                            PrimaryActionButton(
                                text = "Unlock Forever · $price",
                                onClick = onBuy,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = "One-time purchase. No recurring payments.",
                                style = PaperTypography.labelSmall,
                                color = colors.inkFaint
                            )
                        }
                        else -> Text(
                            text = if (price == null) {
                                "Price unavailable. Connect to Google Play and try again."
                            } else {
                                "Purchases are temporarily unavailable. Please try again later."
                            },
                            style = PaperTypography.bodySmall,
                            color = colors.inkFaint
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuietActionButton(
                            text = "Restore Purchases",
                            onClick = onRestore,
                            modifier = Modifier.weight(1f)
                        )
                        QuietActionButton(
                            text = "Not Now",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VaultBenefit(text: String) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(text = "✦", color = VaultGold, style = PaperTypography.bodyMedium)
        Spacer(Modifier.width(8.dp))
        Text(text = text, color = colors.inkSecondary, style = PaperTypography.bodySmall)
    }
}
