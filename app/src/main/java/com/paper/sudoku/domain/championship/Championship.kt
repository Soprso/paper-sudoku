package com.paper.sudoku.domain.championship

import com.paper.sudoku.domain.model.Difficulty
import java.time.DayOfWeek.SATURDAY
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters.nextOrSame

enum class ChampionshipStatus(val title: String) {
    UPCOMING("Upcoming"),
    REGISTRATION("Registration open"),
    PLAYING("Competition in progress"),
    VALIDATION("Results under validation"),
    PUBLISHED("Official results published")
}

enum class Round(val label: String, val difficulty: Difficulty, val minutes: Int, val base: Int) {
    EASY_1("Easy 1", Difficulty.EASY, 10, 15),
    EASY_2("Easy 2", Difficulty.EASY, 10, 15),
    MEDIUM("Medium", Difficulty.MEDIUM, 15, 30),
    HARD("Hard", Difficulty.HARD, 25, 40);

    val seconds get() = minutes * 60
}

/** Calendar calculations only. Android's preview is never evidence of eligibility. */
data class ChampionshipWeek(val saturday: LocalDate) {
    init { require(saturday.dayOfWeek == SATURDAY) }
    val id = saturday.toString()
    val registrationOpens = saturday.minusDays(5).atTime(8, 0).atZone(INDIA).toInstant()
    val opens = saturday.atTime(8, 0).atZone(INDIA).toInstant()
    val closes = saturday.atTime(22, 0).atZone(INDIA).toInstant()
    val resultsAt = saturday.plusDays(2).atTime(8, 0).atZone(INDIA).toInstant()

    /** Only a confirmed server publication marker can unlock history. */
    fun status(now: Instant, validationAt: Instant, prepared: Boolean, published: Boolean) = when {
        !prepared -> ChampionshipStatus.UPCOMING
        now < opens -> ChampionshipStatus.REGISTRATION
        now < validationAt -> ChampionshipStatus.PLAYING
        now < resultsAt || !published -> ChampionshipStatus.VALIDATION
        else -> ChampionshipStatus.PUBLISHED
    }

    fun status(
        now: Instant,
        registrationOpens: Instant,
        validationAt: Instant,
        prepared: Boolean,
        published: Boolean
    ) = when {
        !prepared || now < registrationOpens -> ChampionshipStatus.UPCOMING
        now < opens -> ChampionshipStatus.REGISTRATION
        now < validationAt -> ChampionshipStatus.PLAYING
        now < resultsAt || !published -> ChampionshipStatus.VALIDATION
        else -> ChampionshipStatus.PUBLISHED
    }

    /** Legacy participant-local deadline calculation retained for old archives only. */
    fun closeIn(zone: ZoneId): Instant = opens.atZone(zone).toLocalDate()
        .with(nextOrSame(SATURDAY)).atTime(22, 0).atZone(zone).toInstant()

    companion object {
        private val INDIA = ZoneId.of("Asia/Kolkata")

        fun preview(now: Instant): ChampionshipWeek {
            val next = ChampionshipWeek(now.atZone(INDIA).toLocalDate().with(nextOrSame(SATURDAY)))
            val previous = ChampionshipWeek(next.saturday.minusWeeks(1))
            return if (now < previous.resultsAt) previous else next
        }
    }
}
