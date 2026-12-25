package com.example.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.R
import com.example.data.DeviceHdrCapabilities
import com.example.data.ExportState
import com.example.data.HdrProfile
import com.example.data.LogColorSpace
import com.example.data.VideoMetadata
import com.example.data.WaveformData
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SpectralViolet
import com.example.ui.util.formatDuration
import com.example.ui.util.formatFileSize
import kotlin.math.roundToInt

@Composable
fun StudioBrandMark(
    capabilities: DeviceHdrCapabilities,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            CinemaAmber.copy(alpha = 0.22f),
                            PrismCyan.copy(alpha = 0.16f),
                            SpectralViolet.copy(alpha = 0.20f),
                        ),
                    ),
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(listOf(CinemaAmber, PrismCyan)),
                    shape = RoundedCornerShape(10.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = "PrismHDR icon",
                tint = CinemaAmber,
                modifier = Modifier.size(18.dp),
            )
        }
        Column {
            Text(
                text = "PrismHDR",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = capabilities.summaryLabel.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = if (capabilities.supportsHevcHdr10Encoder || capabilities.supportsHevcMain10) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.primary
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun HeroSplitBanner(
    splitRatio: Float,
    onSplitChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sdrMatrix = remember {
        ColorMatrix().apply { setToSaturation(0.32f) }
    }
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_hdr_hero)
    } else {
        null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(24.dp))
            .border(
                1.dp,
                Brush.linearGradient(
                    listOf(
                        CinemaAmber.copy(alpha = 0.45f),
                        PrismCyan.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.08f),
                    ),
                ),
                RoundedCornerShape(24.dp),
            )
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSplitChange((change.position.x / size.width.toFloat()).coerceIn(0.10f, 0.90f))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSplitChange((offset.x / size.width.toFloat()).coerceIn(0.10f, 0.90f))
                }
            }
            .testTag("hero_split_comparator"),
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val dividerX = widthPx * splitRatio

        // Full vivid HDR layer (background)
        AsyncImage(
            model = R.drawable.img_hdr_hero,
            contentDescription = "HDR graded alpine mountain showcase",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )

        // Muted SDR comparison layer clipped to the left side of the divider
        AsyncImage(
            model = R.drawable.img_hdr_hero,
            contentDescription = null,
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            colorFilter = ColorFilter.colorMatrix(sdrMatrix),
            modifier = Modifier
                .fillMaxSize()
                .drawWithContent {
                    clipRect(right = dividerX) {
                        this@drawWithContent.drawContent()
                    }
                },
        )

        // Subtle dark vignette at bottom to anchor labels cleanly
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.85f)),
                    ),
                ),
        )

        // Vertical glowing split handle
        SplitDividerOverlay(dividerX = dividerX, widthPx = widthPx)

        // Labels
        MonitorCornerBadge(
            text = "SDR · BT.709",
            accent = Color.White.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp),
        )
        MonitorCornerBadge(
            text = "VISION PQ · HDR",
            accent = CinemaAmber,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(12.dp),
        )
        Text(
            text = "DRAG TO COMPARE SDR ↔ HDR",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.78f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp),
        )
    }
}

@Composable
fun FrameSplitComparator(
    originalFrame: Bitmap?,
    gradedFrame: Bitmap?,
    splitRatio: Float,
    profile: HdrProfile,
    targetNits: Int,
    aspectRatio: Float,
    onSplitChange: (Float) -> Unit,
    inputLog: LogColorSpace = LogColorSpace.REC_709,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.62f, 2.0f))
            .clip(RoundedCornerShape(22.dp))
            .background(ObsidianVoid)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSplitChange((change.position.x / size.width.toFloat()).coerceIn(0.08f, 0.92f))
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSplitChange((offset.x / size.width.toFloat()).coerceIn(0.08f, 0.92f))
                }
            }
            .testTag("video_split_comparator"),
    ) {
        val widthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val dividerX = widthPx * splitRatio

        if (gradedFrame != null && originalFrame != null) {
            val gradedImg = remember(gradedFrame) { gradedFrame.asImageBitmap() }
            val originalImg = remember(originalFrame) { originalFrame.asImageBitmap() }

            Image(
                bitmap = gradedImg,
                contentDescription = "HDR graded preview frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Image(
                bitmap = originalImg,
                contentDescription = "Original SDR preview frame",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        clipRect(right = dividerX) {
                            this@drawWithContent.drawContent()
                        }
                    },
            )
            SplitDividerOverlay(dividerX = dividerX, widthPx = widthPx)
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Decoding preview frame...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        MonitorCornerBadge(
            text = "ORIGINAL",
            accent = Color.White.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
        )
        MonitorCornerBadge(
            text = if (inputLog.isLogInput) {
                "${inputLog.badge} → ${profile.badge} · ${targetNits}n"
            } else {
                "${profile.badge} · ${targetNits}n"
            },
            accent = CinemaAmber,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(10.dp),
        )
    }
}

