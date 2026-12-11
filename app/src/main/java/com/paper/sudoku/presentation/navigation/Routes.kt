package com.paper.sudoku.presentation.navigation

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import java.time.LocalDate

object Routes {
    const val HOME = "home"
    const val STATISTICS = "statistics"
    const val SETTINGS = "settings"

    const val GAME_PATTERN =
        "game?mode={mode}&difficulty={difficulty}&level={level}&date={date}&replay={replay}"

    fun game(
        mode: GameMode,
        difficulty: Difficulty,
        level: Int? = null,
        date: LocalDate? = null,
        replay: Boolean = false
    ): String = buildString {
        append("game?mode=${mode.name}")
        append("&difficulty=${difficulty.name}")
        append("&level=${level ?: 0}")
        append("&date=${date?.toString().orEmpty()}")
        append("&replay=$replay")
    }
}
