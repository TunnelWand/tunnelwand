package com.tunnelwand.core.designsystem.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColorScheme = lightColorScheme(
    primary = TwBrandColors.Primary,
    onPrimary = TwBrandColors.OnPrimary,
    primaryContainer = TwBrandColors.PrimaryContainer,
    onPrimaryContainer = TwBrandColors.OnPrimaryContainer,
    secondary = TwBrandColors.Secondary,
    onSecondary = TwBrandColors.OnSecondary,
    secondaryContainer = TwBrandColors.SecondaryContainer,
    onSecondaryContainer = TwBrandColors.OnSecondaryContainer,
    tertiary = TwBrandColors.Tertiary,
    onTertiary = TwBrandColors.OnTertiary,
    tertiaryContainer = TwBrandColors.TertiaryContainer,
    onTertiaryContainer = TwBrandColors.OnTertiaryContainer,
    background = TwColors.Background,
    onBackground = TwColors.TextPrimary,
    surface = TwColors.Surface,
    onSurface = TwColors.TextPrimary,
    surfaceVariant = TwColors.SurfaceVariant,
    onSurfaceVariant = TwColors.TextMedium,
    outline = TwColors.Outline,
    outlineVariant = TwColors.OutlineVariant,
    error = TwColors.Error,
    onError = TwBrandColors.OnPrimary,
    errorContainer = TwColors.ErrorContainer,
    onErrorContainer = TwColors.OnErrorContainer,
    surfaceTint = TwBrandColors.Primary,
    inversePrimary = TwColors.InversePrimary,
    inverseSurface = TwColors.InverseSurface,
    inverseOnSurface = TwColors.InverseOnSurface,
    surfaceDim = TwColors.SurfaceDim,
    surfaceBright = TwColors.SurfaceBright,
    surfaceContainerLowest = TwColors.SurfaceContainerLowest,
    surfaceContainerLow = TwColors.SurfaceContainerLow,
    surfaceContainer = TwColors.SurfaceContainerDefault,
    surfaceContainerHigh = TwColors.SurfaceContainerHigh,
    surfaceContainerHighest = TwColors.SurfaceContainerHighest,
    scrim = TwColors.Scrim,
)

/**
 * TunnelWand is a dark-themed app. The system bar *colors* are handled by
 * edge-to-edge (the activity calls `enableEdgeToEdge()`); here we only ensure
 * the status/navigation bar icons render light against the dark surfaces.
 */
@Composable
fun TunnelWandTheme(
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = true
            WindowCompat.getInsetsController(window, view).isAppearanceLightNavigationBars = true
        }
    }

    CompositionLocalProvider(LocalTwColors provides LightExtendedColors) {
        MaterialTheme(
            colorScheme = LightColorScheme,
            typography = TwTypography,
            shapes = TwShapes,
            content = content,
        )
    }
}

/** Convenience accessor for extended colors within a @Composable scope. */
object TunnelWandTheme {
    val extendedColors: TwExtendedColors
        @Composable get() = LocalTwColors.current
}
