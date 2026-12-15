package com.paper.sudoku.data.cloud

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Small ports between the optional cloud feature and the rest of the app.
 *
 * The real implementations are Firebase / Android specific, but the sync
 * coordinator only needs these three capabilities. Keeping them as interfaces
 * lets the merge/resume/sign-out behaviour be tested without a device, a
 * network or a Firebase project, and keeps the feature easy to remove.
 */
interface AuthSession {
    /** Null while signed out. Never changes without a user action. */
    val currentAccount: StateFlow<CloudAccount?>

    /** Check the SDK session for this UID, refreshing once if Firebase rejects it. */
    suspend fun ensureAuthenticated(uid: String, refresh: Boolean) {
        if (currentAccount.value?.uid != uid) throw StaleSyncException(uid)
    }

    /** Only invoked from the explicit Profile sign-in tap. */
    suspend fun signIn(activityContext: Context): Result<CloudAccount>

    /** Ends the cloud session only; local progress is never touched. */
    suspend fun signOut(context: Context)
}

/** The merge implementation used by the coordinator. */
interface CloudSyncEngine {
    /**
     * Merges the account identified by [uid] with its own local partition.
     *
     * [isActive] is polled before every local transaction and every cloud write
     * batch. It returns false as soon as the signed-in account changes, which
     * aborts the stale run without any cross-partition write.
     */
    suspend fun sync(
        uid: String,
        onPhase: (CloudSyncState) -> Unit,
        isActive: () -> Boolean = { true }
    ): SyncOutcome

    /** Mirrors an explicit statistics reset. */
    suspend fun clearRemoteProgress(uid: String)
}

/** Connectivity is consulted only to resume/queue a cloud merge. */
interface Connectivity {
    val isOnline: Flow<Boolean>

    fun isCurrentlyOnline(): Boolean
}

/**
 * Persisted intent for an explicit statistics reset that still has to reach the
 * cloud. Stored per UID so a reset can never delete another account's history.
 */
interface PendingResetStore {
    suspend fun markPending(uid: String)

    suspend fun pendingUid(): String?

    suspend fun clearPending()
}

/** Result of one merge pass. Used only for reporting the phase to the UI. */
data class SyncOutcome(
    val initialBackup: Boolean,
    val restored: Boolean
)

/**
 * Thrown inside a merge when the signed-in account or the active partition
 * changed. It is a normal, expected cancellation, not a user-visible failure.
 */
class StaleSyncException(val uid: String) :
    Exception("Sync for $uid was superseded by an account change.")
