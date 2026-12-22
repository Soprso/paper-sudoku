package com.paper.sudoku.data.partition

import androidx.room.withTransaction
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.preferences.LegacyPartitionMigration
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.data.repository.HexRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Stable identifiers for the local storage partitions.
 *
 * The guest partition is named explicitly instead of being represented by
 * `null`, so every Room query and every DataStore key has one unambiguous
 * owner. Google UIDs are used verbatim as partition ids; Firebase guarantees
 * they are URL-safe, which also makes them safe inside a DataStore key name.
 */
object PartitionIds {
    const val GUEST = "guest"

    /** Prefix applied to every account-scoped DataStore key. */
    const val DATA_PREFIX = "p_"

    fun normalize(uid: String?): String =
        uid?.takeIf { it.isNotBlank() } ?: GUEST

    /** Prefix for all keys belonging to [owner]. */
    fun dataPrefix(owner: String): String = "$DATA_PREFIX${normalize(owner)}_"

    /** The owner part of a prefixed DataStore key, or null for legacy keys. */
    fun ownerOfKey(key: String): String? {
        if (!key.startsWith(DATA_PREFIX)) return null
        val rest = key.removePrefix(DATA_PREFIX)
        val separator = rest.indexOf('_')
        if (separator <= 0) return null
        return rest.substring(0, separator)
    }

    /** The unscoped key name for a prefixed key, or null for legacy keys. */
    fun baseOfKey(key: String): String? {
        if (!key.startsWith(DATA_PREFIX)) return null
        val rest = key.removePrefix(DATA_PREFIX)
        val separator = rest.indexOf('_')
        if (separator <= 0) return null
        return rest.substring(separator + 1)
    }
}

/**
 * The active local partition plus a one-shot readiness gate.
 *
 * Repositories and the settings DataStore wait for [awaitReady] before they
 * read or write, which guarantees that the one-time legacy ownership
 * migration has finished before any UI or sync observes account data.
 */
class PartitionState(
    initialOwner: String = PartitionIds.GUEST,
    initiallyReady: Boolean = false
) {
    private val _active = MutableStateFlow(PartitionIds.normalize(initialOwner))
    val active: StateFlow<String> = _active.asStateFlow()

    private val readySignal = CompletableDeferred<Unit>()

    @Volatile
    private var explicitlyActivated = initiallyReady

    init {
        if (initiallyReady) readySignal.complete(Unit)
    }

    val current: String get() = _active.value
    private val retired = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    fun retired(owner: String) = owner in retired

    @Synchronized
    fun retire(uid: String) {
        require(uid.isNotBlank() && uid != PartitionIds.GUEST)
        retired.add(uid)
        if (current == uid) activate(null)
    }

    @Synchronized
    fun activate(uid: String?) {
        if (uid != null && retired(uid)) return
        explicitlyActivated = true
        _active.value = PartitionIds.normalize(uid)
    }

    /**
     * Applies the partition derived from the persisted Firebase session unless a
     * live auth event already selected one. This prevents a slow startup
     * migration from overriding the account the coordinator has just switched
     * to.
     */
    fun adoptInitialOwner(uid: String?) {
        if (!explicitlyActivated) {
            _active.value = PartitionIds.normalize(uid)
        }
        explicitlyActivated = true
    }

    fun markReady() {
        readySignal.complete(Unit)
    }

    suspend fun awaitReady() {
        readySignal.await()
    }

    companion object {
        /** A ready guest-only state used by unit tests and isolated helpers. */
        fun readyGuest(): PartitionState =
            PartitionState(PartitionIds.GUEST, initiallyReady = true)
    }
}

/**
 * The subset of partition behaviour the cloud coordinator needs. Keeping it an
 * interface lets the coordinator be tested without a Room database, DataStore
 * or Firebase.
 */
interface LocalPartitionController {
    val active: StateFlow<String>

    suspend fun awaitReady()

    fun activate(uid: String?)

    /** True when the signed-out/guest partition holds progress or settings. */
    suspend fun guestDataAvailable(): Boolean = false

    /** UID that currently owns the guest partition, if it has been claimed. */
    suspend fun guestClaimOwner(): String? = null

    /** True when the one-time import choice has not yet been answered. */
    suspend fun shouldOfferGuestImport(uid: String): Boolean = false

    /**
     * True when [uid] should be told that the guest partition belongs to a
     * different account. Never true for the owner itself.
     */
    suspend fun shouldShowGuestClaimNotice(uid: String): Boolean = false

