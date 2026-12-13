package com.paper.sudoku.presentation.profile

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.paper.sudoku.R

/**
 * The six illustrated portraits bundled with the app.
 *
 * Each image is a locally stored 512 × 512 WebP with alpha, so avatars render
 * without any network access. The artwork already contains the circular
 * backdrop, which keeps every portrait visually consistent.
 */
data class AvatarOption(
    val id: String,
    val label: String,
    @DrawableRes val drawableRes: Int
)

val AvatarOptions: List<AvatarOption> = listOf(
    AvatarOption("fox", "Fox", R.drawable.avatar_fox),
    AvatarOption("bunny", "Bunny", R.drawable.avatar_bunny),
    AvatarOption("girl", "Storyteller", R.drawable.avatar_girl),
    AvatarOption("alien", "Alien", R.drawable.avatar_alien),
    AvatarOption("robot", "Robot", R.drawable.avatar_robot),
    AvatarOption("dragon", "Dragon", R.drawable.avatar_dragon)
)

/**
 * Maps identifiers saved by older versions onto the new six-avatar collection.
 *
 * The stored preference is never rewritten here; this only decides which image
 * to draw. A previously chosen character therefore keeps a sensible equivalent
 * and any unknown value falls back to the fox without destroying user data.
 */
private val AvatarAliases: Map<String, String> = mapOf(
    "fox" to "fox",
    "bunny" to "bunny",
    "robot" to "robot",
    "girl" to "girl",
    "alien" to "alien",
    "dragon" to "dragon",
    "cat" to "fox",
    "bear" to "dragon",
    "owl" to "alien",
    "sun" to "girl",
    "panda" to "bunny",
    "penguin" to "robot",
    "lion" to "dragon",
    "boy_glasses" to "girl",
    "girl_glasses" to "girl"
)

fun normalizedAvatarId(id: String): String =
    AvatarAliases[id] ?: AvatarOptions.first().id

private fun avatarOption(id: String): AvatarOption {
    val normalized = normalizedAvatarId(id)
    return AvatarOptions.firstOrNull { it.id == normalized } ?: AvatarOptions.first()
}

@Composable
fun PlayerAvatar(
    avatarId: String,
    modifier: Modifier = Modifier
) {
    val option = avatarOption(avatarId)
    Image(
        painter = painterResource(id = option.drawableRes),
        contentDescription = option.label,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}
