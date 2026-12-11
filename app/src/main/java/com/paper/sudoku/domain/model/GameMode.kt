package com.paper.sudoku.domain.model

enum class GameMode {
    DAILY,
    LEVEL,
    REPLAY;

    companion object {
        fun fromStorage(value: String?): GameMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LEVEL
    }
}
