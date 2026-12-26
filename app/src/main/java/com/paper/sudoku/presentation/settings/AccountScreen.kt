package com.paper.sudoku.presentation.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.auth.DeletionState
import com.paper.sudoku.data.auth.VerificationFailure
import com.paper.sudoku.presentation.components.*
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun AccountScreen(
    app: SudokuApplication,
    owner: String? = null,
    restore: Boolean = false,
    deletion: DeletionState = DeletionState.IDLE,
    back: () -> Unit = {}
) {
    val colors = LocalSudokuColors.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accepted by remember(owner) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val retry = deletion == DeletionState.FAILED
    var error by remember(owner, retry) { mutableStateOf(if (retry) app.deletion.guidance else null) }
    var restored by remember { mutableStateOf(false) }
    val currentAccount by app.authRepository.currentAccount.collectAsStateWithLifecycle()
    LaunchedEffect(deletion) {
        if (deletion == DeletionState.DONE) {
            kotlinx.coroutines.delay(1200)
            app.deletion.dismiss()
        }
    }
    BackHandler(enabled = busy || deletion != DeletionState.IDLE) {
        if (!busy) { if (retry) back() else app.deletion.dismiss() }
    }
    Box(Modifier.fillMaxSize().paperTexture(colors).safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(when {
                deletion == DeletionState.DONE -> "Account deleted"
                restore -> "Restore Challenge Vault"
                else -> "Delete Account"
            }, style = PaperTypography.headlineLarge, color = colors.ink)
            if (retry && (owner == null || currentAccount?.uid != owner)) {
                Text("Your sign-in changed. Check your account before trying again.")
                QuietActionButton("Return to Settings", back)
                return@Column
            }
            if (deletion != DeletionState.IDLE && !retry) {
                Text(when (deletion) {
                    DeletionState.CHECKING -> "Checking your deletion request…"
                    DeletionState.PENDING -> "Deletion is in progress. You can close the app and check back later."
                    DeletionState.RETRY -> "Deletion isn’t confirmed yet. Check your connection and retry to finish cleanup."
                    else -> "Your account and its progress have been removed. Your guest puzzles are still here."
                }, style = PaperTypography.bodyLarge, color = colors.ink)
                when (deletion) {
                    DeletionState.RETRY -> PrimaryActionButton("Retry", app.deletion::resume)
                    DeletionState.DONE -> PrimaryActionButton("Back to Home", app.deletion::dismiss)
                    else -> CircularProgressIndicator(color = colors.accent)
                }
                if (deletion == DeletionState.PENDING ||
                    (deletion == DeletionState.RETRY && app.deletion.acceptedUid != null)) {
                    QuietActionButton("Continue as guest", app.deletion::dismiss,
                        Modifier.fillMaxWidth(), enabled = !busy)
                }
                return@Column
            }
            val uid = checkNotNull(owner)
            val account = currentAccount?.takeIf { it.uid == uid }
            Text(account?.email ?: account?.displayName ?: "Google account",
                style = PaperTypography.titleMedium, color = colors.accent)
            PaperCard(Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (restore) {
                        Text(if (restored) "Your Challenge Vault is unlocked." else
                            "Use the original Google sign-in and the Play account that bought the Vault. You can also verify an older purchase here before deleting your account. Deleted progress cannot be restored.",
                            style = PaperTypography.bodyLarge, color = colors.ink)
                    } else {
                        Text("This is permanent. You can’t undo it.", style = PaperTypography.titleLarge, color = colors.error)
                        Text("We’ll delete your Paper Sudoku sign-in, profile, leaderboard entry, saved boards, scores, streaks, achievements and account settings from the cloud and this device.",
                            style = PaperTypography.bodyLarge, color = colors.ink)
                        Text("Your Google account, guest progress and other profiles are unaffected.",
                            style = PaperTypography.bodyMedium, color = colors.inkSecondary)
                        Text("If you entered an unpublished Saturday Championship, deletion permanently withdraws that entry and removes eligibility for its results. Published historical rankings remain anonymized and prizes are not redistributed.",
                            style = PaperTypography.bodyMedium, color = colors.inkSecondary)
                        Text("Purchases", style = PaperTypography.titleLarge, color = colors.ink)
                        Text("Free Pencils are lost. Verified unused paid Pencils can return when you sign in again with the original Google account. Spent Pencils won’t return. Unverified balances need review. Finish pending purchases first.",
                            style = PaperTypography.bodyMedium, color = colors.ink)
                        Text("Vault access is removed. Recovery requires verified original Google and Play ownership. For older purchases, use Restore Challenge Vault in Settings before deleting. Support review may be needed. We retain limited purchase and fraud-prevention records.",
                            style = PaperTypography.bodyMedium, color = colors.ink)
                    }
                }
            }
            if (!restore) Row(Modifier.fillMaxWidth().toggleable(accepted, enabled = !busy,
                role = Role.Checkbox, onValueChange = { accepted = it }), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(accepted, null, Modifier.size(48.dp))
                Text("I understand that my account and progress will be permanently deleted.",
                    style = PaperTypography.bodyMedium, color = colors.ink)
            }
            error?.let { Text(it, style = PaperTypography.bodyMedium, color = colors.error) }
            if (restore && error != null) {
                QuietActionButton("Find support on Google Play", {
                    val listing = android.net.Uri.parse("https://play.google.com/store/apps/details?id=com.paper.sudoku")
                    runCatching {
                        context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, listing))
                    }.onFailure { error = "Open Paper Sudoku in Google Play and choose App support." }
                })
            }
            if (busy) CircularProgressIndicator(color = colors.accent)
            if (!restored) {
                Button(shape = SmallActionShape,
                    enabled = !busy && (restore || accepted),
                    colors = ButtonDefaults.buttonColors(containerColor = if (restore) colors.accent else colors.error),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    onClick = {
                        busy = true
                        error = null
                        scope.launch {
                            try {
                                app.authRepository.reauthenticate(context, uid)
                                check(app.authRepository.currentAccount.value?.uid == uid)
                                if (restore) {
                                    check(app.billing.restoreVault(uid))
                                    restored = true
                                } else app.deletion.submit(uid)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = if (restore) "Couldn’t verify ownership. Retry with the original accounts or contact Shadow Studio Labs for manual review with your Play order ID."
                                    else (e as? VerificationFailure)?.guidance ?: "Check your signed-in account and retry verification."
                            } finally { busy = false }
                        }
                    }
                ) {
                    Text(if (restore) "Verify and Restore" else if (error != null) "Retry verification and delete" else "Delete My Account", style = PaperTypography.labelLarge)
                }
            }
            QuietActionButton(if (restore) "Back to Settings" else "Cancel and return to Settings",
                back, Modifier.fillMaxWidth(), enabled = !busy)
        }
    }
}
