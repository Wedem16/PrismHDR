package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val PrismDarkColorScheme = darkColorScheme(
    primary = CinemaAmber,
    onPrimary = OnCinemaAmber,
    primaryContainer = CinemaAmberContainer,
    onPrimaryContainer = CinemaAmberSoft,
    secondary = PrismCyan,
    onSecondary = OnPrismCyan,
    secondaryContainer = PrismCyanContainer,
    onSecondaryContainer = PrismCyan,
    tertiary = SpectralViolet,
    onTertiary = ObsidianVoid,
    tertiaryContainer = SpectralVioletContainer,
    onTertiaryContainer = SpectralViolet,
    background = ObsidianVoid,
    onBackground = InkPrimary,
    surface = StudioSurface,
    onSurface = InkPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = ObsidianVoid,
    surfaceContainerLow = StudioSurface,
    surfaceContainer = StudioSurfaceElevated,
    surfaceContainerHigh = StudioSurfaceHigh,
    surfaceContainerHighest = StudioSurfaceHighest,
    outline = StudioOutline,
    outlineVariant = StudioOutlineSubtle,
    error = AlertCoral,
    onError = ObsidianVoid,
    errorContainer = AlertCoralContainer,
    onErrorContainer = AlertCoral,
)

private val PrismShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun PrismHdrTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = PrismDarkColorScheme,
        typography = PrismTypography,
        shapes = PrismShapes,
        content = content,
    )
}
