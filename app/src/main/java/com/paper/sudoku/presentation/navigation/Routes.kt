package com.paper.sudoku.presentation.navigation

import com.paper.sudoku.domain.model.Difficulty
import com.paper.sudoku.domain.model.GameMode
import java.time.LocalDate

object Routes {
    const val BATTLE = "battle"
    const val HOME = "home"
    // Navigation only: keep the Classic Room/cloud GameMode values unchanged.
    const val HEX_MODE = "HEX"
    const val MINI_MODE = "MINI"
    const val MINI = "game?mode=$MINI_MODE"
    const val PROFILE = "profile"
    const val GLOBAL = "global"
    const val LEADERBOARDS = "global/leaderboards"
    const val WEEKLY_CONTEST = "global/weekly_contest"
    const val TOURNAMENTS = "global/tournaments"
    const val PUBLIC_PLAYER_PROFILE = "global/player/{playerId}"
    fun publicPlayer(id: String) = "global/player/$id"

    fun isGlobal(route: String?) = route == GLOBAL || route?.startsWith("$GLOBAL/") == true
    const val SETTINGS = "settings"
    const val DELETE_ACCOUNT = "delete_account"
    const val RESTORE_VAULT = "restore_vault"
    const val HOW_TO_PLAY = "how_to_play"
    const val PRACTICE = "guided_practice"

    const val PUZZLE_SHOP = "puzzle_shop"
    const val PENCIL_ITEMS = "pencil-items"
    const val PUZZLE_COLLECTION = "puzzle_collection"

    const val GAME_PATTERN =
        "game?mode={mode}&difficulty={difficulty}&level={level}&date={date}&replay={replay}&shop={shop}&miniBoard={miniBoard}&miniOwner={miniOwner}&hexBoard={hexBoard}&hexOwner={hexOwner}"

    fun hex(boardKey: String, owner: String): String =
        "game?mode=$HEX_MODE&hexBoard=${android.net.Uri.encode(boardKey)}&hexOwner=${android.net.Uri.encode(owner)}"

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
