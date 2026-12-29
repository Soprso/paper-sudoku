package com.paper.sudoku.data.repository

import android.os.SystemClock
import com.paper.sudoku.data.championship.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal data class LoginGift(val pencils: Int, val sights: Int)

/** Read-only projection for inventory surfaces. Null means not synchronized, never zero. */
internal data class ConsumableBalances(val pencils: Long?, val sights: Int?)

internal fun consumableBalances(owner: StateFlow<String?>, partition: StateFlow<String>,
                               pencils: StateFlow<PencilBalance?>, sights: StateFlow<SightBalance?>) =
    combine(owner, partition, pencils, sights) { uid, active, pencil, sight ->
        if (uid == null || uid != active) null else uid to ConsumableBalances(
            pencil?.takeIf { it.uid == uid }?.let { it.total - it.reserved },
            sight?.takeIf { it.uid == uid }?.count)
    }.distinctUntilChanged()

internal data class LoginReceipt(
    val uid: String, val streak: Int, val longest: Int, val cycles: Int, val days: Int,
    val gifts: List<LoginGift>, val reset: Long, val deadline: Long, val granted: Boolean,
    val claimedMask: Int
) {
    val index get() = (streak - 1) % 7
    val day get() = reset / 86_400_000L - 1
    fun collected(i: Int) = claimedMask and (1 shl i) != 0
    val claimed get() = collected(index)
}

internal enum class LoginStatus { CHECKING, OFFLINE, RETRY, CONFIRMED, COLLECTING }
internal data class LoginState(val uid: String?, val status: LoginStatus = LoginStatus.CHECKING,
                               val receipt: LoginReceipt? = null,
                               val unopened: Boolean = receipt?.granted == true)

internal fun Reply.loginReceipt(uid: String, received: Long): LoginReceipt {
    check(json.text("uid") == uid)
    val reset = json.number("reset")
    check(reset == (json.number("day") + 1) * 86_400_000L && reset - serverNow in 1..86_400_000L)
    fun counts(key: String) = json.getJSONArray(key).let { a ->
        check(a.length() == 7)
        List(7) { a.getInt(it).also { count -> check(count in 0..100) } }
    }
    val gifts = counts("pencils").zip(counts("sights"), ::LoginGift)
    check(gifts.none { it.pencils + it.sights == 0 })
    return LoginReceipt(uid, json.intValue("streak"), json.intValue("longest"), json.intValue("cycles"),
        json.intValue("days"), gifts, reset, received + (reset - serverNow), json.flag("granted"),
        json.intValue("claimedMask")).also {
        check(it.streak in 1..it.longest && it.longest <= it.days && it.cycles in 0..it.days / 7)
        check(it.claimedMask in 0 until (1 shl (it.index + 1)) && (!it.granted || it.claimed))
    }
}

/** Only the resumed activity collects this loop. No worker, device date or local balance mutation. */
internal class DailyLogin(
    private val owner: StateFlow<String?>,
    private val partition: StateFlow<String>,
    private val online: Flow<Boolean>,
    private val visit: suspend (String) -> Reply,
    private val claim: suspend (String, Long) -> Reply,
    private val refreshWallets: suspend (String) -> Unit,
    private val elapsed: () -> Long = SystemClock::elapsedRealtime
) {
    private val retry = MutableStateFlow(0L)
    private val current = MutableStateFlow(LoginState(null))
    val state = current.asStateFlow()
    fun retry() { retry.update { it + 1 } }

    // The button passes the exact offer it displayed. No timer, resume or
    // automatic retry ever invokes the credit endpoint.
    suspend fun collect(expected: LoginReceipt) {
        val uid = expected.uid
        val before = current.value
        if (before.status != LoginStatus.CONFIRMED || before.receipt != expected || expected.claimed ||
            uid != owner.value || uid != partition.value || elapsed() >= expected.deadline) return
        val pending = before.copy(status = LoginStatus.COLLECTING)
        if (!current.compareAndSet(before, pending)) return
        try {
            val receipt = claim(uid, expected.day).loginReceipt(uid, elapsed())
            check(receipt.day == expected.day && receipt.claimed && receipt.gifts == expected.gifts)
            if (owner.value == uid && partition.value == uid &&
                current.compareAndSet(pending, LoginState(uid, LoginStatus.CONFIRMED, receipt))) {
                refreshWallets(uid)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // A lost response can mean a completed transaction. Recheck status
            // before offering the button again, even after a timeout.
        } finally {
            if (current.compareAndSet(pending, LoginState(uid, LoginStatus.RETRY))) retry()
        }
    }

    // Presentation only. Survives Home disposal and navigation; a process restart
    // receives granted=false from the server. Never calls visit or edits either wallet.
    fun beginPresentation(receipt: LoginReceipt): Boolean {
        val state = current.value
        return state.unopened && state.receipt == receipt && receipt.uid == owner.value &&
            receipt.uid == partition.value && current.compareAndSet(state, state.copy(unopened = false))
    }

    suspend fun foreground() {
        combine(owner, partition, online, retry) { uid, active, connected, _ ->
            uid?.takeIf { it == active } to connected
        }.collectLatest { (uid, connected) ->
            if (current.value.uid != uid) current.value = LoginState(uid)
            if (uid == null) return@collectLatest
            var wait = 3_000L
            var reconcile = true
            while (currentCoroutineContext().isActive && uid == owner.value && uid == partition.value) {
                val before = current.value
                val remaining = (before.receipt?.deadline ?: 0L) - elapsed()
                if (remaining > 0 && (!reconcile || before.status == LoginStatus.COLLECTING ||
                        before.receipt?.claimed == true)) {
                    if (connected && reconcile && before.receipt?.claimed == true) refreshWallets(uid)
                    delay(remaining)
                    continue
                }
                if (!connected) {
                    current.compareAndSet(before, LoginState(uid, LoginStatus.OFFLINE))
                    return@collectLatest
                }
                if (!current.compareAndSet(before, LoginState(uid))) continue
                val receipt = try {
                    val reply = visit(uid)
                    currentCoroutineContext().ensureActive()
                    reply.loginReceipt(uid, elapsed()).also { check(!it.granted) }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    if (owner.value != uid || partition.value != uid) return@collectLatest
                    current.value = LoginState(uid, LoginStatus.RETRY)
                    delay(wait)
                    wait = (wait * 2).coerceAtMost(300_000L)
                    continue
                }
                if (owner.value != uid || partition.value != uid) return@collectLatest
                current.value = LoginState(uid, LoginStatus.CONFIRMED, receipt)
                reconcile = false
                wait = 3_000L
                // Also refresh after a lost reply; a replay may be the first confirmation we see.
                refreshWallets(uid)
            }
        }
    }
}
