package com.paper.sudoku.data.cloud

import androidx.room.withTransaction
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.data.repository.StatisticsRepository
import com.paper.sudoku.data.repository.AchievementsRepository
import com.paper.sudoku.data.repository.MiniRepository
import com.paper.sudoku.data.repository.BoardRepository
import com.paper.sudoku.data.repository.HexRepository
import com.paper.sudoku.data.repository.BoardDocument
import com.paper.sudoku.domain.model.GameStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Bi-directional merge between the local Room database + DataStore and Cloud
 * Firestore.
 *
 * Local storage stays authoritative. This class never deletes local progress,
 * never deletes cloud history, never adds cumulative counters together (scores
 * live on de-duplicated completion rows), and never touches purchase data.
 *
 * Firestore layout under the authenticated UID:
 * ```
 * users/{uid}                          schemaVersion, timestamps
 * users/{uid}/profile/main              name, avatarId, customized, updatedAt
 * users/{uid}/settings/main             gameplay settings + per-field stamps
 * users/{uid}/achievements/main         id -> first unlock time
 * users/{uid}/meta/statistics           derived read-only snapshot
 * users/{uid}/completedGames/{hash}     one document per sessionKey
 * users/{uid}/sessions/{hash}           live/failed sessions only
 * users/{uid}/miniGames/{hash}          one Mini puzzle or legacy summary
 * users/{uid}/hexGames/{hash}           one 16×16 board and its original result
 * ```
 */
