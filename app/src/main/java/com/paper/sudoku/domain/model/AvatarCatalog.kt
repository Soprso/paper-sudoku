package com.paper.sudoku.domain.model

/** Stable wire identifiers only. Legacy IDs are translated on the *private* side of publication. */
object AvatarCatalog {
    val ids = setOf("fox", "bunny", "girl", "alien", "robot", "dragon")
    private val aliases = mapOf(
        "cat" to "fox", "bear" to "dragon", "owl" to "alien", "sun" to "girl",
        "panda" to "bunny", "penguin" to "robot", "lion" to "dragon",
        "boy_glasses" to "girl", "girl_glasses" to "girl"
    )
    fun publicId(value: Any?): String? = (value as? String)?.takeIf { it in ids }
    // Older Battle responses have a client-supplied avatar but no server-confirmed permission.
    fun opponent(value: Any?, shared: Any?) = publicId(value)?.takeIf { shared == true } ?: "private"
    fun selected(id: String?): String? = publicId(id) ?: aliases[id]
}
