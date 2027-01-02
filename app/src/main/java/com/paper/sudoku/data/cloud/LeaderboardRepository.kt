package com.paper.sudoku.data.cloud

import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FirebaseFirestore
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.domain.championship.displayedLifetime
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.FieldValue
import com.paper.sudoku.domain.model.AvatarCatalog
import com.paper.sudoku.domain.global.PublicPlayer
import com.paper.sudoku.domain.global.Standing

internal interface LeaderboardStore {
    suspend fun memberId(uid: String): String?
    suspend fun publish(uid: String, alias: String? = null): String?
    suspend fun shareAvatar(uid: String, expectedMember: String, avatarId: String?)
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
    override suspend fun publish(uid: String, alias: String?) = refresh(uid, alias, null)

    suspend fun refresh(uid: String, alias: String?, syncedSelection: String?): String? {
        val member = membership(uid)
        val freshId = players.document().id
        return db.runTransaction { tx ->
            val membership = tx.get(member)
            val existing = membership.getString("id")
            if (existing == null && alias == null) return@runTransaction null
            val id = existing ?: freshId
            val name = membership.getString("name") ?: requireNotNull(alias)
            val stats = tx.get(db.document("users/$uid/meta/statistics"))
            val achievements = tx.get(db.document("users/$uid/achievements/main"))
            val unlocked = (achievements.get("unlocked") as? Map<*, *>)?.keys.orEmpty()
            val credits = tx.get(db.document("users/$uid/championshipSummary/current")).getLong("total") ?: 0L
            val score = displayedLifetime(requireNotNull(stats.getLong("totalScore")), credits)
            val ref = players.document(id)
            val old = if (existing != null) tx.get(ref).data else null
            val player = PublicPlayer.publish(id, name, score.toLong(), unlocked)
            val fields = if (BuildConfig.PUBLIC_AVATARS_ENABLED)
                player.refreshingPortrait(old, syncedSelection).fields() else player.fields()
            if (existing == null) tx.set(member, mapOf("id" to id, "name" to name))
            if (old != fields) tx.set(ref, fields)
            id
        }.awaitResult()
    }

    override suspend fun shareAvatar(uid: String, expectedMember: String, avatarId: String?) {
        check(BuildConfig.PUBLIC_AVATARS_ENABLED)
        require(avatarId == null || AvatarCatalog.publicId(avatarId) != null)
        db.runTransaction { tx ->
            check(tx.get(membership(uid)).getString("id") == expectedMember)
            // update, never set: withdrawal and deletion cannot resurrect a public document.
            tx.update(players.document(expectedMember), "avatarId", avatarId ?: FieldValue.delete())
            true
        }.awaitResult()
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
        return Standing(visible(player), higher + 1)
    }

    override suspend fun page(after: PublicPlayer?): List<PublicPlayer> {
        val ordered = players.orderBy("score", Query.Direction.DESCENDING)
            .orderBy(com.google.firebase.firestore.FieldPath.documentId(), Query.Direction.DESCENDING)
        val query = if (after == null) ordered else ordered.startAfter(after.score, after.id)
        return query.limit(PAGE_SIZE.toLong()).get(Source.SERVER).awaitResult().documents.map {
            visible(requireNotNull(PublicPlayer.read(it.id, it.data)))
        }
    }

    companion object {
        internal fun visible(player: PublicPlayer) =
            if (BuildConfig.PUBLIC_AVATARS_ENABLED || player.avatarId == null) player else player.copy(avatarId = null)
        const val PAGE_SIZE = 25
    }
}
