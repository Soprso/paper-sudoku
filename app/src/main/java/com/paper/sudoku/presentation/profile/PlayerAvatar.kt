package com.paper.sudoku.presentation.profile

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import com.paper.sudoku.presentation.theme.PaperTypography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.AvatarCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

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
internal fun validAvatarId(id: String?): String? = AvatarCatalog.selected(id)

fun normalizedAvatarId(id: String): String = validAvatarId(id) ?: AvatarOptions.first().id

/** Only bundled artwork belongs in competitive surfaces, never an account photo URL. */
@Composable
internal fun CompetitiveAvatar(id: String?, name: String, modifier: Modifier) {
    val bundled = validAvatarId(id)
    if (bundled != null) {
        PlayerAvatar(bundled, modifier)
    } else {
        val trimmed = name.trim().ifEmpty { "?" }
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(trimmed.substring(0, trimmed.offsetByCodePoints(0, 1)).uppercase(),
                style = PaperTypography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

private fun avatarOption(id: String): AvatarOption {
    val normalized = normalizedAvatarId(id)
    return AvatarOptions.firstOrNull { it.id == normalized } ?: AvatarOptions.first()
}

/**
 * Draws the Google account photo when one is available and the player has not
 * chosen a local avatar; otherwise the bundled portrait is used. A failed image
 * download silently falls back to the local artwork, so the Profile page never
 * depends on connectivity.
 */
@Composable
fun PlayerAvatar(
    avatarId: String,
    modifier: Modifier = Modifier,
    photoUrl: String? = null
) {
    val option = avatarOption(avatarId)
    if (photoUrl.isNullOrBlank()) {
        LocalAvatar(option, modifier)
        return
    }

    val bitmap by produceState<ImageBitmap?>(
        initialValue = AvatarImageCache.get(photoUrl),
        photoUrl
    ) {
        value = AvatarImageCache.get(photoUrl)
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadAvatarBitmap(photoUrl) }
            if (loaded != null) {
                AvatarImageCache.put(photoUrl, loaded)
                value = loaded
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!,
            contentDescription = "Google account photo",
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        LocalAvatar(option, modifier)
    }
}

@Composable
private fun LocalAvatar(option: AvatarOption, modifier: Modifier) {
    Image(
        painter = painterResource(id = option.drawableRes),
        contentDescription = option.label,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

private val AvatarImageCache = LruCache<String, ImageBitmap>(8)
internal fun forgetAvatar(url: String?) {
    url?.let { AvatarImageCache.remove(it) }
}

private fun loadAvatarBitmap(url: String): ImageBitmap? = runCatching {
    val connection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 8_000
        instanceFollowRedirects = true
        requestMethod = "GET"
    }
    try {
        connection.inputStream.use { stream ->
            BitmapFactory.decodeStream(stream)?.asImageBitmap()
        }
    } finally {
        connection.disconnect()
    }
}.getOrNull()
