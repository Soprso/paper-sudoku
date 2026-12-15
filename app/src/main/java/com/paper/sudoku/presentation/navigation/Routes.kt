package com.paper.sudoku.presentation.navigation

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import java.time.LocalDate

object Routes {
    const val HOME = "home"
    // Navigation only: keep the Classic Room/cloud GameMode values unchanged.
    const val MINI_MODE = "MINI"
    const val MINI = "game?mode=$MINI_MODE"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val HOW_TO_PLAY = "how_to_play"

    const val PUZZLE_SHOP = "puzzle_shop"
    const val PUZZLE_COLLECTION = "puzzle_collection"

    const val GAME_PATTERN =
        "game?mode={mode}&difficulty={difficulty}&level={level}&date={date}&replay={replay}&shop={shop}&miniBoard={miniBoard}&miniOwner={miniOwner}"

    fun mini(boardKey: String, owner: String): String =
        "$MINI&miniBoard=${android.net.Uri.encode(boardKey)}&miniOwner=${android.net.Uri.encode(owner)}"

    fun game(
        mode: GameMode,
        difficulty: Difficulty,
        level: Int? = null,
        date: LocalDate? = null,
        replay: Boolean = false,
        shopId: String? = null
    ): String = buildString {
        append("game?mode=${mode.name}")
        append("&difficulty=${difficulty.name}")
        append("&level=${level ?: 0}")
        append("&date=${date?.toString().orEmpty()}")
        append("&replay=$replay")
        append("&shop=${shopId.orEmpty()}")
    }
}