    /** Records that the informational claim notice was shown to [uid]. */
    suspend fun markGuestClaimNoticeSeen(uid: String) = Unit

    /**
     * Copies eligible guest progress and preferences into [uid], never moving
     * or deleting the guest partition. Replaying this call is idempotent.
     */
    suspend fun importGuestInto(uid: String): GuestImportResult =
        GuestImportResult.NOTHING_NEW

    suspend fun markGuestImportResolved(uid: String) = Unit
}

/**
 * A process-local partition controller for unit tests and helpers that do not
 * own a database. It keeps the active owner in memory and never migrates or
 * imports anything.
 */
class EphemeralPartitionController(
    initialOwner: String = PartitionIds.GUEST
) : LocalPartitionController {
    private val state = PartitionState(initialOwner, initiallyReady = true)

    override val active: StateFlow<String> = state.active

    override suspend fun awaitReady() = state.awaitReady()

    override fun activate(uid: String?) = state.activate(uid)
}

/**
 * Owns account isolation for local storage.
 *
 * On the first launch after the partition upgrade, existing rows are attributed
 * to the last signed-in Google account (the legacy `google_uid`) when one is
 * known, otherwise they stay in the guest partition. This is the conservative
 * choice from the isolation audit: pre-migration data can never be silently
 * inherited by a different account.
 */
