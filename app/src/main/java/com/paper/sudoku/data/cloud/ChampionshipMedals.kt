package com.paper.sudoku.data.cloud

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.paper.sudoku.domain.championship.MedalRecord
import com.paper.sudoku.data.partition.PartitionIds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Fetch on profile detail only, never for each leaderboard row. */
internal suspend fun readChampionshipMedals(id: String, public: Boolean): List<MedalRecord> {
    val path = if (public) "globalMedals/$id/events" else "users/$id/championshipMedals"
    return FirebaseFirestore.getInstance().collection(path).get(Source.SERVER).awaitResult()
        .documents.filterNot { it.metadata.hasPendingWrites() }
        .mapNotNull { MedalRecord.decode(it.id, it.data.orEmpty()) }
        .sortedByDescending { it.week.saturday }
}

/** Read only the server projection, never the private ledger. Gameplay completion
 * uses cached data; Profile and sync request fresh data. Never cross partitions. */
internal suspend fun confirmedCredits(owner: String, refresh: Boolean): Long {
    if (owner == PartitionIds.GUEST) return 0
    val ref = FirebaseFirestore.getInstance().document("users/$owner/championshipSummary/current")
    suspend fun read(source: Source): Long? = try {
        ref.get(source).awaitResult().takeUnless { it.metadata.hasPendingWrites() }?.getLong("total")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
    val fresh = if (refresh) withTimeoutOrNull(2500) { read(Source.SERVER) } else null
    return (fresh ?: read(Source.CACHE) ?: 0L).coerceAtLeast(0)
}
