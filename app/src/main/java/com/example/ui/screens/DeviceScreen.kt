package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AppearanceSettings
import com.example.data.DeviceHdrCapabilities
import com.example.ui.components.ThemeAndBackgroundControls
import com.example.ui.theme.AppBackgroundStyle
import com.example.ui.theme.AppThemeMode
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpectralViolet
import kotlin.math.roundToInt

@Composable
fun DeviceScreen(
    capabilities: DeviceHdrCapabilities,
    visionPqBypassEnabled: Boolean,
    appearance: AppearanceSettings,
    onToggleVisionPqBypass: (Boolean) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectBackgroundStyle: (AppBackgroundStyle) -> Unit,
    onPickBackgroundPhoto: () -> Unit,
    onClearBackgroundPhoto: () -> Unit,
    onBackgroundOpacityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bypassActive = visionPqBypassEnabled && (capabilities.canAttemptTrueHdrExport || capabilities.supportsHevcEncoder)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Column {
            Text(
                text = stringResource(R.string.device_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.device_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Summary Banner
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(
                1.dp,
                if (capabilities.canAttemptTrueHdrExport) SignalEmerald.copy(alpha = 0.4f) else CinemaAmber.copy(alpha = 0.4f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "PIPELINE STATUS",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (capabilities.canAttemptTrueHdrExport) SignalEmerald else CinemaAmber,
                )
                Text(
                    text = capabilities.summaryLabel,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Android API ${capabilities.apiLevel} · Encoder: ${capabilities.hevcEncoderName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Vision PQ Bypass Card (Honest, functional HDR10+ routing)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(
                1.dp,
                if (bypassActive) SignalEmerald.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant,
            ),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (bypassActive) SignalEmerald else CinemaAmber,
                            modifier = Modifier.size(20.dp),
                        )
                        Column {
                            Text(
                                text = "Vision PQ Bypass",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (bypassActive) {
                                    "ACTIVE · Using 10-bit HDR10+ hardware"
                                } else {
                                    "OFF · Standard pipeline"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (bypassActive) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Switch(
                        checked = visionPqBypassEnabled,
                        onCheckedChange = onToggleVisionPqBypass,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = SignalEmerald,
                        ),
                        modifier = Modifier.testTag("device_vision_bypass_switch"),
                    )
                }
                Text(
                    text = "Routes Dolby-style Vision PQ grades directly through your device's real ${capabilities.hevcEncoderName} hardware encoder. Native Dolby Vision hardware rows below remain accurately reported from Android.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // Theme & Background Customization Card
        DiagnosticSectionCard(
            icon = Icons.Rounded.Palette,
            title = "Theme & Background",
            accent = MaterialTheme.colorScheme.primary,
        ) {
            ThemeAndBackgroundControls(
                appearance = appearance,
                onSelectThemeMode = onSelectThemeMode,
                onSelectBackgroundStyle = onSelectBackgroundStyle,
                onPickBackgroundPhoto = onPickBackgroundPhoto,
                onClearBackgroundPhoto = onClearBackgroundPhoto,
                onOpacityChange = onBackgroundOpacityChange,
            )
        }

        // Display HDR Panel Capabilities
        DiagnosticSectionCard(
            icon = Icons.Rounded.Monitor,
            title = "Display HDR Support",
            accent = PrismCyan,
        ) {
            CapabilityRow("HDR10 (ST 2084 PQ)", capabilities.displaySupportsHdr10)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HDR10+ Dynamic", capabilities.displaySupportsHdr10Plus)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HLG (Hybrid Log-Gamma)", capabilities.displaySupportsHlg)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("Dolby Vision Panel", capabilities.displaySupportsDolbyVision)
            if (capabilities.displayMaxLuminanceNits > 0f) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Panel Peak Luminance", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "${capabilities.displayMaxLuminanceNits.roundToInt()} nits",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // Hardware Codec Matrix
        DiagnosticSectionCard(
            icon = Icons.Rounded.Memory,
            title = "MediaCodec Hardware",
            accent = MaterialTheme.colorScheme.primary,
        ) {
            CapabilityRow("HEVC (H.265) Encoder", capabilities.supportsHevcEncoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HEVC Main10 (10-bit)", capabilities.supportsHevcMain10)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HEVC HDR10 Encoder", capabilities.supportsHevcHdr10Encoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HEVC HDR10+ Encoder", capabilities.supportsHevcHdr10PlusEncoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("Dolby Vision Decoder (HW)", capabilities.supportsDolbyVisionDecoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("Dolby Vision Encoder (HW)", capabilities.supportsDolbyVisionEncoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("Vision PQ Bypass Mode", bypassActive)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HEVC 4K30 (MediaCodec)", capabilities.supportsHevc4k30Encoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("HEVC 4K60 (MediaCodec)", capabilities.supportsHevc4k60Encoder)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            CapabilityRow("4K60 Pipeline Unlock", capabilities.canUnlock4k60Hevc)
            if (capabilities.maxHevcFrameRateAt4k > 0.0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Max 4K Rate", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "${capabilities.maxHevcFrameRateAt4k.roundToInt()} fps",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = SignalEmerald,
                    )
                }
            }
            if (capabilities.maxHevcWidth > 0 && capabilities.maxHevcHeight > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Max HEVC Resolution", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "${capabilities.maxHevcWidth}×${capabilities.maxHevcHeight}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        // Transparent Technical Disclosure
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, SpectralViolet.copy(alpha = 0.35f)),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = SpectralViolet,
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.dolby_disclosure_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.dolby_disclosure_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun DiagnosticSectionCard(
    icon: ImageVector,
    title: String,
    accent: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun CapabilityRow(label: String, supported: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = if (supported) Icons.Rounded.CheckCircle else Icons.Rounded.RemoveCircleOutline,
                contentDescription = if (supported) "Supported" else "Not supported",
                tint = if (supported) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (supported) "YES" else "NO",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (supported) SignalEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
