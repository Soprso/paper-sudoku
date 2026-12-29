package com.paper.sudoku.data.play

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import com.paper.sudoku.data.partition.PartitionIds
import com.paper.sudoku.data.partition.PartitionState
import com.paper.sudoku.domain.achievements.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal fun playProgress(badges: List<AchievementProgress>, score: Int, daily: Int) = buildMap {
    for (badge in badges) {
        val key = badge.definition.id
        val target = playTargets[key] ?: continue
        when {
            badge.unlocked -> put(key, target.steps.coerceAtLeast(1))
            target.steps > 0 -> put(key, badge.bestValue.coerceIn(0, target.steps))
        }
    }
    if (daily > 0) {
        put("daily_first", 1)
        put("daily_30", daily.coerceAtMost(30))
    }
    for (rank in listOf(PlayerRank.B, PlayerRank.A)) {
        if (score >= rank.minScore || badges.any {
                it.unlocked && it.definition.metric == AchievementMetric.LIFETIME_SCORE &&
                    it.definition.target >= rank.minScore
            }) put("rank_${rank.letter.lowercase()}", 1)
    }
}

/** Only local facts, never a source of points, inventory, or Firebase badge IDs. */
internal class PlayProgress(
    private val store: DataStore<Preferences>,
    private val partitions: PartitionState
) {
    companion object {
        const val ACK = "pgs_ack"
        const val DESIRED = "pgs_desired"
        const val PLAYER = "pgs_player"
        const val LABEL = "pgs_label"
        private fun label(owner: String) = stringPreferencesKey(PartitionIds.dataPrefix(owner) + LABEL)
        private fun player(owner: String) = stringPreferencesKey(PartitionIds.dataPrefix(owner) + PLAYER)
        private fun ack(owner: String) = stringSetPreferencesKey(PartitionIds.dataPrefix(owner) + ACK)
        private fun desired(owner: String) = stringSetPreferencesKey(PartitionIds.dataPrefix(owner) + DESIRED)
        fun keys(owner: String) = listOf(player(owner), label(owner), ack(owner), desired(owner))

        private fun Set<String>?.decode() = orEmpty().associate {
            it.substringBefore(':') to it.substringAfter(':').toInt()
        }

        private fun MutablePreferences.raise(key: Preferences.Key<Set<String>>, facts: Map<String, Int>) {
            val values = this[key].decode().toMutableMap()
            for ((id, value) in facts) if (value > (values[id] ?: 0)) values[id] = value
            if (values.isNotEmpty()) this[key] = values.mapTo(mutableSetOf()) { "${it.key}:${it.value}" }
        }

        fun record(prefs: MutablePreferences, owner: String, facts: Map<String, Int>) {
            prefs.raise(desired(owner), facts)
        }

        // Only the existing, authorized guest claim may carry tutorial facts across.
        fun importTutorial(prefs: MutablePreferences, owner: String) {
            record(prefs, owner, prefs[desired(PartitionIds.GUEST)].decode().filterKeys { it.startsWith("guide_") })
        }
    }

    private val lock = Mutex()
    private fun active(owner: String) = partitions.current == owner && !partitions.retired(owner)

    suspend fun save(owner: String, facts: Map<String, Int>) {
        store.edit { if (active(owner)) record(it, owner, facts) }
    }

    fun changes(owner: String) = store.data.map { it[player(owner)] to it[desired(owner)] }.distinctUntilChanged()

    suspend fun name(owner: String) = store.data.first()[label(owner)]

    suspend fun pending(owner: String): Map<String, Int> {
        val prefs = store.data.first()
        val sent = prefs[ack(owner)].decode()
        return prefs[desired(owner)].decode().filter { (key, value) -> value > (sent[key] ?: 0) }
    }

    enum class Link { NEW, MATCH, CONFLICT }

    private fun Preferences.link(owner: String, id: String): Link {
        if (!active(owner) || owner == PartitionIds.GUEST || id.isBlank()) return Link.CONFLICT
        val current = this[player(owner)]
        if (current != null) return if (current == id) Link.MATCH else Link.CONFLICT
        return if (asMap().any { (key, value) -> key.name.endsWith("_$PLAYER") && value == id })
            Link.CONFLICT else Link.NEW
    }

    suspend fun link(owner: String, id: String) = store.data.first().link(owner, id)

    suspend fun confirm(owner: String, id: String, displayName: String? = null) = store.edit {
        if (it.link(owner, id) == Link.NEW) it[player(owner)] = id
        if (displayName != null && it.link(owner, id) == Link.MATCH) it[label(owner)] = displayName
    }.link(owner, id) == Link.MATCH

    /** Snapshot the sent value. A newer desired value must stay pending while the SDK is busy. */
    suspend fun drain(owner: String, id: String, valid: () -> Boolean,
                      verify: (suspend () -> Map<PlayTarget, Int>)? = null,
                      send: suspend (PlayTarget, Int) -> Unit) = lock.withLock {
        val prefs = store.data.first()
        if (prefs.link(owner, id) != Link.MATCH) return@withLock
        val sent = prefs[ack(owner)].decode()
        val batch = mutableMapOf<String, Int>()
        for ((key, value) in prefs[desired(owner)].decode()) {
            val target = playTargets[key] ?: continue
            if (value <= (sent[key] ?: 0)) continue
            if (!active(owner) || !valid()) break
            send(target, value)
            batch[key] = value
        }
        if (batch.isEmpty() || !valid() || !active(owner)) return@withLock
        val remote = verify?.invoke()
        val confirmed = batch.filter { (key, value) ->
            remote == null || (remote[playTargets.getValue(key)] ?: 0) >= value
        }
        store.edit {
            if (valid() && it.link(owner, id) == Link.MATCH) it.raise(ack(owner), confirmed)
        }
    }
}
