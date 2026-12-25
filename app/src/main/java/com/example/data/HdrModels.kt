package com.example.data

import androidx.compose.runtime.Immutable

/**
 * Available HDR mastering profiles.
 * Note: Official Dolby Vision RPU metadata encoding requires proprietary licensed
 * hardware encoders; VISION_PQ models a Dolby-inspired cinema PQ tone curve paired
 * with true 10-bit HEVC HDR10/PQ output on capable devices.
 */
enum class HdrProfile(
    val id: String,
    val title: String,
    val badge: String,
    val colorSpaceLabel: String,
    val transferLabel: String,
    val description: String,
    val defaultSettings: ColorGradeSettings,
) {
    VISION_PQ(
        id = "vision_pq",
        title = "Vision PQ",
        badge = "PQ · 1000",
        colorSpaceLabel = "BT.2020",
        transferLabel = "ST 2084 PQ",
        description = "Dolby-inspired cinema tone curve with deep obsidian blacks and luminous specular peaks.",
        defaultSettings = ColorGradeSettings(
            exposureEv = 0.25f,
            contrast = 0.28f,
            highlights = 0.34f,
            shadows = -0.22f,
            saturation = 0.24f,
            warmth = 0.08f,
            gamutExpand = 0.55f,
            targetNits = 1000,
        ),
    ),
    HDR10_MASTER(
        id = "hdr10_master",
        title = "HDR10 Master",
        badge = "HDR10",
        colorSpaceLabel = "BT.2020",
        transferLabel = "ST 2084 PQ",
        description = "Balanced static HDR10 mastering profile with crisp highlights and wide-gamut fidelity.",
        defaultSettings = ColorGradeSettings(
            exposureEv = 0.18f,
            contrast = 0.20f,
            highlights = 0.26f,
            shadows = -0.14f,
            saturation = 0.18f,
            warmth = 0.03f,
            gamutExpand = 0.42f,
            targetNits = 1000,
        ),
    ),
    HLG_BROADCAST(
        id = "hlg_vivid",
        title = "HLG Vivid",
        badge = "HLG",
        colorSpaceLabel = "BT.2020",
        transferLabel = "ARIB HLG",
        description = "Hybrid Log-Gamma curve tuned for bright mobile displays and backward-compatible sharing.",
        defaultSettings = ColorGradeSettings(
            exposureEv = 0.32f,
            contrast = 0.14f,
            highlights = 0.22f,
            shadows = 0.08f,
            saturation = 0.20f,
            warmth = 0.0f,
            gamutExpand = 0.35f,
            targetNits = 800,
        ),
    ),
    VIVID_CINEMA(
        id = "vivid_cinema",
        title = "Vivid Cinema",
        badge = "WIDE",
        colorSpaceLabel = "DCI-P3",
        transferLabel = "Filmic Gamma",
        description = "Rich high-dynamic look engineered for crisp playback on both SDR and HDR displays.",
        defaultSettings = ColorGradeSettings(
            exposureEv = 0.12f,
            contrast = 0.24f,
            highlights = 0.18f,
            shadows = -0.18f,
            saturation = 0.30f,
            warmth = 0.12f,
            gamutExpand = 0.28f,
            targetNits = 600,
        ),
    ),
    ;

    companion object {
        fun fromId(id: String): HdrProfile =
            entries.firstOrNull { it.id == id } ?: VISION_PQ
    }
}

enum class OutputCodec(val label: String, val shortLabel: String) {
    HEVC_H265("HEVC (H.265 · Recommended)", "H.265"),
    AVC_H264("AVC (H.264 · Max Compatibility)", "H.264"),
}

enum class OutputResolution(val label: String, val shortLabel: String, val maxShortSide: Int?) {
    ORIGINAL("Original Resolution", "Source", null),
    HD_720("720p HD", "720p", 720),
    FHD_1080("1080p Full HD", "1080p", 1080),
    QHD_1440("2K QHD (Upscale)", "2K", 1440),
    UHD_4K("4K UHD (Upscale)", "4K", 2160),
}

enum class OutputFps(val label: String, val shortLabel: String, val fpsValue: Int?) {
    SOURCE("Source FPS", "Source", null),
    FPS_24("24 fps (Cinema)", "24 fps", 24),
    FPS_30("30 fps (Standard)", "30 fps", 30),
    FPS_60("60 fps (Smooth)", "60 fps", 60),
}

/**
 * Cinema Log input color-space / transfer curve transforms decoded mathematically
 * before applying HDR tone expansion, denoise, and mastering curves.
 */
