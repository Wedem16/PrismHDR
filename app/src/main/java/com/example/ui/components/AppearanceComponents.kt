package com.example.ui.components

import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.AppearanceSettings
import com.example.ui.theme.AppBackgroundStyle
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.SpectralViolet

@Composable
fun AppBackdrop(
    appearance: AppearanceSettings,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val baseColor = MaterialTheme.colorScheme.background

    Box(modifier = modifier.fillMaxSize().background(baseColor)) {
        when (appearance.backgroundStyle) {
            AppBackgroundStyle.STUDIO_GLOW -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = if (isDark) {
                                    listOf(
                                        CinemaAmber.copy(alpha = 0.14f),
                                        PrismCyan.copy(alpha = 0.08f),
                                        baseColor,
                                    )
                                } else {
                                    listOf(
                                        CinemaAmber.copy(alpha = 0.18f),
                                        PrismCyan.copy(alpha = 0.12f),
                                        baseColor,
                                    )
                                },
                                radius = 1400f,
                            ),
                        ),
                )
            }

            AppBackgroundStyle.MIDNIGHT_BLUE -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = if (isDark) {
                                    listOf(Color(0xFF0A1D36), Color(0xFF0C1526), baseColor)
                                } else {
                                    listOf(Color(0xFFD6E9FF), Color(0xFFEAF3FF), baseColor)
                                },
                            ),
                        ),
                )
            }

            AppBackgroundStyle.AMBER_LOUNGE -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = if (isDark) {
                                    listOf(Color(0xFF2B1C08), Color(0xFF17110A), baseColor)
                                } else {
                                    listOf(Color(0xFFFFECC9), Color(0xFFFFF6E6), baseColor)
                                },
                            ),
                        ),
                )
            }

            AppBackgroundStyle.PURE_FLAT -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(if (isDark) Color(0xFF000000) else Color(0xFFFFFFFF)),
                )
            }

            AppBackgroundStyle.CUSTOM_IMAGE -> {
                if (!appearance.customBackgroundUri.isNullOrBlank()) {
                    AsyncImage(
                        model = Uri.parse(appearance.customBackgroundUri),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = appearance.backgroundOpacity,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Soft readability veil matched to current theme
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                baseColor.copy(alpha = if (isDark) 0.45f else 0.50f),
                            ),
                    )
                }
            }
        }
    }
}

@Composable
fun ThemeAndBackgroundControls(
    appearance: AppearanceSettings,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectBackgroundStyle: (AppBackgroundStyle) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onClearBackgroundPhoto: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Dark / Light / Auto Theme Mode
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "APPEARANCE MODE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AppThemeMode.entries.forEach { mode ->
                    val selected = appearance.themeMode == mode
                    val icon = when (mode) {
                        AppThemeMode.DARK -> Icons.Rounded.DarkMode
                        AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                        AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                    }
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectThemeMode(mode) },
                        leadingIcon = {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("theme_mode_${mode.id}"),
                    )
                }
            }
        }

        // Background Style Picker
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "BACKGROUND STYLE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    AppBackgroundStyle.STUDIO_GLOW to listOf(CinemaAmber, PrismCyan),
                    AppBackgroundStyle.MIDNIGHT_BLUE to listOf(Color(0xFF0A3D7A), PrismCyan),
                    AppBackgroundStyle.AMBER_LOUNGE to listOf(Color(0xFF7A4500), CinemaAmber),
                    AppBackgroundStyle.PURE_FLAT to listOf(Color(0xFF20242E), Color(0xFF64748B)),
                ).forEach { (style, colors) ->
                    val isSelected = appearance.backgroundStyle == style
                    val borderColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        label = "bgSwatchBorder",
                    )
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectBackgroundStyle(style) }
                            .testTag("bg_style_${style.id}"),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(if (isSelected) 2.dp else 1.dp, borderColor),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(colors)),
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = style.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Custom Background Photo Picker
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = onPickBackgroundPhoto,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pick_bg_photo_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Image,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (appearance.customBackgroundUri != null) "Change Photo" else "Custom Photo",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
                if (appearance.customBackgroundUri != null) {
                    OutlinedButton(
                        onClick = onClearBackgroundPhoto,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("clear_bg_photo_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear custom background photo",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Reset")
                    }
                }
            }

            if (appearance.backgroundStyle == AppBackgroundStyle.CUSTOM_IMAGE && appearance.customBackgroundUri != null) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Background Intensity",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${(appearance.backgroundOpacity * 100f).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = appearance.backgroundOpacity,
                        onValueChange = onOpacityChange,
                        valueRange = 0.10f..0.85f,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                        ),
                        modifier = Modifier.testTag("bg_opacity_slider"),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsSheet(
    appearance: AppearanceSettings,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectBackgroundStyle: (AppBackgroundStyle) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onClearBackgroundPhoto: () -> Unit,
    onOpacityChange: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Theme & Background",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ThemeAndBackgroundControls(
                appearance = appearance,
                onSelectThemeMode = onSelectThemeMode,
                onSelectBackgroundStyle = onSelectBackgroundStyle,
                onPickBackgroundPhoto = onPickBackgroundPhoto,
                onClearBackgroundPhoto = onClearBackgroundPhoto,
                onOpacityChange = onOpacityChange,
            )
        }
    }
}
