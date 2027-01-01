package com.tunnelwand.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// ── Light palette (light grey, near-black ink, copper) ──────────────────────
object TwColors {
    // Backgrounds
    val BackgroundOnboarding = Color(0xFFE9E9E7)
    val Background = Color(0xFFE9E9E7)

    // Surfaces
    val Surface = Color(0xFFF5F5F4)
    val SurfaceVariant = Color(0xFFDEDEDC)
    val SurfaceContainer = Color(0x80DEDEDC)

    // Primary accent
    val PrimaryAccent = Color(0xFFF3DCC8)

    // Text
    val TextPrimary = Color(0xFF171716)
    val TextHigh = Color(0xFF171716)
    val TextMedium = Color(0xFF5E5E5B)
    val TextDisabled = Color(0x61171716)

    // Player overlays
    val PlayerOverlayDark = Color(0xB3000000) // rgba(0,0,0,0.7)
    val PlayerOverlayMedium = Color(0x99000000) // rgba(0,0,0,0.6)
    val PlayerOverlayLight = Color(0x80000000) // rgba(0,0,0,0.5)

    // Semantic
    val Success = Color(0xFF3F6F33)
    val Error = Color(0xFFB3261E)
    val Warning = Color(0xFF8A5A00)
    val Info = Color(0xFF2F6578)

    // Borders / outlines
    val Outline = Color(0xFF8A8A86)
    val OutlineVariant = Color(0xFFD4D4D1)

    // Material 3 surface tones, darkest to lightest
    val SurfaceContainerLowest = Color(0xFFFFFFFF)
    val SurfaceContainerLow = Color(0xFFF6F6F5)
    val SurfaceContainerDefault = Color(0xFFF3F3F2)
    val SurfaceContainerHigh = Color(0xFFEDEDEB)
    val SurfaceContainerHighest = Color(0xFFE4E4E2)
    val SurfaceDim = Color(0xFFDDDDDB)
    val SurfaceBright = Color(0xFFFFFFFF)

    // Inverse (light surface, e.g. snackbars)
    val InverseSurface = Color(0xFF2A2A28)
    val InverseOnSurface = Color(0xFFF3F3F2)
    val InversePrimary = Color(0xFFE8A06F)

    val ErrorContainer = Color(0xFFF9DEDC)
    val OnErrorContainer = Color(0xFF410E0B)
    val Scrim = Color(0xFF000000)
}

// ── Shared brand colors ─────────────────────────────────────────────────────
object TwBrandColors {
    /** Progress bars and status dots. Too light to use for small text. */
    val Copper = Color(0xFFC67F50)
    val Primary = Color(0xFF9C5A30)
    val OnPrimary = Color(0xFFFFFFFF)
    val PrimaryContainer = Color(0xFFF3DCC8)
    val OnPrimaryContainer = Color(0xFF4F2C1B)
    val Secondary = Color(0xFF7B4327)
    val OnSecondary = Color(0xFFFFFFFF)
    val SecondaryContainer = Color(0xFFE8E1DB)
    val OnSecondaryContainer = Color(0xFF2A2019)
    val Tertiary = Color(0xFF7B4327)
    val OnTertiary = Color(0xFFFFFFFF)
    val TertiaryContainer = Color(0xFFF3DCB9)
    val OnTertiaryContainer = Color(0xFF4F2C1B)
    val Destructive = Color(0xFFB3261E)
    val OnDestructive = Color(0xFFFFFFFF)
}

/**
 * Extended color tokens that go beyond MaterialTheme.colorScheme.
 * Provided via [LocalTwColors].
 */
@Immutable
data class TwExtendedColors(
    val backgroundOnboarding: Color,
    val surfaceContainer: Color,
    val primaryAccent: Color,
    val textHigh: Color,
    val textMedium: Color,
    val textDisabled: Color,
    val playerOverlayDark: Color,
    val playerOverlayMedium: Color,
    val playerOverlayLight: Color,
    val success: Color,
    val warning: Color,
    val info: Color,
    val destructive: Color,
    val onDestructive: Color,
)

val LightExtendedColors = TwExtendedColors(
    backgroundOnboarding = TwColors.BackgroundOnboarding,
    surfaceContainer = TwColors.SurfaceContainer,
    primaryAccent = TwColors.PrimaryAccent,
    textHigh = TwColors.TextHigh,
    textMedium = TwColors.TextMedium,
    textDisabled = TwColors.TextDisabled,
    playerOverlayDark = TwColors.PlayerOverlayDark,
    playerOverlayMedium = TwColors.PlayerOverlayMedium,
    playerOverlayLight = TwColors.PlayerOverlayLight,
    success = TwColors.Success,
    warning = TwColors.Warning,
    info = TwColors.Info,
    destructive = TwBrandColors.Destructive,
    onDestructive = TwBrandColors.OnDestructive,
)

val LocalTwColors = staticCompositionLocalOf { LightExtendedColors }