enum class LogColorSpace(
    val id: String,
    val shortLabel: String,
    val brandLabel: String,
    val badge: String,
    val shaderIndex: Int,
    val description: String,
) {
    REC_709(
        id = "rec709",
        shortLabel = "Rec.709",
        brandLabel = "Standard",
        badge = "STD",
        shaderIndex = 0,
        description = "Standard SDR/HDR input. Bypasses Log curve decoding.",
    ),
    APPLE_LOG(
        id = "apple_log",
        shortLabel = "Apple Log",
        brandLabel = "iPhone Pro",
        badge = "APL",
        shaderIndex = 1,
        description = "Decodes Apple Log (iPhone 15/16 Pro) wide dynamic range into balanced linear scene light.",
    ),
    SAMSUNG_LOG(
        id = "samsung_log",
        shortLabel = "Samsung Log",
        brandLabel = "Galaxy S",
        badge = "SAM",
        shaderIndex = 2,
        description = "Decodes Samsung Log / APV flat footage with lifted shadow detail and clean highlights.",
    ),
    SONY_SLOG3(
        id = "slog3",
        shortLabel = "S-Log3",
        brandLabel = "Sony FX/α",
        badge = "SL3",
        shaderIndex = 3,
        description = "Official Sony S-Log3 / S-Gamut3.Cine logarithmic decode for cinema latitude.",
    ),
    CANON_CLOG2(
        id = "clog2",
        shortLabel = "C-Log2",
        brandLabel = "Canon Cinema",
        badge = "CL2",
        shaderIndex = 4,
        description = "Official Canon Log 2 inverse transfer curve retaining deep shadow texture.",
    ),
    PANASONIC_VLOG(
        id = "vlog",
        shortLabel = "V-Log",
        brandLabel = "Lumix",
        badge = "VLG",
        shaderIndex = 5,
        description = "Official Panasonic V-Log inverse decode tuned for natural skin tones.",
    ),
    DJI_DLOG_M(
        id = "dlog_m",
        shortLabel = "D-Log M",
        brandLabel = "DJI Pocket/Air",
        badge = "DLM",
        shaderIndex = 6,
        description = "Unpacks DJI D-Log M 10-bit drone and Osmo footage with crisp sky roll-off.",
    ),
    ARRI_LOGC3(
        id = "logc3",
        shortLabel = "LogC3",
        brandLabel = "ARRI EI 800",
        badge = "LC3",
        shaderIndex = 7,
        description = "Official ARRI LogC3 (EI 800) film-style decode with organic highlight shoulder.",
    ),
    ;

    val isLogInput: Boolean get() = this != REC_709
}

enum class MainTab(val labelResName: String) {
    STUDIO("Studio"),
    LIBRARY("Library"),
    DEVICE("Device"),
}

enum class PreviewMode {
    COMPARE,
    PLAYBACK,
}

@Immutable
data class ColorGradeSettings(
    val inputLog: LogColorSpace = LogColorSpace.REC_709,
    val logStrength: Float = 1.0f,     // 0.0 .. 1.0 Log decode blend
    val exposureEv: Float = 0.25f,     // -1.0 .. +1.0 EV
    val contrast: Float = 0.28f,       // -0.5 .. +0.6
    val highlights: Float = 0.34f,     // -0.5 .. +0.8
    val shadows: Float = -0.22f,       // -0.6 .. +0.6
    val saturation: Float = 0.24f,     // -0.5 .. +0.8
    val warmth: Float = 0.08f,         // -0.5 .. +0.5 (Temperature)
    val tint: Float = 0.0f,            // -0.5 .. +0.5 (Green <-> Magenta)
    val gamutExpand: Float = 0.55f,    // 0.0 .. 1.0
    val denoise: Float = 0.0f,         // 0.0 .. 1.0 (Bilateral luma/spatial denoise)
    val chromaDenoise: Float = 0.0f,   // 0.0 .. 1.0 (Shadow color-noise cleanup)
    val sharpness: Float = 0.28f,      // 0.0 .. 1.0 (Unsharp detail / 4K upscale clarity)
    val clarity: Float = 0.0f,         // -0.5 .. +1.0 (Midtone micro-contrast)
    val vignette: Float = 0.0f,        // 0.0 .. 1.0 (Optical edge falloff)
    val filmGrain: Float = 0.0f,       // 0.0 .. 1.0 (35mm organic grain)
    val matteFade: Float = 0.0f,       // 0.0 .. 0.6 (Soft lifted cinema blacks)
    val targetNits: Int = 1000,        // 400, 600, 800, 1000, 1200, 1600
    val codec: OutputCodec = OutputCodec.HEVC_H265,
    val resolution: OutputResolution = OutputResolution.ORIGINAL,
    val outputFps: OutputFps = OutputFps.SOURCE,
    val keepAudio: Boolean = true,
    val prefer10BitHdr: Boolean = true,
    val visionPqBypass: Boolean = true,
)

@Immutable
data class AppearanceSettings(
    val themeMode: com.example.ui.theme.AppThemeMode = com.example.ui.theme.AppThemeMode.DARK,
    val backgroundStyle: com.example.ui.theme.AppBackgroundStyle = com.example.ui.theme.AppBackgroundStyle.STUDIO_GLOW,
    val customBackgroundUri: String? = null,
    val backgroundOpacity: Float = 0.38f,
)

