package com.paper.sudoku.domain.championship

import java.time.Instant
import java.time.LocalDate

enum class ChampionshipMedal(val place: Int, val title: String, val placement: String) {
    GOLD(1, "Grand Champion", "1st"),
    SILVER(2, "Elite Runner-up", "2nd"),
    BRONZE(3, "Bronze Challenger", "3rd")
}

fun medalGallery(records: List<MedalRecord>, public: Boolean): Map<ChampionshipMedal, List<MedalRecord>> {
    val history = records.distinctBy { it.week }.sortedByDescending { it.week.saturday }.groupBy { it.medal }
    return ChampionshipMedal.entries.filter { !public || it in history }.associateWith { history[it].orEmpty() }
}

/** Only server-owned medal documents use this schema. No normal achievement unlock IDs. */
data class MedalRecord(val week: ChampionshipWeek, val medal: ChampionshipMedal, val awardedAt: Instant) {
    init { require(awardedAt >= week.resultsAt) }

    // The document ID is the event date. Never serialize the private recipient.
    fun publicFields() = mapOf("place" to medal.place.toLong(), "awardedAt" to awardedAt.toEpochMilli())

    companion object {
        fun decode(eventId: String, fields: Map<String, Any>): MedalRecord? = runCatching {
            require(fields.keys == setOf("place", "awardedAt"))
            val week = ChampionshipWeek(LocalDate.parse(eventId))
            require(week.id == eventId)
            val medal = ChampionshipMedal.entries.single { it.place.toLong() == fields["place"] }
            MedalRecord(week, medal, Instant.ofEpochMilli(fields.getValue("awardedAt") as Long))
        }.getOrNull()
    }
}
