package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = CanonCobalt,
    onPrimary = PureWhite,
    primaryContainer = CanonIceContainer,
    onPrimaryContainer = CanonDeepNavy,
    secondary = CanonRoyalBlue,
    onSecondary = PureWhite,
    secondaryContainer = CanonIceSurface,
    onSecondaryContainer = CanonCobalt,
    tertiary = CanonSkyBlue,
    onTertiary = PureWhite,
    tertiaryContainer = CanonIceSurface,
    onTertiaryContainer = CanonDeepNavy,
    background = SoftCanvasWhite,
    onBackground = SlateText,
    surface = PureWhite,
    onSurface = SlateText,
    surfaceVariant = CanonIceSurface,
    onSurfaceVariant = MutedSlateText,
    outline = SubtleBlueOutline,
    outlineVariant = CanonIceContainer,
    error = StatusCrimson,
    onError = PureWhite,
    errorContainer = StatusCrimsonContainer,
    onErrorContainer = StatusCrimson
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkSkyPrimary,
    onPrimary = CanonDeepNavy,
    primaryContainer = DarkSkyContainer,
    onPrimaryContainer = CanonIceSurface,
    secondary = CanonSkyBlue,
    onSecondary = PureWhite,
    secondaryContainer = DarkBlueSurfaceVariant,
    onSecondaryContainer = CanonIceSurface,
    tertiary = DarkSkyPrimary,
    onTertiary = CanonDeepNavy,
    background = DarkBlueBackground,
    onBackground = PureWhite,
    surface = DarkBlueSurface,
    onSurface = PureWhite,
    surfaceVariant = DarkBlueSurfaceVariant,
    onSurfaceVariant = CanonIceContainer,
    outline = CanonRoyalBlue,
    error = StatusCrimsonContainer,
    onError = StatusCrimson
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun CanonUsbPrintTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
