package com.paper.sudoku.data.cloud

import com.paper.sudoku.domain.model.PlayerProfile

/**
 * Everything the Profile screen needs to describe the cloud connection.
 *
 * The local Room database and DataStore remain authoritative for gameplay.
 * These states only describe the optional background backup, never a
 * prerequisite for playing.
 */
sealed interface CloudSyncState {
    /** No Google account is signed in. Local play continues normally. */
    data object SignedOut : CloudSyncState

    /** The account picker is open or the ID token is being exchanged. */
    data object SigningIn : CloudSyncState

    /** First upload of existing local progress to an empty cloud account. */
    data object InitialBackup : CloudSyncState

    /** An existing cloud account is being merged into this device. */
    data object Restoring : CloudSyncState

    /** A regular background merge is running. */
    data object Synchronizing : CloudSyncState

    /** Local and cloud data are identical as of the last successful run. */
    data object FullySynchronized : CloudSyncState

    /** A local change is waiting for connectivity. Never blocks gameplay. */
    data object OfflinePending : CloudSyncState

    data object AwaitingGuestChoice : CloudSyncState
    data object Pending : CloudSyncState
    data class AuthenticationRequired(val message: String) : CloudSyncState

    /** The last attempt failed; local play is unaffected and retry is available. */
    data class Failed(val message: String) : CloudSyncState
}

/** A signed-in Google account reduced to the fields the UI displays. */
data class CloudAccount(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val photoUrl: String?
)

/**
 * Syncable gameplay settings. Profile identity is synced separately so a
 * customized name is never overwritten by an unrelated settings merge.
 *
 * [updatedAt] stores a per-field millisecond timestamp. Per-field stamps make
 * the merge granular: changing sound on one device and the theme on another
 * keeps both changes instead of letting a whole-document last-write-wins
 * discard one of them.
 */
data class SyncableSettings(
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val highlightMatchingNumbers: Boolean = true,
    val highlightMistakes: Boolean = true,
    val immediateConflictWarnings: Boolean = true,
    val autoRemoveConflictingNotes: Boolean = true,
    val mistakeLimit: Int = 3,
    val themeMode: String = "LIGHT",
    val updatedAt: Map<String, Long> = emptyMap()
) {
    companion object {
        const val FIELD_SOUND = "soundEnabled"
        const val FIELD_HAPTICS = "hapticsEnabled"
        const val FIELD_HIGHLIGHT_MATCHING = "highlightMatchingNumbers"
        const val FIELD_HIGHLIGHT_MISTAKES = "highlightMistakes"
        const val FIELD_CONFLICT_WARNINGS = "immediateConflictWarnings"
        const val FIELD_AUTO_REMOVE_NOTES = "autoRemoveConflictingNotes"
        const val FIELD_MISTAKE_LIMIT = "mistakeLimit"
        const val FIELD_THEME = "themeMode"

        /** Exactly the settings that exist locally. Nothing is invented. */
        val ALL_FIELDS = listOf(
            FIELD_SOUND,
            FIELD_HAPTICS,
            FIELD_HIGHLIGHT_MATCHING,
            FIELD_HIGHLIGHT_MISTAKES,
            FIELD_CONFLICT_WARNINGS,
            FIELD_AUTO_REMOVE_NOTES,
            FIELD_MISTAKE_LIMIT,
            FIELD_THEME
        )
    }
}

/** Syncable profile identity. [customized] is true after a manual edit. */
data class SyncableProfile(
    val name: String = PlayerProfile.DEFAULT_NAME,
    val avatarId: String = PlayerProfile.DEFAULT_AVATAR_ID,
    val customized: Boolean = false,
    val updatedAt: Long = 0L
)

/** The decision the profile merge takes for this device. */
enum class ProfileResolution {
    /** Keep the local profile and upload it. */
    UPLOAD_LOCAL,

    /** Apply the cloud profile locally. */
    APPLY_CLOUD,

    /** Both sides already agree; no write is needed. */
    IN_SYNC
}

/**
 * Pure policy helpers, kept free of Android and Firebase so they can be tested
 * quickly on the JVM and reused by the coordinator.
 */
object CloudSyncPolicy {
    /**
     * Sync is only ever considered for a signed-in account while a usable
     * network exists. A false result never affects local gameplay.
     */
    fun shouldAttemptSync(signedIn: Boolean, online: Boolean): Boolean =
        signedIn && online

    /**
     * A signed-out app is always fully local. This is deliberately explicit so
     * no caller can accidentally queue a background cloud task without an
     * authenticated UID.
     */
    fun isLocalOnly(signedIn: Boolean): Boolean = !signedIn

    /** Short, calm status copy for the Profile card. */
    fun statusMessage(state: CloudSyncState): String = when (state) {
        CloudSyncState.SignedOut -> "Playing locally. Sign in to back up your progress."
        CloudSyncState.SigningIn -> "Signing in…"
        CloudSyncState.InitialBackup -> "Uploading your local progress…"
        CloudSyncState.Restoring -> "Bringing your cloud progress to this device…"
        CloudSyncState.Synchronizing -> "Syncing…"
        CloudSyncState.FullySynchronized -> "Synced. Cloud backup is up to date."
        CloudSyncState.OfflinePending -> "Waiting for network. Changes will sync when you reconnect."
        CloudSyncState.AwaitingGuestChoice -> "Sync paused. Choose whether to import guest progress."
        CloudSyncState.Pending -> "Changes saved locally. Sync scheduled."
        is CloudSyncState.AuthenticationRequired -> "Authentication required. ${state.message}"
        is CloudSyncState.Failed -> "Sync failed. ${state.message}"
    }
}