@Immutable
data class VideoMetadata(
    val uriString: String,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val frameRate: Float,
    val bitrateBps: Long,
    val sizeBytes: Long,
    val mimeType: String,
    val codecLabel: String,
    val colorStandardLabel: String,
    val colorTransferLabel: String,
    val colorRangeLabel: String,
    val isAlreadyHdr: Boolean,
    val isDolbyVision: Boolean,
) {
    val aspectRatio: Float
        get() = if (width > 0 && height > 0) {
            (width.toFloat() / height.toFloat()).coerceIn(0.56f, 2.39f)
        } else {
            16f / 9f
        }

    val resolutionBadge: String
        get() = when {
            maxOf(width, height) >= 3800 -> "4K"
            maxOf(width, height) >= 2500 -> "2.5K"
            maxOf(width, height) >= 1900 -> "1080p"
            maxOf(width, height) >= 1200 -> "720p"
            width > 0 && height > 0 -> "${height}p"
            else -> "VIDEO"
        }
}

@Immutable
data class DeviceHdrCapabilities(
    val supportsHevcEncoder: Boolean = false,
    val supportsHevcMain10: Boolean = false,
    val supportsHevcHdr10Encoder: Boolean = false,
    val supportsHevcHdr10PlusEncoder: Boolean = false,
    val supportsHevc4k30Encoder: Boolean = false,
    val supportsHevc4k60Encoder: Boolean = false,
    val maxHevcFrameRateAt4k: Double = 0.0,
    val supportsDolbyVisionDecoder: Boolean = false,
    val supportsDolbyVisionEncoder: Boolean = false,
    val displaySupportsHdr10: Boolean = false,
    val displaySupportsHdr10Plus: Boolean = false,
    val displaySupportsHlg: Boolean = false,
    val displaySupportsDolbyVision: Boolean = false,
    val displayMaxLuminanceNits: Float = 0f,
    val maxHevcWidth: Int = 0,
    val maxHevcHeight: Int = 0,
    val apiLevel: Int = android.os.Build.VERSION.SDK_INT,
    val hevcEncoderName: String = "Unavailable",
    val dolbyVisionDecoderName: String = "Not present",
) {
    val canAttemptTrueHdrExport: Boolean
        get() = apiLevel >= 33 && (supportsHevcHdr10Encoder || supportsHevcMain10)

    /**
     * Direct MediaCodec-based 4K60 unlock check — deliberately ignores Dolby Vision HW
     * and legacy CamcorderProfile caps.
     */
    val canUnlock4k60Hevc: Boolean
        get() = supportsHevcEncoder && (supportsHevc4k60Encoder || (maxHevcWidth >= 3840 && maxHevcHeight >= 2160))

    val summaryLabel: String
        get() = when {
            supportsHevcHdr10PlusEncoder && canUnlock4k60Hevc -> "4K60 HDR10+ Ready"
            supportsHevcHdr10PlusEncoder -> "HDR10+ Hardware Ready"
            supportsHevcHdr10Encoder -> "10-bit HDR10 Ready"
            supportsHevcMain10 -> "HEVC Main10 Ready"
            supportsHevcEncoder -> "HEVC 8-bit Grade Ready"
            else -> "AVC Cinema Grade Ready"
        }
}

@Immutable
data class WaveformData(
    val originalBins: FloatArray = FloatArray(48),
    val gradedBins: FloatArray = FloatArray(48),
    val peakLuminanceNits: Int = 100,
    val shadowBlackPct: Int = 0,
    val highlightClipPct: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WaveformData) return false
        return originalBins.contentEquals(other.originalBins) &&
            gradedBins.contentEquals(other.gradedBins) &&
            peakLuminanceNits == other.peakLuminanceNits &&
            shadowBlackPct == other.shadowBlackPct &&
            highlightClipPct == other.highlightClipPct
    }

    override fun hashCode(): Int {
        var result = originalBins.contentHashCode()
        result = 31 * result + gradedBins.contentHashCode()
        result = 31 * result + peakLuminanceNits
        result = 31 * result + shadowBlackPct
        result = 31 * result + highlightClipPct
        return result
    }
}

sealed interface ExportState {
    data object Idle : ExportState
    data object Preparing : ExportState
    data class Exporting(
        val progressPercent: Int,
        val elapsedMs: Long,
        val stageLabel: String,
    ) : ExportState
    data class Success(
        val outputUriString: String,
        val fileName: String,
        val outputSizeBytes: Long,
        val usedTrueHdrPath: Boolean,
        val encoderNote: String,
        val profileTitle: String,
    ) : ExportState
    data class Error(
        val message: String,
        val technicalDetail: String? = null,
    ) : ExportState
}
