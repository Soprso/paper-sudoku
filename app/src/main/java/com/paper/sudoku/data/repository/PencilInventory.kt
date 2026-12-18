package com.paper.sudoku.data.repository

import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.auth.GoogleAuthRepository
import com.paper.sudoku.data.championship.ChampionshipApiClient
import com.paper.sudoku.data.championship.FirebaseContestIdentity
import com.paper.sudoku.data.cloud.Connectivity
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

data class PencilBalance(val uid: String, val free: Long, val paid: Long, val revision: Long,
                         val busy: Boolean, val shop: Boolean, val delivery: String = "",
                         val paidDebt: Long = 0L) {
    val total get() = free + paid
    val reserved get() = if (busy) 1 else 0
}

enum class PencilStage { RESERVING, FINALIZING, APPLYING, RECOVERY, CONFIRMED, FAILED }
data class PencilProgress(val uid: String, val stage: PencilStage, val message: String,
                          val receipt: PencilOperation? = null)

interface PencilInventory {
    val owner: StateFlow<String?>
    val balance: StateFlow<PencilBalance?>
    val progress: StateFlow<PencilProgress?>
    fun refresh()
    suspend fun use(plan: PencilOperation, save: suspend (PencilOperation) -> Boolean): Boolean
    suspend fun viewed(receipt: PencilOperation)
}

/** Confirm a debit plus a recoverable result before publishing any board change.
 * The lock serializes startup recovery, purchases, foreground refresh and live play. */
