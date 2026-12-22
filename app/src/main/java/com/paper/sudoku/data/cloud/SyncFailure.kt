package com.paper.sudoku.data.cloud

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.FirebaseFirestoreException.Code
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import java.net.SocketTimeoutException

internal class AuthenticationRequiredException : Exception("Firebase session unavailable")

/** Operation labels are constants, never account IDs, document contents or tokens. */
internal class SyncOperationException(val operation: String, cause: Exception) :
    Exception("$operation: ${cause.message}", cause)

internal suspend fun <T> syncOperation(operation: String, block: suspend () -> T): T {
    try {
        return block()
    } catch (error: Exception) {
        if (error is CancellationException || error is StaleSyncException ||
            error is SyncOperationException) throw error
        throw SyncOperationException(operation, error)
    }
}

/** Firestore writes can otherwise wait indefinitely if the network vanishes.
 * A timeout does not undo a queued write: the next pass drains it before reading. */
internal suspend fun <T> serverRequest(operation: String, block: suspend () -> T): T =
    syncOperation(operation) {
        // Void Tasks legitimately return null on success.
        val result = withTimeoutOrNull(60_000) { Result.success(block()) }
            ?: throw SocketTimeoutException(operation)
        result.getOrThrow()
    }

internal class SyncFailure(error: Exception) {
    private val causes = generateSequence<Throwable>(error) { it.cause }.take(12).toList()
    private val code = causes.filterIsInstance<FirebaseFirestoreException>().firstOrNull()?.code
    private val auth = causes.filterIsInstance<FirebaseAuthException>().firstOrNull()
    private val operation = causes.filterIsInstance<SyncOperationException>().firstOrNull()?.operation
        ?: "Account sync"
    val denied = code == Code.PERMISSION_DENIED
    val authentication = code == Code.UNAUTHENTICATED || auth != null ||
        causes.any { it is AuthenticationRequiredException }
    val transient = code in setOf(Code.UNAVAILABLE, Code.DEADLINE_EXCEEDED, Code.ABORTED,
        Code.CANCELLED, Code.INTERNAL) || causes.any { it is FirebaseNetworkException || it is java.io.InterruptedIOException }

    fun state(): CloudSyncState {
        val reason = code?.name ?: auth?.errorCode ?: causes.last().javaClass.simpleName
        val detail = "$operation ($reason)."
        return when {
            authentication -> CloudSyncState.AuthenticationRequired("$detail Retry or sign in again.")
            denied -> CloudSyncState.Failed("$detail Firestore denied access. Local progress is safe. Check the account and project rules.")
            transient -> CloudSyncState.Failed("$detail Cloud temporarily unavailable. Changes are queued.")
            code == Code.RESOURCE_EXHAUSTED -> CloudSyncState.Failed("$detail Cloud limit reached. Retry later.")
            else -> CloudSyncState.Failed("$detail Changes are saved locally. Please retry.")
        }
    }
}
