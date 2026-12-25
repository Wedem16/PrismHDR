package com.example.media

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraConstrainedHighSpeedCaptureSession
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Range
import android.util.Size
import android.view.Surface
import com.example.data.CameraCapturePath
import com.example.data.CameraRecordingConfig
import com.example.data.CameraResolution
import com.example.data.CameraTargetFps
import com.example.data.DeviceHdrCapabilities
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class CameraHudState(
    val isPreviewReady: Boolean = false,
    val isRecording: Boolean = false,
    val activePath: CameraCapturePath = CameraCapturePath.IDLE,
    val inputResolutionLabel: String = "—",
    val outputResolutionLabel: String = "3840×2160",
    val liveFps: Float = 0f,
    val encoderProfileLabel: String = "HEVC Main10",
    val elapsedMs: Long = 0L,
    val statusNote: String? = null,
    val errorMessage: String? = null,
)

/**
 * Camera2 60fps capture controller implementing the exact fallback ladder:
 * 1. NATIVE 4K60 — Standard TEMPLATE_RECORD with [60, 60] & 16_666_666L ns frame duration.
 * 2. HIGHSPEED 60 — CameraConstrainedHighSpeedCaptureSession + setRepeatingBurst().
 * 3. GPU UPSCALE 4K60 — 1080p Camera2 -> OpenGL ES 3.0 bicubic upscaler -> 4K60 HEVC Main10.
 */
