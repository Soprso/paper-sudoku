package com.paper.sudoku.presentation.profile

import com.paper.sudoku.data.entity.CompletedGameEntity
import com.paper.sudoku.data.repository.GameRepository
import com.paper.sudoku.domain.board.BoardStatistics
import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.ProfileStatistics
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class ProfileMode(val title: String) {
    CLASSIC("Classic Sudoku"), DAILY("Daily Challenge"), MINI("Mini Sudoku"),
    HEX("16×16 Sudoku"), VAULT("Challenge Vault")
}

data class Solve(val day: LocalDate, val mode: ProfileMode, val difficulty: Difficulty,
                 val score: Int, val millis: Long)

/** Daily qualification belongs to the puzzle date, not the instant it was finished. */
class ProfileHistory private constructor(val solves: List<Solve>, val daily: Set<LocalDate>) {
    val frequency = solves.groupingBy { it.day }.eachCount()
    val byMode = solves.groupBy { it.mode }

    companion object {
        fun from(games: List<CompletedGameEntity>, stats: ProfileStatistics,
                 zone: ZoneId = ZoneId.systemDefault()): ProfileHistory {
            val daily = mutableSetOf<LocalDate>()
            val solves = mutableListOf<Solve>()
            for (game in games.sortedByDescending { it.completedAt }) {
                val mode = when {
                    game.isDaily -> ProfileMode.DAILY
                    GameRepository.isShopSession(game.sessionKey) -> ProfileMode.VAULT
                    else -> ProfileMode.CLASSIC
                }
                if (game.isDaily) game.dailyDate?.let { date ->
                    runCatching { LocalDate.parse(date) }.getOrNull()?.let(daily::add)
                }
                if (game.completedAt <= 0L) continue
                val day = Instant.ofEpochMilli(game.completedAt).atZone(zone).toLocalDate()
                solves += Solve(day, mode, Difficulty.fromStorage(game.difficulty), game.score, game.durationMillis)
            }
            fun append(board: BoardStatistics, mode: ProfileMode) {
                for (result in board.results) {
                    val day = result.completedDay ?: continue
                    solves += Solve(day, mode, result.difficulty, result.score, result.elapsed)
                }
            }
            append(stats.mini, ProfileMode.MINI)
            append(stats.hex, ProfileMode.HEX)
            return ProfileHistory(solves.sortedByDescending { it.day }, daily)
        }
    }
}
