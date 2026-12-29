package com.paper.sudoku.data.preferences

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.paper.sudoku.data.partition.PartitionIds

/** One watermark per destination. A delayed dismissal cannot consume a newer update. */
internal data class Updates(val owner: String, val rows: Set<String> = emptySet()) {
    fun unread(topic: String) = rows.any { it.startsWith("$topic|") && it.endsWith("|1") }
    fun value(topic: String) = rows.firstOrNull { it.startsWith("$topic|") }?.substringAfter('|')?.substringBeforeLast('|')
    fun put(topic: String, id: String, unread: Boolean = true): Updates {
        if (value(topic) == id) return this
        return copy(rows = rows.filterNot { it.startsWith("$topic|") }.toSet() + "$topic|$id|${if (unread) 1 else 0}")
    }
    fun viewed(topic: String, id: String?) = if (value(topic) != id || !unread(topic)) this else
        copy(rows = rows - "$topic|$id|1" + "$topic|$id|0")
    fun visible(saturday: Boolean) = if (saturday) this else copy(rows = rows.filterNot {
        it.substringBefore('|') in setOf("contest", "medal", "reward")
    }.toSet())
    fun any(prefix: String) = rows.any { it.startsWith(prefix) && it.endsWith("|1") }
    val profile get() = any("game:") || any("award:") || any("battle:") || unread("score") ||
        unread("rank") || unread("daily") || unread("medal")
    val global get() = unread("contest") || unread("reward")
}

internal fun updatesKey(owner: String) = stringSetPreferencesKey(PartitionIds.dataPrefix(owner) + "local_updates")
internal fun MutablePreferences.changeUpdates(owner: String, edit: Updates.() -> Updates) {
    val key = updatesKey(owner)
    val old = Updates(owner, this[key].orEmpty())
    val next = old.edit()
    if (next != old) this[key] = next.rows
}
