package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val id: String, val label: String) {
    DARK("dark", "Dark"),
    LIGHT("light", "Light"),
    SYSTEM("system", "Auto");

    companion object {
        fun fromId(id: String?): AppThemeMode =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class AppBackgroundStyle(val id: String, val label: String) {
    STUDIO_GLOW("studio_glow", "Prism"),
    MIDNIGHT_BLUE("midnight_blue", "Ocean"),
    AMBER_LOUNGE("amber_lounge", "Amber"),
    PURE_FLAT("pure_flat", "Clean"),
    CUSTOM_IMAGE("custom_image", "Photo");

    companion object {
        fun fromId(id: String?): AppBackgroundStyle =
            entries.firstOrNull { it.id == id } ?: STUDIO_GLOW
    }
}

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

private val PrismLightColorScheme = lightColorScheme(
    primary = CinemaAmberLight,
    onPrimary = OnCinemaAmberLight,
    primaryContainer = CinemaAmberLightContainer,
    onPrimaryContainer = Color(0xFF472B00),
    secondary = PrismCyanLight,
    onSecondary = Color.White,
    secondaryContainer = PrismCyanLightContainer,
    onSecondaryContainer = Color(0xFF003554),
    tertiary = SpectralVioletLight,
    onTertiary = Color.White,
    tertiaryContainer = SpectralVioletLightContainer,
    onTertiaryContainer = Color(0xFF2D0A6E),
    background = DaylightCanvas,
    onBackground = InkLightPrimary,
    surface = DaylightSurface,
    onSurface = InkLightPrimary,
    surfaceVariant = DaylightSurfaceElevated,
    onSurfaceVariant = InkLightSecondary,
    surfaceContainerLowest = DaylightSurface,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightSurfaceElevated,
    surfaceContainerHigh = DaylightSurfaceHigh,
    surfaceContainerHighest = DaylightSurfaceHighest,
    outline = DaylightOutline,
    outlineVariant = DaylightOutlineSubtle,
    error = AlertCoralLight,
    onError = Color.White,
    errorContainer = AlertCoralLightContainer,
    onErrorContainer = Color(0xFF7F1D1D),
)

private val PrismShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalIsDarkTheme = staticCompositionLocalOf { true }

@Composable
fun PrismHdrTheme(
    themeMode: AppThemeMode = AppThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (isDark) PrismDarkColorScheme else PrismLightColorScheme

    CompositionLocalProvider(LocalIsDarkTheme provides isDark) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PrismTypography,
            shapes = PrismShapes,
            content = content,
        )
    }
}
