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
    val avatarId: String = DEFAULT_AVATAR_ID,
    /**
     * Google account photo URL, when the player signed in and has not chosen a
     * local avatar. It is only ever a display preference: it is never required
     * for local play and it is cleared when the player picks an avatar.
     */
    val photoUrl: String? = null
) {
    companion object {
        const val DEFAULT_NAME = "Sudoku Player"
        const val DEFAULT_AVATAR_ID = "cat"
        const val MAX_NAME_LENGTH = 24
    }
}
