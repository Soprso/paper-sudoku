package com.paper.sudoku.presentation.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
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
    fontStyle: AppFont = AppFont.MANROPE,
    content: @Composable () -> Unit
) {
    val dark = themeMode.usesDarkColors(isSystemInDarkTheme())
    val colors = if (dark) DarkPaperColors else LightPaperColors
    val family = fontStyle.fontFamily()
    val opticalScale = remember(fontStyle) { OpticalScale.forFont(fontStyle) }
    val typography = remember(fontStyle) { paperTypography(fontStyle) }
    val scheme = if (dark) darkColorScheme(
        primary = colors.accent,
        onPrimary = colors.onAccent,
        primaryContainer = colors.accentSoft,
        onPrimaryContainer = colors.ink,
        secondary = colors.hint,
        onSecondary = colors.paper,
        secondaryContainer = colors.hintWash,
        onSecondaryContainer = colors.ink,
        tertiary = colors.pinkAccent,
        onTertiary = colors.paper,
        tertiaryContainer = colors.pinkAccentSoft,
        onTertiaryContainer = colors.ink,
        background = colors.paper,
        onBackground = colors.ink,
        surface = colors.paperElevated,
        onSurface = colors.ink,
        surfaceVariant = colors.paperSecondary,
        onSurfaceVariant = colors.inkSecondary,
        surfaceDim = colors.paper,
        surfaceBright = colors.surfaceRaised,
        surfaceContainerLowest = colors.paper,
        surfaceContainerLow = colors.paperSecondary,
        surfaceContainer = colors.paperElevated,
        surfaceContainerHigh = colors.surfaceRaised,
        surfaceContainerHighest = colors.border,
        outline = colors.outerLine,
        outlineVariant = colors.border,
        error = colors.error,
        onError = colors.paper,
        errorContainer = colors.errorWash,
        onErrorContainer = colors.ink,
        surfaceTint = colors.accent
    ) else lightColorScheme(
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

    CompositionLocalProvider(
        LocalSudokuColors provides colors,
        LocalDifficultyColors provides if (dark) DarkDifficultyColors else LightDifficultyColors,
        LocalStatsPalette provides if (dark) DarkStatsPalette else LightStatsPalette,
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

/** The visible surface owns bar contrast, including during the startup handoff. */
@Composable
internal fun SystemBars(color: androidx.compose.ui.graphics.Color, dark: Boolean) {
    val view = LocalView.current
    val activity = view.context.findActivity()
    SideEffect {
        if (activity != null && !view.isInEditMode) {
            val window = activity.window
            window.statusBarColor = color.toArgb()
            window.navigationBarColor = color.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
