package com.paper.sudoku.presentation.game.studio

import com.paper.sudoku.presentation.components.SmallActionShape
import com.paper.sudoku.presentation.components.PaperDialogShape
import com.paper.sudoku.presentation.components.paperSelection
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.paper.sudoku.R
import com.paper.sudoku.domain.model.BoardWallpaper
import com.paper.sudoku.domain.model.BoardStudioPreferences
import com.paper.sudoku.presentation.components.paperTexture
import com.paper.sudoku.presentation.theme.LocalSudokuColors
import com.paper.sudoku.presentation.theme.PaperTypography
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal val LocalBoardWallpaper = compositionLocalOf { BoardWallpaper.ORIGINAL }

private data class Artwork(
    val name: String,
    @DrawableRes val thumbnail: Int,
    @DrawableRes val full: Int? = null
)

private fun BoardWallpaper.artwork(dark: Boolean) = when (this) {
    BoardWallpaper.ORIGINAL -> Artwork("Original Paper",
        if (dark) R.drawable.matte_midnight else R.drawable.matte_ivory)
    BoardWallpaper.AURORA -> Artwork("Snowy Aurora", R.drawable.wallpaper_aurora_thumb, R.drawable.wallpaper_aurora)
    BoardWallpaper.MARBLE -> Artwork("Ivory & Gold", R.drawable.wallpaper_marble_thumb, R.drawable.wallpaper_marble)
    BoardWallpaper.SUMI -> Artwork("Sumi-e Sunrise", R.drawable.wallpaper_sumi_thumb, R.drawable.wallpaper_sumi)
    BoardWallpaper.BAMBOO -> Artwork("Bamboo Mist", R.drawable.wallpaper_bamboo_thumb, R.drawable.wallpaper_bamboo)
    BoardWallpaper.SAKURA -> Artwork("Sakura Gate", R.drawable.wallpaper_sakura_thumb, R.drawable.wallpaper_sakura)
    BoardWallpaper.NEBULA -> Artwork("Violet Nebula", R.drawable.wallpaper_nebula_thumb, R.drawable.wallpaper_nebula)
    BoardWallpaper.CHRISTMAS -> Artwork("Christmas Glow", R.drawable.wallpaper_christmas_thumb, R.drawable.wallpaper_christmas)
}

