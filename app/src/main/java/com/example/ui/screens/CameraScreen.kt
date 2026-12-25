package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HdrOn
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.CameraCapturePath
import com.example.data.CameraRecordingConfig
import com.example.data.CameraResolution
import com.example.data.CameraTargetFps
import com.example.data.DeviceHdrCapabilities
import com.example.media.Camera2HdrController
import com.example.media.CameraRecordingResult
import com.example.ui.theme.AlertCoral
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.PrismCyan
import com.example.ui.theme.SignalEmerald
import com.example.ui.util.formatTimecode
import java.util.Locale

private val BITRATE_OPTIONS_MBPS = listOf(50, 65, 80)

@Composable
fun CameraScreen(
    capabilities: DeviceHdrCapabilities,
    config: CameraRecordingConfig,
    onUpdateConfig: ((CameraRecordingConfig) -> CameraRecordingConfig) -> Unit,
    onRecordingSaved: (CameraRecordingResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        hasCameraPermission = results[Manifest.permission.CAMERA] ?: hasCameraPermission
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO] ?: hasMicPermission
    }

    LaunchedEffect(Unit) {
        val needed = buildList {
            if (!hasCameraPermission) add(Manifest.permission.CAMERA)
            if (!hasMicPermission) add(Manifest.permission.RECORD_AUDIO)
        }
        if (needed.isNotEmpty()) {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionGate(
            onRequestPermission = {
                permissionLauncher.launch(
                    arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
                )
            },
            modifier = modifier,
        )
        return
    }

    val controller = remember { Camera2HdrController(context.applicationContext) }
    val hudState by controller.hudState.collectAsStateWithLifecycle()

    var previewSurface by remember { mutableStateOf<Surface?>(null) }
    var previewWidth by remember { mutableIntStateOf(0) }
    var previewHeight by remember { mutableIntStateOf(0) }

    // Open or reconfigure Camera2 session when surface, config, or capabilities change (while idle)
    LaunchedEffect(
        previewSurface,
        previewWidth,
        previewHeight,
        config.resolution,
        config.targetFps,
        config.useFrontCamera,
        config.visionPqHdr,
        config.bitrateMbps,
        capabilities.hevcEncoderName,
    ) {
        val surface = previewSurface
        if (surface != null && surface.isValid && previewWidth > 0 && previewHeight > 0 && !hudState.isRecording) {
            controller.openCameraAndPreview(
                previewSurface = surface,
                previewWidth = previewWidth,
                previewHeight = previewHeight,
                config = config,
                capabilities = capabilities,
            )
        }
    }

    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    if (controller.hudState.value.isRecording) {
                        controller.stopRecording(closeAfterStop = true) { saved ->
                            if (saved != null) onRecordingSaved(saved)
                        }
                    } else {
                        controller.closeCamera()
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    val surface = previewSurface
                    if (surface != null && surface.isValid && previewWidth > 0 && previewHeight > 0) {
                        controller.openCameraAndPreview(
                            previewSurface = surface,
                            previewWidth = previewWidth,
                            previewHeight = previewHeight,
                            config = config,
                            capabilities = capabilities,
                        )
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (controller.hudState.value.isRecording) {
                controller.stopRecording(closeAfterStop = true) { saved ->
                    if (saved != null) onRecordingSaved(saved)
                }
            } else {
                controller.closeCamera()
            }
            previewSurface?.release()
            previewSurface = null
        }
    }

    val mediaCodecUnlocks4k60 = capabilities.canUnlock4k60Hevc || capabilities.supportsHevcEncoder
    val pathColor by animateColorAsState(
        targetValue = when (hudState.activePath) {
            CameraCapturePath.NATIVE_4K60 -> SignalEmerald
            CameraCapturePath.HIGHSPEED_60 -> PrismCyan
            CameraCapturePath.GPU_UPSCALE_4K60 -> CinemaAmber
            CameraCapturePath.NATIVE_4K30 -> SignalEmerald
            CameraCapturePath.NATIVE_1080P -> PrismCyan
            CameraCapturePath.IDLE -> Color(0xFFA4AFC4)
        },
        label = "cameraPathColor",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        // Full-bleed OpenGL ES viewfinder surface
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isOpaque = true
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            texture: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            previewSurface?.release()
                            previewSurface = Surface(texture)
                            previewWidth = width
                            previewHeight = height
                        }

                        override fun onSurfaceTextureSizeChanged(
                            texture: SurfaceTexture,
                            width: Int,
                            height: Int,
                        ) {
                            previewWidth = width
                            previewHeight = height
                        }

                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            controller.closeCamera()
                            previewSurface?.release()
                            previewSurface = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    }
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag("camera_viewfinder"),
        )

        // Subtle top & bottom gradient scrims so HUD stays crisp over bright highlights
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f)),
                    ),
                ),
        )

        // Top HUD overlay: Active path badge + telemetry strip + lens flip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Active capture path badge (NATIVE 4K60 / HIGHSPEED 60 / GPU UPSCALE 4K60)
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    border = BorderStroke(1.dp, pathColor.copy(alpha = 0.85f)),
                    modifier = Modifier.testTag("camera_path_badge"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(pathColor),
                        )
                        Text(
                            text = hudState.activePath.hudLabel,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = pathColor,
                            maxLines = 1,
                        )
                    }
                }

                // Recording timer or codec unlock indicator + lens switch
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (hudState.isRecording) {
                        RecordingTimerBadge(elapsedMs = hudState.elapsedMs)
                    } else if (!hasMicPermission) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.Black.copy(alpha = 0.62f),
                            border = BorderStroke(1.dp, CinemaAmber.copy(alpha = 0.6f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MicOff,
                                    contentDescription = "Microphone muted",
                                    tint = CinemaAmber,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "VIDEO ONLY",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CinemaAmber,
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            if (!hudState.isRecording) {
                                onUpdateConfig { it.copy(useFrontCamera = !it.useFrontCamera) }
                            }
                        },
                        enabled = !hudState.isRecording,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.55f))
                            .testTag("camera_flip_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cameraswitch,
                            contentDescription = "Switch camera lens",
                            tint = Color.White,
                        )
                    }
                }
            }

            // Live monospace telemetry bar
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.Black.copy(alpha = 0.56f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TelemetryCell(label = "OUT", value = hudState.outputResolutionLabel)
                    TelemetryCell(
                        label = "FPS",
                        value = if (hudState.liveFps > 0.5f) {
                            String.format(Locale.US, "%.1f", hudState.liveFps)
                        } else {
                            "${config.targetFps.fps} TGT"
                        },
                        highlight = hudState.isRecording,
                        highlightColor = SignalEmerald,
                    )
                    TelemetryCell(
                        label = "COLOR",
                        value = if (config.visionPqHdr) "MAIN10 PQ" else "SDR 8-BIT",
                        highlight = config.visionPqHdr,
                        highlightColor = CinemaAmber,
                    )
                    TelemetryCell(label = "RATE", value = "${config.bitrateMbps} Mbps")
                }
            }

            // Optional status note / fallback notice or error banner
            hudState.statusNote?.let { note ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.62f),
                    border = BorderStroke(1.dp, pathColor.copy(alpha = 0.45f)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = pathColor,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = note,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.92f),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            hudState.errorMessage?.let { err ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = AlertCoral.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.7f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AlertCoral,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Bottom control deck: Unlocked MediaCodec 4K / 60fps / PQ / Bitrate chips + shutter
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Resolution + FPS + PQ row (NEVER gated by Dolby Vision HW or CamcorderProfile)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (mediaCodecUnlocks4k60) {
                    HudToggleChip(
                        label = CameraResolution.UHD_4K.label,
                        selected = config.resolution == CameraResolution.UHD_4K,
                        enabled = !hudState.isRecording,
                        accent = SignalEmerald,
                        testTag = "camera_res_4k_chip",
                        onClick = { onUpdateConfig { it.copy(resolution = CameraResolution.UHD_4K) } },
                    )
                }
                HudToggleChip(
                    label = CameraResolution.FHD_1080.label,
                    selected = config.resolution == CameraResolution.FHD_1080,
                    enabled = !hudState.isRecording,
                    accent = PrismCyan,
                    testTag = "camera_res_1080_chip",
                    onClick = { onUpdateConfig { it.copy(resolution = CameraResolution.FHD_1080) } },
                )
                HudToggleChip(
                    label = CameraTargetFps.FPS_60.label,
                    selected = config.targetFps == CameraTargetFps.FPS_60,
                    enabled = !hudState.isRecording,
                    accent = SignalEmerald,
                    testTag = "camera_fps_60_chip",
                    onClick = { onUpdateConfig { it.copy(targetFps = CameraTargetFps.FPS_60) } },
                )
                HudToggleChip(
                    label = CameraTargetFps.FPS_30.label,
                    selected = config.targetFps == CameraTargetFps.FPS_30,
                    enabled = !hudState.isRecording,
                    accent = PrismCyan,
                    testTag = "camera_fps_30_chip",
                    onClick = { onUpdateConfig { it.copy(targetFps = CameraTargetFps.FPS_30) } },
                )
            }

            // HDR PQ Bypass + Bitrate selector row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HudToggleChip(
                    label = if (config.visionPqHdr) "PQ 10-BIT" else "SDR",
                    selected = config.visionPqHdr,
                    enabled = !hudState.isRecording,
                    accent = CinemaAmber,
                    leadingIcon = Icons.Rounded.HdrOn,
                    testTag = "camera_hdr_pq_chip",
                    onClick = { onUpdateConfig { it.copy(visionPqHdr = !it.visionPqHdr) } },
                )
                BITRATE_OPTIONS_MBPS.forEach { mbps ->
                    HudToggleChip(
                        label = "$mbps M",
                        selected = config.bitrateMbps == mbps,
                        enabled = !hudState.isRecording,
                        accent = PrismCyan,
                        testTag = "camera_bitrate_${mbps}_chip",
                        onClick = { onUpdateConfig { it.copy(bitrateMbps = mbps) } },
                    )
                }
            }

            // Subtle input -> output pipeline readout
            Text(
                text = "SENSOR ${hudState.inputResolutionLabel}  →  ENCODE ${hudState.outputResolutionLabel} · ${config.targetFps.fps}fps HEVC",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            // Circular Shutter / Stop Button (72.dp with pulsing red ring while recording)
            ShutterRecordButton(
                isRecording = hudState.isRecording,
                isReady = hudState.isPreviewReady,
                onClick = {
                    if (hudState.isRecording) {
                        controller.stopRecording { saved ->
                            if (saved != null) onRecordingSaved(saved)
                        }
                    } else {
                        controller.startRecording(hasMicPermission = hasMicPermission)
                    }
                },
            )
        }
    }
}

