package com.paper.sudoku.data.repository

import com.paper.sudoku.data.championship.*
import com.paper.sudoku.data.preferences.SettingsRepository
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Only the server can issue a debit. Files record assistance, never spending power. */
internal class SightWallet(
    private val root: File,
    private val settings: SettingsRepository,
    private val owner: StateFlow<String?>,
    private val scope: CoroutineScope,
    private val request: suspend (String, String, JSONObject) -> JSONObject
) : SightInventory {
    private val lock = Mutex()
    private val state = MutableStateFlow<SightBalance?>(null)
    override val balances = state.asStateFlow()
    val championship = MutableStateFlow(false)

    fun start() {
        scope.launch {
            owner.collectLatest { uid ->
                state.value = null
                championship.value = false
                if (uid != null) refresh(uid)
            }
        }
    }

    override suspend fun refresh(uid: String) = lock.withLock {
        if (uid != owner.value) return@withLock
        try {
            val nonce = settings.sightRequest(uid)
            val reply = request(uid, "/sight/balance", JSONObject().put("request", nonce))
            check(reply.text("uid") == uid && owner.value == uid)
            championship.value = reply.flag("saturday")
            state.value = SightBalance(uid, reply.intValue("balance"), reply.number("revision"))
            if (reply.flag("welcome")) settings.updateLocal(uid) { put("gift", nonce).put("eye", nonce) }
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { if (uid == owner.value) state.value = SightBalance(uid, null, 0) }
    }

    private fun digest(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
        .joinToString("") { "%02x".format(it) }
    private fun folder(uid: String) = File(root, digest(uid))
    override fun assisted(uid: String, attempt: String) = File(folder(uid), digest(attempt)).exists()
    override fun eraseAccount(uid: String) {
        if (state.value?.uid == uid) state.value = null
        check(folder(uid).deleteRecursively())
    }

    override suspend fun consume(uid: String, attempt: String, operation: UUID): Boolean = lock.withLock {
        val previous = state.value ?: return false
        if (owner.value != uid || previous.uid != uid || (previous.count ?: 0) <= 0) return false
        val key = digest(attempt)
        val body = JSONObject().put("use", operation.toString()).put("attempt", key).put("revision", previous.revision)
        // An interrupted operation invalidates the displayed revision. Never mint a new
        // request ID for a retry or restore a reveal after the dialog has gone away.
        state.value = null
        try {
            val reply = try { request(uid, "/sight/use", body) } catch (e: ContestError) {
                if (e.code !in setOf("TIMEOUT", "OFFLINE", "UNAVAILABLE")) throw e
                currentCoroutineContext().ensureActive()
                request(uid, "/sight/use", body)
            }
            check(owner.value == uid && reply.text("uid") == uid && reply.text("attempt") == key &&
                reply.text("use") == operation.toString() && reply.number("revision") > previous.revision)
            withContext(Dispatchers.IO) {
                val dir = folder(uid)
                check(dir.isDirectory || dir.mkdirs())
                File(dir, key).createNewFile()
            }
            check(owner.value == uid)
            state.value = SightBalance(uid, reply.intValue("balance"), reply.number("revision"))
            true
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { false }
        finally { if (state.value == null && owner.value == uid) scope.launch { refresh(uid) } }
    }
}
