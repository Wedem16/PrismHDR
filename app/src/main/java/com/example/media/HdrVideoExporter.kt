package com.example.media

import android.content.ContentValues
import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.example.data.ColorGradeSettings
import com.example.data.DeviceHdrCapabilities
import com.example.data.HdrProfile
import com.example.data.OutputCodec
import com.example.data.OutputResolution
import com.example.data.VideoMetadata
import java.io.File
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExportCallbackResult(
    val outputUriString: String,
    val fileName: String,
    val outputSizeBytes: Long,
    val usedTrueHdrPath: Boolean,
    val encoderNote: String,
)

@UnstableApi
class HdrVideoExporter(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTransformer: Transformer? = null
    private var progressRunnable: Runnable? = null
    private var activeTempFile: File? = null

    fun startExport(
        metadata: VideoMetadata,
        profile: HdrProfile,
        settings: ColorGradeSettings,
        capabilities: DeviceHdrCapabilities,
        onProgress: (percent: Int, elapsedMs: Long, stageLabel: String) -> Unit,
        onSuccess: (ExportCallbackResult) -> Unit,
        onError: (message: String, detail: String?) -> Unit,
    ) {
        cancel()

        val startTimeMs = System.currentTimeMillis()
        val useHevc = settings.codec == OutputCodec.HEVC_H265 && capabilities.supportsHevcEncoder
        val mimeType = if (useHevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264
        val targetTrueHdr = (settings.prefer10BitHdr || settings.visionPqBypass) &&
            useHevc &&
            capabilities.canAttemptTrueHdrExport &&
            metadata.isAlreadyHdr

        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseName = metadata.displayName
            .substringBeforeLast('.')
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .take(28)
            .ifBlank { "Clip" }
        val fpsTag = settings.outputFps.fpsValue?.let { "_${it}fps" } ?: ""
        val fileName = "${baseName}_${profile.id}${fpsTag}_$timestamp.mp4"

        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val tempOutputFile = File(exportDir, fileName)
        if (tempOutputFile.exists()) tempOutputFile.delete()
        activeTempFile = tempOutputFile

        val fpsLabel = settings.outputFps.fpsValue?.let { " · ${it}fps" } ?: ""
        val encoderNote = when {
            targetTrueHdr && settings.visionPqBypass && !capabilities.supportsDolbyVisionEncoder ->
                "Vision PQ Bypass via 10-bit HEVC HDR (${capabilities.hevcEncoderName})$fpsLabel"
            targetTrueHdr ->
                "Hardware 10-bit HEVC HDR mastering (${capabilities.hevcEncoderName})$fpsLabel"
            useHevc && settings.visionPqBypass && capabilities.canAttemptTrueHdrExport ->
                "Vision PQ Bypass · HDR10+ encoder ready (SDR source → PQ master)$fpsLabel"
            useHevc ->
                "HEVC H.265 cinema-graded master (${profile.colorSpaceLabel} look)$fpsLabel"
            else ->
                "H.264 AVC high-bitrate cinema-graded master$fpsLabel"
        }

        val shouldKeepHdr = (settings.prefer10BitHdr || settings.visionPqBypass) && metadata.isAlreadyHdr
        runTransformerAttempt(
            sourceUri = Uri.parse(metadata.uriString),
            outputFile = tempOutputFile,
            fileName = fileName,
            metadata = metadata,
            profile = profile,
            settings = settings,
            targetMime = mimeType,
            hdrMode = if (shouldKeepHdr) {
                Composition.HDR_MODE_KEEP_HDR
            } else {
                Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL
            },
            allowFallbackToAvc = useHevc,
            usedTrueHdrPath = targetTrueHdr ||
                (useHevc && capabilities.supportsHevcHdr10Encoder && (settings.prefer10BitHdr || settings.visionPqBypass)),
            encoderNote = encoderNote,
            startTimeMs = startTimeMs,
            onProgress = onProgress,
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    private fun runTransformerAttempt(
        sourceUri: Uri,
        outputFile: File,
        fileName: String,
        metadata: VideoMetadata,
        profile: HdrProfile,
        settings: ColorGradeSettings,
        targetMime: String,
        hdrMode: Int,
        allowFallbackToAvc: Boolean,
        usedTrueHdrPath: Boolean,
        encoderNote: String,
        startTimeMs: Long,
        onProgress: (percent: Int, elapsedMs: Long, stageLabel: String) -> Unit,
        onSuccess: (ExportCallbackResult) -> Unit,
        onError: (message: String, detail: String?) -> Unit,
    ) {
        val effectsList = mutableListOf<Effect>()
        settings.resolution.maxShortSide?.let { maxShort ->
            val currentShort = minOf(metadata.width, metadata.height)
            if (currentShort > maxShort || currentShort == 0) {
                effectsList.add(Presentation.createForHeight(maxShort))
            }
        }
        settings.outputFps.fpsValue?.let { targetFps ->
            if (metadata.frameRate > targetFps + 1f) {
                effectsList.add(FrameDropEffect.createDefaultFrameDropEffect(targetFps.toFloat()))
            }
        }
        effectsList.add(HdrToneCurveEffect(profile = profile, settings = settings))

        val mediaItem = MediaItem.fromUri(sourceUri)
        val editedMediaItem = EditedMediaItem.Builder(mediaItem)
            .setRemoveAudio(!settings.keepAudio)
            .setEffects(Effects(/* audioProcessors = */ emptyList(), /* videoEffects = */ effectsList))
            .build()

        val sequence = EditedMediaItemSequence.withAudioAndVideoFrom(listOf(editedMediaItem))
        val composition = Composition.Builder(sequence)
            .setHdrMode(hdrMode)
            .build()

        val targetBitrate = chooseTargetBitrate(metadata, settings.resolution, targetMime)
        val encoderSettings = VideoEncoderSettings.Builder()
            .setBitrate(targetBitrate)
            .build()
        val encoderFactory = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(encoderSettings)
            .setEnableFallback(true)
            .build()

        val stageLabel = when {
            targetMime == MimeTypes.VIDEO_H265 && hdrMode == Composition.HDR_MODE_KEEP_HDR ->
                "Encoding 10-bit HEVC HDR..."
            targetMime == MimeTypes.VIDEO_H265 ->
                "Mastering HEVC ${profile.title}..."
            else ->
                "Mastering H.264 ${profile.title}..."
        }

        val listener = object : Transformer.Listener {
            override fun onCompleted(composition: Composition, result: ExportResult) {
                stopProgressPolling()
                activeTransformer = null
                onProgress(98, System.currentTimeMillis() - startTimeMs, "Saving to Movies/PrismHDR...")
                val savedUri = saveToGalleryOrProvider(outputFile, fileName)
                val finalSize = outputFile.length().coerceAtLeast(result.fileSizeBytes.coerceAtLeast(0L))
                val actualUsedHdr = usedTrueHdrPath &&
                    result.videoEncoderName?.contains("hevc", ignoreCase = true) == true
                onSuccess(
                    ExportCallbackResult(
                        outputUriString = savedUri.toString(),
                        fileName = fileName,
                        outputSizeBytes = finalSize,
                        usedTrueHdrPath = actualUsedHdr,
                        encoderNote = if (!result.videoEncoderName.isNullOrBlank()) {
                            "$encoderNote · ${result.videoEncoderName}"
                        } else {
                            encoderNote
                        },
                    ),
                )
            }

            override fun onError(
                composition: Composition,
                result: ExportResult,
                exception: ExportException,
            ) {
                stopProgressPolling()
                activeTransformer = null
                if (allowFallbackToAvc) {
                    if (outputFile.exists()) outputFile.delete()
                    onProgress(4, System.currentTimeMillis() - startTimeMs, "Retrying with H.264 compatible encoder...")
                    runTransformerAttempt(
                        sourceUri = sourceUri,
                        outputFile = outputFile,
                        fileName = fileName,
                        metadata = metadata,
                        profile = profile,
                        settings = settings,
                        targetMime = MimeTypes.VIDEO_H264,
                        hdrMode = Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL,
                        allowFallbackToAvc = false,
                        usedTrueHdrPath = false,
                        encoderNote = "Fallback H.264 high-bitrate cinema grade (${profile.title})",
                        startTimeMs = startTimeMs,
                        onProgress = onProgress,
                        onSuccess = onSuccess,
                        onError = onError,
                    )
                } else {
                    if (outputFile.exists()) outputFile.delete()
                    onError(
                        exception.message ?: "Unable to export video on this device encoder.",
                        "Error code: ${exception.errorCodeName}",
                    )
                }
            }
        }

        val transformer = Transformer.Builder(context)
            .setVideoMimeType(targetMime)
            .setEncoderFactory(encoderFactory)
            .addListener(listener)
            .build()

        activeTransformer = transformer

        try {
            transformer.start(composition, outputFile.absolutePath)
            startProgressPolling(transformer, startTimeMs, stageLabel, onProgress)
        } catch (t: Throwable) {
            stopProgressPolling()
            activeTransformer = null
            onError(
                t.message ?: "Failed to start Media3 Transformer.",
                t::class.java.simpleName,
            )
        }
    }

    private fun startProgressPolling(
        transformer: Transformer,
        startTimeMs: Long,
        stageLabel: String,
        onProgress: (percent: Int, elapsedMs: Long, stageLabel: String) -> Unit,
    ) {
        val progressHolder = ProgressHolder()
        val runnable = object : Runnable {
            override fun run() {
                val state = transformer.getProgress(progressHolder)
                val elapsed = System.currentTimeMillis() - startTimeMs
                when (state) {
                    Transformer.PROGRESS_STATE_AVAILABLE -> {
                        onProgress(progressHolder.progress.coerceIn(0, 99), elapsed, stageLabel)
                        mainHandler.postDelayed(this, 180L)
                    }
                    Transformer.PROGRESS_STATE_WAITING_FOR_AVAILABILITY -> {
                        onProgress(2, elapsed, "Initializing hardware encoder...")
                        mainHandler.postDelayed(this, 220L)
                    }
                    else -> {
                        // Done or not started
                    }
                }
            }
        }
        progressRunnable = runnable
        mainHandler.post(runnable)
    }

    private fun stopProgressPolling() {
        progressRunnable?.let { mainHandler.removeCallbacks(it) }
        progressRunnable = null
    }

    fun cancel() {
        stopProgressPolling()
        activeTransformer?.cancel()
        activeTransformer = null
        activeTempFile?.let { if (it.exists()) it.delete() }
        activeTempFile = null
    }

    private fun chooseTargetBitrate(
        metadata: VideoMetadata,
        resolution: OutputResolution,
        mimeType: String,
    ): Int {
        val maxSide = resolution.maxShortSide?.let { it * 16 / 9 } ?: maxOf(metadata.width, metadata.height)
        val baseBps = when {
            maxSide >= 3800 -> 28_000_000
            maxSide >= 2500 -> 18_000_000
            maxSide >= 1900 -> 14_000_000
            else -> 8_000_000
        }
        return if (mimeType == MimeTypes.VIDEO_H265) baseBps else (baseBps * 1.25f).toInt()
    }

    private fun saveToGalleryOrProvider(tempFile: File, fileName: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(
                    MediaStore.Video.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_MOVIES}/PrismHDR",
                )
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val insertedUri = resolver.insert(collection, values)
            if (insertedUri != null) {
                val copied = runCatching {
                    resolver.openOutputStream(insertedUri)?.use { out ->
                        FileInputStream(tempFile).use { input ->
                            input.copyTo(out)
                        }
                    }
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(insertedUri, values, null, null)
                    true
                }.getOrDefault(false)
                if (copied) {
                    // Keep app playable even if user deletes temp cache
                    tempFile.delete()
                    return insertedUri
                } else {
                    resolver.delete(insertedUri, null, null)
                }
            }
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            tempFile,
        )
    }
}
