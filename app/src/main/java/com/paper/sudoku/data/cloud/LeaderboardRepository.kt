package com.paper.sudoku.data.cloud

import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.paper.sudoku.domain.championship.displayedLifetime
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.Standing

internal interface LeaderboardStore {
    suspend fun memberId(uid: String): String?
    suspend fun publish(uid: String, alias: String? = null): String?
    suspend fun withdraw(uid: String)
    suspend fun standing(id: String): Standing?
    suspend fun page(after: PublicPlayer?): List<PublicPlayer>
}

internal class LeaderboardRepository(firestore: FirebaseFirestore? = null) : LeaderboardStore {
    private val injected = firestore
    private val db get() = injected ?: FirebaseFirestore.getInstance()
    private val players get() = db.collection("globalPlayers")
    private fun membership(uid: String) = db.document("users/$uid/global/member")

    override suspend fun memberId(uid: String) =
        membership(uid).get(Source.SERVER).awaitResult().getString("id")

    suspend fun memberName(uid: String) =
        membership(uid).get(Source.SERVER).awaitResult().getString("name")

    /** A null alias refreshes an existing membership only. Never recreate a withdrawn entry. */
    override suspend fun publish(uid: String, alias: String?): String? {
        val member = membership(uid)
        val freshId = players.document().id
        suspend fun commit(withCredits: Boolean) = db.runTransaction { tx ->
            val membership = tx.get(member)
            val existing = membership.getString("id")
            if (existing == null && alias == null) return@runTransaction null
            val id = existing ?: freshId
            val name = membership.getString("name") ?: requireNotNull(alias)
            val stats = tx.get(db.document("users/$uid/meta/statistics"))
            val achievements = tx.get(db.document("users/$uid/achievements/main"))
            val unlocked = (achievements.get("unlocked") as? Map<*, *>)?.keys.orEmpty()
            val credits = if (withCredits)
                tx.get(db.document("users/$uid/championshipSummary/current")).getLong("total") ?: 0L else 0L
            val score = displayedLifetime(requireNotNull(stats.getLong("totalScore")), credits)
            val fields = PublicPlayer.publish(id, name, score.toLong(), unlocked).fields()
            val ref = players.document(id)
            val old = if (existing != null) tx.get(ref).data else null
            if (existing == null) tx.set(member, mapOf("id" to id, "name" to name))
            if (old != fields) tx.set(ref, fields)
            id
        }.awaitResult()
        return try { commit(true) } catch (error: FirebaseFirestoreException) {
            // Existing Phase 2 rules deny the new projection. After migration the rules
            // reject any stale gameplay-only score for an account with a credit.
            if (error.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw error
            commit(false)
        }
    }

    override suspend fun withdraw(uid: String) {
        val member = membership(uid)
        db.runTransaction { tx ->
            tx.get(member).getString("id")?.let { id ->
                tx.delete(players.document(id))
                tx.delete(member)
            }
            true
        }.awaitResult()
    }

    override suspend fun standing(id: String): Standing? {
        val doc = players.document(id).get(Source.SERVER).awaitResult()
        val player = PublicPlayer.read(id, doc.data) ?: return null
        val higher = players.whereGreaterThan("score", player.score).count()
            .get(AggregateSource.SERVER).awaitResult().count
        return Standing(player, higher + 1)
    }

    override suspend fun page(after: PublicPlayer?): List<PublicPlayer> {
        val ordered = players.orderBy("score", Query.Direction.DESCENDING)
            .orderBy(com.google.firebase.firestore.FieldPath.documentId(), Query.Direction.DESCENDING)
        val query = if (after == null) ordered else ordered.startAfter(after.score, after.id)
        return query.limit(PAGE_SIZE.toLong()).get(Source.SERVER).awaitResult().documents.map {
            requireNotNull(PublicPlayer.read(it.id, it.data))
        }
    }

    companion object {
        const val PAGE_SIZE = 25
    }
}