@Composable
internal fun GameplayBackground() {
    val wallpaper = LocalBoardWallpaper.current
    val paper = LocalBoardPalette.current?.originalPaper ?: LocalSudokuColors.current
    val art = wallpaper.artwork(paper.isDark)
    val resource = art.full
    if (resource == null) {
        // The theme's matte background is already behind the NavHost.
        Box(Modifier.fillMaxSize().paperTexture(paper))
        return
    }
    val resources = LocalContext.current.resources
    // Only the selected image is decoded at full size. Show its thumbnail
    // immediately while the worker decodes it, even during rapid switches.
    key(resource) {
        val bitmap by produceState<ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) {
                BitmapFactory.decodeResource(resources, resource)?.asImageBitmap()
            }
        }
        val image = bitmap
        if (image == null) {
            Image(painterResource(art.thumbnail), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

/** Back only the exposed label, without introducing layout padding or a row tint. */
@Composable
internal fun Modifier.wallpaperContrast(): Modifier {
    if (LocalBoardWallpaper.current == BoardWallpaper.ORIGINAL) return this
    val surface = LocalSudokuColors.current.paper
    return drawBehind {
        val edge = 4.dp.toPx()
        drawRoundRect(surface, Offset(-edge, 0f), Size(size.width + edge * 2, size.height),
            CornerRadius(5.dp.toPx()))
    }
}

@Composable
internal fun WallpaperGrid(prefs: BoardStudioPreferences, wide: Boolean, select: (BoardWallpaper) -> Unit) {
    val theme = LocalSudokuColors.current
    LazyVerticalGrid(
        columns = if (wide) GridCells.Adaptive(116.dp) else GridCells.Fixed(2),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(BoardWallpaper.entries, key = { it.storageKey }) { wallpaper ->
            val art = wallpaper.artwork(theme.isDark)
            val active = prefs.wallpaper == wallpaper
            val locked = prefs.locked(wallpaper)
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier.paperSelection(active).clip(shape).background(theme.paperElevated)
                    .border(if (active) 2.dp else 1.dp, if (active) theme.accent else theme.border, shape)
                    .selectable(active, role = Role.RadioButton) { select(wallpaper) }
            ) {
                Box {
                    // Keep the full portrait composition visible in the gallery.
                    Image(painterResource(art.thumbnail), null, Modifier.fillMaxWidth(),
                        contentScale = ContentScale.FillWidth)
                    androidx.compose.animation.AnimatedVisibility(visible = locked, modifier = Modifier.matchParentSize(),
                        enter = fadeIn(), exit = fadeOut()) {
                        WallpaperLock(wallpaper.storageKey in prefs.verifying)
                    }
                    if (!locked) Icon(
                        if (active) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        null, Modifier.align(Alignment.TopEnd).padding(8.dp)
                            .background(theme.paper, CircleShape).padding(2.dp).size(22.dp),
                        tint = if (active) theme.accent else theme.inkSecondary
                    )
                }
                Text(art.name, Modifier.padding(10.dp), style = PaperTypography.titleSmall,
                    color = if (active) theme.accent else theme.ink)
            }
        }
    }
}

@Composable
private fun WallpaperLock(verifying: Boolean) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .40f))) {
        Icon(
            Icons.Outlined.Lock, null, tint = Color.White,
            modifier = Modifier.align(Alignment.Center)
                .background(Color.Black.copy(alpha = .32f), CircleShape)
                .border(1.dp, Color.White.copy(alpha = .7f), CircleShape)
                .padding(12.dp).size(28.dp)
        )
        Row(
            Modifier.align(Alignment.BottomCenter).padding(6.dp)
                .background(Color.Black.copy(alpha = .58f), RoundedCornerShape(12.dp))
                .padding(horizontal = 7.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!verifying) Icon(Icons.Outlined.PlayCircle, null, Modifier.size(16.dp), tint = Color.White)
            Spacer(Modifier.width(4.dp))
            Text(if (verifying) "Check verification" else "Watch Ad to Unlock", color = Color.White, style = PaperTypography.labelSmall,
                textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun WallpaperUnlockDialog(id: BoardWallpaper, cancel: () -> Unit, watch: () -> Unit) {
    val theme = LocalSudokuColors.current
    val art = id.artwork(theme.isDark)
    AlertDialog(shape = PaperDialogShape,
        onDismissRequest = cancel,
        containerColor = theme.paper,
        title = { Text("Unlock this wallpaper", style = PaperTypography.headlineLarge, color = theme.ink) },
        text = {
            Row(Modifier.verticalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(art.thumbnail), null,
                    Modifier.width(90.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Crop)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(art.name, style = PaperTypography.titleSmall, color = theme.ink)
                    Spacer(Modifier.height(6.dp))
                    Text("Watch a short ad to unlock this wallpaper and personalize your Sudoku experience.",
                        style = PaperTypography.bodyMedium, color = theme.inkSecondary)
                }
            }
        },
        confirmButton = {
            Button(shape = SmallActionShape, onClick = watch) {
                Icon(Icons.Outlined.PlayCircle, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Watch Ad & Unlock")
            }
        },
        dismissButton = { TextButton(shape = SmallActionShape, onClick = cancel) { Text("Cancel") } }
    )
}

@Composable
internal fun WallpaperSuccess(id: BoardWallpaper) {
    val theme = LocalSudokuColors.current
    val visible = remember(id) { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(visibleState = visible, enter = fadeIn() + scaleIn(initialScale = .94f)) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                .background(theme.sageAccentSoft, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .semantics { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.CheckCircle, null, Modifier.size(18.dp), tint = theme.correct)
            Spacer(Modifier.width(6.dp))
            Text("${id.artwork(theme.isDark).name} unlocked!", color = theme.ink, style = PaperTypography.bodyMedium)
        }
    }
}
