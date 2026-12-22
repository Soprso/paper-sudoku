package com.paper.sudoku.data.cloud

import android.util.Log
import com.paper.sudoku.data.partition.EphemeralPartitionController
import com.paper.sudoku.data.partition.GuestImportResult
import com.paper.sudoku.data.partition.LocalPartitionController
import com.paper.sudoku.data.partition.PartitionIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A one-time consent request shown after the first sign-in when the signed-out
 * guest partition still holds progress.
 *
 * Account data is never imported silently: the player must explicitly choose
 * between copying device progress into the account or keeping the guest profile
 * separate. The guest partition is preserved in either case.
 */
data class GuestImportPrompt(
    val uid: String,
    val displayName: String?
)

/**
 * Informational notice shown to an account that is *not* the owner of the
 * device's guest partition. It carries no import action: the guest progress
 * belongs to another Google account and is never merged into this one.
 */
data class GuestClaimNotice(
    val uid: String
)

/**
 * Owns the optional background synchronization lifecycle.
 *
 * The coordinator listens to Firebase Auth, connectivity and change requests,
 * then runs at most one merge at a time. It never runs before an explicit
 * sign-in, never prompts for login, and never gates local play. Every failure
 * leaves the local database untouched and marks the work as pending so the next
 * connectivity change retries it.
 *
 * It also owns the local partition switch. The active partition is changed to
 * the account *before* the identity or a merge is written, and every merge is
 * bound to the UID that started it. A sign-out or account switch therefore
 * aborts an in-flight run at its next checkpoint instead of letting it write
 * into the new account's storage.
 */
