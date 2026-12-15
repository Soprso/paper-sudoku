package com.paper.sudoku.data.cloud

import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.repository.MiniDocument
import com.paper.sudoku.data.repository.MiniRepository

/** Defer only a Mini-specific rules denial until shared achievements are saved.
 * Other failures (especially account changes) must stop the run immediately. */
internal suspend fun syncMiniPartition(block: suspend () -> Unit): SyncOperationException? =
    try {
        syncOperation("Merge Mini Sudoku", block)
        null
    } catch (error: SyncOperationException) {
        if (!SyncFailure(error).denied) throw error
        error
    }

/** A full read repairs offline writes. The remote transaction must reconcile
 * again with its current value: another device may have finished since read. */
internal suspend fun syncMini(
    uid: String,
    repository: MiniRepository,
    remote: Collection<MiniDocument>,
    isActive: () -> Boolean,
    upload: suspend (MiniDocument) -> MiniDocument
) {
    fun checkOwner() {
        if (uid == PartitionIds.GUEST || repository.active.value != uid || !isActive()) {
            throw StaleSyncException(uid)
        }
    }
    checkOwner()
    repository.merge(uid, remote)
    val known = remote.associateBy { it.key }
    for (local in repository.documents(uid).values) {
        if (known[local.key] == local) continue
        checkOwner()
        val winner = upload(local)
        checkOwner()
        if (winner != local) repository.merge(uid, listOf(winner))
    }
}
