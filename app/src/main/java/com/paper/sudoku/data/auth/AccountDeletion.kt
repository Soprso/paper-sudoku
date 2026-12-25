package com.paper.sudoku.data.auth

import android.content.Context
import androidx.room.withTransaction
import androidx.work.WorkManager
import com.google.firebase.firestore.FirebaseFirestore
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.data.championship.ChampionshipApiClient
import com.paper.sudoku.data.championship.ContestError
import com.paper.sudoku.data.championship.FirebaseContestIdentity
import com.paper.sudoku.data.championship.SubmissionJournal
import com.paper.sudoku.data.cloud.awaitResult
import com.paper.sudoku.data.database.AppDatabase
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.retention.ReminderScheduler
import com.paper.sudoku.presentation.profile.forgetAvatar
import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal suspend fun AppDatabase.eraseAccount(uid: String) {
    require(uid.isNotBlank() && uid != PartitionIds.GUEST)
    withTransaction {
        completedGameDao().deleteAllForOwner(uid)
        with(gameSessionDao()) {
            eraseSessions(uid)
            eraseDaily(uid)
            eraseOperations(uid)
            erasePurchases(uid)
        }
    }
}

internal enum class DeletionState { IDLE, CHECKING, PENDING, RETRY, FAILED, DONE }

internal suspend fun awaitDeletionDone(status: suspend () -> String) {
    withTimeoutOrNull(5 * 60_000L) {
        var delayMs = 1000L
        while (true) {
            when (status()) {
                "DONE" -> return@withTimeoutOrNull
                "FROZEN", "AUTH", "RELEASE" -> delay(delayMs)
                else -> throw ContestError("INVALID_RESPONSE")
            }
            delayMs = (delayMs * 2).coerceAtMost(30_000L)
        }
    } ?: throw ContestError("TIMEOUT")
}

// Championship staging has no Pencil endpoint. Only the isolated debug app
// may use the local integration service for deletion and ticket status.
internal fun deletionOrigin(debug: Boolean, packageName: String, enabled: Boolean,
                            championship: String, pencil: String): String =
    if (debug && packageName == "com.paper.sudoku.staging" && enabled && pencil.isEmpty() &&
        championship == "http://127.0.0.1:18080") championship else pencil

/** Process-owned so rotating or closing the confirmation screen cannot abandon cleanup.
 * A saved ticket only authorizes reads. Never resend a destructive POST on startup. */