class Camera2HdrController(
    private val context: Context,
) {
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private val glPipeline = GlHevcEncoderPipeline(context)

    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var targetSurface: Surface? = null
    private var currentPreviewSurface: Surface? = null
    private var currentPreviewW = 1920
    private var currentPreviewH = 1080
    private var currentConfig = CameraRecordingConfig()
    private var currentCapabilities = DeviceHdrCapabilities()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val isStopping = AtomicBoolean(false)
    @Volatile
    private var isDisposed = false
    private var recordingTimerRunnable: Runnable? = null
    private var recordingStartedAtMs = 0L

    private val _hudState = MutableStateFlow(CameraHudState())
    val hudState: StateFlow<CameraHudState> = _hudState.asStateFlow()

    private fun startCameraThread() {
        if (cameraThread != null) return
        cameraThread = HandlerThread("PrismHDR-Camera2").apply { start() }
        cameraHandler = Handler(cameraThread!!.looper)
    }

    private fun stopCameraThread() {
        cameraThread?.quitSafely()
        runCatching { cameraThread?.join(1000L) }
        cameraThread = null
        cameraHandler = null
    }

    @SuppressLint("MissingPermission")
    fun openCameraAndPreview(
        previewSurface: Surface,
        previewWidth: Int,
        previewHeight: Int,
        config: CameraRecordingConfig,
        capabilities: DeviceHdrCapabilities,
    ) {
        closeCamera()
        isDisposed = false
        currentPreviewSurface = previewSurface
        currentPreviewW = previewWidth.coerceAtLeast(1)
        currentPreviewH = previewHeight.coerceAtLeast(1)
        currentConfig = config
        currentCapabilities = capabilities

        startCameraThread()
        val handler = cameraHandler ?: return

        val cameraId = selectCameraId(config.useFrontCamera)
        if (cameraId == null) {
            _hudState.update { it.copy(errorMessage = "No camera device found.") }
            return
        }

        val chars = runCatching { cameraManager.getCameraCharacteristics(cameraId) }.getOrNull()
        val map = chars?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val availableFps = chars?.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES) ?: emptyArray()
        val supportsNative60Ae = availableFps.any { it.lower == 60 && it.upper == 60 }

        val surfaceSizes = map?.getOutputSizes(SurfaceTexture::class.java) ?: emptyArray()
        val hasNative4k = surfaceSizes.any { it.width == 3840 && it.height == 2160 }
        val hasNative1080p = surfaceSizes.any { it.width == 1920 && it.height == 1080 }

        val want4k = config.resolution == CameraResolution.UHD_4K
        val want60 = config.targetFps == CameraTargetFps.FPS_60

        val highSpeedSize = if (want60 && map != null) {
            findHighSpeed60Size(map, prefer4k = want4k)
        } else {
            null
        }

        // Determine initial input size for GL SurfaceTexture
        val chosenPlan = when {
            want4k && want60 && supportsNative60Ae && hasNative4k ->
                CapturePlan(CameraCapturePath.NATIVE_4K60, Size(3840, 2160), 60, useHighSpeed = false)
            want60 && highSpeedSize != null ->
                CapturePlan(CameraCapturePath.HIGHSPEED_60, highSpeedSize, 60, useHighSpeed = true)
            want4k && want60 ->
                CapturePlan(
                    CameraCapturePath.GPU_UPSCALE_4K60,
                    if (hasNative1080p) Size(1920, 1080) else pickBestFallbackSize(surfaceSizes),
                    30,
                    useHighSpeed = false,
                )
            want4k && hasNative4k ->
                CapturePlan(CameraCapturePath.NATIVE_4K30, Size(3840, 2160), 30, useHighSpeed = false)
            else ->
                CapturePlan(
                    CameraCapturePath.NATIVE_1080P,
                    if (hasNative1080p) Size(1920, 1080) else pickBestFallbackSize(surfaceSizes),
                    if (want60 && supportsNative60Ae) 60 else 30,
                    useHighSpeed = false,
                )
        }

        _hudState.update {
            it.copy(
                activePath = chosenPlan.path,
                inputResolutionLabel = "${chosenPlan.inputSize.width}×${chosenPlan.inputSize.height}",
                outputResolutionLabel = "${config.resolution.width}×${config.resolution.height}",
                statusNote = null,
                errorMessage = null,
            )
        }

        glPipeline.startGlPreview(
            previewSurface = previewSurface,
            previewWidth = currentPreviewW,
            previewHeight = currentPreviewH,
            cameraInputWidth = chosenPlan.inputSize.width,
            cameraInputHeight = chosenPlan.inputSize.height,
            onReady = { st ->
                targetSurface = Surface(st)
                try {
                    cameraManager.openCamera(
                        cameraId,
                        object : CameraDevice.StateCallback() {
                            override fun onOpened(device: CameraDevice) {
                                cameraDevice = device
                                createSessionWithFallback(
                                    device = device,
                                    surface = targetSurface ?: return,
                                    plan = chosenPlan,
                                    highSpeedFallback = highSpeedSize,
                                    fallbackSize1080 = if (hasNative1080p) Size(1920, 1080) else pickBestFallbackSize(surfaceSizes),
                                    availableFps = availableFps,
                                    handler = handler,
                                )
                            }

                            override fun onDisconnected(device: CameraDevice) {
                                device.close()
                                cameraDevice = null
                                _hudState.update { it.copy(isPreviewReady = false) }
                            }

                            override fun onError(device: CameraDevice, error: Int) {
                                device.close()
                                cameraDevice = null
                                _hudState.update {
                                    it.copy(
                                        isPreviewReady = false,
                                        errorMessage = "Camera2 error code $error",
                                    )
                                }
                            }
                        },
                        handler,
                    )
                } catch (e: Exception) {
                    _hudState.update { it.copy(errorMessage = e.message ?: "Failed to open camera") }
                }
            },
            onError = { msg ->
                _hudState.update { it.copy(errorMessage = msg) }
            },
        )
    }

    private fun createSessionWithFallback(
        device: CameraDevice,
        surface: Surface,
        plan: CapturePlan,
        highSpeedFallback: Size?,
        fallbackSize1080: Size,
        availableFps: Array<Range<Int>>,
        handler: Handler,
    ) {
        if (plan.useHighSpeed) {
            tryHighSpeedSession(device, surface, plan, fallbackSize1080, availableFps, handler)
            return
        }

        try {
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        try {
                            val req = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                addTarget(surface)
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                                if (plan.targetFps == 60) {
                                    set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(60, 60))
                                    set(CaptureRequest.SENSOR_FRAME_DURATION, FRAME_DURATION_60FPS_NS)
                                } else {
                                    val best30 = availableFps.firstOrNull { it.upper >= 30 && it.lower <= 30 }
                                        ?: Range(30, 30)
                                    set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, best30)
                                }
                            }.build()
                            session.setRepeatingRequest(req, null, handler)
                            _hudState.update {
                                it.copy(
                                    isPreviewReady = true,
                                    activePath = plan.path,
                                    inputResolutionLabel = "${plan.inputSize.width}×${plan.inputSize.height}",
                                )
                            }
                        } catch (e: Exception) {
                            // HAL refused [60, 60] request — fall back automatically!
                            session.close()
                            captureSession = null
                            if (plan.path == CameraCapturePath.NATIVE_4K60 && highSpeedFallback != null) {
                                tryHighSpeedSession(
                                    device = device,
                                    surface = surface,
                                    plan = CapturePlan(CameraCapturePath.HIGHSPEED_60, highSpeedFallback, 60, true),
                                    fallbackSize1080 = fallbackSize1080,
                                    availableFps = availableFps,
                                    handler = handler,
                                )
                            } else if (plan.path != CameraCapturePath.GPU_UPSCALE_4K60) {
                                startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
                            }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        session.close()
                        if (plan.path == CameraCapturePath.NATIVE_4K60 && highSpeedFallback != null) {
                            tryHighSpeedSession(
                                device = device,
                                surface = surface,
                                plan = CapturePlan(CameraCapturePath.HIGHSPEED_60, highSpeedFallback, 60, true),
                                fallbackSize1080 = fallbackSize1080,
                                availableFps = availableFps,
                                handler = handler,
                            )
                        } else if (plan.path != CameraCapturePath.GPU_UPSCALE_4K60) {
                            startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
                        } else {
                            _hudState.update { it.copy(errorMessage = "Camera2 session configuration failed.") }
                        }
                    }
                },
                handler,
            )
        } catch (_: CameraAccessException) {
            startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
        } catch (_: IllegalArgumentException) {
            startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
        }
    }

    private fun tryHighSpeedSession(
        device: CameraDevice,
        surface: Surface,
        plan: CapturePlan,
        fallbackSize1080: Size,
        availableFps: Array<Range<Int>>,
        handler: Handler,
    ) {
        try {
            glPipeline.updatePreviewAndInputSize(plan.inputSize.width, plan.inputSize.height)
            @Suppress("DEPRECATION")
            device.createConstrainedHighSpeedCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        val hsSession = session as? CameraConstrainedHighSpeedCaptureSession
                        if (hsSession == null) {
                            session.close()
                            startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
                            return
                        }
                        captureSession = hsSession
                        try {
                            val reqBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                addTarget(surface)
                                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(60, 60))
                                set(CaptureRequest.SENSOR_FRAME_DURATION, FRAME_DURATION_60FPS_NS)
                            }
                            val burst = hsSession.createHighSpeedRequestList(reqBuilder.build())
                            hsSession.setRepeatingBurst(burst, null, handler)
                            _hudState.update {
                                it.copy(
                                    isPreviewReady = true,
                                    activePath = CameraCapturePath.HIGHSPEED_60,
                                    inputResolutionLabel = "${plan.inputSize.width}×${plan.inputSize.height}",
                                    statusNote = "Constrained high-speed 60fps active",
                                )
                            }
                        } catch (_: Exception) {
                            hsSession.close()
                            captureSession = null
                            startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        session.close()
                        startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
                    }
                },
                handler,
            )
        } catch (_: Exception) {
            startGpuUpscaleFallbackSession(device, surface, fallbackSize1080, availableFps, handler)
        }
    }

    private fun startGpuUpscaleFallbackSession(
        device: CameraDevice,
        surface: Surface,
        fallbackSize1080: Size,
        availableFps: Array<Range<Int>>,
        handler: Handler,
    ) {
        glPipeline.updatePreviewAndInputSize(fallbackSize1080.width, fallbackSize1080.height)
        try {
            @Suppress("DEPRECATION")
            device.createCaptureSession(
                listOf(surface),
                object : CameraCaptureSession.StateCallback() {
                    override fun onConfigured(session: CameraCaptureSession) {
                        captureSession = session
                        runCatching {
                            val bestRange = availableFps.firstOrNull { it.upper >= 30 && it.lower <= 30 }
                                ?: availableFps.maxByOrNull { it.upper }
                                ?: Range(30, 30)
                            val req = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
                                addTarget(surface)
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
                                set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestRange)
                            }.build()
                            session.setRepeatingRequest(req, null, handler)
                            _hudState.update {
                                it.copy(
                                    isPreviewReady = true,
                                    activePath = CameraCapturePath.GPU_UPSCALE_4K60,
                                    inputResolutionLabel = "${fallbackSize1080.width}×${fallbackSize1080.height}",
                                    statusNote = "HAL limited to ${fallbackSize1080.height}p — GPU bicubic upscaling to 4K60",
                                )
                            }
                        }
                    }

                    override fun onConfigureFailed(session: CameraCaptureSession) {
                        session.close()
                        _hudState.update { it.copy(errorMessage = "Unable to start fallback camera preview.") }
                    }
                },
                handler,
            )
        } catch (e: Exception) {
            _hudState.update { it.copy(errorMessage = e.message ?: "Camera2 fallback failed.") }
        }
    }

    fun startRecording(hasMicPermission: Boolean) {
        if (_hudState.value.isRecording) return
        val result = glPipeline.beginRecording(
            outputWidth = currentConfig.resolution.width,
            outputHeight = currentConfig.resolution.height,
            targetFps = currentConfig.targetFps.fps,
            bitrateMbps = currentConfig.bitrateMbps,
            visionPqHdr = currentConfig.visionPqHdr,
            recordAudio = currentConfig.recordAudio,
            hasMicPermission = hasMicPermission,
            capabilities = currentCapabilities,
            pathHudLabel = _hudState.value.activePath.hudLabel,
        )
        result.onSuccess { info ->
            recordingStartedAtMs = System.currentTimeMillis()
            _hudState.update {
                it.copy(
                    isRecording = true,
                    elapsedMs = 0L,
                    outputResolutionLabel = "${info.width}×${info.height}",
                    encoderProfileLabel = info.encoderLabel,
                    statusNote = if (info.adaptedFromRequest) {
                        "Encoder adapted to ${info.width}×${info.height} @ ${info.fps}fps"
                    } else {
                        it.statusNote
                    },
                    errorMessage = null,
                )
            }
            startTimerUpdates()
        }.onFailure { err ->
            _hudState.update {
                it.copy(errorMessage = "Encoder start failed: ${err.message}")
            }
        }
    }

    /**
     * Strict teardown order:
     * 1. Stop Camera2 repeating requests
     * 2. Stop OpenGL render loop -> signalEndOfInputStream() -> drain MediaCodec -> stop MediaMuxer
     */
    fun stopRecording(
        closeAfterStop: Boolean = false,
        onSaved: (CameraRecordingResult?) -> Unit,
    ) {
        if (!_hudState.value.isRecording || !isStopping.compareAndSet(false, true)) {
            if (closeAfterStop) closeCamera()
            onSaved(null)
            return
        }
        if (closeAfterStop) isDisposed = true
        stopTimerUpdates()
        val pathLabel = _hudState.value.activePath.hudLabel

        // 1. Stop repeating requests BEFORE tearing down GL / MediaCodec
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.abortCaptures() }

        Thread({
            try {
                val result = glPipeline.finishRecordingAndTeardownGl(pathLabel)
                _hudState.update {
                    it.copy(
                        isRecording = false,
                        isPreviewReady = false,
                        elapsedMs = 0L,
                        liveFps = 0f,
                    )
                }
                mainHandler.post { onSaved(result) }

                if (closeAfterStop || isDisposed) {
                    mainHandler.post { closeCamera() }
                } else {
                    // Re-open preview seamlessly on main thread so viewfinder stays alive after saving
                    val surface = currentPreviewSurface
                    if (surface != null && surface.isValid) {
                        mainHandler.post {
                            if (!isDisposed && surface.isValid) {
                                openCameraAndPreview(
                                    previewSurface = surface,
                                    previewWidth = currentPreviewW,
                                    previewHeight = currentPreviewH,
                                    config = currentConfig,
                                    capabilities = currentCapabilities,
                                )
                            }
                        }
                    }
                }
            } finally {
                isStopping.set(false)
            }
        }, "PrismHDR-StopRecording").start()
    }

    fun closeCamera() {
        isDisposed = true
        stopTimerUpdates()
        runCatching { captureSession?.stopRepeating() }
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { targetSurface?.release() }
        targetSurface = null
        glPipeline.stopGlAndReset()
        stopCameraThread()
        _hudState.update { it.copy(isPreviewReady = false, isRecording = false, liveFps = 0f) }
    }

    private fun startTimerUpdates() {
        stopTimerUpdates()
        val handler = cameraHandler ?: return
        val runnable = object : Runnable {
            override fun run() {
                if (!_hudState.value.isRecording) return
                _hudState.update {
                    it.copy(
                        elapsedMs = System.currentTimeMillis() - recordingStartedAtMs,
                        liveFps = glPipeline.liveFps,
                    )
                }
                handler.postDelayed(this, 200L)
            }
        }
        recordingTimerRunnable = runnable
        handler.post(runnable)
    }

    private fun stopTimerUpdates() {
        recordingTimerRunnable?.let { cameraHandler?.removeCallbacks(it) }
        recordingTimerRunnable = null
    }

    private fun selectCameraId(preferFront: Boolean): String? {
        val ids = runCatching { cameraManager.cameraIdList }.getOrDefault(emptyArray())
        val desiredFacing = if (preferFront) {
            CameraCharacteristics.LENS_FACING_FRONT
        } else {
            CameraCharacteristics.LENS_FACING_BACK
        }
        return ids.firstOrNull { id ->
            runCatching {
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.LENS_FACING) == desiredFacing
            }.getOrDefault(false)
        } ?: ids.firstOrNull()
    }

    private fun findHighSpeed60Size(
        map: android.hardware.camera2.params.StreamConfigurationMap,
        prefer4k: Boolean,
    ): Size? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
        val sizes = runCatching { map.highSpeedVideoSizes }.getOrDefault(emptyArray())
        val candidates = sizes.filter { sz ->
            val ranges = runCatching { map.getHighSpeedVideoFpsRangesFor(sz) }.getOrDefault(emptyArray())
            ranges.any { it.upper >= 60 && it.lower <= 60 }
        }
        return if (prefer4k) {
            candidates.maxByOrNull { it.width * it.height }
        } else {
            candidates.firstOrNull { it.width == 1920 && it.height == 1080 }
                ?: candidates.maxByOrNull { it.width * it.height }
        }
    }

    private fun pickBestFallbackSize(sizes: Array<Size>): Size =
        sizes.firstOrNull { it.width == 1920 && it.height == 1080 }
            ?: sizes.firstOrNull { it.width == 1280 && it.height == 720 }
            ?: sizes.maxByOrNull { it.width * it.height }
            ?: Size(1920, 1080)

    private data class CapturePlan(
        val path: CameraCapturePath,
        val inputSize: Size,
        val targetFps: Int,
        val useHighSpeed: Boolean,
    )

    companion object {
        const val FRAME_DURATION_60FPS_NS = 16_666_666L
    }
}