@Composable
private fun TelemetryCell(
    label: String,
    value: String,
    highlight: Boolean = false,
    highlightColor: Color = Color.White,
) {
    Column(horizontalAlignment = Alignment.Start) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = Color.White.copy(alpha = 0.56f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
            ),
            color = if (highlight) highlightColor else Color.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun RecordingTimerBadge(elapsedMs: Long) {
    val pulse = rememberInfiniteTransition(label = "recDotPulse")
    val dotAlpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(tween(600), RepeatMode.Reverse),
        label = "recDotAlpha",
    )
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, AlertCoral.copy(alpha = 0.8f)),
        modifier = Modifier.testTag("camera_rec_timer"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(AlertCoral.copy(alpha = dotAlpha)),
            )
            Text(
                text = formatTimecode(elapsedMs),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                ),
                color = Color.White,
            )
        }
    }
}

@Composable
private fun HudToggleChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    accent: Color,
    testTag: String,
    leadingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onClick: () -> Unit,
) {
    val containerColor = if (selected) accent.copy(alpha = 0.26f) else Color.Black.copy(alpha = 0.56f)
    val borderColor = if (selected) accent else Color.White.copy(alpha = 0.24f)
    val contentColor = if (selected) accent else Color.White.copy(alpha = if (enabled) 0.9f else 0.45f)

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = containerColor,
        border = BorderStroke(1.dp, borderColor.copy(alpha = if (enabled) 1f else 0.45f)),
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ShutterRecordButton(
    isRecording: Boolean,
    isReady: Boolean,
    onClick: () -> Unit,
) {
    val infinite = rememberInfiniteTransition(label = "shutterPulse")
    val ringScale by infinite.animateFloat(
        initialValue = 1f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "shutterScale",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(84.dp)
            .testTag("camera_record_button_container"),
    ) {
        if (isRecording) {
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .border(2.5.dp, AlertCoral.copy(alpha = 0.7f), CircleShape),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(72.dp)
                .clip(CircleShape)
                .border(3.dp, if (isRecording) AlertCoral else Color.White, CircleShape)
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable(enabled = isReady || isRecording, onClick = onClick)
                .testTag("camera_record_button"),
        ) {
            Box(
                modifier = Modifier
                    .size(if (isRecording) 26.dp else 54.dp)
                    .clip(if (isRecording) RoundedCornerShape(6.dp) else CircleShape)
                    .background(
                        when {
                            isRecording -> AlertCoral
                            isReady -> AlertCoral
                            else -> Color.White.copy(alpha = 0.38f)
                        },
                    ),
            )
        }
    }
}

@Composable
private fun CameraPermissionGate(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 420.dp),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = "Camera access",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                Text(
                    text = "4K60 HDR Camera",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Allow Camera and Microphone access to record 4K 60fps HEVC Main10 / Vision PQ video with direct OpenGL ES GPU upscaling.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = PrismCyan,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Microphone is optional — video-only works if muted.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onRequestPermission,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("camera_grant_permission_button"),
                ) {
                    Text(
                        text = "Enable Camera",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}
