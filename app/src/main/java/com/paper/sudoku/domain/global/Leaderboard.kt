package com.paper.sudoku.domain.global

import com.paper.sudoku.domain.achievements.AchievementCatalog
import com.paper.sudoku.domain.achievements.PlayerRank

/** An opaque publication ID, never the authentication UID. */
internal data class PublicPlayer(
    val id: String,
    val name: String,
    val score: Int,
    val badges: List<String>
) {
    val grade get() = PlayerRank.forScore(score).letter
    fun fields() = mapOf("name" to name, "score" to score.toLong(), "badges" to badges)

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
                fields.getValue("badges") as List<*>)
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
