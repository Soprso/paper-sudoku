package com.paper.sudoku.data.cloud

import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Minimal `Task` bridge so the Firebase calls can be used from coroutines
 * without adding the kotlinx-coroutines-play-services artifact.
 */
suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { continuation ->
    addOnCompleteListener { task ->
        if (!continuation.isActive) return@addOnCompleteListener
        val error = task.exception
        if (task.isCanceled) {
            // A cancelled SDK Task is not cancellation of the coordinator.
            continuation.resumeWithException(java.io.InterruptedIOException("Firebase cancelled the request"))
        } else if (error != null) {
            continuation.resumeWithException(error)
        } else {
            @Suppress("UNCHECKED_CAST")
            continuation.resume(task.result as T)
        }
    }
}
