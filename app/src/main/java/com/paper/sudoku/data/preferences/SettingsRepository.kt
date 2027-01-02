package com.paper.sudoku.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.paper.sudoku.data.cloud.PendingResetStore
import com.paper.sudoku.data.cloud.SyncableProfile
import com.paper.sudoku.data.cloud.SyncableSettings
import com.paper.sudoku.data.partition.GUEST_CLAIM_VERSION
import com.paper.sudoku.data.partition.GuestClaim
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.play.PlayProgress
import com.paper.sudoku.data.repository.ChallengeVaultAccess
import com.paper.sudoku.domain.model.AppSettings
import com.paper.sudoku.domain.achievements.PlayerRank
import com.paper.sudoku.domain.model.AppFont
import com.paper.sudoku.domain.model.BoardSkinId
import com.paper.sudoku.domain.model.BoardShape
import com.paper.sudoku.domain.model.BoardStudioPreferences
import com.paper.sudoku.domain.model.BoardWallpaper
import com.paper.sudoku.domain.model.PlayerProfile
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.domain.retention.ReminderFrequency
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import java.time.LocalDate

val Context.sudokuSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "paper_sudoku_settings"
)

/** The result of the one-time v7 -> v8 local ownership migration. */
data class LegacyPartitionMigration(val ownerUid: String)

/**
 * Account-partitioned local preferences.
 *
 * Account keys are prefixed with the owning partition (`p_<uid>_...`), so the
 * signed-out guest, Account A and Account B can never read or overwrite each
 * other's profile, settings, achievements, interruption markers or pending
 * cloud reset. The single physical DataStore file is retained for a simple,
 * atomic migration; logical isolation comes from the key prefix and the active
 * partition. The font preference is a separate device-level key, outside the
 * account and cloud settings.
 *
 * A `PartitionState` that is initially ready with the guest owner is used by
 * unit tests and by any helper that does not participate in the account
 * lifecycle.
 */
