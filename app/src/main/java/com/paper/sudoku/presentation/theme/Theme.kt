package com.paper.sudoku.presentation.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.paper.sudoku.domain.model.ThemeMode
import com.paper.sudoku.domain.model.AppFont

@Composable
fun PaperSudokuTheme(
    themeMode: ThemeMode,
    fontStyle: AppFont = AppFont.PATRICK_HAND,
    content: @Composable () -> Unit
) {
    val colors = LightPaperColors
    val family = fontStyle.fontFamily()
    val opticalScale = remember(fontStyle) { OpticalScale.forFont(fontStyle) }
    val typography = remember(fontStyle) { paperTypography(fontStyle) }
    val scheme = lightColorScheme(
        primary = colors.accent,
        onPrimary = colors.paperElevated,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.ink,
        secondary = colors.hint,
        onSecondary = colors.paperElevated,
        background = colors.paper,
        onBackground = colors.ink,
        surface = colors.paperElevated,
        onSurface = colors.ink,
        surfaceVariant = colors.paperSecondary,
        onSurfaceVariant = colors.inkSecondary,
        outline = colors.border,
        outlineVariant = colors.lineThin,
        error = colors.error,
        onError = colors.paperElevated
    )

    val view = LocalView.current
    val activity = view.context.findActivity()
    SideEffect {
        if (activity != null && !view.isInEditMode) {
            val window = activity.window
            window.statusBarColor = colors.paper.toArgb()
            window.navigationBarColor = colors.paper.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = true
                isAppearanceLightNavigationBars = true
            }
        }
    }

    CompositionLocalProvider(
        LocalSudokuColors provides colors,
        LocalDifficultyColors provides LightDifficultyColors,
        LocalStatsPalette provides LightStatsPalette,
        LocalAppFontFamily provides family,
        LocalOpticalScale provides opticalScale
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
