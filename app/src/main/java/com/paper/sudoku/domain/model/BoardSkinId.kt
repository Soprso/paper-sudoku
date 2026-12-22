package com.paper.sudoku.domain.model

enum class BoardSkinId(val storageKey: String) {
    CLASSIC("classic_paper"),
    SAKURA("sakura_blossom"),
    OCEAN("ocean_breeze"),
    FOREST("emerald_forest"),
    AMETHYST("royal_amethyst"),
    GOLD("golden_royal"),
    NEON("cyber_neon"),
    FROST("arctic_frost");

    companion object {
        fun fromStorage(value: String?) = entries.find { it.storageKey == value } ?: CLASSIC
    }
}