@Composable
private fun SplitDividerOverlay(dividerX: Float, widthPx: Float) {
    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .offset { IntOffset(dividerX.roundToInt() - 1, 0) }
                .width(2.dp)
                .fillMaxHeight()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            CinemaAmber.copy(alpha = 0.85f),
                            Color.White,
                            PrismCyan.copy(alpha = 0.85f),
                        ),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset {
                    IntOffset((dividerX - 38f).roundToInt().coerceIn(0, (widthPx - 76f).roundToInt().coerceAtLeast(0)), 0)
                }
                .size(34.dp)
                .clip(CircleShape)
                .background(ObsidianVoid.copy(alpha = 0.82f))
                .border(1.5.dp, CinemaAmber, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.CompareArrows,
                contentDescription = "Drag split comparator",
                tint = CinemaAmber,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun MonitorCornerBadge(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = ObsidianVoid.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun VideoPlaybackPreview(
    uriString: String,
    aspectRatio: Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val exoPlayer = remember(uriString) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.parse(uriString)))
            repeatMode = Player.REPEAT_MODE_ONE
            prepare()
            playWhenReady = true
        }
    }

    DisposableEffect(exoPlayer, lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> exoPlayer.pause()
                Lifecycle.Event.ON_DESTROY -> exoPlayer.release()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.62f, 2.0f))
            .clip(RoundedCornerShape(22.dp))
            .background(ObsidianVoid)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(22.dp))
            .testTag("video_playback_surface"),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                }
            },
            update = { view ->
                if (view.player != exoPlayer) view.player = exoPlayer
            },
            modifier = Modifier.fillMaxSize(),
        )
        MonitorCornerBadge(
            text = "SOURCE PLAYBACK",
            accent = PrismCyan,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(10.dp),
        )
    }
}

