package com.paper.sudoku.presentation.battle

import com.paper.sudoku.SudokuApplication
import com.paper.sudoku.BuildConfig
import com.paper.sudoku.data.championship.*
import com.paper.sudoku.data.preferences.SettingsRepository
import com.paper.sudoku.domain.battle.*
import org.json.JSONObject
import org.json.JSONArray

internal fun JSONObject.data(): Data = keys().asSequence().associateWith { key ->
    when (val value = get(key)) {
        is JSONObject -> value.data()
        is JSONArray -> List(value.length()) { value.getJSONObject(it).data() }
        else -> value
    }
}
internal fun JSONObject.stats(key: String) = optJSONObject(key)?.data().orEmpty()

/** The first rival is consumed when the reveal opens, independently of settlement. */
internal data class ComputerDraw(val order: List<Rival>, val seed: Long) {
    val rival get() = order.first()
}

private fun JSONObject.savedOrder() = optString("rotation").split(',')
    .mapNotNull { key -> Rival.entries.find { it.id == key } }.distinct()

// Older versions kept a cancelled or active reveal at the head with a separate seed.
// Count it once, without changing the session used to resume an existing game.
private fun JSONObject.remainingRivals(): List<Rival> {
    val remaining = savedOrder().drop(if (has("drawSeed")) 1 else 0)
    // Finish a legacy bag without replaying rivals already consumed. Persist the
    // mixed order only when the reveal is actually reserved.
    if (remaining.isEmpty() || has("expandedRotation")) return remaining
    return (remaining + Rival.entries.filter { it.expansion }).distinct()
}

internal fun JSONObject.drawComputer(): ComputerDraw {
    val remaining = remainingRivals()
    val order = if (remaining.isNotEmpty() && has("expandedRotation")) remaining else {
        val last = if (has("drawSeed")) savedOrder().firstOrNull()?.id else optString("lastReveal").ifEmpty {
            optJSONObject("computer")?.optJSONArray("recent")?.optJSONObject(0)?.optString("name").orEmpty()
        }
        val shuffled = remaining.ifEmpty { Rival.entries }.shuffled().toMutableList()
        // Prevent a back-to-back opponent across the boundary without dropping anyone.
        if (shuffled.first().id.equals(last, ignoreCase = true)) java.util.Collections.swap(shuffled, 0, (1..shuffled.lastIndex).random())
        shuffled
    }
    return ComputerDraw(order, kotlin.random.Random.nextLong())
}

internal suspend fun SettingsRepository.reserveComputer(owner: String, draw: ComputerDraw, session: JSONObject,
    balance: Int) = editBattle(owner) { root ->
    check(!root.has("session"))
    val remaining = root.remainingRivals()
    if (root.has("expandedRotation") && remaining.isNotEmpty()) check(remaining == draw.order)
    else check(remaining.ifEmpty { Rival.entries }.sortedBy { it.ordinal } == draw.order.sortedBy { it.ordinal })
    root.remove("drawSeed")
    root.put("rotation", draw.order.drop(1).joinToString(",") { it.id })
        .put("expandedRotation", true).put("lastReveal", draw.rival.id)
    root.put("session", session.put("character", draw.rival.id).put("skill", draw.rival.skill.name)
        .put("seed", draw.seed).put("balance", balance).put("held", contribution(balance)))
}

/** Releasing a confirmed hold posts only the cancellation fee. */
internal suspend fun SettingsRepository.cancelComputer(owner: String, id: String, confirmed: Boolean) {
    editBattle(owner) { root ->
        val session = root.optJSONObject("session") ?: return@editBattle
        if (session.optString("id") != id || !session.has("skill")) return@editBattle
        if (confirmed && session.optLong("held") > 0) {
            root.put("practiceAdjustment", root.optLong("practiceAdjustment") - CANCELLATION_FEE)
            root.put("cancelledId", id)
        }
        root.remove("session")
    }
}

internal val Data.creditRevision get() = countOf("creditRevision", countOf("played"))

/** Cancellations can advance the projection without incrementing the match counter. */
internal suspend fun SettingsRepository.cacheOnline(owner: String, stats: Data) = editBattle(owner, "online") {
    val revision = stats.creditRevision
    if (revision > it.stats("online").creditRevision) {
        it.put("online", JSONObject(stats))
        if ("confirmedTotal" in stats && revision > it.optLong("officialRevision")) {
            it.put("officialTotal", stats.countOf("confirmedTotal")).put("officialRevision", revision)
        }
    }
}

internal suspend fun SettingsRepository.completeComputer(owner: String, id: String, name: String,
    mine: Run, other: Run, outcome: Outcome, reason: String, avatar: String = "robot",
    character: Rival? = null, lifetimeBefore: Int) = editBattle(owner, "computer", lifetimeBefore) {
    if (it.optJSONObject("session")?.optString("id") == id) {
        val session = it.getJSONObject("session")
        val start = session.optLong("wall", System.currentTimeMillis())
        val selected = Rival.entries.find { rival -> rival.id == session.optString("character") } ?: character
        val previous = it.stats("computer")
        val held = session.optLong("held")
        val settled = previous.settle(id, selected?.name ?: name, mine, other, outcome, reason, start,
            "practice", selected?.person?.avatarId ?: avatar, held)
        it.remove("session")
        if (settled === previous) return@editBattle
        it.put("practiceAdjustment", it.optLong("practiceAdjustment") + settled.history().first().countOf("credit"))
        val stats = JSONObject(settled)
        if (selected != null) {
            val records = stats.optJSONObject("rivals") ?: JSONObject()
            val record = records.optJSONObject(selected.id) ?: JSONObject()
            record.put(outcome.name, record.optLong(outcome.name) + 1)
            records.put(selected.id, record)
            stats.put("rivals", records)
        }
        it.put("computer", stats)
    }
}

internal fun Data.against(rival: Rival): Data {
    val record = (this["rivals"] as? Map<*, *>)?.get(rival.id) as? Map<*, *>
    return Outcome.entries.associate { it.name to (record?.get(it.name) ?: 0L) }
}

internal fun SudokuApplication.battleApi() = ChampionshipApiClient(BuildConfig.CHAMPIONSHIP_ORIGIN,
    FirebaseContestIdentity(authRepository))
