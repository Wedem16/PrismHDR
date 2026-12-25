package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.Display
import com.example.data.DeviceHdrCapabilities
import com.example.data.VideoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object DeviceHdrInspector {

    fun inspectHardwareCapabilities(context: Context): DeviceHdrCapabilities {
        val codecList = runCatching { MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos }
            .getOrDefault(emptyArray())

        var supportsHevcEncoder = false
        var supportsHevcMain10 = false
        var supportsHevcHdr10Encoder = false
        var supportsHevcHdr10PlusEncoder = false
        var supportsHevc4k30Encoder = false
        var supportsHevc4k60Encoder = false
        var maxHevcFrameRateAt4k = 0.0
        var supportsDolbyVisionDecoder = false
        var supportsDolbyVisionEncoder = false
        var maxHevcWidth = 0
        var maxHevcHeight = 0
        var hevcEncoderName = "Unavailable"
        var dolbyVisionDecoderName = "Not present"

        for (info in codecList) {
            for (type in info.supportedTypes) {
                when {
                    type.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, ignoreCase = true) && info.isEncoder -> {
                        val caps = runCatching { info.getCapabilitiesForType(type) }.getOrNull() ?: continue
                        val isPreferredHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            info.isHardwareAccelerated
                        } else {
                            !info.name.contains("OMX.google", ignoreCase = true) &&
                                !info.name.contains("c2.android", ignoreCase = true)
                        }

                        if (!supportsHevcEncoder || isPreferredHardware) {
                            supportsHevcEncoder = true
                            if (hevcEncoderName == "Unavailable" || isPreferredHardware) {
                                hevcEncoderName = info.name
                            }
                        }

                        caps.videoCapabilities?.let { vCaps ->
                            val w = vCaps.supportedWidths.upper
                            val h = vCaps.supportedHeights.upper
                            if (w * h > maxHevcWidth * maxHevcHeight) {
                                maxHevcWidth = w
                                maxHevcHeight = h
                            }
                            if (vCaps.isSizeSupported(3840, 2160)) {
                                if (vCaps.areSizeAndRateSupported(3840, 2160, 30.0)) {
                                    supportsHevc4k30Encoder = true
                                }
                                if (vCaps.areSizeAndRateSupported(3840, 2160, 60.0)) {
                                    supportsHevc4k60Encoder = true
                                }
                                val rateUpper = runCatching {
                                    vCaps.getSupportedFrameRatesFor(3840, 2160).upper
                                }.getOrDefault(0.0)
                                if (rateUpper > maxHevcFrameRateAt4k) {
                                    maxHevcFrameRateAt4k = rateUpper
                                }
                            } else if (w >= 3840 && h >= 2160) {
                                // Some HALs declare square bounds (e.g. 3840x3840) where size/rate helper varies.
                                supportsHevc4k30Encoder = true
                                supportsHevc4k60Encoder = supportsHevc4k60Encoder ||
                                    runCatching { vCaps.areSizeAndRateSupported(3840, 2160, 60.0) }.getOrDefault(false)
                            }
                        }

                        for (profileLevel in caps.profileLevels) {
                            when (profileLevel.profile) {
                                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 -> {
                                    supportsHevcMain10 = true
                                }
                                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 -> {
                                    supportsHevcMain10 = true
                                    supportsHevcHdr10Encoder = true
                                }
                                MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus -> {
                                    supportsHevcMain10 = true
                                    supportsHevcHdr10Encoder = true
                                    supportsHevcHdr10PlusEncoder = true
                                }
                            }
                        }
                    }

                    type.equals(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION, ignoreCase = true) -> {
                        if (info.isEncoder) {
                            supportsDolbyVisionEncoder = true
                        } else {
                            supportsDolbyVisionDecoder = true
                            dolbyVisionDecoderName = info.name
                        }
                    }
                }
            }
        }

        val displayManager = context.getSystemService(DisplayManager::class.java)
        val defaultDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val hdrCaps = defaultDisplay?.hdrCapabilities

        var displayHdr10 = false
        var displayHdr10Plus = false
        var displayHlg = false
        var displayDv = false
        var maxLuminance = 0f

        if (hdrCaps != null) {
            maxLuminance = hdrCaps.desiredMaxLuminance
            val supportedTypes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                defaultDisplay.mode.supportedHdrTypes
            } else {
                @Suppress("DEPRECATION")
                hdrCaps.supportedHdrTypes
            }
            for (hdrType in supportedTypes) {
                when (hdrType) {
                    Display.HdrCapabilities.HDR_TYPE_HDR10 -> displayHdr10 = true
                    Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> displayHdr10Plus = true
                    Display.HdrCapabilities.HDR_TYPE_HLG -> displayHlg = true
                    Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> displayDv = true
                }
            }
        }

        return DeviceHdrCapabilities(
            supportsHevcEncoder = supportsHevcEncoder,
            supportsHevcMain10 = supportsHevcMain10,
            supportsHevcHdr10Encoder = supportsHevcHdr10Encoder,
            supportsHevcHdr10PlusEncoder = supportsHevcHdr10PlusEncoder,
            supportsHevc4k30Encoder = supportsHevc4k30Encoder,
            supportsHevc4k60Encoder = supportsHevc4k60Encoder,
            maxHevcFrameRateAt4k = maxHevcFrameRateAt4k,
            supportsDolbyVisionDecoder = supportsDolbyVisionDecoder,
            supportsDolbyVisionEncoder = supportsDolbyVisionEncoder,
            displaySupportsHdr10 = displayHdr10,
            displaySupportsHdr10Plus = displayHdr10Plus,
            displaySupportsHlg = displayHlg,
            displaySupportsDolbyVision = displayDv,
            displayMaxLuminanceNits = maxLuminance,
            maxHevcWidth = maxHevcWidth,
            maxHevcHeight = maxHevcHeight,
            apiLevel = Build.VERSION.SDK_INT,
            hevcEncoderName = hevcEncoderName,
            dolbyVisionDecoderName = dolbyVisionDecoderName,
        )
    }

    suspend fun inspectVideo(context: Context, uri: Uri): VideoMetadata =
        withContext(Dispatchers.IO) {
            val displayName = queryDisplayName(context, uri)
            val sizeBytes = queryFileSize(context, uri)

            var durationMs = 0L
            var width = 0
            var height = 0
            var rotation = 0
            var bitrateBps = 0L
            var mimeType = "video/mp4"

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toLongOrNull() ?: 0L
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    ?: "video/mp4"
            } catch (_: Exception) {
                // Continue to MediaExtractor fallback below.
            } finally {
                runCatching { retriever.release() }
            }

            if (rotation == 90 || rotation == 270) {
                val tmp = width
                width = height
                height = tmp
            }

            var frameRate = 30f
            var trackMime = mimeType
            var colorStandard = -1
            var colorTransfer = -1
            var colorRange = -1

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(context, uri, null)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/")) {
                        trackMime = mime
                        if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            frameRate = runCatching {
                                format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                            }.getOrElse {
                                runCatching { format.getFloat(MediaFormat.KEY_FRAME_RATE) }.getOrDefault(30f)
                            }
                        }
                        if (format.containsKey(MediaFormat.KEY_COLOR_STANDARD)) {
                            colorStandard = format.getInteger(MediaFormat.KEY_COLOR_STANDARD)
                        }
                        if (format.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                            colorTransfer = format.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                        }
                        if (format.containsKey(MediaFormat.KEY_COLOR_RANGE)) {
                            colorRange = format.getInteger(MediaFormat.KEY_COLOR_RANGE)
                        }
                        if (width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                            width = format.getInteger(MediaFormat.KEY_WIDTH)
                        }
                        if (height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                            height = format.getInteger(MediaFormat.KEY_HEIGHT)
                        }
                        break
                    }
                }
            } catch (_: Exception) {
                // Keep defaults from MediaMetadataRetriever.
            } finally {
                runCatching { extractor.release() }
            }

            val isDolbyVision = trackMime.equals(MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION, ignoreCase = true)
            val isHdrTransfer = colorTransfer == MediaFormat.COLOR_TRANSFER_ST2084 ||
                colorTransfer == MediaFormat.COLOR_TRANSFER_HLG
            val isAlreadyHdr = isDolbyVision ||
                isHdrTransfer ||
                colorStandard == MediaFormat.COLOR_STANDARD_BT2020

            VideoMetadata(
                uriString = uri.toString(),
                displayName = displayName,
                durationMs = durationMs,
                width = width,
                height = height,
                frameRate = frameRate.coerceAtLeast(1f),
                bitrateBps = bitrateBps,
                sizeBytes = sizeBytes,
                mimeType = trackMime,
                codecLabel = friendlyCodecLabel(trackMime),
                colorStandardLabel = friendlyColorStandard(colorStandard),
                colorTransferLabel = friendlyColorTransfer(colorTransfer, isDolbyVision),
                colorRangeLabel = friendlyColorRange(colorRange),
                isAlreadyHdr = isAlreadyHdr,
                isDolbyVision = isDolbyVision,
            )
        }

    suspend fun extractPreviewFrame(
        context: Context,
        uri: Uri,
        timeMs: Long,
        maxWidth: Int = 640,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val timeUs = (timeMs.coerceAtLeast(0L)) * 1000L
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    maxWidth,
                    maxWidth,
                )
            } else {
                retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } ?: retriever.getFrameAtTime(0L)

            if (raw != null && raw.width > maxWidth) {
                val scaledHeight = (raw.height.toFloat() / raw.width * maxWidth).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(raw, maxWidth, scaledHeight, true).also {
                    if (it != raw) raw.recycle()
                }
            } else {
                raw
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "video.mp4"
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        return cursor.getLong(idx)
                    }
                }
            }
        return 0L
    }

    private fun friendlyCodecLabel(mime: String): String = when (mime.lowercase()) {
        MediaFormat.MIMETYPE_VIDEO_DOLBY_VISION.lowercase() -> "Dolby Vision"
        MediaFormat.MIMETYPE_VIDEO_HEVC.lowercase() -> "HEVC (H.265)"
        MediaFormat.MIMETYPE_VIDEO_AVC.lowercase() -> "AVC (H.264)"
        MediaFormat.MIMETYPE_VIDEO_VP9.lowercase() -> "VP9"
        MediaFormat.MIMETYPE_VIDEO_AV1.lowercase() -> "AV1"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun friendlyColorStandard(standard: Int): String = when (standard) {
        MediaFormat.COLOR_STANDARD_BT2020 -> "BT.2020"
        MediaFormat.COLOR_STANDARD_BT709 -> "BT.709"
        MediaFormat.COLOR_STANDARD_BT601_NTSC,
        MediaFormat.COLOR_STANDARD_BT601_PAL -> "BT.601"
        else -> "BT.709 (Est.)"
    }

    private fun friendlyColorTransfer(transfer: Int, isDolbyVision: Boolean): String = when {
        isDolbyVision -> "Dolby Vision PQ"
        transfer == MediaFormat.COLOR_TRANSFER_ST2084 -> "ST 2084 PQ"
        transfer == MediaFormat.COLOR_TRANSFER_HLG -> "ARIB HLG"
        transfer == MediaFormat.COLOR_TRANSFER_SDR_VIDEO -> "SDR Gamma"
        transfer == MediaFormat.COLOR_TRANSFER_LINEAR -> "Linear"
        else -> "SDR Gamma"
    }

    private fun friendlyColorRange(range: Int): String = when (range) {
        MediaFormat.COLOR_RANGE_FULL -> "Full (0-255)"
        MediaFormat.COLOR_RANGE_LIMITED -> "Limited (16-235)"
        else -> "Limited"
    }
}