class SettingsRepository(
    private val dataStore: DataStore<Preferences>,
    private val clock: () -> Long = System::currentTimeMillis,
    private val partitionState: PartitionState = PartitionState.readyGuest()
) : PendingResetStore {

    data class ReminderState(
        val enabled: Boolean,
        val frequency: ReminderFrequency,
        val lastActivityAt: Long,
        val lastReminderStage: Int,
        val lastMessageId: String?,
        val scheduleGeneration: Long,
        val usedMini: Boolean,
        val usedHex: Boolean,
        val usedDaily: Boolean,
        val hasAchievements: Boolean,
        val now: Long
        ,
        val dailyEnabled: Boolean = false,
        val streakEnabled: Boolean = false,
        val comebackEnabled: Boolean = enabled,
        val unfinishedEnabled: Boolean = false,
        val championshipNotificationsEnabled: Boolean = true,
        val quietHoursEnabled: Boolean = true,
        val quietStartMinutes: Int = 22 * 60,
        val quietEndMinutes: Int = 8 * 60,
        val dailyReminderMinutes: Int = 19 * 60,
        val lastEngagementAt: Long? = null,
        val lastEngagementDate: String? = null,
        val lastUnfinishedSessionKey: String? = null,
        val lastUnfinishedUpdatedAt: Long? = null
    )

    /**
     * Emits the value of [reader] for the active partition and re-emits when the
     * active account changes. Waiting for readiness first guarantees the legacy
     * migration has completed before any account data is observed.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private fun <T> partitioned(reader: (Preferences, String) -> T): Flow<T> = flow {
        partitionState.awaitReady()
        emitAll(
            partitionState.active.flatMapLatest { owner ->
                preferences().map { prefs -> reader(prefs, owner) }
            }
        )
    }

    private fun preferences(): Flow<Preferences> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }

    /** Emits the active partition id, starting only after the migration is done. */
    val activePartition: Flow<String> = flow {
        partitionState.awaitReady()
        emitAll(partitionState.active)
    }

    // Old device-wide test rewards have no owner or signed receipt. Leave them
    // isolated; neither guest import nor sign-in may turn them into grants.
    internal val cosmeticOwner get() = partitionState.active
    internal fun activeCosmeticOwner(uid: String) =
        partitionState.current == uid && !partitionState.retired(uid)

    val boardStudio = partitioned { prefs, owner ->
        val keys = prefs[Keys.boardSkinUnlocks(owner)].orEmpty()
        val selected = BoardSkinId.fromStorage(prefs[Keys.boardSkin(owner)])
        val wallpaperKeys = prefs[Keys.boardWallpaperUnlocks(owner)].orEmpty()
        val wallpapers = BoardWallpaper.entries.filterTo(mutableSetOf()) {
            it != BoardWallpaper.ORIGINAL && it.storageKey in wallpaperKeys
        }
        BoardStudioPreferences(
            owner = owner,
            verifying = prefs[Keys.cosmeticPending(owner)].orEmpty().mapTo(mutableSetOf()) { it.substringBefore(':') },
            skin = if (!selected.requiresReward || selected.storageKey in keys) selected else BoardSkinId.CLASSIC,
            shape = BoardShape.fromStorage(prefs[Keys.boardShape(owner)]),
            wallpaper = BoardWallpaper.fromStorage(prefs[Keys.boardWallpaper(owner)])
                .takeIf { it in wallpapers } ?: BoardWallpaper.ORIGINAL,
            unlockedWallpapers = wallpapers,
            unlocked = BoardSkinId.entries.filterTo(mutableSetOf()) { it.requiresReward && it.storageKey in keys }
        )
    }.distinctUntilChanged()

    suspend fun setBoardSkin(id: BoardSkinId, owner: String = partitionState.current) {
        editPartition(owner) { prefs ->
            val keys = prefs[Keys.boardSkinUnlocks(owner)].orEmpty()
            if (id.requiresReward && id.storageKey !in keys) return@editPartition
            prefs[Keys.boardSkin(owner)] = id.storageKey
        }
    }

    suspend fun setBoardShape(shape: BoardShape, owner: String = partitionState.current) {
        editPartition(owner) { it[Keys.boardShape(owner)] = shape.storageKey }
    }

    suspend fun setBoardWallpaper(wallpaper: BoardWallpaper, owner: String = partitionState.current) {
        editPartition(owner) { prefs ->
            if (wallpaper == BoardWallpaper.ORIGINAL ||
                wallpaper.storageKey in prefs[Keys.boardWallpaperUnlocks(owner)].orEmpty()) {
                prefs[Keys.boardWallpaper(owner)] = wallpaper.storageKey
            }
        }
    }

    internal suspend fun unlockAndSelectWallpaper(id: BoardWallpaper) {
        require(id != BoardWallpaper.ORIGINAL)
        val owner = PartitionIds.GUEST
        editPartition(owner) { prefs ->
            prefs[Keys.boardWallpaperUnlocks(owner)] =
                prefs[Keys.boardWallpaperUnlocks(owner)].orEmpty() + id.storageKey
            prefs[Keys.boardWallpaper(owner)] = id.storageKey
        }
    }

    // Persist before showing an ad. Confirmed client callbacks have no local
    // expiry; interrupted presentations are retired only after a server check.
    internal suspend fun recordCosmeticSession(owner: String, id: String, nonce: String, until: Long) {
        require(owner != PartitionIds.GUEST)
        editPartition(owner) { prefs ->
            val key = Keys.cosmeticPending(owner)
            val current = prefs[key].orEmpty()
            if (until == 0L && current.none { it.startsWith("$id:$nonce:") }) return@editPartition
            prefs[key] = current.filterNot { it.startsWith("$id:") }.toSet() + "$id:$nonce:$until"
        }
    }

    internal suspend fun cancelCosmeticSession(owner: String, nonce: String) = editPartition(owner) { prefs ->
        val key = Keys.cosmeticPending(owner)
        prefs[key] = prefs[key].orEmpty().filterNot { it.contains(":$nonce:") }.toSet()
    }

    /** Only a successful authoritative read reconciles a pending reward. */
    internal suspend fun replaceCloudCosmeticEntitlements(
        owner: String,
        skins: Set<BoardSkinId>,
        wallpapers: Set<BoardWallpaper>
    ): Boolean {
        require(owner != PartitionIds.GUEST)
        var pending = false
        editPartition(owner) { prefs ->
            val skinKeys = skins.filter { it.requiresReward }.mapTo(mutableSetOf()) { it.storageKey }
            val wallKeys = wallpapers.filter { it != BoardWallpaper.ORIGINAL }.mapTo(mutableSetOf()) { it.storageKey }
            prefs[Keys.boardSkinUnlocks(owner)] = skinKeys
            prefs[Keys.boardWallpaperUnlocks(owner)] = wallKeys
            val key = Keys.cosmeticPending(owner)
            val remaining = prefs[key].orEmpty().filterTo(mutableSetOf()) { entry ->
                val id = entry.substringBefore(':')
                when (id) {
                    in skinKeys -> prefs[Keys.boardSkin(owner)] = id
                    in wallKeys -> prefs[Keys.boardWallpaper(owner)] = id
                    else -> return@filterTo entry.substringAfterLast(':').toLongOrNull()?.let {
                        it == 0L || it > clock()
                    } == true
                }
                false
            }
            pending = remaining.isNotEmpty()
            if (pending) prefs[key] = remaining else prefs.remove(key)
        }
        return pending
    }

    internal suspend fun unlockAndSelectSkin(id: BoardSkinId) {
        require(id.requiresReward)
        val owner = PartitionIds.GUEST
        editPartition(owner) { prefs ->
            prefs[Keys.boardSkinUnlocks(owner)] = prefs[Keys.boardSkinUnlocks(owner)].orEmpty() + id.storageKey
            prefs[Keys.boardSkin(owner)] = id.storageKey
        }
    }

    val settings: Flow<AppSettings> = partitioned { prefs, owner ->
        AppSettings(
            soundEnabled = prefs[Keys.sound(owner)] ?: true,
            hapticsEnabled = prefs[Keys.haptics(owner)] ?: true,
            highlightMatchingNumbers = prefs[Keys.highlightMatching(owner)] ?: true,
            highlightMistakes = prefs[Keys.highlightMistakes(owner)] ?: true,
            immediateConflictWarnings = prefs[Keys.conflictWarnings(owner)] ?: true,
            autoRemoveConflictingNotes = prefs[Keys.autoRemoveNotes(owner)] ?: true,
            mistakeLimit = (prefs[Keys.mistakeLimit(owner)] ?: 3).coerceIn(0, 5),
            themeMode = ThemeMode.fromStorage(prefs[Keys.themeMode(owner)]),
            fontStyle = AppFont.fromStorage(prefs[DEVICE_FONT_STYLE])
            , remindersEnabled = prefs[Keys.remindersEnabled(owner)] ?: true
            , reminderFrequency = ReminderFrequency.fromStorage(prefs[Keys.reminderFrequency(owner)])
            , notificationPermissionAsked = prefs[Keys.notificationPermissionAsked(owner)] ?: false
            , notificationOnboardingCompleted = prefs[Keys.notificationOnboardingCompleted(owner)] ?: false
            , remindersPreferenceSet = prefs[Keys.remindersPreferenceSet(owner)] ?: false
            , dailyChallengeRemindersEnabled =
                prefs[Keys.dailyChallengeEnabled(owner)] ?: false
            , streakProtectionEnabled = prefs[Keys.streakEnabled(owner)] ?: false
            , comebackRemindersEnabled = prefs[Keys.comebackEnabled(owner)]
                ?: (prefs[Keys.remindersEnabled(owner)] ?: true)
             , unfinishedPuzzleRemindersEnabled = prefs[Keys.unfinishedEnabled(owner)] ?: false
             , championshipNotificationsEnabled = prefs[Keys.championshipNotificationsEnabled(owner)] ?: true
             , quietHoursEnabled = prefs[Keys.quietHoursEnabled(owner)] ?: true
            , quietHoursStartMinutes = prefs[Keys.quietStart(owner)] ?: 22 * 60
            , quietHoursEndMinutes = prefs[Keys.quietEnd(owner)] ?: 8 * 60
            , dailyReminderMinutes = prefs[Keys.dailyReminderMinutes(owner)] ?: 19 * 60
        )
    }

    /** Last local date on which the daily invitation was displayed. */
    val dailyPromptLastShownDate: Flow<LocalDate?> = partitioned { prefs, owner ->
        prefs[Keys.dailyPromptDate(owner)]?.let { stored ->
            runCatching { LocalDate.parse(stored) }.getOrNull()
        }
    }

    /**
     * The locally stored profile identity. Missing or blank values fall back to
     * the friendly defaults, so every fresh partition has a usable profile.
     */
    internal val ownedProfile: Flow<Pair<String, PlayerProfile>> = partitioned { prefs, owner ->
        owner to PlayerProfile(
            name = prefs[Keys.playerName(owner)]
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: PlayerProfile.DEFAULT_NAME,
            avatarId = prefs[Keys.playerAvatar(owner)]
                ?.takeIf { it.isNotBlank() }
                ?: PlayerProfile.DEFAULT_AVATAR_ID,
            photoUrl = prefs[Keys.googlePhoto(owner)]
                ?.takeIf { it.isNotBlank() && prefs[Keys.avatarCustomized(owner)] != true }
        )
    }
    val playerProfile: Flow<PlayerProfile> = ownedProfile.map { it.second }

    /** Achievements with their first-known unlock time, for cloud merging. */
    val achievementUnlockTimestamps: Flow<Map<String, Long>> = partitioned { prefs, owner ->
        decodeTimestampMap(prefs[Keys.achievementUnlockedAt(owner)])
    }

    /** Local, account-partitioned Challenge Vault access used by the Shop UI. */
    val challengeVaultAccess: Flow<ChallengeVaultAccess> = partitioned { prefs, owner ->
        ChallengeVaultAccess(
            vaultPurchased = prefs[Keys.challengeVaultPurchased(owner)] ?: false
        )
    }

    suspend fun hasPurchasedChallengeVault(): Boolean {
        partitionState.awaitReady()
        val prefs = preferences().first()
        val owner = partitionState.current
        return prefs[Keys.challengeVaultPurchased(owner)] == true
    }

    /** Writes a Play-verified entitlement to the specified account partition. */
    suspend fun grantChallengeVaultPurchaseFor(owner: String) = editPartition(owner) { prefs ->
        prefs[Keys.challengeVaultPurchased(owner)] = true
    }

    internal suspend fun eraseAccount(uid: String): String? {
        require(partitionState.retired(uid))
        var photo: String? = null
        dataStore.edit { prefs ->
            photo = prefs[Keys.googlePhoto(uid)]
            // Match exact keys: a UID may itself contain the '_' prefix separator.
            (Keys.accountKeys(uid) + PlayProgress.keys(uid)).forEach { prefs.remove(it) }
            if (prefs[LEGACY_MIGRATION_OWNER] == uid) {
                prefs.remove(LEGACY_MIGRATION_OWNER)
                prefs.remove(LEGACY_ROOM_ADOPTION_PENDING)
            }
            if (prefs[LEGACY_GOOGLE_UID] == uid) prefs.remove(LEGACY_GOOGLE_UID)
            if (prefs[GUEST_CLAIM_OWNER] == uid) {
                // Do not make previously claimed guest history importable by another account.
                prefs[GUEST_CLAIM_OWNER] = com.paper.sudoku.data.partition.LEGACY_MULTI_CLAIM_OWNER
                prefs[GUEST_CLAIM_PENDING] = false
                prefs.remove(GUEST_CLAIM_LAST_IMPORT)
                prefs.remove(GUEST_CLAIM_IMPORTED_RECORDS)
            }
            prefs.asMap().filter { (key, value) ->
                key.name.endsWith("_guest_claim_notice_owner") && value == uid
            }.keys.toList().forEach { prefs.remove(it) }
        }
        return photo
    }

    /**
     * UID whose cloud history must be cleared before the next merge because the
     * player reset statistics, possibly while offline. The marker lives in the
     * account's own partition, so it can never delete another player's progress.
     */
    val pendingCloudResetUid: Flow<String?> = partitioned { prefs, owner ->
        prefs[Keys.pendingCloudResetUid(owner)]?.takeIf { it.isNotBlank() }
    }

    override suspend fun markPending(uid: String) {
        // Stored in the UID's own partition even if the active account already
        // moved on, so the marker can never be applied to a different account.
        partitionState.awaitReady()
        editPartition(uid) { prefs -> prefs[Keys.pendingCloudResetUid(uid)] = uid }
    }

    override suspend fun pendingUid(): String? = pendingCloudResetUid.first()

    override suspend fun clearPending() = edit { prefs, owner ->
        prefs.remove(Keys.pendingCloudResetUid(owner))
    }

    /** Gameplay settings plus per-field timestamps used by the cloud merge. */
    val syncableSettings: Flow<SyncableSettings> = partitioned { prefs, owner ->
        readSyncableSettings(prefs, owner)
    }

    /** Settings for an explicit partition, used by UID-bound cloud merges. */
    suspend fun syncableSettingsFor(owner: String): SyncableSettings =
        preferences().map { readSyncableSettings(it, owner) }.first()

    /** Locally stored profile identity plus the sync metadata. */
    val syncableProfile: Flow<SyncableProfile> = partitioned { prefs, owner ->
        readSyncableProfile(prefs, owner)
    }

    /** Profile for an explicit partition, used by UID-bound cloud merges. */
    suspend fun syncableProfileFor(owner: String): SyncableProfile =
        preferences().map { readSyncableProfile(it, owner) }.first()

    /** Achievement unlock timestamps for an explicit partition. */
    suspend fun achievementUnlockTimestampsFor(owner: String): Map<String, Long> =
        preferences().map { prefs ->
            decodeTimestampMap(prefs[Keys.achievementUnlockedAt(owner)])
        }.first()

    // Pre-timestamp installs can still have earned badge IDs.
    internal suspend fun earnedFor(owner: String) =
        preferences().first()[Keys.unlockedAchievements(owner)].orEmpty()

    private fun readSyncableSettings(
        prefs: Preferences,
        owner: String
    ) = SyncableSettings(
        soundEnabled = prefs[Keys.sound(owner)] ?: true,
        hapticsEnabled = prefs[Keys.haptics(owner)] ?: true,
        highlightMatchingNumbers = prefs[Keys.highlightMatching(owner)] ?: true,
        highlightMistakes = prefs[Keys.highlightMistakes(owner)] ?: true,
        immediateConflictWarnings = prefs[Keys.conflictWarnings(owner)] ?: true,
        autoRemoveConflictingNotes = prefs[Keys.autoRemoveNotes(owner)] ?: true,
        mistakeLimit = (prefs[Keys.mistakeLimit(owner)] ?: 3).coerceIn(0, 5),
        themeMode = ThemeMode.fromStorage(prefs[Keys.themeMode(owner)]).name,
        updatedAt = decodeTimestampMap(prefs[Keys.settingsSyncTs(owner)])
    )

    private fun readSyncableProfile(
        prefs: Preferences,
        owner: String
    ) = SyncableProfile(
        name = prefs[Keys.playerName(owner)]
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: PlayerProfile.DEFAULT_NAME,
        avatarId = prefs[Keys.playerAvatar(owner)]
            ?.takeIf { it.isNotBlank() }
            ?: PlayerProfile.DEFAULT_AVATAR_ID,
        customized = prefs[Keys.profileCustomized(owner)] ?: false,
        updatedAt = prefs[Keys.profileUpdatedAt(owner)] ?: 0L
    )

    /**
     * Session keys of classic gameplay sessions that became active but whose
     * normal exit has not yet been confirmed. A non-empty set means the last
     * run may have ended without a clean save, so the next launch can offer
     * to continue.
     */
    val activeInterruptions: Flow<Set<String>> = partitioned { prefs, owner ->
        prefs[Keys.interruptedSessions(owner)] ?: emptySet()
    }

    /** Achievement badges whose conditions have already been satisfied. */
    val unlockedAchievementIds: Flow<Set<String>> = partitioned { prefs, owner ->
        prefs[Keys.unlockedAchievements(owner)] ?: emptySet()
    }

    internal val battleData = partitioned { prefs, owner -> owner to (prefs[Keys.battleKey(owner)] ?: "{}") }
        .distinctUntilChanged()

    internal suspend fun editBattle(owner: String, resultMode: String? = null, lifetimeBefore: Int? = null,
                                   change: (org.json.JSONObject) -> Unit) {
        partitionState.awaitReady()
        dataStore.edit { prefs ->
            if (partitionState.retired(owner)) return@edit
            val key = Keys.battleKey(owner)
            val root = org.json.JSONObject(prefs[key] ?: "{}")
            val old = resultMode?.let { root.optJSONObject(it) }
            fun cancelledId() = if (resultMode == "online") root.optJSONObject("online")?.optString("cancelledId")
                else root.optString("cancelledId")
            val previousCancel = cancelledId()
            change(root)
            prefs[key] = root.toString()
            val cancelled = cancelledId()
            if (!cancelled.isNullOrEmpty() && cancelled != previousCancel) {
                prefs.changeUpdates(owner) { put("score", cancelled) }
            }
            if (resultMode == null) return@edit
            val next = root.optJSONObject(resultMode) ?: return@edit
            val added = next.optLong("played") - (old?.optLong("played") ?: 0L)
            if (added <= 0) return@edit
            val recent = next.optJSONArray("recent") ?: return@edit
            val id = recent.optJSONObject(0)?.getString("id") ?: return@edit
            val changed = (0 until minOf(added, recent.length().toLong()).toInt()).any {
                recent.getJSONObject(it).optLong("credit") != 0L
            }
            // One DataStore commit for settlement, score and the destination watermarks.
            prefs.changeUpdates(owner) {
                var result = put("battle:$resultMode:result", id)
                if (changed) result = result.put("score", id)
                if (lifetimeBefore != null) {
                    val before = PlayerRank.forScore(lifetimeBefore)
                    val after = PlayerRank.forScore((lifetimeBefore + recent.getJSONObject(0).optLong("credit"))
                        .coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())
                    if (before != after) result = result.put("rank", after.ordinal.toString(), after > before)
                }
                if (next.has("high") && next.optLong("high") > (old?.optLong("high", Long.MIN_VALUE) ?: Long.MIN_VALUE))
                    result = result.put("battle:$resultMode:best", id)
                result
            }
        }
    }

    /** Only the Ktor/Firestore projection is authoritative online. A delayed snapshot must
     * not undo a newer loss, and a repeated snapshot must never add its delta again. */
    internal suspend fun lifetimeCredits(owner: String, confirmed: Pair<Long, Long>? = null): Long {
        fun read(raw: String?) = org.json.JSONObject(raw ?: "{}")
        val key = Keys.battleKey(owner)
        var saved = read(preferences().first()[key])
        if (confirmed != null && confirmed.second >= saved.optLong("officialRevision") &&
            (confirmed.first != saved.optLong("officialTotal") || confirmed.second != saved.optLong("officialRevision"))) {
            editBattle(owner) {
                if (confirmed.second >= it.optLong("officialRevision")) {
                    it.put("officialTotal", confirmed.first).put("officialRevision", confirmed.second)
                }
            }
            saved = read(preferences().first()[key])
        }
        return saved.optLong("officialTotal") + saved.optLong("practiceAdjustment")
    }

    internal val updates = partitioned { prefs, owner -> Updates(owner, prefs[updatesKey(owner)].orEmpty()) }
        .distinctUntilChanged()

    internal suspend fun updateLocal(owner: String, block: Updates.() -> Updates) {
        dataStore.edit { prefs ->
            if (!partitionState.retired(owner)) prefs.changeUpdates(owner, block)
        }
    }

    internal suspend fun sightRequest(owner: String): String {
        val key = updatesKey(owner)
        val saved = dataStore.edit { prefs ->
            check(!partitionState.retired(owner))
            prefs.changeUpdates(owner) {
                if (value("request") == null) put("request", java.util.UUID.randomUUID().toString(), false) else this
            }
        }
        return checkNotNull(Updates(owner, saved[key].orEmpty()).value("request"))
    }

    /** Unlock badges waiting to be shown once in the Profile notification. */
    val pendingAchievementNotifications: Flow<Set<String>> = partitioned { prefs, owner ->
        prefs[Keys.pendingAchievementNotifications(owner)] ?: emptySet()
    }

    /**
     * False until the first achievement evaluation seeds historical unlocks.
     * Seeding deliberately does not queue notifications, so a long-time player
     * is not flooded with old badges on the first launch after this feature.
     */
    val achievementSystemInitialized: Flow<Boolean> = partitioned { prefs, owner ->
        prefs[Keys.achievementsInitialized(owner)] ?: false
    }

    /** Unprefixed device key: not imported with guest data or synced to accounts. */
    suspend fun setFontStyle(font: AppFont) {
        partitionState.awaitReady()
        dataStore.edit { prefs -> prefs[DEVICE_FONT_STYLE] = font.name }
    }

    suspend fun setSoundEnabled(enabled: Boolean) =
        editSetting(SyncableSettings.FIELD_SOUND) { prefs, owner ->
            prefs[Keys.sound(owner)] = enabled
        }

    suspend fun setHapticsEnabled(enabled: Boolean) =
        editSetting(SyncableSettings.FIELD_HAPTICS) { prefs, owner ->
            prefs[Keys.haptics(owner)] = enabled
        }

    suspend fun setHighlightMatchingNumbers(enabled: Boolean) =
        editSetting(SyncableSettings.FIELD_HIGHLIGHT_MATCHING) { prefs, owner ->
            prefs[Keys.highlightMatching(owner)] = enabled
        }

    suspend fun setHighlightMistakes(enabled: Boolean) =
        editSetting(SyncableSettings.FIELD_HIGHLIGHT_MISTAKES) { prefs, owner ->
            prefs[Keys.highlightMistakes(owner)] = enabled
        }

    suspend fun setImmediateConflictWarnings(enabled: Boolean) =
        editSetting(SyncableSettings.FIELD_CONFLICT_WARNINGS) { prefs, owner ->
            prefs[Keys.conflictWarnings(owner)] = enabled
        }

    suspend fun setAutoRemoveConflictingNotes(enabled: Boolean) =
        editSetting(SyncableSettings.FIELD_AUTO_REMOVE_NOTES) { prefs, owner ->
            prefs[Keys.autoRemoveNotes(owner)] = enabled
        }

    suspend fun setMistakeLimit(limit: Int) =
        editSetting(SyncableSettings.FIELD_MISTAKE_LIMIT) { prefs, owner ->
            prefs[Keys.mistakeLimit(owner)] = limit.coerceIn(0, 5)
        }

    suspend fun setThemeMode(mode: ThemeMode) =
        editSetting(SyncableSettings.FIELD_THEME) { prefs, owner ->
            prefs[Keys.themeMode(owner)] = mode.name
        }

    suspend fun setRemindersEnabled(enabled: Boolean) = edit { prefs, owner ->
        prefs[Keys.remindersEnabled(owner)] = enabled
        prefs[Keys.remindersPreferenceSet(owner)] = true
    }

    suspend fun setReminderFrequency(frequency: ReminderFrequency) = edit { prefs, owner ->
        prefs[Keys.reminderFrequency(owner)] = frequency.name
    }

    suspend fun setNotificationPermissionAsked(asked: Boolean) = edit { prefs, owner ->
        prefs[Keys.notificationPermissionAsked(owner)] = asked
    }

    suspend fun completeNotificationOnboarding() = edit { prefs, owner ->
        prefs[Keys.notificationOnboardingCompleted(owner)] = true
        prefs[Keys.notificationPermissionAsked(owner)] = true
    }

    suspend fun recordMeaningfulActivity(mode: String) = edit { prefs, owner ->
        prefs[Keys.lastGameplayActivity(owner)] = clock()
        prefs[Keys.lastReminderStage(owner)] = -1
        val modes = prefs[Keys.gameplayModes(owner)].orEmpty() + mode
        prefs[Keys.gameplayModes(owner)] = modes
    }

    /**
     * Gives reminders enabled before the first game a stable scheduling baseline.
     * This is deliberately separate from gameplay activity and is replaced by
     * real activity as soon as the player starts using the app.
     */
    suspend fun ensureReminderAnchor() = edit { prefs, owner ->
        if (prefs[Keys.lastGameplayActivity(owner)] == null &&
            prefs[Keys.reminderAnchor(owner)] == null
        ) {
            prefs[Keys.reminderAnchor(owner)] = clock()
        }
    }

    suspend fun reminderState(now: Long = clock()): ReminderState {
        partitionState.awaitReady()
        return preferences().map { prefs ->
            val owner = partitionState.active.first()
            ReminderState(
                enabled = prefs[Keys.remindersEnabled(owner)] ?: true,
                frequency = ReminderFrequency.fromStorage(prefs[Keys.reminderFrequency(owner)]),
                lastActivityAt = prefs[Keys.lastGameplayActivity(owner)]
                    ?: prefs[Keys.reminderAnchor(owner)] ?: 0L,
                lastReminderStage = prefs[Keys.lastReminderStage(owner)] ?: -1,
                lastMessageId = prefs[Keys.lastReminderMessage(owner)],
                scheduleGeneration = prefs[Keys.reminderScheduleGeneration(owner)] ?: 0L,
                usedMini = "MINI" in prefs[Keys.gameplayModes(owner)].orEmpty(),
                usedHex = "HEX" in prefs[Keys.gameplayModes(owner)].orEmpty(),
                usedDaily = "DAILY" in prefs[Keys.gameplayModes(owner)].orEmpty(),
                hasAchievements = prefs[Keys.unlockedAchievements(owner)].orEmpty().isNotEmpty(),
                dailyEnabled = prefs[Keys.dailyChallengeEnabled(owner)] ?: false,
                streakEnabled = prefs[Keys.streakEnabled(owner)] ?: false,
                comebackEnabled = prefs[Keys.comebackEnabled(owner)]
                    ?: (prefs[Keys.remindersEnabled(owner)] ?: true),
                unfinishedEnabled = prefs[Keys.unfinishedEnabled(owner)] ?: false,
                championshipNotificationsEnabled =
                    prefs[Keys.championshipNotificationsEnabled(owner)] ?: true,
                quietHoursEnabled = prefs[Keys.quietHoursEnabled(owner)] ?: true,
                quietStartMinutes = prefs[Keys.quietStart(owner)] ?: 22 * 60,
                quietEndMinutes = prefs[Keys.quietEnd(owner)] ?: 8 * 60,
                dailyReminderMinutes = prefs[Keys.dailyReminderMinutes(owner)] ?: 19 * 60,
                lastEngagementAt = prefs[Keys.lastEngagementAt(owner)],
                lastEngagementDate = prefs[Keys.lastEngagementDate(owner)],
                lastUnfinishedSessionKey = prefs[Keys.lastUnfinishedSession(owner)],
                lastUnfinishedUpdatedAt = prefs[Keys.lastUnfinishedUpdatedAt(owner)],
                now = now
            )
        }.first()
    }

    suspend fun recordReminderShown(stage: Int, messageId: String) = edit { prefs, owner ->
        prefs[Keys.lastReminderStage(owner)] = stage
        prefs[Keys.lastReminderMessage(owner)] = messageId
    }

    suspend fun setEngagementCategoryEnabled(category: String, enabled: Boolean) = edit { prefs, owner ->
        when (category) {
            "daily" -> prefs[Keys.dailyChallengeEnabled(owner)] = enabled
            "streak" -> prefs[Keys.streakEnabled(owner)] = enabled
            "comeback" -> {
                prefs[Keys.comebackEnabled(owner)] = enabled
                prefs[Keys.remindersEnabled(owner)] = enabled
                prefs[Keys.remindersPreferenceSet(owner)] = true
            }
            "unfinished" -> prefs[Keys.unfinishedEnabled(owner)] = enabled
        }
    }

    suspend fun setChampionshipNotificationsEnabled(enabled: Boolean) = edit { prefs, owner ->
        prefs[Keys.championshipNotificationsEnabled(owner)] = enabled
    }

    suspend fun claimChampionshipNotification(key: String): Boolean {
        require(key.matches(Regex("[A-Za-z0-9_.:-]{1,160}")))
        var claimed = false
        edit { prefs, owner ->
            val current = prefs[Keys.championshipNotificationKeys(owner)].orEmpty()
            if (key !in current) {
                prefs[Keys.championshipNotificationKeys(owner)] = current + key
                claimed = true
            }
        }
        return claimed
    }

    suspend fun releaseChampionshipNotification(key: String) = edit { prefs, owner ->
        prefs[Keys.championshipNotificationKeys(owner)] =
            prefs[Keys.championshipNotificationKeys(owner)].orEmpty() - key
    }

    suspend fun setQuietHours(enabled: Boolean, startMinutes: Int, endMinutes: Int) =
        edit { prefs, owner ->
            prefs[Keys.quietHoursEnabled(owner)] = enabled
            prefs[Keys.quietStart(owner)] = startMinutes.coerceIn(0, 1439)
            prefs[Keys.quietEnd(owner)] = endMinutes.coerceIn(0, 1439)
        }

    suspend fun setDailyReminderMinutes(minutes: Int) = edit { prefs, owner ->
        prefs[Keys.dailyReminderMinutes(owner)] = minutes.coerceIn(0, 1439)
    }

    suspend fun recordEngagementPosted(
        category: String,
        sessionKey: String? = null,
        sessionUpdatedAt: Long? = null
    ) =
        edit { prefs, owner ->
            prefs[Keys.lastEngagementAt(owner)] = clock()
            prefs[Keys.lastEngagementDate(owner)] =
                java.time.Instant.ofEpochMilli(clock())
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toString()
            if (category == "unfinished" && sessionKey != null) {
                prefs[Keys.lastUnfinishedSession(owner)] = sessionKey
                sessionUpdatedAt?.let { prefs[Keys.lastUnfinishedUpdatedAt(owner)] = it }
            }
        }

    suspend fun advanceReminderScheduleGeneration(): Long {
        val next = reminderState().scheduleGeneration + 1L
        edit { prefs, owner -> prefs[Keys.reminderScheduleGeneration(owner)] = next }
        return next
    }

    /**
     * Stores the display name. Blank names clear the key so the default is shown;
     * names are trimmed and capped to keep the header layout safe.
     */
    suspend fun setPlayerName(name: String) = edit { prefs, owner ->
        val clean = name.trim().take(PlayerProfile.MAX_NAME_LENGTH)
        if (clean.isEmpty()) {
            prefs.remove(Keys.playerName(owner))
        } else {
            prefs[Keys.playerName(owner)] = clean
        }
        // A manual edit is authoritative from now on. The Google name is never
        // re-applied on later starts or sign-ins. Name and avatar customization
        // are tracked separately so choosing a portrait never freezes the name.
        prefs[Keys.nameCustomized(owner)] = true
        prefs[Keys.profileCustomized(owner)] = true
        prefs[Keys.profileUpdatedAt(owner)] = clock()
    }

    suspend fun setPlayerAvatar(avatarId: String) = edit { prefs, owner ->
        if (avatarId.isBlank()) {
            prefs.remove(Keys.playerAvatar(owner))
        } else {
            prefs[Keys.playerAvatar(owner)] = avatarId
        }
        prefs.remove(Keys.googlePhoto(owner))
        // A chosen portrait outranks the Google photo, but the local avatar is
        // still a profile preference that must survive a cloud merge.
        prefs[Keys.avatarCustomized(owner)] = true
        prefs[Keys.profileCustomized(owner)] = true
        prefs[Keys.profileUpdatedAt(owner)] = clock()
    }

    /** Compare and enqueue in one owner-bound transaction, including when a
     * remote unlock arrives while a local evaluation is running. */
    internal suspend fun recordAchievements(owner: String, earned: Set<String>, notify: Boolean, rank: Int? = null, before: Int? = null,
                                            play: Map<String, Int> = emptyMap()):
        Pair<Set<String>, Set<String>> {
        val saved = dataStore.edit { prefs ->
            if (partitionState.retired(owner)) return@edit
            val new = earned - prefs[Keys.unlockedAchievements(owner)].orEmpty()
            if (owner != PartitionIds.GUEST) PlayProgress.record(prefs, owner, play)
            val now = clock()
            writeSyncedAchievements(prefs, owner, new.associateWith { now })
            if (notify && new.isNotEmpty() && prefs[Keys.achievementsInitialized(owner)] == true) {
                val pending = Keys.pendingAchievementNotifications(owner)
                prefs[pending] = prefs[pending].orEmpty() + new
                prefs.changeUpdates(owner) {
                    com.paper.sudoku.domain.achievements.AchievementCatalog.all.filter { it.id in new }
                        .fold(this) { events, badge -> events.put("award:${badge.category.name}", badge.id) }
                }
            }
            if (rank != null) prefs.changeUpdates(owner) {
                val last = value("rank")?.toIntOrNull()
                if (last == null || rank > last || (before != null && before > rank))
                    put("rank", rank.toString(), notify && rank > (last ?: before ?: rank)) else this
            }
            prefs[Keys.achievementsInitialized(owner)] = true
        }
        return saved[Keys.unlockedAchievements(owner)].orEmpty() to
            saved[Keys.pendingAchievementNotifications(owner)].orEmpty()
    }

    /** Idempotently records achievement badges that have been earned. */
    suspend fun mergeUnlockedAchievements(ids: Set<String>) = edit { prefs, owner ->
        if (ids.isEmpty()) return@edit
        val current = prefs[Keys.unlockedAchievements(owner)] ?: emptySet()
        prefs[Keys.unlockedAchievements(owner)] = current + ids
        val timestamps =
            decodeTimestampMap(prefs[Keys.achievementUnlockedAt(owner)]).toMutableMap()
        val now = clock()
        var changed = false
        ids.forEach { id ->
            if (timestamps[id] == null) {
                timestamps[id] = now
                changed = true
            }
        }
        if (changed) {
            prefs[Keys.achievementUnlockedAt(owner)] = encodeTimestampMap(timestamps)
        }
    }

    /** Queues newly earned badges for a single unlock notification. */
    suspend fun addPendingAchievementNotifications(ids: Set<String>) = edit { prefs, owner ->
        if (ids.isEmpty()) return@edit
        val current = prefs[Keys.pendingAchievementNotifications(owner)] ?: emptySet()
        prefs[Keys.pendingAchievementNotifications(owner)] = current + ids
    }

    /** Removes a badge after its notification has been dismissed. */
    suspend fun removePendingAchievementNotification(id: String) = edit { prefs, owner ->
        val current = prefs[Keys.pendingAchievementNotifications(owner)] ?: emptySet()
        val remaining = current - id
        if (remaining.isEmpty()) {
            prefs.remove(Keys.pendingAchievementNotifications(owner))
        } else {
            prefs[Keys.pendingAchievementNotifications(owner)] = remaining
        }
    }

    suspend fun markAchievementSystemInitialized() = edit { prefs, owner ->
        prefs[Keys.achievementsInitialized(owner)] = true
    }

    /** Remembers that the daily invitation was seen on [date]. */
    suspend fun markDailyPromptShown(date: LocalDate) = edit { prefs, owner ->
        prefs[Keys.dailyPromptDate(owner)] = date.toString()
    }

    /**
     * Records that classic gameplay for [sessionKey] is active. Called when an
     * IN_PROGRESS session loads and its timer starts. The entry stays until
     * the session exits normally, so a process that dies in between leaves it
     * behind as the interruption signal.
     */
    suspend fun markGameplayActive(sessionKey: String) = edit { prefs, owner ->
        val current = prefs[Keys.interruptedSessions(owner)] ?: emptySet()
        prefs[Keys.interruptedSessions(owner)] = current + sessionKey
    }

    /**
     * Forgets [sessionKey] once it has exited and its final save succeeded.
     * Only called on a confirmed normal exit, so a failed save keeps the
     * marker in place and the interruption is still reported.
     */
    suspend fun clearInterruptionMarker(sessionKey: String) = edit { prefs, owner ->
        val current = prefs[Keys.interruptedSessions(owner)] ?: emptySet()
        val remaining = current - sessionKey
        if (remaining.isEmpty()) {
            prefs.remove(Keys.interruptedSessions(owner))
        } else {
            prefs[Keys.interruptedSessions(owner)] = remaining
        }
    }

    /**
     * Remembers the signed-in Google identity and keeps the local profile name
     * in step with Google's display name until the player renames themselves.
     *
     * This is always written into the *active* partition, which the coordinator
     * switches to the account before calling it. A previous account's identity
     * can therefore never leak into the newly signed-in account.
     */
    suspend fun applyGoogleIdentity(
        uid: String,
        displayName: String?,
        photoUrl: String?
    ) = edit { prefs, owner ->
        prefs[Keys.googleUid(owner)] = uid
        val previousGoogleName = prefs[Keys.googleName(owner)]
        val cleanDisplayName = displayName
            ?.trim()
            ?.take(PlayerProfile.MAX_NAME_LENGTH)
            ?.takeIf { it.isNotEmpty() }
        if (cleanDisplayName != null) {
            prefs[Keys.googleName(owner)] = cleanDisplayName
        }
        if (!photoUrl.isNullOrBlank()) {
            prefs[Keys.googlePhoto(owner)] = photoUrl
        }

        val existingName = prefs[Keys.playerName(owner)]?.trim().orEmpty()
        val legacyCustomName = prefs[Keys.nameCustomized(owner)] == null &&
            existingName.isNotEmpty() &&
            existingName != PlayerProfile.DEFAULT_NAME &&
            existingName != previousGoogleName
        val nameCustomized = prefs[Keys.nameCustomized(owner)] == true || legacyCustomName
        if (nameCustomized) {
            prefs[Keys.nameCustomized(owner)] = true
            prefs[Keys.profileCustomized(owner)] = true
            return@edit
        }

        if (cleanDisplayName != null && cleanDisplayName != existingName) {
            prefs[Keys.playerName(owner)] = cleanDisplayName
            prefs[Keys.profileUpdatedAt(owner)] = clock()
        }
    }

    /** Applies an already-merged settings snapshot without re-stamping fields. */
    suspend fun applySyncedSettings(settings: SyncableSettings) = edit { prefs, owner ->
        writeSyncedSettings(prefs, owner, settings)
    }

    /** Applies merged settings to an explicit partition (UID-bound merge). */
    suspend fun applySyncedSettingsFor(owner: String, settings: SyncableSettings) {
        partitionState.awaitReady()
        editPartition(owner) { prefs -> writeSyncedSettings(prefs, owner, settings) }
    }

    private fun writeSyncedSettings(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        owner: String,
        settings: SyncableSettings
    ) {
        prefs[Keys.sound(owner)] = settings.soundEnabled
        prefs[Keys.haptics(owner)] = settings.hapticsEnabled
        prefs[Keys.highlightMatching(owner)] = settings.highlightMatchingNumbers
        prefs[Keys.highlightMistakes(owner)] = settings.highlightMistakes
        prefs[Keys.conflictWarnings(owner)] = settings.immediateConflictWarnings
        prefs[Keys.autoRemoveNotes(owner)] = settings.autoRemoveConflictingNotes
        prefs[Keys.mistakeLimit(owner)] = settings.mistakeLimit.coerceIn(0, 5)
        prefs[Keys.themeMode(owner)] = ThemeMode.fromStorage(settings.themeMode).name
        prefs[Keys.settingsSyncTs(owner)] = encodeTimestampMap(settings.updatedAt)
    }

    /** Applies an already-merged profile snapshot without marking it customized. */
    suspend fun applySyncedProfile(profile: SyncableProfile) = edit { prefs, owner ->
        writeSyncedProfile(prefs, owner, profile)
    }

    /** Applies a merged profile to an explicit partition (UID-bound merge). */
    suspend fun applySyncedProfileFor(owner: String, profile: SyncableProfile) {
        partitionState.awaitReady()
        editPartition(owner) { prefs -> writeSyncedProfile(prefs, owner, profile) }
    }

    private fun writeSyncedProfile(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        owner: String,
        profile: SyncableProfile
    ) {
        val clean = profile.name.trim().take(PlayerProfile.MAX_NAME_LENGTH)
        if (clean.isEmpty()) {
            prefs.remove(Keys.playerName(owner))
        } else {
            prefs[Keys.playerName(owner)] = clean
        }
        if (profile.avatarId.isBlank()) {
            prefs.remove(Keys.playerAvatar(owner))
        } else {
            prefs[Keys.playerAvatar(owner)] = profile.avatarId
        }
        prefs[Keys.profileCustomized(owner)] = profile.customized
        prefs[Keys.profileUpdatedAt(owner)] = profile.updatedAt
        // Keep the name's customization separate from the avatar's. A restored
        // custom name must not be replaced by a later Google sign-in, while a
        // restored Google-derived name may still follow the account.
        val storedGoogleName = prefs[Keys.googleName(owner)]
        prefs[Keys.nameCustomized(owner)] = profile.customized &&
            clean.isNotEmpty() &&
            clean != PlayerProfile.DEFAULT_NAME &&
            (storedGoogleName == null || clean != storedGoogleName)
        // A non-default portrait was chosen at some point, so the Google photo
        // must not replace it after a restore.
        prefs[Keys.avatarCustomized(owner)] =
            profile.avatarId.isNotBlank() && profile.avatarId != PlayerProfile.DEFAULT_AVATAR_ID
    }

    /**
     * Records the union of local and cloud achievements. Unlocks are never
     * removed and the earliest known timestamp wins, so a restored device can
     * never award the same badge a second time.
     */
    suspend fun applySyncedAchievements(unlocked: Map<String, Long>) = edit { prefs, owner ->
        writeSyncedAchievements(prefs, owner, unlocked)
    }

    /** Applies merged achievements to an explicit partition (UID-bound merge). */
    suspend fun applySyncedAchievementsFor(owner: String, unlocked: Map<String, Long>) {
        partitionState.awaitReady()
        editPartition(owner) { prefs -> writeSyncedAchievements(prefs, owner, unlocked) }
    }

    private fun writeSyncedAchievements(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        owner: String,
        unlocked: Map<String, Long>
    ) {
        if (unlocked.isEmpty()) return
        val currentIds = prefs[Keys.unlockedAchievements(owner)] ?: emptySet()
        prefs[Keys.unlockedAchievements(owner)] = currentIds + unlocked.keys
        val currentTimes =
            decodeTimestampMap(prefs[Keys.achievementUnlockedAt(owner)]).toMutableMap()
        unlocked.forEach { (id, time) ->
            val existing = currentTimes[id]
            if (existing == null || time < existing) currentTimes[id] = time
        }
        prefs[Keys.achievementUnlockedAt(owner)] = encodeTimestampMap(currentTimes)
    }

    // --- Partition migration / guest import -------------------------------

    /**
     * Moves every legacy (unprefixed) key into the partition that owned the
     * device before this upgrade: the last signed-in `google_uid`, or guest
     * when no account was ever signed in. Returns null when already migrated.
     */
    suspend fun migrateLegacyPartitions(): LegacyPartitionMigration? {
        var result: LegacyPartitionMigration? = null
        dataStore.edit { prefs ->
            if (prefs[LEGACY_MIGRATION_DONE] == true) return@edit
            val legacyUid = prefs[LEGACY_GOOGLE_UID]?.takeIf { it.isNotBlank() }
            val target = PartitionIds.normalize(legacyUid)
            val entries = prefs.asMap().entries.toList()
            entries.forEach { (key, _) ->
                val name = key.name
                if (name.startsWith(PartitionIds.DATA_PREFIX) ||
                    name == DEVICE_BOARD_SKIN.name ||
                    name == DEVICE_BOARD_SHAPE.name ||
                    name == DEVICE_WALLPAPER.name ||
                    name == DEVICE_WALLPAPER_UNLOCKS.name ||
                    name == DEVICE_SKIN_UNLOCKS.name ||
                    name.startsWith("guest_claim_") ||
                    name == LEGACY_MIGRATION_DONE.name ||
                    name == LEGACY_MIGRATION_OWNER.name
                ) {
                    return@forEach
                }
                copyValue(
                    prefs = prefs,
                    source = key,
                    targetName = PartitionIds.dataPrefix(target) + name,
                    overwrite = false
                )
                prefs.remove(key)
            }
            prefs[LEGACY_MIGRATION_DONE] = true
            prefs[LEGACY_MIGRATION_OWNER] = target
            if (target != PartitionIds.GUEST) {
                // Room rows are stamped as guest by the schema migration. The
                // ownership hand-off happens after this edit, in its own
                // transaction, so record that it is still outstanding. If the
                // process dies in between, the next launch retries instead of
                // leaving the account's history stranded in guest.
                prefs[LEGACY_ROOM_ADOPTION_PENDING] = true
            }
            result = LegacyPartitionMigration(target)
        }
        return result
    }

    /** Owner chosen by the one-time legacy partition migration, if any. */
    suspend fun legacyPartitionOwner(): String? =
        preferences().first()[LEGACY_MIGRATION_OWNER]

    /** True while pre-migration Room rows still need re-attribution. */
    suspend fun legacyRoomAdoptionPending(): Boolean =
        preferences().first()[LEGACY_ROOM_ADOPTION_PENDING] == true

    /** Marks the one-time Room ownership hand-off as completed. */
    suspend fun clearLegacyRoomAdoptionPending() {
        dataStore.edit { prefs -> prefs.remove(LEGACY_ROOM_ADOPTION_PENDING) }
    }

    /** True when [owner] holds any non-transient preference (including settings). */
    suspend fun partitionHasData(owner: String): Boolean {
        partitionState.awaitReady()
        val prefs = preferences().first()
        val prefix = PartitionIds.dataPrefix(owner)
        return prefs.asMap().keys.any { key ->
            key.name.startsWith(prefix) &&
                key.name.removePrefix(prefix) !in IMPORT_EXCLUDED_KEYS
        }
    }

    /**
     * Copies, without overwriting, every importable key from [from] into [to].
     * The source partition is deliberately left intact.
     */
    suspend fun copyPartition(from: String, to: String) {
        if (PartitionIds.normalize(from) == PartitionIds.normalize(to)) return
        dataStore.edit { prefs ->
            val sourcePrefix = PartitionIds.dataPrefix(from)
            if (from == PartitionIds.GUEST) PlayProgress.importTutorial(prefs, to)
            val entries = prefs.asMap().entries.toList()
            entries.forEach { (key, _) ->
                if (!key.name.startsWith(sourcePrefix)) return@forEach
                val base = key.name.removePrefix(sourcePrefix)
                if (base in IMPORT_EXCLUDED_KEYS || base == PlayProgress.DESIRED) return@forEach
                copyValue(
                    prefs = prefs,
                    source = key,
                    targetName = PartitionIds.dataPrefix(to) + base,
                    overwrite = false
                )
            }
        }
    }

    /** Whether the one-time guest import prompt was already answered for [uid]. */
    suspend fun guestImportResolved(uid: String): Boolean {
        val prefs = preferences().first()
        return prefs[Keys.guestImportResolved(uid)] == true
    }

    /** Records the guest import decision in the account's own partition. */
    suspend fun markGuestImportResolved(uid: String) = editPartition(uid) { prefs ->
        prefs[Keys.guestImportResolved(uid)] = true
    }

    // --- Guest partition ownership claim ---------------------------------

    /**
     * Current owner of the device's guest partition, or null when it has never
     * been imported into an account. The claim is device-wide, not scoped to
     * the active account.
     */
    suspend fun guestClaim(): GuestClaim? = readGuestClaim(preferences().first())

    /**
     * Reserves the guest partition for [uid] before copying any data.
     *
     * Returns the existing claim when [uid] already owns (or is resuming) it,
     * or null when a different account owns it. A new reservation has
     * `claimedAt == null`; it only becomes a successful claim through
     * [completeGuestClaim] after the copy commits.
     */
    suspend fun beginGuestClaim(uid: String): GuestClaim? {
        var result: GuestClaim? = null
        dataStore.edit { prefs ->
            val existing = readGuestClaim(prefs)
            if (existing != null) {
                if (existing.ownerUid != uid) return@edit
                result = existing
                return@edit
            }
            val reservation = GuestClaim(
                ownerUid = uid,
                claimedAt = null,
                claimVersion = GUEST_CLAIM_VERSION,
                lastImportedAt = null,
                importedRecordCount = 0,
                pending = true
            )
            writeGuestClaim(prefs, reservation)
            result = reservation
        }
        return result
    }

    /**
     * Finalizes an import after both stores committed.
     *
     * Returns null when the reservation belongs to another account. Repeating
     * this call is safe: it keeps the original [GuestClaim.claimedAt] and only
     * advances the import checkpoint.
     */
    suspend fun completeGuestClaim(
        uid: String,
        importedRecords: Int,
        at: Long
    ): GuestClaim? {
        var result: GuestClaim? = null
        dataStore.edit { prefs ->
            val existing = readGuestClaim(prefs)
            if (existing != null && existing.ownerUid != uid) return@edit
            val claim = GuestClaim(
                ownerUid = uid,
                claimedAt = existing?.claimedAt ?: at,
                claimVersion = GUEST_CLAIM_VERSION,
                lastImportedAt = at,
                importedRecordCount =
                    (existing?.importedRecordCount ?: 0) + importedRecords,
                pending = false
            )
            writeGuestClaim(prefs, claim)
            result = claim
        }
        return result
    }

    /**
     * Guest-owner UID announced to [uid], or null when it has not been shown.
     * Stored inside the account partition so notices cannot cross accounts.
     */
    suspend fun guestClaimNoticeOwner(uid: String): String? =
        preferences().first()[Keys.guestClaimNoticeOwner(uid)]

    /** Remembers that [uid] was told the guest partition belongs to [claimOwner]. */
    suspend fun markGuestClaimNoticeSeen(uid: String, claimOwner: String) =
        editPartition(uid) { prefs ->
            prefs[Keys.guestClaimNoticeOwner(uid)] = claimOwner
        }

    private fun readGuestClaim(prefs: Preferences): GuestClaim? {
        val owner = prefs[GUEST_CLAIM_OWNER]?.takeIf { it.isNotBlank() } ?: return null
        return GuestClaim(
            ownerUid = owner,
            claimedAt = prefs[GUEST_CLAIM_CLAIMED_AT],
            claimVersion = prefs[GUEST_CLAIM_VERSION_KEY] ?: GUEST_CLAIM_VERSION,
            lastImportedAt = prefs[GUEST_CLAIM_LAST_IMPORT],
            importedRecordCount = prefs[GUEST_CLAIM_IMPORTED_RECORDS] ?: 0,
            pending = prefs[GUEST_CLAIM_PENDING] ?: false
        )
    }

    private fun writeGuestClaim(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        claim: GuestClaim
    ) {
        prefs[GUEST_CLAIM_OWNER] = claim.ownerUid
        prefs[GUEST_CLAIM_VERSION_KEY] = claim.claimVersion
        prefs[GUEST_CLAIM_PENDING] = claim.pending
        prefs[GUEST_CLAIM_IMPORTED_RECORDS] = claim.importedRecordCount
        claim.claimedAt?.let { prefs[GUEST_CLAIM_CLAIMED_AT] = it }
            ?: prefs.remove(GUEST_CLAIM_CLAIMED_AT)
        claim.lastImportedAt?.let { prefs[GUEST_CLAIM_LAST_IMPORT] = it }
            ?: prefs.remove(GUEST_CLAIM_LAST_IMPORT)
    }

    /** Applies one settings change and stamps only that field for cloud merge. */
    private suspend fun editSetting(
        field: String,
        block: (androidx.datastore.preferences.core.MutablePreferences, String) -> Unit
    ) = edit { prefs, owner ->
        block(prefs, owner)
        val stamps = decodeTimestampMap(prefs[Keys.settingsSyncTs(owner)]).toMutableMap()
        stamps[field] = clock()
        prefs[Keys.settingsSyncTs(owner)] = encodeTimestampMap(stamps)
    }

    private suspend fun edit(
        block: (androidx.datastore.preferences.core.MutablePreferences, String) -> Unit
    ) {
        partitionState.awaitReady()
        val owner = partitionState.current
        editPartition(owner) { prefs -> block(prefs, owner) }
    }

    /** Writes into an explicit partition regardless of the active account. */
    private suspend fun editPartition(
        owner: String,
        block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit
    ) {
        partitionState.awaitReady()
        dataStore.edit { prefs -> if (!partitionState.retired(owner)) block(prefs) }
    }

    private fun copyValue(
        prefs: androidx.datastore.preferences.core.MutablePreferences,
        source: Preferences.Key<*>,
        targetName: String,
        overwrite: Boolean
    ) {
        val value: Any = prefs[source] ?: return
        fun <T> put(key: Preferences.Key<T>, typed: T) {
            if (overwrite || prefs[key] == null) prefs[key] = typed
        }
        when (value) {
            is Boolean -> put(booleanPreferencesKey(targetName), value)
            is Int -> put(intPreferencesKey(targetName), value)
            is Long -> put(longPreferencesKey(targetName), value)
            is String -> put(stringPreferencesKey(targetName), value)
            is Set<*> -> put(
                stringSetPreferencesKey(targetName),
                value.filterIsInstance<String>().toSet()
            )
        }
    }

    private object Keys {
        fun battleKey(owner: String) = stringPreferencesKey(PartitionIds.dataPrefix(owner) + "battle_v1")
        fun accountKeys(u: String): List<Preferences.Key<*>> = listOf(
            battleKey(u), updatesKey(u), boardSkin(u), boardShape(u), boardWallpaper(u), boardSkinUnlocks(u), boardWallpaperUnlocks(u), cosmeticPending(u),
            sound(u), haptics(u), highlightMatching(u), highlightMistakes(u), conflictWarnings(u),
            autoRemoveNotes(u), mistakeLimit(u), themeMode(u), dailyPromptDate(u), interruptedSessions(u),
            playerName(u), playerAvatar(u), unlockedAchievements(u), challengeVaultPurchased(u),
            pendingAchievementNotifications(u), achievementsInitialized(u), googleUid(u), googleName(u),
            googlePhoto(u), profileCustomized(u), nameCustomized(u), avatarCustomized(u), profileUpdatedAt(u),
            achievementUnlockedAt(u), settingsSyncTs(u), pendingCloudResetUid(u), guestImportResolved(u),
            guestClaimNoticeOwner(u), remindersEnabled(u), reminderFrequency(u), notificationPermissionAsked(u),
            notificationOnboardingCompleted(u), remindersPreferenceSet(u), lastGameplayActivity(u),
            reminderAnchor(u), lastReminderStage(u), lastReminderMessage(u), reminderScheduleGeneration(u),
            gameplayModes(u), dailyChallengeEnabled(u), streakEnabled(u), comebackEnabled(u), unfinishedEnabled(u),
            quietHoursEnabled(u), quietStart(u), quietEnd(u), dailyReminderMinutes(u), lastEngagementAt(u),
            lastEngagementDate(u), lastUnfinishedSession(u), lastUnfinishedUpdatedAt(u)
        )
        private fun name(base: String, owner: String): String =
            PartitionIds.dataPrefix(owner) + base

        fun sound(owner: String) = booleanPreferencesKey(name("sound_enabled", owner))
        fun haptics(owner: String) = booleanPreferencesKey(name("haptics_enabled", owner))
        fun highlightMatching(owner: String) =
            booleanPreferencesKey(name("highlight_matching", owner))
        fun highlightMistakes(owner: String) =
            booleanPreferencesKey(name("highlight_mistakes", owner))
        fun conflictWarnings(owner: String) =
            booleanPreferencesKey(name("conflict_warnings", owner))
        fun autoRemoveNotes(owner: String) =
            booleanPreferencesKey(name("auto_remove_notes", owner))
        fun mistakeLimit(owner: String) = intPreferencesKey(name("mistake_limit", owner))
        fun themeMode(owner: String) = stringPreferencesKey(name("theme_mode", owner))
        fun dailyPromptDate(owner: String) =
            stringPreferencesKey(name("daily_prompt_shown_date", owner))
        fun interruptedSessions(owner: String) =
            stringSetPreferencesKey(name("interrupted_sessions", owner))
        fun boardSkin(owner: String) = stringPreferencesKey(name("board_skin", owner))
        fun cosmeticPending(owner: String) = stringSetPreferencesKey(name("cosmetic_pending", owner))
        fun boardShape(owner: String) = stringPreferencesKey(name("board_shape", owner))
        fun boardWallpaper(owner: String) = stringPreferencesKey(name("board_wallpaper", owner))
        fun boardSkinUnlocks(owner: String) =
            stringSetPreferencesKey(name("board_skin_unlocks", owner))
        fun boardWallpaperUnlocks(owner: String) =
            stringSetPreferencesKey(name("board_wallpaper_unlocks", owner))
        fun playerName(owner: String) = stringPreferencesKey(name("player_name", owner))
        fun playerAvatar(owner: String) = stringPreferencesKey(name("player_avatar", owner))
        fun unlockedAchievements(owner: String) =
            stringSetPreferencesKey(name("unlocked_achievements", owner))
        fun challengeVaultPurchased(owner: String) =
            booleanPreferencesKey(name("challenge_vault_purchased", owner))
        fun pendingAchievementNotifications(owner: String) =
            stringSetPreferencesKey(name("pending_achievement_notifications", owner))
        fun achievementsInitialized(owner: String) =
            booleanPreferencesKey(name("achievements_initialized", owner))

        // Optional Google account metadata and cloud-merge bookkeeping. These
        // are also account-scoped so one account's identity cannot leak.
        fun googleUid(owner: String) = stringPreferencesKey(name("google_uid", owner))
        fun googleName(owner: String) = stringPreferencesKey(name("google_display_name", owner))
        fun googlePhoto(owner: String) = stringPreferencesKey(name("google_photo_url", owner))
        fun profileCustomized(owner: String) =
            booleanPreferencesKey(name("profile_customized", owner))
        fun nameCustomized(owner: String) =
            booleanPreferencesKey(name("name_customized", owner))
        fun avatarCustomized(owner: String) =
            booleanPreferencesKey(name("avatar_customized", owner))
        fun profileUpdatedAt(owner: String) =
            longPreferencesKey(name("profile_updated_at", owner))
        fun achievementUnlockedAt(owner: String) =
            stringPreferencesKey(name("achievement_unlocked_at", owner))
        fun settingsSyncTs(owner: String) =
            stringPreferencesKey(name("settings_sync_timestamps", owner))
        fun pendingCloudResetUid(owner: String) =
            stringPreferencesKey(name("pending_cloud_reset_uid", owner))
        fun guestImportResolved(owner: String) =
            booleanPreferencesKey(name("guest_import_resolved", owner))
        fun guestClaimNoticeOwner(owner: String) =
            stringPreferencesKey(name("guest_claim_notice_owner", owner))
        fun remindersEnabled(owner: String) = booleanPreferencesKey(name("reminders_enabled", owner))
        fun reminderFrequency(owner: String) = stringPreferencesKey(name("reminder_frequency", owner))
        fun notificationPermissionAsked(owner: String) = booleanPreferencesKey(name("notification_permission_asked", owner))
        fun notificationOnboardingCompleted(owner: String) =
            booleanPreferencesKey(name("notification_onboarding_completed", owner))
        fun remindersPreferenceSet(owner: String) =
            booleanPreferencesKey(name("reminders_preference_set", owner))
        fun lastGameplayActivity(owner: String) = longPreferencesKey(name("last_gameplay_activity", owner))
        fun reminderAnchor(owner: String) = longPreferencesKey(name("reminder_anchor", owner))
        fun lastReminderStage(owner: String) = intPreferencesKey(name("last_reminder_stage", owner))
        fun lastReminderMessage(owner: String) = stringPreferencesKey(name("last_reminder_message", owner))
        fun reminderScheduleGeneration(owner: String) =
            longPreferencesKey(name("reminder_schedule_generation", owner))
        fun gameplayModes(owner: String) = stringSetPreferencesKey(name("gameplay_modes", owner))
        fun dailyChallengeEnabled(owner: String) =
            booleanPreferencesKey(name("engagement_daily_enabled", owner))
        fun streakEnabled(owner: String) =
            booleanPreferencesKey(name("engagement_streak_enabled", owner))
        fun comebackEnabled(owner: String) =
            booleanPreferencesKey(name("engagement_comeback_enabled", owner))
        fun unfinishedEnabled(owner: String) =
            booleanPreferencesKey(name("engagement_unfinished_enabled", owner))
        fun championshipNotificationsEnabled(owner: String) =
            booleanPreferencesKey(name("engagement_championship_enabled", owner))
        fun championshipNotificationKeys(owner: String) =
            stringSetPreferencesKey(name("engagement_championship_keys", owner))
        fun quietHoursEnabled(owner: String) =
            booleanPreferencesKey(name("engagement_quiet_enabled", owner))
        fun quietStart(owner: String) = intPreferencesKey(name("engagement_quiet_start", owner))
        fun quietEnd(owner: String) = intPreferencesKey(name("engagement_quiet_end", owner))
        fun dailyReminderMinutes(owner: String) =
            intPreferencesKey(name("engagement_daily_minutes", owner))
        fun lastEngagementAt(owner: String) =
            longPreferencesKey(name("engagement_last_post_at", owner))
        fun lastEngagementDate(owner: String) =
            stringPreferencesKey(name("engagement_last_post_date", owner))
        fun lastUnfinishedSession(owner: String) =
            stringPreferencesKey(name("engagement_last_unfinished_session", owner))
        fun lastUnfinishedUpdatedAt(owner: String) =
            longPreferencesKey(name("engagement_last_unfinished_updated_at", owner))
    }

    private fun encodeTimestampMap(values: Map<String, Long>): String =
        values.entries
            .sortedBy { it.key }
            .joinToString(";") { "${it.key}=${it.value}" }

    private fun decodeTimestampMap(raw: String?): Map<String, Long> {
        if (raw.isNullOrBlank()) return emptyMap()
        return raw.split(';').mapNotNull { entry ->
            val separator = entry.lastIndexOf('=')
            if (separator <= 0) return@mapNotNull null
            val key = entry.substring(0, separator)
            val value = entry.substring(separator + 1).toLongOrNull()
            if (key.isBlank() || value == null) null else key to value
        }.toMap()
    }

    private companion object {
        val DEVICE_FONT_STYLE = stringPreferencesKey("device_font_style")
        private val DEVICE_BOARD_SKIN = stringPreferencesKey("device_board_skin")
        private val DEVICE_BOARD_SHAPE = stringPreferencesKey("device_board_shape")
        private val DEVICE_WALLPAPER = stringPreferencesKey("device_board_wallpaper")
        private val DEVICE_WALLPAPER_UNLOCKS = stringSetPreferencesKey("device_board_wallpaper_unlocks")
        private val DEVICE_SKIN_UNLOCKS = stringSetPreferencesKey("device_board_skin_unlocks")
        // Legacy, unprefixed keys used only by the one-time migration.
        val LEGACY_MIGRATION_DONE = booleanPreferencesKey("partition_migration_v1_done")
        val LEGACY_MIGRATION_OWNER = stringPreferencesKey("partition_migration_v1_owner")
        val LEGACY_ROOM_ADOPTION_PENDING =
            booleanPreferencesKey("partition_room_adoption_v1_pending")
        val LEGACY_GOOGLE_UID = stringPreferencesKey("google_uid")

        // Device-wide guest partition ownership. These keys are intentionally
        // not partition-prefixed: the guest partition is shared device state.
        val GUEST_CLAIM_OWNER = stringPreferencesKey("guest_claim_owner_uid")
        val GUEST_CLAIM_CLAIMED_AT = longPreferencesKey("guest_claim_claimed_at")
        val GUEST_CLAIM_VERSION_KEY = intPreferencesKey("guest_claim_version")
        val GUEST_CLAIM_LAST_IMPORT = longPreferencesKey("guest_claim_last_imported_at")
        val GUEST_CLAIM_IMPORTED_RECORDS = intPreferencesKey("guest_claim_imported_records")
        val GUEST_CLAIM_PENDING = booleanPreferencesKey("guest_claim_pending")

        /**
         * Keys that must never be copied by the guest import:
         * - identity/customization belongs to the signed-in account;
         * - transient notices must not follow progress into another partition;
         * - the reset marker is account-specific;
         * - achievements are re-seeded from the imported completions.
         */
        val IMPORT_EXCLUDED_KEYS = setOf(
            "battle_v1", "local_updates", PlayProgress.ACK, PlayProgress.PLAYER, PlayProgress.LABEL,
            "board_skin", "board_shape", "board_wallpaper", "board_skin_unlocks", "board_wallpaper_unlocks", "cosmetic_pending",
            "google_uid",
            "google_display_name",
            "google_photo_url",
            "profile_customized",
            "name_customized",
            "avatar_customized",
            "profile_updated_at",
            "guest_import_resolved",
            "guest_claim_notice_owner",
            "interrupted_sessions",
            "daily_prompt_shown_date",
            "pending_achievement_notifications",
            "pending_cloud_reset_uid",
            "achievements_initialized"
        )
    }
}
