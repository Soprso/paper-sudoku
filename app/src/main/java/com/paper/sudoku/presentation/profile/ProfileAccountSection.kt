package com.paper.sudoku.presentation.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paper.sudoku.R
import com.paper.sudoku.data.cloud.CloudAccount
import com.paper.sudoku.data.cloud.CloudSyncPolicy
import com.paper.sudoku.data.cloud.CloudSyncState
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography

/**
 * Cloud account area inside the unified profile card.
 *
 * Signed out it is the app's only sign-in affordance. Signed in it shows the
 * background sync status, a retry action and sign-out. It never opens
 * automatically and its failures never block local play.
 */
@Composable
internal fun ProfileCloudSection(
    state: CloudSyncState,
    account: CloudAccount?,
    authError: String?,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onRetrySync: () -> Unit
) {
    if (account == null) {
        SignedOutSection(
            state = state,
            error = authError,
            onSignIn = onSignIn
        )
    } else {
        SignedInSection(
            state = state,
            error = authError,
            onSignOut = onSignOut,
            onRetrySync = onRetrySync
        )
    }
}

@Composable
private fun SignedOutSection(
    state: CloudSyncState,
    error: String?,
    onSignIn: () -> Unit
) {
    val colors = LocalSudokuColors.current
    val signingIn = state is CloudSyncState.SigningIn

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = !signingIn, onClick = onSignIn)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(colors.paperSecondary, CircleShape)
                    .border(1.dp, colors.border, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                GoogleLogo(modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Login to save your progress",
                    style = PaperTypography.titleMedium,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Optional. Back up your puzzles across devices.",
                    style = PaperTypography.bodySmall,
                    color = colors.inkSecondary,
                    maxLines = 2
                )
            }
            if (signingIn) {
                Spacer(Modifier.width(10.dp))
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = PaperTypography.bodySmall,
                color = colors.error
            )
        }

        if (state is CloudSyncState.Failed) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = CloudSyncPolicy.statusMessage(state),
                style = PaperTypography.bodySmall,
                color = colors.inkSecondary
            )
        }
    }
}

@Composable
private fun SignedInSection(
    state: CloudSyncState,
    error: String?,
    onSignOut: () -> Unit,
    onRetrySync: () -> Unit
) {
    val colors = LocalSudokuColors.current
    // A restored Firebase session can render one frame before the coordinator
    // publishes its first sync phase. Signed out copy would contradict the
    // visible account, so show the in-progress state instead.
    val visibleState = if (state is CloudSyncState.SignedOut) {
        CloudSyncState.Synchronizing
    } else {
        state
    }
    val statusColor = statusColor(visibleState)
    val retryable = visibleState is CloudSyncState.Failed ||
        visibleState is CloudSyncState.OfflinePending

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (visibleState is CloudSyncState.SigningIn ||
                visibleState is CloudSyncState.InitialBackup ||
                visibleState is CloudSyncState.Restoring ||
                visibleState is CloudSyncState.Synchronizing
            ) {
                CircularProgressIndicator(
                    color = colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
            } else {
                Icon(
                    imageVector = statusIcon(visibleState),
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(Modifier.width(7.dp))
            Text(
                text = CloudSyncPolicy.statusMessage(visibleState),
                style = PaperTypography.bodySmall,
                color = statusColor,
                modifier = Modifier.weight(1f),
                maxLines = 2
            )
            if (retryable) {
                Spacer(Modifier.width(6.dp))
                RetryAction(onClick = onRetrySync)
            }
        }

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = error,
                style = PaperTypography.bodySmall,
                color = colors.error
            )
        }

        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.border)
        )
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(onClick = onSignOut)
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Logout,
                contentDescription = null,
                tint = colors.inkSecondary,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Sign out",
                style = PaperTypography.labelMedium,
                color = colors.inkSecondary
            )
        }
    }
}

@Composable
private fun RetryAction(onClick: () -> Unit) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Refresh,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = "Retry",
            style = PaperTypography.labelMedium.copy(fontSize = 12.sp),
            color = colors.accent,
            fontWeight = FontWeight.SemiBold
        )
    }
}

/** A quiet "signed in with Google" marker shown beside the profile name. */
@Composable
internal fun GoogleSignedInBadge(modifier: Modifier = Modifier) {
    val colors = LocalSudokuColors.current
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(colors.sageAccentSoft)
            .padding(horizontal = 7.dp, vertical = 3.dp)
            .semantics { contentDescription = "Signed in with Google" },
        verticalAlignment = Alignment.CenterVertically
    ) {
        GoogleLogo(modifier = Modifier.size(11.dp))
        Spacer(Modifier.width(4.dp))
        Text(
            text = "Signed in",
            style = PaperTypography.labelSmall.copy(
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = colors.correct,
            maxLines = 1
        )
    }
}

@Composable
internal fun GoogleLogo(modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.ic_google_g),
        contentDescription = "Google",
        modifier = modifier
    )
}

@Composable
private fun statusColor(state: CloudSyncState): Color {
    val colors = LocalSudokuColors.current
    return when (state) {
        is CloudSyncState.Failed -> colors.error
        is CloudSyncState.OfflinePending -> colors.hint
        is CloudSyncState.FullySynchronized -> colors.correct
        else -> colors.inkSecondary
    }
}

private fun statusIcon(state: CloudSyncState): ImageVector = when (state) {
    is CloudSyncState.FullySynchronized -> Icons.Outlined.CheckCircle
    is CloudSyncState.OfflinePending -> Icons.Outlined.CloudOff
    is CloudSyncState.Failed -> Icons.Outlined.ErrorOutline
    else -> Icons.Outlined.Sync
}
