package com.paper.sudoku.domain.model

enum class BoardSkinId(val storageKey: String, val requiresReward: Boolean = false) {
    CLASSIC("classic_paper"),
    SAKURA("sakura_blossom", requiresReward = true),
    OCEAN("ocean_breeze"),
    FOREST("emerald_forest"),
    AMETHYST("royal_amethyst", requiresReward = true),
    GOLD("golden_royal"),
    NEON("cyber_neon", requiresReward = true),
    FROST("arctic_frost"),
    SAGE_LINEN("sage_linen"),
    EMBER_NOIR("ember_noir"),
    OCEAN_SANDS("ocean_sands"),
    LAVENDER_BLOOM("lavender_bloom"),
    MIDNIGHT_ROYAL("midnight_royal");

    companion object {
        fun fromStorage(value: String?) = entries.find { it.storageKey == value } ?: CLASSIC
    }
}

enum class BoardShape(val storageKey: String) {
    ROUNDED("rounded"), SQUARE("square");

    companion object {
        fun fromStorage(value: String?) = entries.find { it.storageKey == value } ?: SQUARE
    }
}

enum class BoardWallpaper(val storageKey: String) {
    ORIGINAL("original_paper"),
    AURORA("snowy_aurora"),
    MARBLE("ivory_marble"),
    SUMI("sumi_e_sun"),
    BAMBOO("bamboo_mist"),
    SAKURA("sakura_gate"),
    NEBULA("violet_nebula"),
    CHRISTMAS("christmas_glow");

    companion object {
        fun fromStorage(value: String?) = entries.find { it.storageKey == value } ?: ORIGINAL
    }
}

data class BoardStudioPreferences(
    val skin: BoardSkinId = BoardSkinId.CLASSIC,
    val shape: BoardShape = BoardShape.SQUARE,
    val unlocked: Set<BoardSkinId> = emptySet(),
    val wallpaper: BoardWallpaper = BoardWallpaper.ORIGINAL,
    val unlockedWallpapers: Set<BoardWallpaper> = emptySet(),
    val owner: String = "guest",
    val verifying: Set<String> = emptySet()
) {
    fun locked(id: BoardSkinId) = id.requiresReward && id !in unlocked
    fun locked(id: BoardWallpaper) = id != BoardWallpaper.ORIGINAL && id !in unlockedWallpapers
}