class PartitionManager(
    private val database: AppDatabase,
    private val settingsRepository: SettingsRepository,
    private val partitionState: PartitionState,
    private val clock: () -> Long = System::currentTimeMillis,
    private val miniRepository: MiniRepository? = null,
    private val hexRepository: HexRepository? = null
) : LocalPartitionController {

    private val initialization = Mutex()

    /**
     * Serializes claim reservation, row copying and claim completion. Rapid
     * sign-ins or a UI import racing the auth coordinator can therefore never
     * interleave two accounts into the guest partition.
     */
    private val guestImport = Mutex()

    @Volatile
    private var initialized = false

    override val active: StateFlow<String> = partitionState.active

    override suspend fun awaitReady() = partitionState.awaitReady()

    override fun activate(uid: String?) = partitionState.activate(uid)

    /**
     * Resolves the persisted Firebase account into a partition and performs the
     * one-time legacy ownership migration. Safe to call more than once.
     */
    suspend fun initialize(initialUid: String?) {
        initialization.withLock {
            if (initialized) return
            try {
                val migration = settingsRepository.migrateLegacyPartitions()
                val legacyOwner =
                    migration?.ownerUid ?: settingsRepository.legacyPartitionOwner()
                if (legacyOwner != null &&
                    settingsRepository.legacyRoomAdoptionPending()
                ) {
                    adoptLegacyRows(LegacyPartitionMigration(legacyOwner))
                    settingsRepository.clearLegacyRoomAdoptionPending()
                }
                inferLegacyGuestClaim()
                partitionState.adoptInitialOwner(initialUid)
            } finally {
                partitionState.markReady()
                initialized = true
            }
        }
    }

    private suspend fun adoptLegacyRows(migration: LegacyPartitionMigration) {
        val target = migration.ownerUid
        if (target == PartitionIds.GUEST) return
        database.withTransaction {
            database.completedGameDao().reassignOwner(PartitionIds.GUEST, target)
            database.gameSessionDao().reassignOwner(PartitionIds.GUEST, target)
            database.dailyPuzzleDao().reassignOwner(PartitionIds.GUEST, target)
        }
    }

    /**
     * Attributes guests imported by the pre-claim build.
     *
     * The old implementation only stored a per-account "prompt answered" flag,
     * which cannot distinguish "imported" from "kept separate". Exact copies of
     * guest completions are reliable evidence instead. One owner becomes the
     * claim owner; several owners produce the conservative multi-account block.
     * No copy is deleted and no account partition is modified.
     */
    private suspend fun inferLegacyGuestClaim() {
        if (settingsRepository.guestClaim() != null) return
        val guestRows = database.completedGameDao().countForOwner(PartitionIds.GUEST) +
            database.gameSessionDao().countForOwner(PartitionIds.GUEST) +
            database.dailyPuzzleDao().countForOwner(PartitionIds.GUEST)
        if (guestRows == 0) return

        val owners = database.completedGameDao().ownersWithCopiedGuestCompletions()
        when {
            owners.size == 1 -> settingsRepository.completeGuestClaim(
                uid = owners.single(),
                importedRecords = 0,
                at = clock()
            )

            owners.size > 1 -> settingsRepository.completeGuestClaim(
                uid = LEGACY_MULTI_CLAIM_OWNER,
                importedRecords = 0,
                at = clock()
            )
        }
    }

    override suspend fun guestDataAvailable(): Boolean {
        partitionState.awaitReady()
        return guestDataAvailableLocked()
    }

    private suspend fun guestDataAvailableLocked(): Boolean {
        val hasRows = database.completedGameDao().countForOwner(PartitionIds.GUEST) > 0 ||
            database.gameSessionDao().countForOwner(PartitionIds.GUEST) > 0 ||
            database.dailyPuzzleDao().countForOwner(PartitionIds.GUEST) > 0
        return hasRows || hexRepository?.hasGuestProgress() == true || miniRepository?.hasGuestProgress() == true ||
            settingsRepository.partitionHasData(PartitionIds.GUEST)
    }

    override suspend fun guestClaimOwner(): String? {
        partitionState.awaitReady()
        return settingsRepository.guestClaim()?.ownerUid
    }

    override suspend fun shouldOfferGuestImport(uid: String): Boolean {
        partitionState.awaitReady()
        // An existing claim always suppresses the consent dialog, even for the
        // owner: owner sign-ins import new guest progress silently because the
        // original import already supplied consent.
        if (settingsRepository.guestClaim() != null) return false
        return !settingsRepository.guestImportResolved(uid) && guestDataAvailableLocked()
    }

    override suspend fun shouldShowGuestClaimNotice(uid: String): Boolean {
        partitionState.awaitReady()
        val claim = settingsRepository.guestClaim() ?: return false
        if (claim.ownerUid == uid) return false
        if (!guestDataAvailableLocked()) return false
        return settingsRepository.guestClaimNoticeOwner(uid) != claim.ownerUid
    }

    override suspend fun markGuestClaimNoticeSeen(uid: String) {
        partitionState.awaitReady()
        val claim = settingsRepository.guestClaim() ?: return
        settingsRepository.markGuestClaimNoticeSeen(uid, claim.ownerUid)
    }

    override suspend fun importGuestInto(uid: String): GuestImportResult {
        partitionState.awaitReady()
        return guestImport.withLock {
            if (partitionState.retired(uid)) return@withLock GuestImportResult.CLAIMED_BY_OTHER
            val existing = settingsRepository.guestClaim()
            if (existing != null && existing.ownerUid != uid) {
                return@withLock GuestImportResult.CLAIMED_BY_OTHER
            }
            if (existing == null && !guestDataAvailableLocked()) {
                return@withLock GuestImportResult.NOTHING_NEW
            }

            // A pending reservation is written first. It is not a successful
            // claim: claimedAt stays null until every copy below commits.
            val reservation = existing ?: settingsRepository.beginGuestClaim(uid)
            if (reservation == null || reservation.ownerUid != uid) {
                return@withLock GuestImportResult.CLAIMED_BY_OTHER
            }

            val roomImported = database.withTransaction {
                val before = localRecordCount(uid)
                database.completedGameDao().copyPartition(PartitionIds.GUEST, uid)
                database.gameSessionDao().copyPartition(PartitionIds.GUEST, uid)
                database.dailyPuzzleDao().copyPartition(PartitionIds.GUEST, uid)
                (localRecordCount(uid) - before).coerceAtLeast(0)
            }
            settingsRepository.copyPartition(PartitionIds.GUEST, uid)
            val imported = roomImported + (hexRepository?.importGuest(uid) ?: 0) + (miniRepository?.importGuest(uid) ?: 0)
            val guestBadges = settingsRepository.achievementUnlockTimestampsFor(PartitionIds.GUEST)
                .filterKeys { it.startsWith("mini_") || it.startsWith("hex_") }
            settingsRepository.applySyncedAchievementsFor(uid, guestBadges)
            settingsRepository.completeGuestClaim(
                uid = uid,
                importedRecords = imported,
                at = clock()
            ) ?: return@withLock GuestImportResult.CLAIMED_BY_OTHER
            settingsRepository.markGuestImportResolved(uid)

            if (existing == null || imported > 0) {
                GuestImportResult.IMPORTED
            } else {
                GuestImportResult.NOTHING_NEW
            }
        }
    }

    private suspend fun localRecordCount(owner: String): Int =
        database.completedGameDao().countForOwner(owner) +
            database.gameSessionDao().countForOwner(owner) +
            database.dailyPuzzleDao().countForOwner(owner)

    override suspend fun markGuestImportResolved(uid: String) {
        settingsRepository.markGuestImportResolved(uid)
    }
}