internal class AccountDeletion(private val app: SudokuApplication) {
    private val journal = app.getSharedPreferences("account_closure", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val api by lazy {
        val origin = deletionOrigin(BuildConfig.DEBUG, BuildConfig.APPLICATION_ID,
            BuildConfig.CHAMPIONSHIP_ENABLED, BuildConfig.CHAMPIONSHIP_ORIGIN, BuildConfig.PENCIL_ORIGIN)
        ChampionshipApiClient(origin, FirebaseContestIdentity(app.authRepository))
    }
    var failedOwner: String? = null
        private set
    var guidance: String? = null
        private set
    val acceptedUid get() = journal.getString("uid", null)?.takeIf { journal.getBoolean("accepted", false) }
    private val progress = MutableStateFlow(
        if (journal.contains("ticket")) DeletionState.CHECKING else DeletionState.IDLE
    )
    val state = progress.asStateFlow()

    fun dismiss() {
        // Leaving the screen never cancels an accepted deletion. The ticket
        // remains durable and startup recovery resumes it after a restart.
        if (progress.value != DeletionState.CHECKING && (!journal.contains("ticket") || acceptedUid != null))
            progress.value = DeletionState.IDLE
    }

    fun resume() {
        if (journal.contains("ticket")) run(null)
    }

    fun submit(uid: String) {
        require(uid.isNotBlank() && uid != PartitionIds.GUEST)
        if (!journal.contains("ticket")) run(uid)
    }

    private fun run(requestUid: String?) {
        if (!lock.tryLock()) return
        progress.value = DeletionState.CHECKING
        app.applicationScope.launch(Dispatchers.IO) {
            var stage = VerificationStage.CLIENT
            val priorUid = journal.getString("uid", null) ?: requestUid
            try {
                val uid = journal.getString("uid", null) ?: checkNotNull(requestUid)
                val ticket = journal.getString("ticket", null) ?: ByteArray(32).also {
                    SecureRandom().nextBytes(it)
                }.hex()
                if (requestUid != null) {
                    check(uid == requestUid && app.authRepository.currentAccount.value?.uid == uid)
                    api.checkOwner(uid)
                    recordVerification(stage)
                    stage = VerificationStage.DELETE_REQUEST
                    check(journal.edit().putString("uid", uid).putString("ticket", ticket).commit())
                    val body = JSONObject().put("ticket", ticket).put("expectedUid", uid)
                    val result = api.request("/account/delete", uid, "POST", body).json
                    check(result.getString("uid") == uid)
                    recordVerification(stage)
                    isolate(uid)
                }
                if (!journal.getBoolean("remoteDone", false)) {
                    stage = VerificationStage.STATUS
                    awaitDeletionDone {
                        val status = api.request("/account/status", method = "POST",
                            body = JSONObject().put("ticket", ticket).put("expectedUid", uid)).json
                        check(status.getString("uid") == uid)
                        recordVerification(stage)
                        if (acceptedUid == null) isolate(uid)
                        progress.compareAndSet(DeletionState.CHECKING, DeletionState.PENDING)
                        status.getString("stage")
                    }
                    check(journal.edit().putBoolean("remoteDone", true).commit())
                }
                stage = VerificationStage.CLEANUP
                cleanup(uid)
                recordVerification(stage)
                check(journal.edit().clear().commit())
                progress.value = DeletionState.DONE
            } catch (e: Exception) {
                recordVerification(stage, e)
                failedOwner = priorUid
                guidance = verificationMessage(stage, verificationCode(e))
                // An ambiguous transport failure must be resolved by status, not a second account.
                if (acceptedUid == null && e is ContestError &&
                    (e.status in listOf(400, 401, 403, 404, 409) || e.code == "AUTH")) {
                    journal.edit().clear().commit()
                }
                progress.value = if (journal.contains("ticket")) DeletionState.RETRY else DeletionState.FAILED
            } finally {
                lock.unlock()
            }
        }
    }

    private fun isolate(uid: String) {
        check(journal.edit().putBoolean("accepted", true).commit())
        app.authRepository.isolate(uid)
        app.partitionState.retire(uid)
        progress.value = DeletionState.PENDING
    }

    private suspend fun cleanup(uid: String) {
        check(acceptedUid == uid)
        app.partitionState.awaitReady()
        app.partitionState.retire(uid)
        app.cloudSync.drain(uid)
        app.puzzleRepository.drainDaily()
        app.pencils.owner.first { it != uid }
        app.billing.drainCallbacks()
        app.pencils.drain()
        if (app.authRepository.currentAccount.value == null) {
            val work = WorkManager.getInstance(app)
            for (name in listOf(ReminderScheduler.WORK_NAME, ReminderScheduler.DEBUG_WORK_NAME)) {
                work.cancelUniqueWork(name).result.get()
            }
            app.championshipNotificationScheduler.cancel()
            app.reminderNotificationManager.cancelAllEngagementNotifications()
        }
        // Preserve a support reference, never the opaque Play token or playable inventory.
        val pending = app.database.pencilPurchaseDao().pending(uid)
        if (pending.isNotEmpty()) {
            val quarantine = app.getSharedPreferences("purchase_review", Context.MODE_PRIVATE).edit()
            for (purchase in pending) {
                val hash = MessageDigest.getInstance("SHA-256").digest(purchase.token.toByteArray()).hex()
                quarantine.putString(hash, "${purchase.product}:${purchase.state}:${purchase.createdAt}")
            }
            check(quarantine.commit())
        }
        app.database.eraseAccount(uid)
        app.sight?.eraseAccount(uid)
        app.miniRepository.eraseAccount(uid)
        app.hexRepository.eraseAccount(uid)
        forgetAvatar(app.settingsRepository.eraseAccount(uid))
        SubmissionJournal.android(app, BuildConfig.CHAMPIONSHIP_ORIGIN).eraseAccount(uid)
        withContext(Dispatchers.Main.immediate) { app.authRepository.signOutDeleted(app, uid) }
        if (app.authRepository.currentAccount.value == null) {
            // Discard the shared SDK cache only with no other account active. Offline
            // progress lives in the independently partitioned Room and DataStore stores.
            val db = FirebaseFirestore.getInstance()
            db.terminate().awaitResult()
            db.clearPersistence().awaitResult()
            app.configureFirestore()
            app.reminderScheduler.recover(force = true)
        }
    }

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
}