class PencilRepository internal constructor(
    private val journal: PencilDao,
    override val owner: StateFlow<String?>,
    private val scope: CoroutineScope,
    private val api: ChampionshipApiClient?,
    private val numberedApplied: suspend (PencilOperation) -> Boolean = { false }
) : PencilInventory {
    constructor(dao: PencilDao, auth: GoogleAuthRepository, scope: CoroutineScope,
                numberedApplied: suspend (PencilOperation) -> Boolean) : this(
        dao, auth.currentAccount.map { it?.uid }
            .stateIn(scope, SharingStarted.Eagerly, auth.currentAccount.value?.uid),
        scope, BuildConfig.PENCIL_ORIGIN.takeIf { it.isNotEmpty() }?.let {
            ChampionshipApiClient(it, FirebaseContestIdentity(auth))
        }, numberedApplied
    )

    private val lock = Mutex()
    private val requests = Channel<Unit>(Channel.CONFLATED)
    private val current = MutableStateFlow<PencilBalance?>(null)
    private val status = MutableStateFlow<PencilProgress?>(null)
    override val balance = current.asStateFlow()
    override val progress = status.asStateFlow()

    fun start(connectivity: Connectivity) {
        if (api == null) return
        scope.launch {
            for (request in requests) {
                val uid = owner.value ?: continue
                var wait = 2000L
                while (isActive && owner.value == uid) {
                    try {
                        if (!recover(uid)) break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        if (owner.value == uid) {
                            current.value = null
                            if (status.value?.receipt == null && runCatching { journal.pending(uid) }.getOrNull() != null)
                                report(uid, PencilStage.RECOVERY, "Previous activation pending recovery · Retrying synchronization")
                        }
                    }
                    withTimeoutOrNull(wait) { requests.receive() }
                    if (owner.value != uid) refresh()
                    wait = (wait * 2).coerceAtMost(60_000)
                }
            }
        }
        scope.launch {
            owner.collect { uid ->
                current.value = null
                status.value = null
                if (uid != null) refresh()
            }
        }
        scope.launch { connectivity.isOnline.collect { if (it) refresh() } }
    }

    private fun report(uid: String, stage: PencilStage, message: String, op: PencilOperation? = null) {
        if (owner.value == uid) status.value = PencilProgress(uid, stage, message, op)
    }

    private suspend fun request(uid: String, path: String = "", body: JSONObject = JSONObject()): JSONObject {
        check(owner.value == uid)
        val json = checkNotNull(api).request("/pencils$path", uid, "POST", body).json
        val result = PencilBalance(uid, json.getLong("free"), json.getLong("paid"), json.getLong("revision"),
            json.getBoolean("busy"), json.getBoolean("shop"), json.getString("delivery"),
            json.optLong("paidDebt", 0L))
        check(owner.value == uid && json.getString("uid") == uid && result.free in 0..5 && result.paid >= 0)
        if (body.has("use")) check(json.getString("use") == body.getString("use"))
        current.value = result
        return json
    }

    private suspend fun advance(op: PencilOperation, next: String): PencilOperation {
        check(journal.transition(op.uid, op.id, op.phase, next) == 1)
        return op.copy(phase = next)
    }

    private suspend fun finalize(uid: String, id: String, local: PencilOperation?): PencilOperation? {
        // PREPARED means a reservation may exist but we have not durably decided to commit.
        val cancel = local?.phase == "PREPARED"
        val json = request(uid, if (cancel) "/cancel" else "/commit", JSONObject().put("use", id))
        return when (val outcome = json.getString("outcome")) {
            "COMMITTED", "ALREADY_COMMITTED" -> {
                val op = PencilOperation(uid, id, json.getString("attempt"), json.getString("board"),
                    json.getString("input"), json.getString("result"), "CONFIRMED")
                check(json.getLong("resultRevision") in 1..json.getLong("revision"))
                check(json.getString("bucket") in setOf("free", "paid"))
                op.verifyReceipt()
                if (local != null) check(op == local.copy(phase = "CONFIRMED"))
                if (json.has("deliveredAt")) {
                    // Another device already accepted this exact receipt.
                    check(outcome == "ALREADY_COMMITTED" && json.getLong("deliveredAt") >= 0 &&
                        json.getString("delivery") != id)
                    if (local != null) check(journal.remove(uid, id, local.phase) == 1)
                    report(uid, PencilStage.CONFIRMED, "Saved result already delivered")
                    refresh()
                    return null
                }
                check(json.getString("delivery") == id && !json.getBoolean("busy"))
                if (local == null) journal.insert(op)
                else if (local.phase != "CONFIRMED") advance(local, "CONFIRMED")
                op
            }
            "CANCELLED", "EXPIRED", "UNKNOWN_OPERATION" -> {
                check(local != null && local.phase != "CONFIRMED" && (outcome != "UNKNOWN_OPERATION" || cancel))
                check(json.getString("delivery") != id)
                check(journal.remove(uid, id, local.phase) == 1)
                report(uid, PencilStage.FAILED, "Activation failed · ${outcome.lowercase().replace('_', ' ')} · No pencil used")
                if (json.getString("delivery").isNotEmpty() || json.getBoolean("busy")) refresh()
                null
            }
            else -> error("Invalid operation state")
        }
    }

    private suspend fun acknowledge(op: PencilOperation) {
        check(op.phase == "APPLIED")
        val json = request(op.uid, "/delivered", JSONObject().put("use", op.id))
        check(json.getString("outcome") == "DELIVERED" && json.getString("delivery") != op.id &&
            json.getString("attempt") == op.attempt && json.getString("board") == op.board &&
            json.getLong("deliveredAt") >= 0)
        check(journal.remove(op.uid, op.id, op.phase) == 1)
        report(op.uid, PencilStage.CONFIRMED, "Inventory confirmed")
        if (json.getString("delivery").isNotEmpty() || json.getBoolean("busy")) refresh()
    }

    private suspend fun reconcile(uid: String): Boolean {
        var op = journal.pending(uid)
        if (op == null) {
            val wallet = request(uid)
            val delivery = wallet.getString("delivery")
            if (delivery.isEmpty()) {
                if (wallet.getBoolean("busy")) report(uid, PencilStage.FINALIZING, "One Fast Pencil reserved · Waiting for synchronization")
                else if (status.value?.uid == uid && status.value?.stage != PencilStage.FAILED)
                    status.value = null
                return wallet.getBoolean("busy")
            }
            // Recover a committed result after local data loss, without reserving again.
            op = finalize(uid, delivery, null) ?: return false
        } else if (op.phase == "CONFIRMED") {
            // Keep the durable result readable offline. Recheck server delivery
            // before restoring it to a board, not before displaying it.
            op.verifyReceipt()
        } else if (op.phase != "APPLIED") {
            report(uid, PencilStage.RECOVERY, "Previous activation pending recovery · Synchronizing inventory")
            op = finalize(uid, op.id, op) ?: return false
        }
        if (op.phase == "CONFIRMED" && numberedApplied(op)) op = advance(op, "APPLIED")
        if (op.phase == "APPLIED") acknowledge(op)
        else report(uid, PencilStage.RECOVERY, "Inventory confirmed · Previous activation pending recovery", op)
        return false
    }

    internal suspend fun recover(uid: String) = lock.withLock { reconcile(uid) }

    override fun refresh() { requests.trySend(Unit) }

    override suspend fun use(plan: PencilOperation, save: suspend (PencilOperation) -> Boolean): Boolean = lock.withLock {
        val uid = plan.uid
        if (owner.value != uid) return false
        val op = if (plan.phase == "CONFIRMED") {
            check(journal.pending(uid) == plan)
            if (numberedApplied(plan)) {
                acknowledge(advance(plan, "APPLIED"))
                return false
            }
            finalize(uid, plan.id, plan) ?: return false
        } else {
            val before = current.value ?: return false
            if (before.uid != uid || before.busy || before.total == 0L || before.delivery.isNotEmpty() ||
                journal.pending(uid) != null) return false
            check(plan.phase == "PREPARED")
            plan.verifyReceipt()
            try {
                journal.insert(plan)
            } catch (error: Exception) {
                report(uid, PencilStage.FAILED, "Activation failed · Could not save the request. No pencil used.")
                throw error
            }
            report(uid, PencilStage.RESERVING, "Reserving Fast Pencil…")
            val reserved = request(uid, "/reserve", JSONObject().put("use", plan.id).put("revision", before.revision)
                .put("attempt", plan.attempt).put("board", plan.board).put("input", plan.input))
            check(reserved.getString("outcome") == "RESERVED" && reserved.getBoolean("busy"))
            val intent = advance(plan, "RESERVED")
            report(uid, PencilStage.FINALIZING, "One reserved · Synchronizing inventory…")
            finalize(uid, plan.id, intent) ?: return false
        }
        report(uid, PencilStage.APPLYING, "Inventory confirmed · Applying candidates…")
        try {
            if (owner.value != uid || !save(op)) return false
            // Classic transitioned atomically in Room. Numbered boards have a
            // durable DataStore marker if killed before this second transition.
            if (journal.pending(uid)?.phase == "CONFIRMED") {
                check(numberedApplied(op))
                advance(op, "APPLIED")
            }
            check(journal.pending(uid) == op.copy(phase = "APPLIED"))
            report(uid, PencilStage.CONFIRMED, "Inventory confirmed")
            true
        } finally {
            refresh()
        }
    }

    override suspend fun viewed(receipt: PencilOperation) = lock.withLock {
        check(owner.value == receipt.uid && receipt.phase == "CONFIRMED" && journal.pending(receipt.uid) == receipt)
        advance(receipt, "APPLIED")
        report(receipt.uid, PencilStage.CONFIRMED, "Inventory confirmed · Synchronizing receipt…")
        refresh()
    }

    suspend fun redeem(uid: String, product: String, token: String) = lock.withLock {
        request(uid, "/redeem", JSONObject().put("product", product).put("token", token))
    }
}
