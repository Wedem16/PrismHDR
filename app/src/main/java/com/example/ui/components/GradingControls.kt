package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.ColorGradeSettings
import com.example.data.DeviceHdrCapabilities
import com.example.data.HdrProfile
import com.example.data.LogColorSpace
import com.example.data.OutputCodec
import com.example.data.OutputFps
import com.example.data.OutputResolution
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpectralViolet
import com.example.ui.util.formatSignedEv
import com.example.ui.util.formatSignedPct

@Composable
fun ProfileSelectorCarousel(
    selectedProfile: HdrProfile,
    onSelectProfile: (HdrProfile) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(HdrProfile.entries, key = { it.id }) { profile ->
            val isSelected = profile == selectedProfile
            val accent = when (profile) {
                HdrProfile.VISION_PQ -> CinemaAmber
                HdrProfile.HDR10_MASTER -> PrismCyan
                HdrProfile.HLG_BROADCAST -> SpectralViolet
                HdrProfile.VIVID_CINEMA -> MaterialTheme.colorScheme.primary
            }
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant,
                label = "profileBorder",
            )
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    accent.copy(alpha = 0.14f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                label = "profileContainer",
            )

            Surface(
                modifier = Modifier
                    .width(156.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectProfile(profile) }
                    .testTag("profile_card_${profile.id}"),
                shape = RoundedCornerShape(18.dp),
                color = containerColor,
                border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) accent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = profile.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) ObsidianVoid else accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = profile.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = "${profile.colorSpaceLabel} · ${profile.transferLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