class CloudSyncCoordinator(
    private val authSession: AuthSession,
    private val syncEngine: CloudSyncEngine,
    private val connectivity: Connectivity,
    private val pendingReset: PendingResetStore,
    private val scope: CoroutineScope,
    private val partitions: LocalPartitionController = EphemeralPartitionController(),
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * Applies the Google identity to the local profile. Kept as a callback so
     * the coordinator has no dependency on the settings storage itself.
     */
    private val onAccountSignedIn: suspend (CloudAccount) -> Unit = {}
) {
    private val _state = MutableStateFlow<CloudSyncState>(CloudSyncState.SignedOut)
    val state: StateFlow<CloudSyncState> = _state.asStateFlow()

    private val _guestImportPrompt = MutableStateFlow<GuestImportPrompt?>(null)
    val guestImportPrompt: StateFlow<GuestImportPrompt?> = _guestImportPrompt.asStateFlow()

    private val _guestClaimNotice = MutableStateFlow<GuestClaimNotice?>(null)
    val guestClaimNotice: StateFlow<GuestClaimNotice?> = _guestClaimNotice.asStateFlow()

    /** The currently active local partition owner (guest or Google UID). */
    val activePartition: StateFlow<String> = partitions.active

    private val requests = Channel<String>(capacity = Channel.CONFLATED)
    private val mutex = Mutex()

    internal suspend fun drain(uid: String) {
        if (readyUid == uid) {
            readyUid = null
            cancelScheduled()
        }
        mutex.withLock { Unit }
    }

    private var started = false
    private var lastUid: String? = null
    @Volatile private var readyUid: String? = null
    @Volatile private var lastSyncAt = 0L
    @Volatile private var pending = false
    private var scheduled: Job? = null
    @Volatile private var retryCount = 0

    @Synchronized
    private fun cancelScheduled() {
        scheduled?.cancel()
        scheduled = null
    }

    @Synchronized
    private fun schedule(uid: String, millis: Long) {
        if (scheduled?.isActive == true) return
        scheduled = scope.launch {
            delay(millis)
            if (readyUid == uid && authSession.currentAccount.value?.uid == uid) {
                requests.trySend(uid)
            }
        }
    }

    /** Idempotent: the Application calls this exactly once. */
    fun start() {
        if (started) return
        started = true

        scope.launch {
            authSession.currentAccount.collect { account ->
                if (account == null || PartitionIds.normalize(account.uid) == PartitionIds.GUEST) {
                    readyUid = null
                    cancelScheduled()
                    // Signing out switches the UI back to the guest partition.
                    // Nothing is deleted: the account partition keeps its data.
                    partitions.activate(null)
                    lastUid = null
                    pending = false
                    _guestImportPrompt.value = null
                    _guestClaimNotice.value = null
                    _state.value = if (account == null) CloudSyncState.SignedOut
                        else CloudSyncState.AuthenticationRequired("Missing Firebase UID. Sign in again.")
                    return@collect
                }
                val newAccount = lastUid != account.uid
                if (newAccount) {
                    readyUid = null
                    cancelScheduled()
                    retryCount = 0
                    _guestImportPrompt.value = null
                }
                // Switch the active partition before writing identity or data so
                // a previous account can never receive this account's fields.
                partitions.activate(account.uid)
                lastUid = account.uid
                if (newAccount) lastSyncAt = 0L
                if (newAccount) _guestClaimNotice.value = null
                // Adopt the Google name/photo only for a never-customized local
                // profile; an edited name is preserved forever.
                runCatching { onAccountSignedIn(account) }

                if (newAccount &&
                    runCatching { partitions.shouldOfferGuestImport(account.uid) }
                        .getOrDefault(false)
                ) {
                    // Pause the first merge until the player decides whether the
                    // existing guest progress should be copied into this account.
                    _guestImportPrompt.value =
                        GuestImportPrompt(account.uid, account.displayName)
                    readyUid = account.uid
                    _state.value = CloudSyncState.AwaitingGuestChoice
                    return@collect
                }

                if (newAccount) {
                    if (runCatching {
                            partitions.shouldShowGuestClaimNotice(account.uid)
                        }.getOrDefault(false)
                    ) {
                        _guestClaimNotice.value = GuestClaimNotice(account.uid)
                    }

                    if (runCatching { partitions.guestClaimOwner() }.getOrNull() ==
                        account.uid
                    ) {
                        // The original import already supplied consent. Copying
                        // new guest progress (or resuming an interrupted import)
                        // before the merge keeps the cloud consistent and never
                        // asks the owner again.
                        val result = runCatching {
                            mutex.withLock { partitions.importGuestInto(account.uid) }
                        }
                        if (result.getOrNull() == GuestImportResult.CLAIMED_BY_OTHER &&
                            runCatching {
                                partitions.shouldShowGuestClaimNotice(account.uid)
                            }.getOrDefault(false)
                        ) {
                            _guestClaimNotice.value = GuestClaimNotice(account.uid)
                        }
                    }
                }

                if (newAccount && _state.value !is CloudSyncState.SigningIn) {
                    _state.value = CloudSyncState.Synchronizing
                }
                readyUid = account.uid
                requestSync(force = newAccount)
            }
        }

        scope.launch {
            requests.receiveAsFlow().collect { uid ->
                mutex.withLock { if (readyUid == uid) runSync(uid) }
            }
        }

        scope.launch {
            connectivity.isOnline.collect { online ->
                val uid = authSession.currentAccount.value?.uid ?: return@collect
                if (uid != readyUid || _guestImportPrompt.value != null) return@collect
                if (online) {
                    if (pending) requestSync(force = true)
                } else {
                    cancelScheduled()
                    pending = true
                    _state.value = CloudSyncState.OfflinePending
                }
            }
        }
    }

    /** Called by the Profile card before the account picker opens. */
    fun onSignInStarted() {
        if (authSession.currentAccount.value == null) {
            _state.value = CloudSyncState.SigningIn
        }
    }

    /** The picker was dismissed or the exchange failed; local play continues. */
    fun onSignInFailed() {
        if (authSession.currentAccount.value == null) {
            _state.value = CloudSyncState.SignedOut
        }
    }

    fun onAppForeground() {
        if (authSession.currentAccount.value == null || _guestImportPrompt.value != null) return
        if (!pending && connectivity.isCurrentlyOnline() && lastSyncAt > 0 &&
            clock() - lastSyncAt in 0 until MIN_SYNC_INTERVAL_MS) return
        requestSync()
    }

    fun retry() {
        retryCount = 0
        requestSync(force = true)
    }

    /**
     * Copies the guest partition into the newly signed-in account. This is a
     * deliberate, one-time action from the import prompt; it never deletes or
     * moves guest data.
     */
    fun importGuestData(): Job? {
        val prompt = _guestImportPrompt.value ?: return null
        _guestImportPrompt.value = null
        return scope.launch {
            val result = runCatching {
                // Share the merge mutex: no cloud run can observe a
                // half-copied guest import, and an account switch cannot
                // interleave a second importer.
                mutex.withLock { partitions.importGuestInto(prompt.uid) }
            }.getOrNull()
            if (result == GuestImportResult.CLAIMED_BY_OTHER &&
                runCatching { partitions.shouldShowGuestClaimNotice(prompt.uid) }
                    .getOrDefault(false)
            ) {
                _guestClaimNotice.value = GuestClaimNotice(prompt.uid)
            }
            if (authSession.currentAccount.value?.uid == prompt.uid) {
                requestSync(force = true)
            }
        }
    }

    /**
     * Dismisses the informational "guest progress belongs to another account"
     * dialog. The notice is only recorded as seen when the player closes it, so
     * a process death while it is open shows it again instead of hiding it.
     */
    fun dismissGuestClaimNotice() {
        val notice = _guestClaimNotice.value ?: return
        _guestClaimNotice.value = null
        scope.launch {
            runCatching { partitions.markGuestClaimNoticeSeen(notice.uid) }
        }
    }

    /** Keeps the guest profile separate and remembers the decision. */
    fun keepGuestSeparate(): Job? {
        val prompt = _guestImportPrompt.value ?: return null
        _guestImportPrompt.value = null
        return scope.launch {
            runCatching { partitions.markGuestImportResolved(prompt.uid) }
            if (authSession.currentAccount.value?.uid == prompt.uid) {
                requestSync(force = true)
            }
        }
    }

    /**
     * Persists an explicit local statistics reset as pending cloud work.
     *
     * The reset itself already succeeded locally. If the device is offline the
     * marker survives a restart and is applied before the next merge, so old
     * cloud rows cannot quietly resurrect the cleared history. It is stored in
     * the account's own partition and keyed by UID, so signing into another
     * account never deletes that account's data.
     */
    suspend fun clearCloudProgress() {
        val user = authSession.currentAccount.value ?: return
        pendingReset.markPending(user.uid)
        requestSync(force = true)
    }

    /**
     * Requests a merge. Requests are conflated, so a burst of local saves never
     * causes a burst of Firestore reads/writes.
     */
    @Synchronized
    fun requestSync(force: Boolean = false) {
        val account = authSession.currentAccount.value
        if (account == null) {
            if (_state.value !is CloudSyncState.SigningIn) {
                _state.value = CloudSyncState.SignedOut
            }
            return
        }
        // The import decision must be answered before the first merge so guest
        // progress is never uploaded implicitly.
        if (readyUid != account.uid || _guestImportPrompt.value?.uid == account.uid) {
            pending = true
            return
        }
        if (!connectivity.isCurrentlyOnline()) {
            pending = true
            _state.value = CloudSyncState.OfflinePending
            return
        }
        pending = true
        val remaining = MIN_SYNC_INTERVAL_MS - (clock() - lastSyncAt)
        if (!force && lastSyncAt > 0 && remaining > 0) {
            if (_state.value == CloudSyncState.FullySynchronized) _state.value = CloudSyncState.Pending
            schedule(account.uid, remaining.coerceAtMost(MIN_SYNC_INTERVAL_MS))
            return
        }
        cancelScheduled()
        requests.trySend(account.uid)
    }

    private suspend fun runSync(uid: String) {
        val user = authSession.currentAccount.value?.takeIf { it.uid == uid } ?: return
        partitions.awaitReady()
        val isActive: () -> Boolean = {
            readyUid == uid && authSession.currentAccount.value?.uid == user.uid &&
                partitions.active.value == user.uid
        }
        // A run may be dequeued after an account switch; never start it for the
        // previous UID.
        if (!isActive()) return
        if (_guestImportPrompt.value?.uid == user.uid) {
            pending = true
            return
        }
        if (!connectivity.isCurrentlyOnline()) {
            pending = true
            _state.value = CloudSyncState.OfflinePending
            return
        }

        pending = false
        _state.value = CloudSyncState.Synchronizing
        suspend fun attempt(refresh: Boolean) {
            serverRequest("Firebase authentication") {
                authSession.ensureAuthenticated(user.uid, refresh)
            }
            if (!isActive()) throw StaleSyncException(user.uid)
            // Apply a reset made earlier (possibly offline) before reading the
            // cloud, otherwise the merge would restore the cleared history. The
            // marker lives in this account's partition and is keyed by UID.
            if (pendingReset.pendingUid() == user.uid) {
                if (!isActive()) throw StaleSyncException(user.uid)
                syncEngine.clearRemoteProgress(user.uid)
                if (!isActive()) throw StaleSyncException(user.uid)
                pendingReset.clearPending()
            }
            syncOperation("Merge account progress") {
                syncEngine.sync(
                    uid = user.uid,
                    onPhase = { phase ->
                        if (isActive() && connectivity.isCurrentlyOnline()) _state.value = phase
                    },
                    isActive = isActive
                )
            }
        }
        try {
            try {
                attempt(refresh = false)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                if (!isActive() || !SyncFailure(error).authentication) throw error
                Log.w("PaperSync", "Firebase session rejected; refreshing once")
                attempt(refresh = true)
            }
            // A sign-out during a merge must win; the auth collector already set
            // SignedOut and the cloud session is gone.
            if (isActive()) {
                lastSyncAt = clock()
                retryCount = 0
                _state.value = when {
                    !connectivity.isCurrentlyOnline() -> CloudSyncState.OfflinePending
                    pending -> CloudSyncState.Pending
                    else -> CloudSyncState.FullySynchronized
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: StaleSyncException) {
            // The account changed while this run was in flight. The new account
            // has already queued its own run; the stale one writes nothing more.
            pending = true
        } catch (error: Exception) {
            if (!isActive()) return
            pending = true
            val failure = SyncFailure(error)
            val state = failure.state()
            Log.e("PaperSync", CloudSyncPolicy.statusMessage(state))
            if (!connectivity.isCurrentlyOnline()) {
                _state.value = CloudSyncState.OfflinePending
            } else {
                _state.value = state
                if (failure.transient && retryCount < 3) {
                    cancelScheduled()
                    schedule(user.uid, 5_000L shl retryCount++)
                }
            }
        }
    }

    companion object {
        /**
         * Local saves are cheap, cloud reads are not. Merges triggered by
         * autosave/settings therefore coalesce into at most one run per two
         * minutes, while an explicit completion or manual retry still syncs
         * immediately.
         */
        private const val MIN_SYNC_INTERVAL_MS = 120_000L
    }
}