class CloudSyncRepository(
    private val database: AppDatabase,
    private val settingsRepository: com.paper.sudoku.data.preferences.SettingsRepository,
    private val statisticsRepository: StatisticsRepository,
    firestore: FirebaseFirestore? = null,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * The active local partition. A merge is only ever allowed to read or write
     * the partition of the UID that started it.
     */
    private val partitionState: PartitionState = PartitionState.readyGuest(),
    private val miniRepository: MiniRepository? = null,
    private val achievementsRepository: AchievementsRepository? = null,
    private val hexRepository: HexRepository? = null
) : CloudSyncEngine {
    private val injected = firestore
    private val firestore get() = injected ?: FirebaseFirestore.getInstance()

    // Only schema labels belong in path; never include account IDs or board keys.
    private suspend fun <T> request(uid: String, operation: String, path: String, block: suspend () -> T): T {
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance(firestore.app)
        val current = auth.currentUser ?: throw AuthenticationRequiredException()
        if (current.uid != uid) throw StaleSyncException(uid)
        val context = "project=${firestore.app.options.projectId} operation=$operation path=users/{uid}$path"
        if (path.isEmpty()) android.util.Log.d("PaperSync", "$context authenticated=true uidMatch=true")
        try {
            return serverRequest(operation, block)
        } catch (error: SyncOperationException) {
            val user = auth.currentUser
            android.util.Log.w("PaperSync", "$context authenticated=${user != null} uidMatch=${user?.uid == uid} " +
                CloudSyncPolicy.statusMessage(SyncFailure(error).state()))
            throw error
        }
    }

    private suspend fun checkpoint(uid: String, isActive: () -> Boolean) {
        partitionState.awaitReady()
        if (!isActive() || partitionState.current != uid) {
            throw StaleSyncException(uid)
        }
    }

    override suspend fun sync(
        uid: String,
        onPhase: (CloudSyncState) -> Unit,
        isActive: () -> Boolean
    ): SyncOutcome = coroutineScope {
        checkpoint(uid, isActive)
        val userRef = firestore.collection("users").document(uid)
        val completedRef = userRef.collection("completedGames")
        val sessionsRef = userRef.collection("sessions")
        val profileRef = userRef.collection("profile").document(MAIN_DOCUMENT)
        val settingsRef = userRef.collection("settings").document(MAIN_DOCUMENT)
        val achievementsRef = userRef.collection("achievements").document(MAIN_DOCUMENT)

        serverRequest("Confirm pending writes") {
            firestore.waitForPendingWrites().awaitResult()
            Unit
        }
        checkpoint(uid, isActive)
        // Capture the generation before any history reads. A simultaneous device
        // finishing its own merge must not be overwritten by a partial snapshot.
        val rootDoc = request(uid, "Read account", "") { userRef.get(Source.SERVER).awaitResult() }
        val completedDeferred = async { request(uid, "Read completed games", "/completedGames") { completedRef.get(Source.SERVER).awaitResult() } }
        val sessionsDeferred = async { request(uid, "Read sessions", "/sessions") { sessionsRef.get(Source.SERVER).awaitResult() } }
        val profileDeferred = async { request(uid, "Read profile", "/profile/main") { profileRef.get(Source.SERVER).awaitResult() } }
        val settingsDeferred = async { request(uid, "Read settings", "/settings/main") { settingsRef.get(Source.SERVER).awaitResult() } }
        val achievementsDeferred = async { request(uid, "Read achievements", "/achievements/main") { achievementsRef.get(Source.SERVER).awaitResult() } }

        val remoteGames = completedDeferred.await().documents.mapNotNull { snapshot ->
            val data: Map<String, Any> = snapshot.data ?: return@mapNotNull null
            CloudCodec.completedGameFromMap(data)?.copy(ownerUid = uid)
        }
        val remoteSessions = sessionsDeferred.await().documents.mapNotNull { snapshot ->
            val data: Map<String, Any> = snapshot.data ?: return@mapNotNull null
            CloudCodec.sessionFromMap(data)?.copy(ownerUid = uid)
        }
        val profileDoc = profileDeferred.await()
        val settingsDoc = settingsDeferred.await()
        val achievementsDoc = achievementsDeferred.await()

        val hasRemoteData = rootDoc.exists() ||
            remoteGames.isNotEmpty() ||
            remoteSessions.isNotEmpty() ||
            profileDoc.exists() ||
            settingsDoc.exists() ||
            achievementsDoc.exists()

        onPhase(
            if (hasRemoteData) CloudSyncState.Restoring else CloudSyncState.InitialBackup
        )

        val completedDao = database.completedGameDao()
        val sessionDao = database.gameSessionDao()
        val dailyDao = database.dailyPuzzleDao()
        val localGames = completedDao.getAllForOwner(uid)
        val localSessions = sessionDao.getAllForOwner(uid)
        val mergedGames = CloudMerge.mergeCompletedGames(localGames, remoteGames)
        val completedKeys = mergedGames.map { it.sessionKey }.toSet()
        val mergedSessions = CloudMerge.mergeSessions(
            local = localSessions,
            remote = remoteSessions,
            completedSessionKeys = completedKeys
        )

        val localGamesByKey = localGames.associateBy { it.sessionKey }
        val localSessionsByKey = localSessions.associateBy { it.sessionKey }

        // A stale local attempt for a puzzle completed elsewhere must not keep
        // offering "Continue" (or a failed attempt in the win rate) even though
        // the completion record says it is solved.
        val staleLocalSessions = localSessions.filter { session ->
            session.sessionKey in completedKeys &&
                session.status != GameStatus.COMPLETED.name
        }

        // Completed sessions are not uploaded, but a restored daily puzzle still
        // needs one locally so Home can show "Solved" and "Review puzzle".
        val restoredDailySessions = mergedGames
            .filter { game ->
                game.isDaily &&
                    localSessionsByKey[game.sessionKey]?.status != GameStatus.COMPLETED.name
            }
            .mapNotNull(CloudMerge::completedSessionFromGame)
            .map { it.copy(ownerUid = uid) }

        checkpoint(uid, isActive)
        database.withTransaction {
            checkpoint(uid, isActive)
            // The download and merge ran outside Room. Abort the entire stale
            // plan (including its uploads/deletes) if any attempt has moved.
            verifySessionSnapshot(localSessionsByKey, sessionDao.getAllForOwner(uid))
            staleLocalSessions.forEach { sessionDao.deleteByKeyForOwner(it.sessionKey, uid) }
            mergedGames.forEach { merged ->
                val local = localGamesByKey[merged.sessionKey]
                if (local == null || local.copy(id = 0) != merged.copy(id = 0)) {
                    completedDao.upsert(merged.copy(id = local?.id ?: 0, ownerUid = uid))
                }
            }
            mergedSessions.forEach { merged ->
                val local = localSessionsByKey[merged.sessionKey]
                if (local == null || local.copy(id = 0) != merged.copy(id = 0)) {
                    sessionDao.upsert(merged.copy(id = local?.id ?: 0, ownerUid = uid))
                }
            }
            restoredDailySessions.forEach { session ->
                sessionDao.upsert(session)
                session.dailyDate?.let { date ->
                    dailyDao.markCompletedForOwner(
                        date = date,
                        ownerUid = uid,
                        completedAt = session.completedAt ?: 0L,
                        elapsedMillis = session.elapsedMillis
                    )
                }
            }
        }

        // --- Settings: per-field last-write-wins with timestamps. ---
        checkpoint(uid, isActive)
        val localSettings = settingsRepository.syncableSettingsFor(uid)
        val remoteSettings = if (settingsDoc.exists()) {
            CloudCodec.settingsFromMap(settingsDoc.data ?: emptyMap<String, Any>())
        } else {
            localSettings
        }
        val mergedSettings = CloudMerge.mergeSettings(
            local = localSettings,
            remote = remoteSettings,
            remoteExists = settingsDoc.exists()
        )
        if (mergedSettings != localSettings) {
            checkpoint(uid, isActive)
            settingsRepository.applySyncedSettingsFor(uid, mergedSettings)
        }

        // --- Profile: preserve custom local identity, otherwise restore cloud. ---
        checkpoint(uid, isActive)
        val localProfile = settingsRepository.syncableProfileFor(uid)
        val remoteProfile = if (profileDoc.exists()) {
            CloudCodec.profileFromMap(profileDoc.data ?: emptyMap<String, Any>())
        } else {
            localProfile
        }
        val effectiveProfile = when (
            CloudMerge.resolveProfile(localProfile, remoteProfile, profileDoc.exists())
        ) {
            ProfileResolution.APPLY_CLOUD -> {
                checkpoint(uid, isActive)
                settingsRepository.applySyncedProfileFor(uid, remoteProfile)
                remoteProfile
            }

            ProfileResolution.UPLOAD_LOCAL,
            ProfileResolution.IN_SYNC -> localProfile
        }

        // --- Achievements: union, earliest timestamp wins, never revoked. ---
        checkpoint(uid, isActive)
        val localAchievements = settingsRepository.achievementUnlockTimestampsFor(uid)
        val remoteAchievements = if (achievementsDoc.exists()) {
            CloudCodec.achievementsFromMap(achievementsDoc.data ?: emptyMap<String, Any>())
        } else {
            emptyMap()
        }
        val mergedAchievements = CloudMerge.mergeAchievementTimestamps(
            local = localAchievements,
            remote = remoteAchievements
        )
        if (mergedAchievements != localAchievements) {
            checkpoint(uid, isActive)
            settingsRepository.applySyncedAchievementsFor(uid, mergedAchievements)
        }

        // --- Upload only rows that actually changed. ---
        onPhase(CloudSyncState.Synchronizing)

        val remoteGamesByKey = remoteGames.associateBy { it.sessionKey }
        val gamesToUpload = mergedGames.filter { merged ->
            val remote = remoteGamesByKey[merged.sessionKey]
            remote == null || remote.copy(id = 0) != merged.copy(id = 0)
        }
        val remoteSessionsByKey = remoteSessions.associateBy { it.sessionKey }
        val sessionsToUpload = mergedSessions.filter { merged ->
            val remote = remoteSessionsByKey[merged.sessionKey]
            remote == null || (!CloudMerge.conflictingNotes(merged, remote) &&
                remote.copy(id = 0) != merged.copy(id = 0, fastPencilUses = 0, fastPencilBonus = false))
        }

        writeDocuments(
            collection = completedRef,
            documents = gamesToUpload.map { game ->
                CloudCodec.documentId(game.sessionKey) to CloudCodec.completedGameToMap(game)
            },
            uid = uid,
            isActive = isActive
        )
        for (session in sessionsToUpload) {
            checkpoint(uid, isActive)
            val ref = sessionsRef.document(CloudCodec.documentId(session.sessionKey))
            val expected = remoteSessionsByKey[session.sessionKey]
            val data = CloudCodec.sessionToMap(session)
            guardAgainstPurchaseData(data)
            request(uid, "Compare and save session", "/sessions/{hash}") {
                firestore.runTransaction { transaction ->
                    val actual = transaction.get(ref).data?.let(CloudCodec::sessionFromMap)?.copy(ownerUid = uid)
                    if (actual != expected) throw java.io.InterruptedIOException("Remote session changed during merge")
                    if (!isActive() || partitionState.current != uid) throw StaleSyncException(uid)
                    transaction.set(ref, data, SetOptions.merge())
                    Unit
                }.awaitResult()
            }
        }
        // Cloud copies of an attempt that has since been completed are stale;
        // removing them keeps reads small and prevents another device from
        // resurrecting the attempt.
        deleteDocuments(
            collection = sessionsRef,
            documentIds = remoteSessions
                .filter { it.sessionKey in completedKeys }
                .map { CloudCodec.documentId(it.sessionKey) },
            uid = uid,
            isActive = isActive
        )

        val now = clock()
        if (!settingsDoc.exists() || remoteSettings != mergedSettings) {
            writeDocument(
                ref = settingsRef,
                data = CloudCodec.settingsToMap(mergedSettings),
                uid = uid,
                isActive = isActive
            )
        }
        if (!profileDoc.exists() || remoteProfile != effectiveProfile) {
            writeDocument(
                ref = profileRef,
                data = CloudCodec.profileToMap(effectiveProfile),
                uid = uid,
                isActive = isActive
            )
        }
        // Older published rules deny even an empty miniGames query. Keep that
        // read out of the shared download coroutine group: a denied query there
        // cancels all six reads before Classic or Daily can merge.
        suspend fun syncBoards(repository: BoardRepository, collection: String, mode: String) = syncMiniPartition(mode) {
            val refCollection = userRef.collection(collection)
            checkpoint(uid, isActive)
            val remoteBoards = request(uid, "Read $mode ($collection)", "/$collection") {
                refCollection.get(Source.SERVER).awaitResult().documents.map { snapshot ->
                    val doc = BoardDocument.fromMap(requireNotNull(snapshot.data), repository.geometry)
                    require(CloudCodec.documentId(doc.key) == snapshot.id)
                    doc
                }
            }
            syncMini(uid, repository, remoteBoards, isActive) { local ->
                checkpoint(uid, isActive)
                val ref = refCollection.document(CloudCodec.documentId(local.key))
                request(uid, "Write $mode ($collection)", "/$collection/{hash}") {
                    firestore.runTransaction { transaction ->
                        val current = transaction.get(ref).data?.let { BoardDocument.fromMap(it, repository.geometry) }
                        val winner = current?.merge(local) ?: local
                        if (winner != current) {
                            if (!isActive() || partitionState.current != uid) throw StaleSyncException(uid)
                            guardAgainstPurchaseData(winner.toMap())
                            transaction.set(ref, winner.toMap())
                        }
                        winner
                    }.awaitResult()
                }
            }
        }
        val miniFailure = miniRepository?.let { syncBoards(it, "miniGames", "Mini Sudoku") }
        val hexFailure = hexRepository?.let { syncBoards(it, "hexGames", "16×16 Sudoku") }
        checkpoint(uid, isActive)
        // A union of offline histories can itself cross a milestone.
        syncOperation("Evaluate achievements") { achievementsRepository?.evaluate(expectedOwner = uid) }
        val finalAchievements = CloudMerge.mergeAchievementTimestamps(
            settingsRepository.achievementUnlockTimestampsFor(uid), mergedAchievements
        )
        if (!achievementsDoc.exists() || remoteAchievements != finalAchievements) {
            checkpoint(uid, isActive)
            val saved = request(uid, "Write achievements", "/achievements/main") {
                firestore.runTransaction { transaction ->
                    val current = transaction.get(achievementsRef).data
                        ?.let(CloudCodec::achievementsFromMap).orEmpty()
                    val union = CloudMerge.mergeAchievementTimestamps(finalAchievements, current)
                    val data = CloudCodec.achievementsToMap(union, now)
                    guardAgainstPurchaseData(data)
                    if (!isActive() || partitionState.current != uid) throw StaleSyncException(uid)
                    transaction.set(achievementsRef, data, SetOptions.merge())
                    union
                }.awaitResult()
            }
            checkpoint(uid, isActive)
            if (saved != finalAchievements) settingsRepository.applySyncedAchievementsFor(uid, saved)
        }

        // Never publish incomplete lifetime totals or a successful sync stamp.
        if (miniFailure != null) throw miniFailure
        if (hexFailure != null) throw hexFailure
        checkpoint(uid, isActive)
        val statisticsSnapshot = syncOperation("Build lifetime statistics") { buildStatisticsSnapshot(now) }
        guardAgainstPurchaseData(statisticsSnapshot)
        checkpoint(uid, isActive)
        request(uid, "Commit lifetime statistics", " + users/{uid}/meta/statistics") {
            firestore.runTransaction { tx ->
                if (tx.get(userRef).data != rootDoc.data) {
                    // Retry the whole merge through the coordinator, not just the write.
                    throw java.io.InterruptedIOException("Account changed during merge")
                }
                if (!isActive() || partitionState.current != uid) throw StaleSyncException(uid)
                tx.set(userRef.collection("meta").document(STATISTICS_DOCUMENT), statisticsSnapshot)
                tx.set(userRef, mapOf(
                    "schemaVersion" to CloudCodec.SCHEMA_VERSION,
                    "lastSyncedAt" to now,
                    "updatedAt" to now
                ), SetOptions.merge())
                true
            }.awaitResult()
        }

        // Global is optional. A missing Global rules deployment must not break backup.
        checkpoint(uid, isActive)
        try {
            serverRequest("Refresh Global") {
                LeaderboardRepository(firestore).refresh(uid, alias = null, syncedSelection = effectiveProfile.avatarId)
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            android.util.Log.w("PaperSync", "Global update deferred until the next sync.")
        }
        SyncOutcome(initialBackup = !hasRemoteData, restored = hasRemoteData)
    }

    /**
     * Deletes only the gameplay history needed by an explicit statistics reset.
     * Profile, settings and achievements are deliberately preserved, matching
     * the local reset, and no purchase data exists here to begin with.
     */
    override suspend fun clearRemoteProgress(uid: String) {
        // A reset is bound to the account partition that queued it. If the
        // active owner changed, the whole operation is abandoned.
        checkpoint(uid) { partitionState.current == uid }
        val userRef = firestore.collection("users").document(uid)
        deleteCollection(userRef.collection("completedGames"), uid)
        deleteCollection(userRef.collection("sessions"), uid)
        if (hexRepository != null) {
            deleteCollection(userRef.collection("hexGames"), uid) { data ->
                BoardDocument.fromMap(data, hexRepository.geometry).status != GameStatus.IN_PROGRESS
            }
        }
        if (miniRepository != null) {
            deleteCollection(userRef.collection("miniGames"), uid) { data ->
                BoardDocument.fromMap(data).status != GameStatus.IN_PROGRESS
            }
        }
        checkpoint(uid) { partitionState.current == uid }
        request(uid, "Confirm statistics reset", "") {
            userRef.set(
                mapOf("schemaVersion" to CloudCodec.SCHEMA_VERSION, "updatedAt" to clock()),
                SetOptions.merge()
            ).awaitResult()
            Unit
        }
    }

    private suspend fun deleteCollection(
        collection: CollectionReference,
        uid: String,
        shouldDelete: (Map<String, Any>) -> Boolean = { true }
    ) {
        val documents = request(uid, "Read ${collection.id} for reset", "/${collection.id}") {
            collection.get(Source.SERVER).awaitResult().documents.filter { shouldDelete(it.data.orEmpty()) }
        }
        documents.chunked(MAX_BATCH_WRITES).forEach { chunk ->
            // Never commit a batch after the account or partition changed.
            checkpoint(uid) { partitionState.current == uid }
            val batch = firestore.batch()
            chunk.forEach { snapshot -> batch.delete(snapshot.reference) }
            request(uid, "Reset ${collection.id}", "/${collection.id}") { batch.commit().awaitResult(); Unit }
        }
    }

    private suspend fun writeDocument(
        ref: com.google.firebase.firestore.DocumentReference,
        data: Map<String, Any?>,
        uid: String,
        isActive: () -> Boolean
    ) {
        guardAgainstPurchaseData(data)
        checkpoint(uid, isActive)
        request(uid, "Write ${ref.parent.id}", "/${ref.parent.id}/main") { ref.set(data, SetOptions.merge()).awaitResult(); Unit }
    }

    private suspend fun writeDocuments(
        collection: CollectionReference,
        documents: List<Pair<String, Map<String, Any?>>>,
        uid: String,
        isActive: () -> Boolean
    ) {
        if (documents.isEmpty()) return
        documents.forEach { (_, data) -> guardAgainstPurchaseData(data) }
        // Firestore caps a batch at 500 writes; 400 leaves headroom.
        documents.chunked(MAX_BATCH_WRITES).forEach { chunk ->
            checkpoint(uid, isActive)
            val batch = firestore.batch()
            chunk.forEach { (id, data) ->
                batch.set(
                    collection.document(id),
                    data,
                    SetOptions.merge()
                )
            }
            request(uid, "Write ${collection.id}", "/${collection.id}") { batch.commit().awaitResult(); Unit }
        }
    }

    private suspend fun deleteDocuments(
        collection: CollectionReference,
        documentIds: List<String>,
        uid: String,
        isActive: () -> Boolean
    ) {
        if (documentIds.isEmpty()) return
        documentIds.chunked(MAX_BATCH_WRITES).forEach { chunk ->
            checkpoint(uid, isActive)
            val batch = firestore.batch()
            chunk.forEach { id -> batch.delete(collection.document(id)) }
            request(uid, "Remove stale ${collection.id}", "/${collection.id}") { batch.commit().awaitResult(); Unit }
        }
    }

    /**
     * Hard stop: purchase/entitlement data belongs exclusively to Google Play
     * Billing and must never be written to Firestore.
     */
    private fun guardAgainstPurchaseData(data: Map<String, Any?>) {
        check(!CloudMerge.containsPurchaseData(data)) {
            "Refusing to write purchase-related fields to Cloud Firestore."
        }
    }

    /**
     * Derived statistics mirror. It is never used to restore gameplay: every
     * value is recomputed from the de-duplicated completion rows above. It is
     * stored so the cloud remains self-describing for future migrations.
     */
    private suspend fun buildStatisticsSnapshot(updatedAt: Long): Map<String, Any?> {
        val overview = statisticsRepository.overview()
        val profileStats = statisticsRepository.profileStatistics()
        val dailyDates = statisticsRepository.completedDailyDates()
            .map { it.toString() }
            .sorted()
        return buildMap {
            put("schemaVersion", CloudCodec.SCHEMA_VERSION)
            put("totalScore", overview.totalScore)
            put("totalCompleted", overview.totalCompleted)
            put("totalGamesPlayed", overview.totalGamesPlayed)
            put("winRatePercent", overview.winRatePercent)
            put("currentStreak", overview.currentStreak)
            put("longestStreak", overview.longestStreak)
            put("totalSolvingTimeMillis", overview.totalSolvingTimeMillis)
            put("totalHintsUsed", overview.totalHintsUsed)
            put("highestSingleScore", overview.highestSingleScore)
            put("averageScore", overview.averageScore)
            put("dailyCompletionDates", dailyDates)
            put("classic", modeSummary(profileStats.classic))
            put("daily", modeSummary(profileStats.daily))
            put("shop", modeSummary(profileStats.shop))
            put("updatedAt", updatedAt)
        }
    }

    private fun modeSummary(
        stats: com.paper.sudoku.domain.model.ModeStatistics
    ): Map<String, Any?> = buildMap {
        put("totalPuzzles", stats.totalPuzzles)
        put("lifetimeScore", stats.lifetimeScore)
        put("highestScore", stats.highestScore)
        put("averageScore", stats.averageScore)
        put("perfectWins", stats.perfectWins)
        stats.bestTimeMillis?.let { put("bestTimeMillis", it) }
    }

    companion object {
        private const val MAIN_DOCUMENT = "main"
        private const val STATISTICS_DOCUMENT = "statistics"
        private const val MAX_BATCH_WRITES = 400
    }
}