fun LogProfileCarousel(
    selectedLog: LogColorSpace,
    onSelectLog: (LogColorSpace) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(LogColorSpace.entries, key = { it.id }) { logSpace ->
            val isSelected = logSpace == selectedLog
            val accent = when (logSpace) {
                LogColorSpace.REC_709 -> MaterialTheme.colorScheme.onSurfaceVariant
                LogColorSpace.APPLE_LOG -> SignalEmerald
                LogColorSpace.SAMSUNG_LOG -> PrismCyan
                LogColorSpace.SONY_SLOG3 -> CinemaAmber
                LogColorSpace.CANON_CLOG2 -> SpectralViolet
                LogColorSpace.PANASONIC_VLOG -> SignalEmerald
                LogColorSpace.DJI_DLOG_M -> PrismCyan
                LogColorSpace.ARRI_LOGC3 -> CinemaAmber
            }
            val borderColor by animateColorAsState(
                targetValue = if (isSelected) accent else MaterialTheme.colorScheme.outlineVariant,
                label = "logBorder",
            )
            val containerColor by animateColorAsState(
                targetValue = if (isSelected) {
                    accent.copy(alpha = 0.16f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainer
                },
                label = "logContainer",
            )

            Surface(
                modifier = Modifier
                    .width(126.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectLog(logSpace) }
                    .testTag("log_card_${logSpace.id}"),
                shape = RoundedCornerShape(16.dp),
                color = containerColor,
                border = BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderColor),
            ) {
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (isSelected) accent else MaterialTheme.colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = logSpace.badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) ObsidianVoid else accent,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = logSpace.shortLabel,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                    Text(
                        text = logSpace.brandLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private enum class GradingControlGroup(val label: String) {
    COLOR("Color"),
    DENOISE("Denoise"),
    FINISH("Finish"),
}

@Composable
fun GradingSlidersPanel(
    settings: ColorGradeSettings,
    onSettingsChange: ((ColorGradeSettings) -> ColorGradeSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    var activeGroup by remember { mutableStateOf(GradingControlGroup.COLOR) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            GradingControlGroup.entries.forEachIndexed { index, group ->
                val active = activeGroup == group
                val accent = when (group) {
                    GradingControlGroup.COLOR -> CinemaAmber
                    GradingControlGroup.DENOISE -> SignalEmerald
                    GradingControlGroup.FINISH -> SpectralViolet
                }
                SegmentedButton(
                    selected = active,
                    onClick = { activeGroup = group },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = GradingControlGroup.entries.size),
                    colors = SegmentedButtonDefaults.colors(
                        activeContainerColor = accent.copy(alpha = 0.2f),
                        activeContentColor = accent,
                    ),
                    modifier = Modifier.testTag("grading_group_${group.name.lowercase()}"),
                ) {
                    Text(group.label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when (activeGroup) {
                    GradingControlGroup.COLOR -> {
                        PrecisionSliderRow(
                            label = "Exposure Lift",
                            valueText = formatSignedEv(settings.exposureEv),
                            value = settings.exposureEv,
                            valueRange = -1.0f..1.0f,
                            accent = CinemaAmber,
                            testTag = "slider_exposure",
                            onValueChange = { v -> onSettingsChange { it.copy(exposureEv = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Specular Highlights",
                            valueText = formatSignedPct(settings.highlights),
                            value = settings.highlights,
                            valueRange = -0.5f..0.8f,
                            accent = CinemaAmber,
                            testTag = "slider_highlights",
                            onValueChange = { v -> onSettingsChange { it.copy(highlights = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Shadow Toe Depth",
                            valueText = formatSignedPct(settings.shadows),
                            value = settings.shadows,
                            valueRange = -0.6f..0.6f,
                            accent = PrismCyan,
                            testTag = "slider_shadows",
                            onValueChange = { v -> onSettingsChange { it.copy(shadows = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Dynamic Contrast",
                            valueText = formatSignedPct(settings.contrast),
                            value = settings.contrast,
                            valueRange = -0.5f..0.6f,
                            accent = SpectralViolet,
                            testTag = "slider_contrast",
                            onValueChange = { v -> onSettingsChange { it.copy(contrast = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Color Vibrance",
                            valueText = formatSignedPct(settings.saturation),
                            value = settings.saturation,
                            valueRange = -0.5f..0.8f,
                            accent = PrismCyan,
                            testTag = "slider_saturation",
                            onValueChange = { v -> onSettingsChange { it.copy(saturation = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Gamut Expansion",
                            valueText = "${(settings.gamutExpand * 100f).toInt()}%",
                            value = settings.gamutExpand,
                            valueRange = 0f..1f,
                            accent = SpectralViolet,
                            testTag = "slider_gamut",
                            onValueChange = { v -> onSettingsChange { it.copy(gamutExpand = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Temperature (Warmth)",
                            valueText = formatSignedPct(settings.warmth),
                            value = settings.warmth,
                            valueRange = -0.5f..0.5f,
                            accent = CinemaAmber,
                            testTag = "slider_warmth",
                            onValueChange = { v -> onSettingsChange { it.copy(warmth = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Tint (Green ↔ Magenta)",
                            valueText = formatSignedPct(settings.tint),
                            value = settings.tint,
                            valueRange = -0.5f..0.5f,
                            accent = SignalEmerald,
                            testTag = "slider_tint",
                            onValueChange = { v -> onSettingsChange { it.copy(tint = v) } },
                        )
                    }

                    GradingControlGroup.DENOISE -> {
                        if (settings.inputLog.isLogInput) {
                            PrecisionSliderRow(
                                label = "${settings.inputLog.shortLabel} Decode Strength",
                                valueText = "${(settings.logStrength * 100f).toInt()}%",
                                value = settings.logStrength,
                                valueRange = 0f..1f,
                                accent = CinemaAmber,
                                testTag = "slider_log_strength",
                                onValueChange = { v -> onSettingsChange { it.copy(logStrength = v) } },
                            )
                        }
                        PrecisionSliderRow(
                            label = "Luma Denoise (Edge-Safe)",
                            valueText = "${(settings.denoise * 100f).toInt()}%",
                            value = settings.denoise,
                            valueRange = 0f..1f,
                            accent = SignalEmerald,
                            testTag = "slider_denoise",
                            onValueChange = { v -> onSettingsChange { it.copy(denoise = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Chroma Noise Cleanup",
                            valueText = "${(settings.chromaDenoise * 100f).toInt()}%",
                            value = settings.chromaDenoise,
                            valueRange = 0f..1f,
                            accent = PrismCyan,
                            testTag = "slider_chroma_denoise",
                            onValueChange = { v -> onSettingsChange { it.copy(chromaDenoise = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Detail & 4K Clarity",
                            valueText = "${(settings.sharpness * 100f).toInt()}%",
                            value = settings.sharpness,
                            valueRange = 0f..1f,
                            accent = SignalEmerald,
                            testTag = "slider_sharpness",
                            onValueChange = { v -> onSettingsChange { it.copy(sharpness = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Midtone Micro-Clarity",
                            valueText = formatSignedPct(settings.clarity),
                            value = settings.clarity,
                            valueRange = -0.5f..1.0f,
                            accent = SpectralViolet,
                            testTag = "slider_clarity",
                            onValueChange = { v -> onSettingsChange { it.copy(clarity = v) } },
                        )
                    }

                    GradingControlGroup.FINISH -> {
                        PrecisionSliderRow(
                            label = "35mm Film Grain",
                            valueText = "${(settings.filmGrain * 100f).toInt()}%",
                            value = settings.filmGrain,
                            valueRange = 0f..1f,
                            accent = CinemaAmber,
                            testTag = "slider_film_grain",
                            onValueChange = { v -> onSettingsChange { it.copy(filmGrain = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Optical Vignette",
                            valueText = "${(settings.vignette * 100f).toInt()}%",
                            value = settings.vignette,
                            valueRange = 0f..1f,
                            accent = SpectralViolet,
                            testTag = "slider_vignette",
                            onValueChange = { v -> onSettingsChange { it.copy(vignette = v) } },
                        )
                        PrecisionSliderRow(
                            label = "Matte Black Fade",
                            valueText = "${(settings.matteFade * 100f).toInt()}%",
                            value = settings.matteFade,
                            valueRange = 0f..0.6f,
                            accent = PrismCyan,
                            testTag = "slider_matte_fade",
                            onValueChange = { v -> onSettingsChange { it.copy(matteFade = v) } },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PrecisionSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    accent: androidx.compose.ui.graphics.Color,
    testTag: String,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = accent,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutputSettingsSheet(
    settings: ColorGradeSettings,
    capabilities: DeviceHdrCapabilities,
    onSelectCodec: (OutputCodec) -> Unit,
    onSelectResolution: (OutputResolution) -> Unit,
    onSelectFps: (OutputFps) -> Unit,
    onSelectNits: (Int) -> Unit,
    onToggleVisionPqBypass: (Boolean) -> Unit,
    onToggleKeepAudio: (Boolean) -> Unit,
    onTogglePrefer10Bit: (Boolean) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Mastering Output Settings",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // Peak Nits Target
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "TARGET PEAK LUMINANCE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(600, 800, 1000, 1200).forEach { nits ->
                        FilterChip(
                            selected = settings.targetNits == nits,
                            onClick = { onSelectNits(nits) },
                            label = { Text("${nits}n", style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CinemaAmber.copy(alpha = 0.2f),
                                selectedLabelColor = CinemaAmber,
                            ),
                            modifier = Modifier.testTag("nits_chip_$nits"),
                        )
                    }
                }
            }

            // Video Codec
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "VIDEO CODEC",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutputCodec.entries.forEach { codec ->
                        val enabled = codec != OutputCodec.HEVC_H265 || capabilities.supportsHevcEncoder
                        FilterChip(
                            selected = settings.codec == codec,
                            onClick = { onSelectCodec(codec) },
                            enabled = enabled,
                            label = { Text(codec.shortLabel, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = PrismCyan.copy(alpha = 0.2f),
                                selectedLabelColor = PrismCyan,
                            ),
                            modifier = Modifier.testTag("codec_chip_${codec.name.lowercase()}"),
                        )
                    }
                }
            }

            // Resolution (supports true GPU upscaling to 2K / 4K UHD)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "EXPORT RESOLUTION (SUPPORTS 4K UPSCALE)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(OutputResolution.entries) { res ->
                        FilterChip(
                            selected = settings.resolution == res,
                            onClick = { onSelectResolution(res) },
                            label = { Text(res.shortLabel, style = MaterialTheme.typography.labelMedium) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SpectralViolet.copy(alpha = 0.22f),
                                selectedLabelColor = SpectralViolet,
                            ),
                            modifier = Modifier.testTag("res_chip_${res.name.lowercase()}"),
                        )
                    }
                }
                if (settings.resolution == OutputResolution.UHD_4K || settings.resolution == OutputResolution.QHD_1440) {
                    Text(
                        text = "Real GPU upscale to ${settings.resolution.shortLabel} (${settings.resolution.maxShortSide}p) with 4-tap unsharp-mask clarity enhancement.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpectralViolet,
                    )
                }
            }

            // Target Frame Rate (FPS)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "FRAME RATE (REAL 60FPS SYNTHESIS)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutputFps.entries.forEach { fps ->
                        FilterChip(
                            selected = settings.outputFps == fps,
                            onClick = { onSelectFps(fps) },
                            label = {
                                Text(
                                    text = if (fps == OutputFps.SOURCE) "Source" else "${fps.fpsValue}",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = SignalEmerald.copy(alpha = 0.22f),
                                selectedLabelColor = SignalEmerald,
                            ),
                            modifier = Modifier.testTag("fps_chip_${fps.name.lowercase()}"),
                        )
                    }
                }
                if (settings.outputFps == OutputFps.FPS_60) {
                    Text(
                        text = "When source is 24/30 fps, PrismHDR synthesizes smooth intermediate frames on the GPU so the exported file truly outputs 60 fps.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SignalEmerald,
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            ToggleRow(
                title = "Vision PQ Bypass (HDR10+ Pipeline)",
                subtitle = if (capabilities.supportsHevcHdr10PlusEncoder || capabilities.supportsHevcHdr10Encoder) {
                    "Routes Dolby-style Vision PQ grades through your device's real ${capabilities.hevcEncoderName} 10-bit HDR10+ encoder."
                } else {
                    "Runs cinema PQ tone mapping when native Dolby Vision hardware is absent."
                },
                checked = settings.visionPqBypass,
                onCheckedChange = onToggleVisionPqBypass,
                testTag = "switch_vision_pq_bypass",
            )

            ToggleRow(
                title = "Prefer 10-bit HDR Pipeline",
                subtitle = if (capabilities.canAttemptTrueHdrExport) {
                    "Keeps HDR10/HLG BT.2020 color tags via hardware HEVC encoder."
                } else {
                    "Device lacks API 33+ HEVC 10-bit HDR encoder; outputs high-bitrate cinema grade."
                },
                checked = settings.prefer10BitHdr,
                onCheckedChange = onTogglePrefer10Bit,
                testTag = "switch_prefer_10bit",
            )

            ToggleRow(
                title = "Preserve Original Audio",
                subtitle = "Keep original soundtrack without muting.",
                checked = settings.keepAudio,
                onCheckedChange = onToggleKeepAudio,
                testTag = "switch_keep_audio",
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianVoid,
                checkedTrackColor = CinemaAmber,
            ),
            modifier = Modifier.testTag(testTag),
        )
    }
}
