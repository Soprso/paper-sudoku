package com.paper.sudoku.domain.model

/**
 * Locally stored player identity for the Profile page.
 *
 * This is purely cosmetic: no account, login or remote service is involved.
 * [avatarId] refers to one of the bundled, locally stored avatar illustrations.
 * Older identifiers are mapped to the current collection when displayed.
 */
data class PlayerProfile(
    val name: String = DEFAULT_NAME,
    val avatarId: String = DEFAULT_AVATAR_ID
) {
    companion object {
        const val DEFAULT_NAME = "Sudoku Player"
        const val DEFAULT_AVATAR_ID = "cat"
        const val MAX_NAME_LENGTH = 24
    }
}