@Composable
fun LuminanceWaveformCard(
    waveform: WaveformData,
    targetNits: Int,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LUMINANCE WAVEFORM",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ScopeMetricChip(label = "PEAK", value = "${waveform.peakLuminanceNits} n", color = CinemaAmber)
                    ScopeMetricChip(label = "BLK", value = "${waveform.shadowBlackPct}%", color = PrismCyan)
                    ScopeMetricChip(
                        label = "CLIP",
                        value = "${waveform.highlightClipPct}%",
                        color = if (waveform.highlightClipPct > 12) AlertCoral else SignalEmerald,
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(ObsidianVoid.copy(alpha = 0.72f))
                    .testTag("luminance_waveform_canvas"),
            ) {
                val w = size.width
                val h = size.height
                // Subtle graticule lines
                for (row in 1..3) {
                    val y = h * (row / 4f)
                    drawLine(
                        color = Color.White.copy(alpha = 0.06f),
                        start = Offset(0f, y),
                        end = Offset(w, y),
                        strokeWidth = 1f,
                    )
                }

                // Original SDR distribution curve (muted slate)
                drawHistogramCurve(
                    bins = waveform.originalBins,
                    strokeColor = Color.White.copy(alpha = 0.30f),
                    fillBrush = Brush.verticalGradient(
                        listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                    ),
                )

                // Graded HDR distribution curve (amber -> cyan spectrum)
                drawHistogramCurve(
                    bins = waveform.gradedBins,
                    strokeColor = CinemaAmber,
                    fillBrush = Brush.horizontalGradient(
                        listOf(
                            PrismCyan.copy(alpha = 0.25f),
                            SpectralViolet.copy(alpha = 0.22f),
                            CinemaAmber.copy(alpha = 0.36f),
                        ),
                    ),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("0.005 n", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("MIDTONE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("${targetNits} n", style = MaterialTheme.typography.labelSmall, color = CinemaAmber)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawHistogramCurve(
    bins: FloatArray,
    strokeColor: Color,
    fillBrush: Brush,
) {
    if (bins.size < 2) return
    val stepX = size.width / (bins.size - 1).toFloat()
    val strokePath = Path()
    val fillPath = Path()
    val bottom = size.height

    strokePath.moveTo(0f, bottom - bins[0] * (bottom * 0.88f))
    fillPath.moveTo(0f, bottom)
    fillPath.lineTo(0f, bottom - bins[0] * (bottom * 0.88f))

    for (i in 1 until bins.size) {
        val prevX = (i - 1) * stepX
        val prevY = bottom - bins[i - 1] * (bottom * 0.88f)
        val currX = i * stepX
        val currY = bottom - bins[i] * (bottom * 0.88f)
        val midX = (prevX + currX) * 0.5f
        strokePath.cubicTo(midX, prevY, midX, currY, currX, currY)
        fillPath.cubicTo(midX, prevY, midX, currY, currX, currY)
    }

    fillPath.lineTo(size.width, bottom)
    fillPath.close()

    drawPath(fillPath, brush = fillBrush)
    drawPath(strokePath, color = strokeColor, style = Stroke(width = 2.2f, cap = StrokeCap.Round))
}

@Composable
private fun ScopeMetricChip(label: String, value: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
        )
    }
}

@Composable
fun SourceMetadataStrip(
    metadata: VideoMetadata,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MetadataBadge(
            text = "${metadata.resolutionBadge} · ${metadata.frameRate.roundToInt()}fps",
            accent = PrismCyan,
        )
        MetadataBadge(
            text = formatDuration(metadata.durationMs),
            accent = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        MetadataBadge(
            text = when {
                metadata.isDolbyVision -> "DOLBY VISION IN"
                metadata.isAlreadyHdr -> "HDR IN · ${metadata.colorStandardLabel}"
                else -> "SDR IN · ${metadata.colorStandardLabel}"
            },
            accent = if (metadata.isAlreadyHdr) CinemaAmber else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (metadata.sizeBytes > 0L) {
            MetadataBadge(
                text = formatFileSize(metadata.sizeBytes),
                accent = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MetadataBadge(text: String, accent: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun ExportStatusModalCard(
    exportState: ExportState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onShare: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent by animateColorAsState(
        targetValue = when (exportState) {
            is ExportState.Success -> SignalEmerald
            is ExportState.Error -> AlertCoral
            else -> CinemaAmber
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "exportAccent",
    )

        Box(
            modifier = modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.72f))
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("export_status_card"),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (exportState) {
                    ExportState.Idle -> Unit
                    ExportState.Preparing -> {
                        Text(
                            text = "Preparing Hardware Pipeline",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = CinemaAmber,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                        Text(
                            text = "Configuring OpenGL ES HDR shader and MediaCodec encoder...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("cancel_export_button"),
                        ) {
                            Text("Cancel")
                        }
                    }

                    is ExportState.Exporting -> {
                        val animatedProgress by animateFloatAsState(
                            targetValue = (exportState.progressPercent / 100f).coerceIn(0f, 1f),
                            label = "exportProgress",
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Mastering Video",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${exportState.progressPercent}%",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    color = CinemaAmber,
                                    fontWeight = FontWeight.Bold,
                                ),
                            )
                        }
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(CircleShape),
                            color = CinemaAmber,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = exportState.stageLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = formatDuration(exportState.elapsedMs),
                                style = MaterialTheme.typography.labelMedium,
                                color = PrismCyan,
                            )
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("cancel_export_button"),
                        ) {
                            Text("Cancel Export")
                        }
                    }

                    is ExportState.Success -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Export succeeded",
                                    tint = SignalEmerald,
                                    modifier = Modifier.size(28.dp),
                                )
                                Text(
                                    text = "HDR Master Ready",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("dismiss_export_success_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close",
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = ObsidianVoid.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = exportState.fileName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "Saved to Movies/PrismHDR · ${formatFileSize(exportState.outputSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SignalEmerald,
                                )
                                Text(
                                    text = exportState.encoderNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onOpenLibrary,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("open_library_after_export_button"),
                            ) {
                                Text("Library")
                            }
                            Button(
                                onClick = { onShare(exportState.outputUriString) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("share_exported_video_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Share,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Share")
                            }
                        }
                    }

                    is ExportState.Error -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = "Export error",
                                tint = AlertCoral,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "Export Failed",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = exportState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        exportState.technicalDetail?.let { detail ->
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.labelSmall,
                                color = AlertCoral,
                            )
                        }
                        Button(
                            onClick = onDismiss,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dismiss_export_error_button"),
                        ) {
                            Text("Back to Studio")
                        }
                    }
                }
            }
        }
    }
}
