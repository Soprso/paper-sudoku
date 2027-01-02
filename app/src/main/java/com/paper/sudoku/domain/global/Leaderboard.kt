package com.paper.sudoku.domain.global

import com.paper.sudoku.domain.achievements.AchievementCatalog
import com.paper.sudoku.domain.achievements.PlayerRank
import com.paper.sudoku.domain.model.AvatarCatalog

/** An opaque publication ID, never the authentication UID. */
internal data class PublicPlayer(
    val id: String,
    val name: String,
    val score: Int,
    val badges: List<String>,
    val avatarId: String? = null
) {
    val grade get() = PlayerRank.forScore(score).letter
    fun fields(): Map<String, Any> = buildMap {
        put("name", name)
        put("score", score.toLong())
        put("badges", badges)
        AvatarCatalog.publicId(avatarId)?.let { put("avatarId", it) }
    }

    /** Never infer permission from a private preference. A legacy overwrite revokes sharing. */
    fun refreshingPortrait(previous: Map<String, Any>?, syncedSelection: String?): PublicPlayer {
        val consent = AvatarCatalog.publicId(previous?.get("avatarId"))
        return copy(avatarId = when {
            consent == null -> null
            syncedSelection == null -> consent // score-only refresh
            else -> AvatarCatalog.selected(syncedSelection)
        })
    }

    companion object {
        private val publicIds = AchievementCatalog.all.map { it.id }
        private val alias = Regex("[\\p{L}\\p{M}\\p{N} '_-]{1,24}")
        fun validName(value: String) = value.isNotBlank() && alias.matches(value)

        fun publish(id: String, name: String, score: Long, unlocked: Collection<*>): PublicPlayer {
            require(validName(name) && score in 0..Int.MAX_VALUE.toLong())
            return PublicPlayer(id, name, score.toInt(), publicIds.filter { it in unlocked })
        }

        fun read(id: String, fields: Map<String, Any>?): PublicPlayer? {
            if (fields == null) return null
            return publish(id, fields.getValue("name") as String, fields.getValue("score") as Long,
                fields.getValue("badges") as List<*>).copy(avatarId = AvatarCatalog.publicId(fields["avatarId"]))
        }
    }
}

internal data class Standing(val player: PublicPlayer, val rank: Long)

/** Firestore sorts equal scores by document ID descending. Carry ties across cursors. */
internal fun appendPage(previous: List<Standing>, page: List<PublicPlayer>): List<Standing> {
    val seen = previous.mapTo(mutableSetOf()) { it.player.id }
    return buildList {
        addAll(previous)
        for (player in page) {
            if (!seen.add(player.id)) continue
            val last = lastOrNull()
            val rank = if (last?.player?.score == player.score) last.rank else size + 1L
            add(Standing(player, rank))
        }
    }
}
