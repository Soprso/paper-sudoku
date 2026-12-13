package com.paper.sudoku.domain.model

enum class GameMode {
    DAILY,
    LEVEL,
    REPLAY,
    /** A curated Puzzle Shop challenge, loaded by its stable catalogue id. */
    SHOP;

    companion object {
        fun fromStorage(value: String?): GameMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: LEVEL
    }
}
