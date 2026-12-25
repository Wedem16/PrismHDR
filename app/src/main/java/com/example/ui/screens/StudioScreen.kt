package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Hd
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ColorGradeSettings
import com.example.data.HdrProfile
import com.example.data.LogColorSpace
import com.example.data.PreviewMode
import com.example.ui.components.FrameSplitComparator
import com.example.ui.components.GradingSlidersPanel
import com.example.ui.components.HeroSplitBanner
import com.example.ui.components.LogProfileCarousel
import com.example.ui.components.LuminanceWaveformCard
import com.example.ui.components.ProfileSelectorCarousel
import com.example.ui.components.SourceMetadataStrip
import com.example.ui.components.StudioBrandMark
import com.example.ui.components.VideoPlaybackPreview
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.SpectralViolet
import com.example.ui.util.formatDuration
import com.example.ui.util.formatTimecode
import com.example.viewmodel.StudioUiState

@Composable
fun StudioScreen(
    uiState: StudioUiState,
    onPickVideo: () -> Unit,
    onSelectProfile: (HdrProfile) -> Unit,
    onSelectLogSpace: (LogColorSpace) -> Unit,
    onResetGrade: () -> Unit,
    onUpdateSettings: ((ColorGradeSettings) -> ColorGradeSettings) -> Unit,
    onSplitChange: (Float) -> Unit,
    onPreviewModeChange: (PreviewMode) -> Unit,
    onScrubTime: (Long) -> Unit,
    onOpenOutputSettings: () -> Unit,
    onOpenAppearance: () -> Unit,
    onExportClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent),
    ) {
        if (uiState.isLoadingVideo) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(color = CinemaAmber)
                Text(
                    text = "Analyzing color pipeline...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Box
        }

        val selectedVideo = uiState.selectedVideo
        if (selectedVideo == null) {
            EmptyHeroStudio(
                uiState = uiState,
                onSplitChange = onSplitChange,
                onPickVideo = onPickVideo,
                onOpenAppearance = onOpenAppearance,
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp)
                        .widthIn(max = 720.dp)
                        .align(Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(modifier = Modifier.height(6.dp))

                    // Top bar with clip title + change button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = "ACTIVE MASTER",
                                style = MaterialTheme.typography.labelSmall,
                                color = CinemaAmber,
                            )
                            Text(
                                text = selectedVideo.displayName,
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = onOpenAppearance,
                                modifier = Modifier.testTag("studio_appearance_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = "Theme and background",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            OutlinedButton(
                                onClick = onPickVideo,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("change_video_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.btn_change_video))
                            }
                        }
                    }

                    // Preview mode toggle (Compare vs Playback)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = uiState.previewMode == PreviewMode.COMPARE,
                            onClick = { onPreviewModeChange(PreviewMode.COMPARE) },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = CinemaAmber.copy(alpha = 0.2f),
                                activeContentColor = CinemaAmber,
                            ),
                            modifier = Modifier.testTag("mode_compare_button"),
                        ) {
                            Text(stringResource(R.string.label_mode_split))
                        }
                        SegmentedButton(
                            selected = uiState.previewMode == PreviewMode.PLAYBACK,
                            onClick = { onPreviewModeChange(PreviewMode.PLAYBACK) },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                            colors = SegmentedButtonDefaults.colors(
                                activeContainerColor = PrismCyan.copy(alpha = 0.2f),
                                activeContentColor = PrismCyan,
                            ),
                            modifier = Modifier.testTag("mode_playback_button"),
                        ) {
                            Text(stringResource(R.string.label_mode_video))
                        }
                    }

                    // Main Monitor Viewport
                    AnimatedContent(
                        targetState = uiState.previewMode,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "previewModeSwitch",
                    ) { mode ->
                        when (mode) {
                            PreviewMode.COMPARE -> {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FrameSplitComparator(
                                        originalFrame = uiState.originalFrame,
                                        gradedFrame = uiState.gradedFrame,
                                        splitRatio = uiState.splitRatio,
                                        profile = uiState.selectedProfile,
                                        targetNits = uiState.settings.targetNits,
                                        aspectRatio = selectedVideo.aspectRatio,
                                        onSplitChange = onSplitChange,
                                        inputLog = uiState.settings.inputLog,
                                    )
                                    if (selectedVideo.durationMs > 500L) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = formatTimecode(uiState.previewTimeMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = PrismCyan,
                                            )
                                            Slider(
                                                value = uiState.previewTimeMs.toFloat(),
                                                onValueChange = { onScrubTime(it.toLong()) },
                                                valueRange = 0f..selectedVideo.durationMs.toFloat().coerceAtLeast(1f),
                                                colors = SliderDefaults.colors(
                                                    thumbColor = PrismCyan,
                                                    activeTrackColor = PrismCyan,
                                                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .testTag("frame_scrubber_slider"),
                                            )
                                            Text(
                                                text = formatDuration(selectedVideo.durationMs),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                            PreviewMode.PLAYBACK -> {
                                VideoPlaybackPreview(
                                    uriString = selectedVideo.uriString,
                                    aspectRatio = selectedVideo.aspectRatio,
                                )
                            }
                        }
                    }

                    // Metadata badges
                    SourceMetadataStrip(metadata = selectedVideo)

                    // Real-time Luminance Waveform
                    LuminanceWaveformCard(
                        waveform = uiState.waveform,
                        targetNits = uiState.settings.targetNits,
                    )

                    // Cinema Log Input Transform (Apple Log, Samsung Log, S-Log3, C-Log2, V-Log, D-Log M, LogC3)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "INPUT LOG TRANSFORM",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        LogProfileCarousel(
                            selectedLog = uiState.settings.inputLog,
                            onSelectLog = onSelectLogSpace,
                        )
                        Text(
                            text = uiState.settings.inputLog.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Profile Selector
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.label_profiles),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        ProfileSelectorCarousel(
                            selectedProfile = uiState.selectedProfile,
                            onSelectProfile = onSelectProfile,
                        )
                        Text(
                            text = uiState.selectedProfile.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Fine-Tuning Sliders
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.label_tuning),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            TextButton(
                                onClick = onResetGrade,
                                modifier = Modifier.testTag("reset_grade_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.btn_reset_grade))
                            }
                        }
                        GradingSlidersPanel(
                            settings = uiState.settings,
                            onSettingsChange = onUpdateSettings,
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }

                // Docked Mastering Export Bar
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = onOpenOutputSettings,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(50.dp)
                                .testTag("output_settings_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = "Output settings",
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${uiState.settings.codec.shortLabel} · ${uiState.settings.resolution.shortLabel}${if (uiState.settings.outputFps.fpsValue != null) " · ${uiState.settings.outputFps.fpsValue}f" else ""}",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                        Button(
                            onClick = onExportClick,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp)
                                .testTag("export_hdr_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.btn_master_export),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyHeroStudio(
    uiState: StudioUiState,
    onSplitChange: (Float) -> Unit,
    onPickVideo: () -> Unit,
    onOpenAppearance: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .widthIn(max = 680.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            StudioBrandMark(capabilities = uiState.capabilities)
            IconButton(
                onClick = onOpenAppearance,
                modifier = Modifier.testTag("hero_appearance_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Palette,
                    contentDescription = "Theme and background",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        HeroSplitBanner(
            splitRatio = uiState.splitRatio,
            onSplitChange = onSplitChange,
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(R.string.studio_tagline),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.studio_hero_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.studio_hero_subtitle),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Primary Pick Video CTA
        Button(
            onClick = onPickVideo,
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .testTag("select_video_button"),
        ) {
            Icon(
                imageVector = Icons.Rounded.VideoLibrary,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.btn_select_video),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
        }

        // Three crisp capability highlights
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FeatureHighlightTile(
                icon = Icons.Rounded.AutoAwesome,
                title = "Cinema Log",
                subtitle = "Apple · Samsung",
                accent = CinemaAmber,
                modifier = Modifier.weight(1f),
            )
            FeatureHighlightTile(
                icon = Icons.Rounded.Tune,
                title = "GPU Denoise",
                subtitle = "Luma · Chroma",
                accent = PrismCyan,
                modifier = Modifier.weight(1f),
            )
            FeatureHighlightTile(
                icon = Icons.Rounded.MovieCreation,
                title = "HEVC 10-bit",
                subtitle = "4K60 HDR",
                accent = SpectralViolet,
                modifier = Modifier.weight(1f),
            )
        }

        // Subtle note about Dolby Vision transparency
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Text(
                text = "Zero-permission Photo Picker · Exports directly to Movies/PrismHDR on your device. Dolby Vision cinema-inspired curves rendered via real OpenGL ES shaders and hardware HEVC encoding.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(14.dp),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))
    }
}

@Composable
private fun FeatureHighlightTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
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
                maxLines = 1,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}
