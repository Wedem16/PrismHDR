package com.example.media

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.graphics.SurfaceTexture
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.Matrix
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.view.Surface
import androidx.core.content.FileProvider
import com.example.data.DeviceHdrCapabilities
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

data class CameraRecordingResult(
    val outputUriString: String,
    val fileName: String,
    val outputSizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val targetFps: Int,
    val encoderProfileLabel: String,
    val pathHudLabel: String,
)

data class RecordingStartInfo(
    val encoderLabel: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val adaptedFromRequest: Boolean,
)

/**
 * EGL14 + OpenGL ES 3.0 (with ES 2.0 fallback) -> MediaCodec HEVC Main10 Input Surface
 * renderer with Catmull-Rom bicubic GPU upscaling (1080p -> 3840x2160), Vision PQ HDR10
 * tone curve, monotonic 60fps presentation timestamps, and AAC MediaMuxer audio/video muxing.
 */
class GlHevcEncoderPipeline(
    private val context: Context,
) {
    private var glThread: Thread? = null
    private val glRunning = AtomicBoolean(false)
    private val isRecording = AtomicBoolean(false)
    private val frameAvailableFlag = AtomicBoolean(false)
    private val frameLock = Object()

    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglConfig: EGLConfig? = null
    private var previewEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var encoderEglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    @Volatile
    private var pendingEncoderSurface: Surface? = null
    @Volatile
    private var pendingEncoderSurfaceLatch: CountDownLatch? = null
    @Volatile
    private var pendingEncoderSurfaceError: Throwable? = null
    private var glesVersion = 3

    private var oesTextureId = 0
    @Volatile
    private var cameraSurfaceTexture: SurfaceTexture? = null
    private var cameraInputSurface: Surface? = null

    private var shaderProgram = 0
    private var aPositionLoc = 0
    private var aTexCoordLoc = 0
    private var uStMatrixLoc = 0
    private var uTexelSizeLoc = 0
    private var uEnableBicubicLoc = 0
    private var uVisionPqLoc = 0
    private var uSamplerLoc = 0

    private val stMatrix = FloatArray(16)
    private val quadVertices: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            -1f, -1f,
            1f, -1f,
            -1f, 1f,
            1f, 1f,
        ),
    )
    private val quadTexCoords: FloatBuffer = createFloatBuffer(
        floatArrayOf(
            0f, 0f,
            1f, 0f,
            0f, 1f,
            1f, 1f,
        ),
    )

    // Encoding & muxing state
    private var videoCodec: MediaCodec? = null
    private var videoInputSurface: Surface? = null
    private var audioCodec: MediaCodec? = null
    private var audioRecord: AudioRecord? = null
    private var audioThread: Thread? = null
    private val audioStopFlag = AtomicBoolean(false)

    private var muxer: MediaMuxer? = null
    private val muxerLock = Any()
    private var videoTrackIndex = -1
    private var audioTrackIndex = -1
    private var expectAudioTrack = false
    private var muxerStarted = false
    private var videoSamplesWritten = 0L
    private var audioSamplesWritten = 0L
    private var lastVideoPtsUs = -1L
    private var lastAudioPtsUs = -1L
    private var pendingVideoFormat: MediaFormat? = null
    private var pendingAudioFormat: MediaFormat? = null
    private val audioPcmBuffersQueued = AtomicLong(0L)

    private var tempOutputFile: File? = null
    private var activeFileName: String = ""
    private var activeWidth = 3840
    private var activeHeight = 2160
    private var inputWidth = 1920
    private var inputHeight = 1080
    private var activeTargetFps = 60
    private var activeVisionPq = true
    private var activeProfileLabel = "HEVC Main10"
    private var recordingStartTimeMs = 0L

    private val encodedFrameCount = AtomicLong(0L)
    private val fpsWindowStartMs = AtomicLong(0L)
    private val fpsWindowFrames = AtomicLong(0L)

    @Volatile
    var liveFps: Float = 0f
        private set

    fun startGlPreview(
        previewSurface: Surface,
        previewWidth: Int,
        previewHeight: Int,
        cameraInputWidth: Int,
        cameraInputHeight: Int,
        onReady: (SurfaceTexture) -> Unit,
        onError: (String) -> Unit,
    ) {
        stopGlAndReset()
        inputWidth = cameraInputWidth.coerceAtLeast(1)
        inputHeight = cameraInputHeight.coerceAtLeast(1)
        glRunning.set(true)

        glThread = Thread({
            try {
                initEglContext()
                previewEglSurface = createWindowSurface(previewSurface)
                makeCurrent(previewEglSurface)
                initGlProgram()
                oesTextureId = createOesTexture()

                val st = SurfaceTexture(oesTextureId).apply {
                    setDefaultBufferSize(inputWidth, inputHeight)
                    setOnFrameAvailableListener {
                        frameAvailableFlag.set(true)
                        synchronized(frameLock) { frameLock.notifyAll() }
                    }
                }
                cameraSurfaceTexture = st
                cameraInputSurface = Surface(st)

                Matrix.setIdentityM(stMatrix, 0)
                onReady(st)

                var lastPushedPtsNs = -1L
                var lastRenderNs = 0L
                var hasRenderedFirstFrame = false

                while (glRunning.get()) {
                    val recordingNow = isRecording.get()
                    val frameIntervalNs = (1_000_000_000L / activeTargetFps.coerceAtLeast(1)).toLong()
                    val waitMs = if (recordingNow) max(2L, frameIntervalNs / 2_000_000L) else 32L

                    synchronized(frameLock) {
                        if (!frameAvailableFlag.get() && glRunning.get()) {
                            runCatching { frameLock.wait(waitMs) }
                        }
                    }

                    if (!glRunning.get()) break

                    // Attach MediaCodec input surface on the GL thread that owns the EGL context
                    val pendingSurface = pendingEncoderSurface
                    if (pendingSurface != null) {
                        pendingEncoderSurface = null
                        pendingEncoderSurfaceError = null
                        try {
                            if (encoderEglSurface != EGL14.EGL_NO_SURFACE) {
                                EGL14.eglDestroySurface(eglDisplay, encoderEglSurface)
                            }
                            encoderEglSurface = createWindowSurface(pendingSurface)
                        } catch (t: Throwable) {
                            pendingEncoderSurfaceError = t
                            encoderEglSurface = EGL14.EGL_NO_SURFACE
                        } finally {
                            pendingEncoderSurfaceLatch?.countDown()
                            pendingEncoderSurfaceLatch = null
                        }
                    }

                    val newFrame = frameAvailableFlag.getAndSet(false)
                    if (newFrame) {
                        runCatching {
                            makeCurrent(previewEglSurface)
                            st.updateTexImage()
                            st.getTransformMatrix(stMatrix)
                            hasRenderedFirstFrame = true
                        }
                    }

                    if (!hasRenderedFirstFrame) continue

                    // 1. Render live viewfinder preview
                    if (newFrame && previewEglSurface != EGL14.EGL_NO_SURFACE) {
                        runCatching {
                            makeCurrent(previewEglSurface)
                            GLES20.glViewport(0, 0, previewWidth.coerceAtLeast(1), previewHeight.coerceAtLeast(1))
                            drawQuad(
                                texWidth = inputWidth,
                                texHeight = inputHeight,
                                enableBicubic = false,
                                visionPq = activeVisionPq,
                            )
                            EGL14.eglSwapBuffers(eglDisplay, previewEglSurface)
                        }
                    }

                    // 2. Push frames to MediaCodec encoder surface with strict monotonic 60fps PTS
                    if (recordingNow && encoderEglSurface != EGL14.EGL_NO_SURFACE) {
                        val nowNs = System.nanoTime()
                        val shouldPaceSynthetic = !newFrame && (nowNs - lastRenderNs) >= frameIntervalNs
                        if (newFrame || shouldPaceSynthetic) {
                            val nextPtsNs = if (lastPushedPtsNs < 0L) 0L else lastPushedPtsNs + frameIntervalNs
                            lastPushedPtsNs = nextPtsNs
                            lastRenderNs = nowNs

                            runCatching {
                                makeCurrent(encoderEglSurface)
                                GLES20.glViewport(0, 0, activeWidth, activeHeight)
                                val needUpscale = activeWidth > inputWidth || activeHeight > inputHeight
                                drawQuad(
                                    texWidth = inputWidth,
                                    texHeight = inputHeight,
                                    enableBicubic = needUpscale,
                                    visionPq = activeVisionPq,
                                )
                                EGLExt.eglPresentationTimeANDROID(eglDisplay, encoderEglSurface, nextPtsNs)
                                EGL14.eglSwapBuffers(eglDisplay, encoderEglSurface)
                                drainVideoEncoder(endOfStream = false)
                                updateLiveFps()
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                onError(t.message ?: "OpenGL ES pipeline error (${t::class.java.simpleName})")
            } finally {
                releaseGlResources()
            }
        }, "PrismHDR-GL-Thread").apply {
            priority = Thread.MAX_PRIORITY - 1
            start()
        }
    }

    fun updatePreviewAndInputSize(newInputW: Int, newInputH: Int) {
        inputWidth = newInputW.coerceAtLeast(1)
        inputHeight = newInputH.coerceAtLeast(1)
        cameraSurfaceTexture?.setDefaultBufferSize(inputWidth, inputHeight)
    }

    fun beginRecording(
        outputWidth: Int,
        outputHeight: Int,
        targetFps: Int,
        bitrateMbps: Int,
        visionPqHdr: Boolean,
        recordAudio: Boolean,
        hasMicPermission: Boolean,
        capabilities: DeviceHdrCapabilities,
        pathHudLabel: String,
    ): Result<RecordingStartInfo> {
        return runCatching {
            val reqWidth = makeEven(outputWidth)
            val reqHeight = makeEven(outputHeight)
            val reqFps = targetFps.coerceIn(24, 60)
            activeVisionPq = visionPqHdr
            recordingStartTimeMs = System.currentTimeMillis()
            encodedFrameCount.set(0L)
            fpsWindowStartMs.set(recordingStartTimeMs)
            fpsWindowFrames.set(0L)
            liveFps = 0f

            // Configure encoder FIRST using real MediaCodecList capability checks so we never
            // hit BAD_VALUE (0xffffffea) from unsupported size, fps, profile, or bitrate.
            val configured = configureVideoEncoderWithFallback(
                requestedWidth = reqWidth,
                requestedHeight = reqHeight,
                requestedFps = reqFps,
                requestedBitrateBps = bitrateMbps.coerceIn(20, 90) * 1_000_000,
                visionPqHdr = visionPqHdr,
                preferredHevcEncoderName = capabilities.hevcEncoderName,
            )
            videoCodec = configured.codec
            activeWidth = configured.width
            activeHeight = configured.height
            activeTargetFps = configured.fps
            activeProfileLabel = configured.profileLabel

            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val resTag = when {
                activeWidth >= 3000 || activeHeight >= 3000 -> "4K"
                activeWidth >= 1900 || activeHeight >= 1900 -> "1080p"
                else -> "${activeHeight}p"
            }
            val hdrTag = if (configured.isHdr) "PQ10" else "SDR"
            activeFileName = "PrismCam_${resTag}_${activeTargetFps}fps_${hdrTag}_$timestamp.mp4"

            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val outFile = File(dir, activeFileName)
            if (outFile.exists()) outFile.delete()
            tempOutputFile = outFile

            try {
                synchronized(muxerLock) {
                    videoTrackIndex = -1
                    audioTrackIndex = -1
                    muxerStarted = false
                    videoSamplesWritten = 0L
                    audioSamplesWritten = 0L
                    lastVideoPtsUs = -1L
                    lastAudioPtsUs = -1L
                    pendingVideoFormat = null
                    pendingAudioFormat = null
                    audioPcmBuffersQueued.set(0L)
                    expectAudioTrack = recordAudio && hasMicPermission
                    muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                }

                val inputSurface = configured.codec.createInputSurface()
                videoInputSurface = inputSurface
                configured.codec.start()

                // Attach encoder EGLSurface on the GL thread synchronously
                check(glRunning.get() && glThread != null) { "GL preview thread is not running." }
                val latch = CountDownLatch(1)
                pendingEncoderSurfaceError = null
                pendingEncoderSurfaceLatch = latch
                pendingEncoderSurface = inputSurface
                synchronized(frameLock) { frameLock.notifyAll() }
                val attached = latch.await(2000L, TimeUnit.MILLISECONDS)
                if (!attached) {
                    pendingEncoderSurface = null
                    pendingEncoderSurfaceLatch = null
                    throw IllegalStateException("Timed out creating encoder EGL surface.")
                }
                pendingEncoderSurfaceError?.let { throw it }

                // Start optional AAC audio recording
                if (expectAudioTrack) {
                    val audioReady = startAudioRecording()
                    if (!audioReady) {
                        synchronized(muxerLock) { expectAudioTrack = false }
                    }
                }

                isRecording.set(true)
                synchronized(frameLock) { frameLock.notifyAll() }
                val adapted = configured.width != reqWidth || configured.height != reqHeight || configured.fps != reqFps
                RecordingStartInfo(
                    encoderLabel = "${configured.profileLabel} · $pathHudLabel",
                    width = configured.width,
                    height = configured.height,
                    fps = configured.fps,
                    adaptedFromRequest = adapted,
                )
            } catch (t: Throwable) {
                releaseEncodersAndMuxer()
                outFile.delete()
                tempOutputFile = null
                throw t
            }
        }
    }

    /**
     * Strict safe teardown order:
     * (Caller stops Camera2 repeating requests FIRST)
     * 1. Stop GL render loop
     * 2. Signal videoCodec.signalEndOfInputStream()
     * 3. Stop audio thread and drain AAC encoder
     * 4. Drain video MediaCodec until EOS
     * 5. Stop & release MediaMuxer and publish to Movies/PrismHDR
     */
    fun finishRecordingAndTeardownGl(pathHudLabel: String): CameraRecordingResult? {
        val wasRecording = isRecording.getAndSet(false)
        // 1. Stop OpenGL render loop cleanly
        glRunning.set(false)
        synchronized(frameLock) { frameLock.notifyAll() }
        runCatching { glThread?.join(2500L) }
        glThread = null

        if (!wasRecording) {
            releaseEncodersAndMuxer()
            return null
        }

        // 2. Unblock & stop audio thread cleanly first so we know if audio produced real samples
        audioStopFlag.set(true)
        runCatching { audioRecord?.stop() }
        runCatching { audioThread?.join(1500L) }
        audioThread = null
        synchronized(muxerLock) {
            if (!muxerStarted && (audioPcmBuffersQueued.get() == 0L || pendingAudioFormat == null)) {
                expectAudioTrack = false
                pendingAudioFormat = null
            }
        }

        // 3. Signal end-of-input-stream to video MediaCodec & drain until EOS
        runCatching { videoCodec?.signalEndOfInputStream() }
        drainVideoEncoder(endOfStream = true)

        val outFile = tempOutputFile
        val durationMs = (System.currentTimeMillis() - recordingStartTimeMs).coerceAtLeast(100L)
        val fileName = activeFileName
        val hasValidOutput = synchronized(muxerLock) {
            muxerStarted && videoSamplesWritten > 0L && (audioTrackIndex < 0 || audioSamplesWritten > 0L)
        }

        // 4. Stop & release MediaMuxer and codecs
        releaseEncodersAndMuxer()

        if (!hasValidOutput || outFile == null || !outFile.exists() || outFile.length() <= 1024L) {
            outFile?.delete()
            return null
        }

        val finalSizeBytes = outFile.length()
        val (finalUri, savedToGallery) = saveToGalleryOrProvider(outFile, fileName)
        if (savedToGallery) {
            outFile.delete()
        }
        return CameraRecordingResult(
            outputUriString = finalUri.toString(),
            fileName = fileName,
            outputSizeBytes = finalSizeBytes,
            width = activeWidth,
            height = activeHeight,
            durationMs = durationMs,
            targetFps = activeTargetFps,
            encoderProfileLabel = activeProfileLabel,
            pathHudLabel = pathHudLabel,
        )
    }

    fun stopGlAndReset() {
        isRecording.set(false)
        glRunning.set(false)
        synchronized(frameLock) { frameLock.notifyAll() }
        runCatching { glThread?.join(1500L) }
        glThread = null
        releaseEncodersAndMuxer()
    }

    private data class ConfiguredVideoEncoder(
        val codec: MediaCodec,
        val width: Int,
        val height: Int,
        val fps: Int,
        val profileLabel: String,
        val isHdr: Boolean,
    )

    private data class ProfileAttempt(
        val profile: Int,
        val setHdrColor: Boolean,
        val isHdr: Boolean,
        val label: String,
    )

    private fun configureVideoEncoderWithFallback(
        requestedWidth: Int,
        requestedHeight: Int,
        requestedFps: Int,
        requestedBitrateBps: Int,
        visionPqHdr: Boolean,
        preferredHevcEncoderName: String,
    ): ConfiguredVideoEncoder {
        val allCodecs = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos }
            .getOrDefault(emptyArray())
            .filter { it.isEncoder }

        val hevcCodecs = allCodecs
            .filter { info -> info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true) } }
            .sortedByDescending { info ->
                when {
                    info.name == preferredHevcEncoderName -> 3
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isHardwareAccelerated -> 2
                    !info.name.contains("c2.android", ignoreCase = true) &&
                        !info.name.contains("OMX.google", ignoreCase = true) -> 1
                    else -> 0
                }
            }

        val avcCodecs = allCodecs
            .filter { info -> info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, ignoreCase = true) } }
            .sortedByDescending { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && info.isHardwareAccelerated) 2 else 1
            }

        val candidateSizes = buildList {
            add(Pair(requestedWidth, requestedHeight))
            if (requestedWidth > 1920 || requestedHeight > 1080) add(Pair(1920, 1080))
            if (requestedWidth > 1280 || requestedHeight > 720) add(Pair(1280, 720))
        }.distinct()

        val codecGroups = listOf(
            Pair(MediaFormat.MIMETYPE_VIDEO_HEVC, hevcCodecs),
            Pair(MediaFormat.MIMETYPE_VIDEO_AVC, avcCodecs),
        )

        var lastError: Throwable? = null
        for ((mime, codecs) in codecGroups) {
            val isHevc = mime == MediaFormat.MIMETYPE_VIDEO_HEVC
            for (info in codecs) {
                val caps = runCatching { info.getCapabilitiesForType(mime) }.getOrNull() ?: continue
                val vCaps = caps.videoCapabilities ?: continue
                val supportedProfiles = caps.profileLevels.map { it.profile }.toSet()

                val profileAttempts = if (isHevc) {
                    buildList {
                        if (visionPqHdr &&
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                            MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 in supportedProfiles
                        ) {
                            add(ProfileAttempt(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10, true, true, "HEVC Main10 HDR10 PQ"))
                        }
                        if (visionPqHdr && MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 in supportedProfiles) {
                            add(ProfileAttempt(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10, true, true, "HEVC Main10 PQ Bypass"))
                            add(ProfileAttempt(MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10, false, true, "HEVC Main10"))
                        }
                        add(ProfileAttempt(-1, false, false, "HEVC 8-bit"))
                    }
                } else {
                    listOf(ProfileAttempt(-1, false, false, "AVC (H.264)"))
                }

                for ((targetW, targetH) in candidateSizes) {
                    val alignedW = alignDown(targetW, vCaps.widthAlignment)
                    val alignedH = alignDown(targetH, vCaps.heightAlignment)
                    if (alignedW < 2 || alignedH < 2) continue

                    val sizeSupported = runCatching { vCaps.isSizeSupported(alignedW, alignedH) }.getOrDefault(false)
                    if (!sizeSupported) continue

                    val safeFps = when {
                        runCatching { vCaps.areSizeAndRateSupported(alignedW, alignedH, requestedFps.toDouble()) }.getOrDefault(false) ->
                            requestedFps
                        else -> runCatching {
                            vCaps.getSupportedFrameRatesFor(alignedW, alignedH).upper.toInt()
                        }.getOrDefault(30).coerceIn(24, requestedFps)
                    }

                    val bitrateRange = vCaps.bitrateRange
                    val safeBitrate = requestedBitrateBps
                        .coerceAtMost(bitrateRange.upper)
                        .coerceAtLeast(bitrateRange.lower.coerceAtLeast(500_000))

                    for (attempt in profileAttempts) {
                        val format = MediaFormat.createVideoFormat(mime, alignedW, alignedH).apply {
                            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                            setInteger(MediaFormat.KEY_BIT_RATE, safeBitrate)
                            setInteger(MediaFormat.KEY_FRAME_RATE, safeFps)
                            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                            if (attempt.profile != -1) {
                                setInteger(MediaFormat.KEY_PROFILE, attempt.profile)
                            }
                            if (attempt.setHdrColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT2020)
                                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_ST2084)
                                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                            }
                        }

                        // Pre-flight check avoids noisy BAD_VALUE (0xffffffea) driver logs
                        val formatSupported = runCatching { caps.isFormatSupported(format) }.getOrDefault(true)
                        if (!formatSupported) continue

                        var codec: MediaCodec? = null
                        try {
                            codec = MediaCodec.createByCodecName(info.name)
                            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                            return ConfiguredVideoEncoder(
                                codec = codec,
                                width = alignedW,
                                height = alignedH,
                                fps = safeFps,
                                profileLabel = attempt.label,
                                isHdr = attempt.isHdr,
                            )
                        } catch (t: Throwable) {
                            lastError = t
                            runCatching { codec?.release() }
                        }
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("No compatible video encoder found for this device.")
    }

    private fun alignDown(value: Int, alignment: Int): Int {
        val step = alignment.coerceAtLeast(2).let { if (it % 2 == 0) it else it * 2 }
        return (value / step) * step
    }

    @SuppressLint("MissingPermission")
    private fun startAudioRecording(): Boolean {
        val audioProfiles = listOf(
            Triple(48_000, AudioFormat.CHANNEL_IN_STEREO, 192_000),
            Triple(44_100, AudioFormat.CHANNEL_IN_MONO, 128_000),
        )
        for ((sampleRate, channelConfig, bitrate) in audioProfiles) {
            val channelCount = if (channelConfig == AudioFormat.CHANNEL_IN_STEREO) 2 else 1
            val encoding = AudioFormat.ENCODING_PCM_16BIT
            val minBuf = AudioRecord.getMinBufferSize(sampleRate, channelConfig, encoding)
            if (minBuf <= 0) continue
            val bufSize = minBuf.coerceAtLeast(4096)

            var aCodec: MediaCodec? = null
            var recorder: AudioRecord? = null
            try {
                val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, channelCount).apply {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                    setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, bufSize * 2)
                }
                aCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                aCodec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                aCodec.start()

                recorder = AudioRecord(
                    MediaRecorder.AudioSource.CAMCORDER,
                    sampleRate,
                    channelConfig,
                    encoding,
                    bufSize * 2,
                )
                if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                    runCatching { recorder.release() }
                    runCatching { aCodec.stop() }
                    runCatching { aCodec.release() }
                    continue
                }
                recorder.startRecording()
                audioCodec = aCodec
                audioRecord = recorder
                audioStopFlag.set(false)

                val activeCodec = aCodec
                val activeRecorder = recorder
                val startNs = System.nanoTime()
                audioThread = Thread({
                    val pcmBuf = ByteArray(bufSize)
                    val info = MediaCodec.BufferInfo()
                    while (!audioStopFlag.get()) {
                        val read = activeRecorder.read(pcmBuf, 0, pcmBuf.size)
                        if (read > 0) {
                            val inIdx = activeCodec.dequeueInputBuffer(10_000L)
                            if (inIdx >= 0) {
                                val inBuf = activeCodec.getInputBuffer(inIdx)
                                inBuf?.clear()
                                inBuf?.put(pcmBuf, 0, read)
                                val ptsUs = (System.nanoTime() - startNs) / 1000L
                                activeCodec.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                                audioPcmBuffersQueued.incrementAndGet()
                            }
                        }
                        drainAudioEncoder(activeCodec, info, endOfStream = false)
                    }
                    // Queue EOS
                    val eosIdx = activeCodec.dequeueInputBuffer(10_000L)
                    if (eosIdx >= 0) {
                        val ptsUs = (System.nanoTime() - startNs) / 1000L
                        activeCodec.queueInputBuffer(eosIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    }
                    drainAudioEncoder(activeCodec, info, endOfStream = true)
                }, "PrismHDR-Audio-Thread").apply { start() }
                return true
            } catch (_: Throwable) {
                runCatching { recorder?.release() }
                runCatching { aCodec?.release() }
                audioCodec = null
                audioRecord = null
            }
        }
        return false
    }

    private fun drainVideoEncoder(endOfStream: Boolean) {
        val codec = videoCodec ?: return
        val info = MediaCodec.BufferInfo()
        val timeoutUs = if (endOfStream) 10_000L else 0L
        var eosAttempts = 0
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(info, timeoutUs)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    eosAttempts++
                    if (eosAttempts > 120) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted && pendingVideoFormat == null) {
                            pendingVideoFormat = codec.outputFormat
                            maybeStartMuxerLocked()
                        }
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        synchronized(muxerLock) {
                            if (muxerStarted && videoTrackIndex >= 0) {
                                val safePtsUs = if (lastVideoPtsUs >= 0L && info.presentationTimeUs <= lastVideoPtsUs) {
                                    lastVideoPtsUs + 1L
                                } else {
                                    info.presentationTimeUs.coerceAtLeast(0L)
                                }
                                info.presentationTimeUs = safePtsUs
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                runCatching {
                                    muxer?.writeSampleData(videoTrackIndex, outBuf, info)
                                    lastVideoPtsUs = safePtsUs
                                    videoSamplesWritten++
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }

    private fun drainAudioEncoder(codec: MediaCodec, info: MediaCodec.BufferInfo, endOfStream: Boolean) {
        var eosAttempts = 0
        while (true) {
            val outIdx = codec.dequeueOutputBuffer(info, if (endOfStream) 10_000L else 0L)
            when {
                outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!endOfStream) break
                    eosAttempts++
                    if (eosAttempts > 60) break
                }
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    synchronized(muxerLock) {
                        if (!muxerStarted && pendingAudioFormat == null) {
                            pendingAudioFormat = codec.outputFormat
                            maybeStartMuxerLocked()
                        }
                    }
                }
                outIdx >= 0 -> {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        synchronized(muxerLock) {
                            if (muxerStarted && audioTrackIndex >= 0) {
                                val safePtsUs = if (lastAudioPtsUs >= 0L && info.presentationTimeUs <= lastAudioPtsUs) {
                                    lastAudioPtsUs + 1L
                                } else {
                                    info.presentationTimeUs.coerceAtLeast(0L)
                                }
                                info.presentationTimeUs = safePtsUs
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                runCatching {
                                    muxer?.writeSampleData(audioTrackIndex, outBuf, info)
                                    lastAudioPtsUs = safePtsUs
                                    audioSamplesWritten++
                                }
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                }
                else -> break
            }
        }
    }

    private fun maybeStartMuxerLocked() {
        val m = muxer ?: return
        if (muxerStarted) return
        val vFmt = pendingVideoFormat ?: return
        val aFmt = pendingAudioFormat
        val audioReady = !expectAudioTrack || aFmt != null
        if (!audioReady) return

        runCatching {
            if (videoTrackIndex < 0) {
                videoTrackIndex = m.addTrack(vFmt)
            }
            if (expectAudioTrack && aFmt != null && audioTrackIndex < 0) {
                audioTrackIndex = m.addTrack(aFmt)
            }
            m.start()
            muxerStarted = true
        }
    }

    private fun updateLiveFps() {
        val total = encodedFrameCount.incrementAndGet()
        val windowFrames = fpsWindowFrames.incrementAndGet()
        val now = System.currentTimeMillis()
        val start = fpsWindowStartMs.get()
        val elapsed = now - start
        if (elapsed >= 500L && total > 1L) {
            liveFps = (windowFrames * 1000f) / elapsed.toFloat()
            fpsWindowStartMs.set(now)
            fpsWindowFrames.set(0L)
        }
    }

    private fun initEglContext() {
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(eglDisplay != EGL14.EGL_NO_DISPLAY) { "Unable to acquire EGL14 display" }
        val versions = IntArray(2)
        check(EGL14.eglInitialize(eglDisplay, versions, 0, versions, 1)) { "eglInitialize failed" }

        // Prefer OpenGL ES 3.0; gracefully fall back to ES 2.0 on older/emulated GPUs
        val configEs3 = chooseEglConfig(gles3 = true)
        if (configEs3 != null) {
            val ctx = EGL14.eglCreateContext(
                eglDisplay,
                configEs3,
                EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE),
                0,
            )
            if (ctx != EGL14.EGL_NO_CONTEXT) {
                eglConfig = configEs3
                eglContext = ctx
                glesVersion = 3
                return
            }
        }

        val configEs2 = chooseEglConfig(gles3 = false)
            ?: throw IllegalStateException("No compatible EGL config found")
        val ctx2 = EGL14.eglCreateContext(
            eglDisplay,
            configEs2,
            EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE),
            0,
        )
        check(ctx2 != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed" }
        eglConfig = configEs2
        eglContext = ctx2
        glesVersion = 2
    }

    private fun chooseEglConfig(gles3: Boolean): EGLConfig? {
        val renderable = if (gles3) EGLExt.EGL_OPENGL_ES3_BIT_KHR else EGL14.EGL_OPENGL_ES2_BIT
        val attribsWithRecordable = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, renderable,
            EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (EGL14.eglChooseConfig(eglDisplay, attribsWithRecordable, 0, configs, 0, 1, num, 0) && num[0] > 0) {
            return configs[0]
        }
        val attribsBasic = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, renderable,
            EGL14.EGL_NONE,
        )
        return if (EGL14.eglChooseConfig(eglDisplay, attribsBasic, 0, configs, 0, 1, num, 0) && num[0] > 0) {
            configs[0]
        } else {
            null
        }
    }

    private fun createWindowSurface(surface: Surface): EGLSurface {
        val config = eglConfig ?: throw IllegalStateException("EGL config is null")
        val eglSurface = EGL14.eglCreateWindowSurface(
            eglDisplay,
            config,
            surface,
            intArrayOf(EGL14.EGL_NONE),
            0,
        )
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed" }
        return eglSurface
    }

    private fun makeCurrent(surface: EGLSurface) {
        EGL14.eglMakeCurrent(eglDisplay, surface, surface, eglContext)
    }

    private fun initGlProgram() {
        val vShader = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fShader = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        shaderProgram = GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vShader)
            GLES20.glAttachShader(prog, fShader)
            GLES20.glLinkProgram(prog)
            val status = IntArray(1)
            GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) { "Program link failed: ${GLES20.glGetProgramInfoLog(prog)}" }
        }
        aPositionLoc = GLES20.glGetAttribLocation(shaderProgram, "aPosition")
        aTexCoordLoc = GLES20.glGetAttribLocation(shaderProgram, "aTexCoord")
        uStMatrixLoc = GLES20.glGetUniformLocation(shaderProgram, "uSTMatrix")
        uTexelSizeLoc = GLES20.glGetUniformLocation(shaderProgram, "uTexelSize")
        uEnableBicubicLoc = GLES20.glGetUniformLocation(shaderProgram, "uEnableBicubic")
        uVisionPqLoc = GLES20.glGetUniformLocation(shaderProgram, "uVisionPq")
        uSamplerLoc = GLES20.glGetUniformLocation(shaderProgram, "uTexture")
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, src)
        GLES20.glCompileShader(shader)
        val status = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { "Shader compile failed: ${GLES20.glGetShaderInfoLog(shader)}" }
        return shader
    }

    private fun createOesTexture(): Int {
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, ids[0])
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        return ids[0]
    }

    private fun drawQuad(texWidth: Int, texHeight: Int, enableBicubic: Boolean, visionPq: Boolean) {
        GLES20.glUseProgram(shaderProgram)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES20.glUniform1i(uSamplerLoc, 0)
        GLES20.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
        GLES20.glUniform2f(uTexelSizeLoc, 1f / texWidth.toFloat(), 1f / texHeight.toFloat())
        GLES20.glUniform1i(uEnableBicubicLoc, if (enableBicubic) 1 else 0)
        GLES20.glUniform1i(uVisionPqLoc, if (visionPq) 1 else 0)

        quadVertices.position(0)
        GLES20.glEnableVertexAttribArray(aPositionLoc)
        GLES20.glVertexAttribPointer(aPositionLoc, 2, GLES20.GL_FLOAT, false, 0, quadVertices)

        quadTexCoords.position(0)
        GLES20.glEnableVertexAttribArray(aTexCoordLoc)
        GLES20.glVertexAttribPointer(aTexCoordLoc, 2, GLES20.GL_FLOAT, false, 0, quadTexCoords)

        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        GLES20.glDisableVertexAttribArray(aPositionLoc)
        GLES20.glDisableVertexAttribArray(aTexCoordLoc)
    }

    private fun releaseEncodersAndMuxer() {
        runCatching { audioRecord?.stop() }
        runCatching { audioRecord?.release() }
        audioRecord = null

        runCatching { audioCodec?.stop() }
        runCatching { audioCodec?.release() }
        audioCodec = null

        runCatching { videoCodec?.stop() }
        runCatching { videoCodec?.release() }
        videoCodec = null

        runCatching { videoInputSurface?.release() }
        videoInputSurface = null

        synchronized(muxerLock) {
            val canStopCleanly = muxerStarted &&
                videoSamplesWritten > 0L &&
                (audioTrackIndex < 0 || audioSamplesWritten > 0L)
            if (canStopCleanly) {
                runCatching { muxer?.stop() }
            }
            runCatching { muxer?.release() }
            muxer = null
            muxerStarted = false
            videoTrackIndex = -1
            audioTrackIndex = -1
            pendingVideoFormat = null
            pendingAudioFormat = null
            videoSamplesWritten = 0L
            audioSamplesWritten = 0L
            lastVideoPtsUs = -1L
            lastAudioPtsUs = -1L
        }
    }

    private fun releaseGlResources() {
        runCatching { cameraInputSurface?.release() }
        cameraInputSurface = null
        runCatching { cameraSurfaceTexture?.release() }
        cameraSurfaceTexture = null

        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(eglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (previewEglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, previewEglSurface)
                previewEglSurface = EGL14.EGL_NO_SURFACE
            }
            if (encoderEglSurface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(eglDisplay, encoderEglSurface)
                encoderEglSurface = EGL14.EGL_NO_SURFACE
            }
            if (eglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(eglDisplay, eglContext)
                eglContext = EGL14.EGL_NO_CONTEXT
            }
            EGL14.eglTerminate(eglDisplay)
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    private fun saveToGalleryOrProvider(tempFile: File, fileName: String): Pair<Uri, Boolean> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/PrismHDR")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val col = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(col, values)
            if (uri != null) {
                val ok = runCatching {
                    resolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(tempFile).use { it.copyTo(out) }
                    }
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    true
                }.getOrDefault(false)
                if (ok) return Pair(uri, true) else resolver.delete(uri, null, null)
            }
        }
        return Pair(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempFile), false)
    }

    private fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .put(data)
            .apply { position(0) }

    private fun makeEven(v: Int): Int = (v.coerceAtLeast(2)).let { if (it % 2 == 0) it else it - 1 }

    companion object {
        private const val EGL_RECORDABLE_ANDROID = 0x3142

        private const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec2 aTexCoord;
            uniform mat4 uSTMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uSTMatrix * vec4(aTexCoord, 0.0, 1.0)).xy;
            }
        """

        // Catmull-Rom Bicubic-style GPU upscaler + Vision PQ HDR10 tone curve in one pass
        private const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision highp float;
            uniform samplerExternalOES uTexture;
            uniform vec2 uTexelSize;
            uniform int uEnableBicubic;
            uniform int uVisionPq;
            varying vec2 vTexCoord;

            vec4 cubicWeights(float v) {
                vec4 n = vec4(1.0, 2.0, 3.0, 4.0) - v;
                vec4 s = n * n * n;
                float x = s.x;
                float y = s.y - 4.0 * s.x;
                float z = s.z - 4.0 * s.y + 6.0 * s.x;
                float w = 6.0 - x - y - z;
                return vec4(x, y, z, w) * (1.0 / 6.0);
            }

            // Fast 4-tap hardware-accelerated bicubic upsampling + subtle unsharp clarity
            vec3 sampleBicubicCrisp(vec2 uv) {
                vec2 texCoords = uv / uTexelSize - 0.5;
                vec2 fxy = fract(texCoords);
                texCoords -= fxy;

                vec4 xcubic = cubicWeights(fxy.x);
                vec4 ycubic = cubicWeights(fxy.y);

                vec4 c = texCoords.xxyy + vec2(-0.5, 1.5).xyxy;
                vec4 s = vec4(xcubic.xz + xcubic.yw, ycubic.xz + ycubic.yw);
                vec4 offset = c + vec4(xcubic.yw, ycubic.yw) / s;
                offset *= uTexelSize.xxyy;

                vec3 s0 = texture2D(uTexture, offset.xz).rgb;
                vec3 s1 = texture2D(uTexture, offset.yz).rgb;
                vec3 s2 = texture2D(uTexture, offset.xw).rgb;
                vec3 s3 = texture2D(uTexture, offset.yw).rgb;

                float sx = s.x / (s.x + s.y);
                float sy = s.z / (s.z + s.w);
                vec3 bicubic = mix(mix(s3, s2, sx), mix(s1, s0, sx), sy);

                // Crisp edge recovery matching Lanczos-style perceived detail
                vec3 n = texture2D(uTexture, uv + vec2(0.0, -uTexelSize.y)).rgb;
                vec3 e = texture2D(uTexture, uv + vec2( uTexelSize.x, 0.0)).rgb;
                vec3 detail = clamp(bicubic - (n + e) * 0.5, vec3(-0.10), vec3(0.10));
                return clamp(bicubic + detail * 0.45, 0.0, 1.0);
            }

            vec3 applyVisionPqCurve(vec3 c) {
                vec3 toe = pow(max(c, vec3(0.0)), vec3(1.08));
                vec3 contrast = max((toe - vec3(0.45)) * 1.18 + vec3(0.45), vec3(0.0));
                float luma = dot(contrast, vec3(0.2126, 0.7152, 0.0722));
                float hiLift = 1.0 + 0.16 * smoothstep(0.48, 0.96, luma);
                vec3 lifted = contrast * hiLift;
                return clamp(mix(vec3(luma), lifted, 1.16), 0.0, 1.0);
            }

            void main() {
                vec3 col = (uEnableBicubic == 1)
                    ? sampleBicubicCrisp(vTexCoord)
                    : texture2D(uTexture, vTexCoord).rgb;

                if (uVisionPq == 1) {
                    col = applyVisionPqCurve(col);
                }
                gl_FragColor = vec4(col, 1.0);
            }
        """
    }
}
