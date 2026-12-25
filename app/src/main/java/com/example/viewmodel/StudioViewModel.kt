package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.example.data.AppearancePreferences
import com.example.data.AppearanceSettings
import com.example.data.CameraRecordingConfig
import com.example.data.ColorGradeSettings
import com.example.data.DeviceHdrCapabilities
import com.example.data.ExportState
import com.example.data.HdrProfile
import com.example.data.MainTab
import com.example.data.OutputCodec
import com.example.data.OutputFps
import com.example.data.OutputResolution
import com.example.data.PreviewMode
import com.example.data.VideoMetadata
import com.example.data.WaveformData
import com.example.data.local.ConversionRecord
import com.example.data.local.ConversionRepository
import com.example.data.local.PrismDatabase
import com.example.media.CameraRecordingResult
import com.example.media.DeviceHdrInspector
import com.example.media.HdrPreviewProcessor
import com.example.media.HdrVideoExporter
import com.example.ui.theme.AppBackgroundStyle
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StudioUiState(
    val activeTab: MainTab = MainTab.STUDIO,
    val selectedVideo: VideoMetadata? = null,
    val isLoadingVideo: Boolean = false,
    val selectedProfile: HdrProfile = HdrProfile.VISION_PQ,
    val settings: ColorGradeSettings = HdrProfile.VISION_PQ.defaultSettings,
    val capabilities: DeviceHdrCapabilities = DeviceHdrCapabilities(),
    val previewMode: PreviewMode = PreviewMode.COMPARE,
    val splitRatio: Float = 0.52f,
    val previewTimeMs: Long = 0L,
    val originalFrame: Bitmap? = null,
    val gradedFrame: Bitmap? = null,
    val waveform: WaveformData = WaveformData(),
    val exportState: ExportState = ExportState.Idle,
    val showOutputSheet: Boolean = false,
    val showAppearanceSheet: Boolean = false,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val cameraConfig: CameraRecordingConfig = CameraRecordingConfig(),
    val snackbarMessage: String? = null,
)

@androidx.annotation.OptIn(UnstableApi::class)
class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferences = AppearancePreferences(appContext)
    private val repository = ConversionRepository(PrismDatabase.getInstance(appContext).conversionDao())
    private val exporter = HdrVideoExporter(appContext)

    private val _uiState = MutableStateFlow(
        StudioUiState(
            appearance = preferences.loadAppearance(),
            settings = HdrProfile.VISION_PQ.defaultSettings.copy(
                visionPqBypass = preferences.loadVisionPqBypass(),
            ),
        ),
    )
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    val historyRecords: StateFlow<List<ConversionRecord>> = repository.allRecords
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    private var gradeJob: Job? = null
    private var frameJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.Default) {
            val caps = DeviceHdrInspector.inspectHardwareCapabilities(appContext)
            _uiState.update { state ->
                val adjustedCodec = if (caps.supportsHevcEncoder) OutputCodec.HEVC_H265 else OutputCodec.AVC_H264
                state.copy(
                    capabilities = caps,
                    settings = state.settings.copy(codec = adjustedCodec),
                )
            }
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun onVideoSelected(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingVideo = true, activeTab = MainTab.STUDIO) }
            try {
                // Take persistable permission if available (Photo Picker URIs may be transient, so ignore if denied).
                runCatching {
                    appContext.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }

                val meta = DeviceHdrInspector.inspectVideo(appContext, uri)
                val initialFrameTime = (meta.durationMs * 0.15f).toLong().coerceAtLeast(0L)
                val frame = DeviceHdrInspector.extractPreviewFrame(appContext, uri, initialFrameTime)

                _uiState.update { state ->
                    state.copy(
                        selectedVideo = meta,
                        isLoadingVideo = false,
                        previewTimeMs = initialFrameTime,
                        originalFrame = frame,
                        gradedFrame = frame,
                        previewMode = PreviewMode.COMPARE,
                        splitRatio = 0.5f,
                        exportState = ExportState.Idle,
                    )
                }
                scheduleGradeUpdate(immediate = true)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingVideo = false,
                        snackbarMessage = "Could not inspect video: ${e.message ?: "unsupported format"}",
                    )
                }
            }
        }
    }

    fun selectProfile(profile: HdrProfile) {
        _uiState.update { state ->
            val preserved = state.settings
            state.copy(
                selectedProfile = profile,
                settings = profile.defaultSettings.copy(
                    codec = preserved.codec,
                    resolution = preserved.resolution,
                    outputFps = preserved.outputFps,
                    keepAudio = preserved.keepAudio,
                    prefer10BitHdr = preserved.prefer10BitHdr,
                    visionPqBypass = preserved.visionPqBypass,
                ),
            )
        }
        scheduleGradeUpdate(immediate = true)
    }

    fun resetGradingToProfile() {
        val current = _uiState.value.selectedProfile
        selectProfile(current)
        _uiState.update { it.copy(snackbarMessage = "Reset to ${current.title} defaults") }
    }

    fun updateGradeSettings(transform: (ColorGradeSettings) -> ColorGradeSettings) {
        _uiState.update { it.copy(settings = transform(it.settings)) }
        scheduleGradeUpdate(immediate = false)
    }

    fun updateResolution(resolution: OutputResolution) {
        _uiState.update { it.copy(settings = it.settings.copy(resolution = resolution)) }
    }

    fun updateOutputFps(fps: OutputFps) {
        _uiState.update { it.copy(settings = it.settings.copy(outputFps = fps)) }
    }

    fun updateCodec(codec: OutputCodec) {
        _uiState.update { it.copy(settings = it.settings.copy(codec = codec)) }
    }

    fun updateTargetNits(nits: Int) {
        _uiState.update { it.copy(settings = it.settings.copy(targetNits = nits)) }
        scheduleGradeUpdate(immediate = true)
    }

    fun toggleVisionPqBypass(enabled: Boolean) {
        preferences.saveVisionPqBypass(enabled)
        _uiState.update {
            it.copy(
                settings = it.settings.copy(visionPqBypass = enabled),
                snackbarMessage = if (enabled) {
                    "Vision PQ Bypass ON (uses hardware HDR10+ pipeline)"
                } else {
                    "Vision PQ Bypass OFF"
                },
            )
        }
    }

    fun setShowAppearanceSheet(show: Boolean) {
        _uiState.update { it.copy(showAppearanceSheet = show) }
    }

    fun updateThemeMode(mode: AppThemeMode) {
        _uiState.update { state ->
            val updated = state.appearance.copy(themeMode = mode)
            preferences.saveAppearance(updated)
            state.copy(appearance = updated)
        }
    }

    fun updateBackgroundStyle(style: AppBackgroundStyle) {
        _uiState.update { state ->
            val updated = state.appearance.copy(backgroundStyle = style)
            preferences.saveAppearance(updated)
            state.copy(appearance = updated)
        }
    }

    fun setCustomBackgroundImage(uri: Uri) {
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        _uiState.update { state ->
            val updated = state.appearance.copy(
                backgroundStyle = AppBackgroundStyle.CUSTOM_IMAGE,
                customBackgroundUri = uri.toString(),
            )
            preferences.saveAppearance(updated)
            state.copy(
                appearance = updated,
                snackbarMessage = "Custom background updated",
            )
        }
    }

    fun clearCustomBackground() {
        _uiState.update { state ->
            val updated = state.appearance.copy(
                backgroundStyle = AppBackgroundStyle.STUDIO_GLOW,
                customBackgroundUri = null,
            )
            preferences.saveAppearance(updated)
            state.copy(appearance = updated)
        }
    }

    fun updateBackgroundOpacity(opacity: Float) {
        _uiState.update { state ->
            val updated = state.appearance.copy(backgroundOpacity = opacity.coerceIn(0.10f, 0.85f))
            preferences.saveAppearance(updated)
            state.copy(appearance = updated)
        }
    }

    fun setPreviewMode(mode: PreviewMode) {
        _uiState.update { it.copy(previewMode = mode) }
    }

    fun setSplitRatio(ratio: Float) {
        _uiState.update { it.copy(splitRatio = ratio.coerceIn(0.08f, 0.92f)) }
    }

    fun setShowOutputSheet(show: Boolean) {
        _uiState.update { it.copy(showOutputSheet = show) }
    }

    fun scrubPreviewTime(timeMs: Long) {
        val video = _uiState.value.selectedVideo ?: return
        val clamped = timeMs.coerceIn(0L, video.durationMs.coerceAtLeast(0L))
        _uiState.update { it.copy(previewTimeMs = clamped) }
        frameJob?.cancel()
        frameJob = viewModelScope.launch {
            delay(80L)
            val frame = DeviceHdrInspector.extractPreviewFrame(
                appContext,
                Uri.parse(video.uriString),
                clamped,
            )
            if (frame != null) {
                _uiState.update { it.copy(originalFrame = frame) }
                scheduleGradeUpdate(immediate = true)
            }
        }
    }

    private fun scheduleGradeUpdate(immediate: Boolean) {
        val state = _uiState.value
        val source = state.originalFrame ?: return
        val profile = state.selectedProfile
        val settings = state.settings

        gradeJob?.cancel()
        gradeJob = viewModelScope.launch {
            if (!immediate) delay(32L)
            val result = withContext(Dispatchers.Default) {
                HdrPreviewProcessor.processPreview(source, profile, settings)
            }
            _uiState.update {
                it.copy(
                    gradedFrame = result.gradedBitmap,
                    waveform = result.waveform,
                )
            }
        }
    }

    fun startExport() {
        val state = _uiState.value
        val video = state.selectedVideo ?: return
        if (state.exportState is ExportState.Preparing || state.exportState is ExportState.Exporting) return

        _uiState.update { it.copy(exportState = ExportState.Preparing, showOutputSheet = false) }

        exporter.startExport(
            metadata = video,
            profile = state.selectedProfile,
            settings = state.settings,
            capabilities = state.capabilities,
            onProgress = { percent, elapsedMs, stage ->
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Exporting(
                            progressPercent = percent,
                            elapsedMs = elapsedMs,
                            stageLabel = stage,
                        ),
                    )
                }
            },
            onSuccess = { result ->
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Success(
                            outputUriString = result.outputUriString,
                            fileName = result.fileName,
                            outputSizeBytes = result.outputSizeBytes,
                            usedTrueHdrPath = result.usedTrueHdrPath,
                            encoderNote = result.encoderNote,
                            profileTitle = state.selectedProfile.title,
                        ),
                    )
                }
                viewModelScope.launch {
                    repository.saveRecord(
                        ConversionRecord(
                            title = result.fileName,
                            sourceUri = video.uriString,
                            outputUri = result.outputUriString,
                            profileId = state.selectedProfile.id,
                            profileTitle = state.selectedProfile.title,
                            width = result.outputWidth,
                            height = result.outputHeight,
                            durationMs = video.durationMs,
                            outputSizeBytes = result.outputSizeBytes,
                            colorSpaceLabel = state.selectedProfile.colorSpaceLabel,
                            transferLabel = state.selectedProfile.transferLabel,
                            bitDepthLabel = if (result.usedTrueHdrPath) "10-bit" else "8-bit Master",
                            targetNits = state.settings.targetNits,
                            usedTrueHdrEncoding = result.usedTrueHdrPath,
                            encoderSummary = result.encoderNote,
                        ),
                    )
                }
            },
            onError = { message, detail ->
                _uiState.update {
                    it.copy(
                        exportState = ExportState.Error(
                            message = message,
                            technicalDetail = detail,
                        ),
                    )
                }
            },
        )
    }

    fun cancelExport() {
        exporter.cancel()
        _uiState.update {
            it.copy(
                exportState = ExportState.Idle,
                snackbarMessage = "Export cancelled",
            )
        }
    }

    fun dismissExportState() {
        _uiState.update { it.copy(exportState = ExportState.Idle) }
    }

    fun deleteHistoryRecord(record: ConversionRecord) {
        viewModelScope.launch {
            repository.deleteRecord(record.id)
            _uiState.update { it.copy(snackbarMessage = "Removed from Library") }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clearHistory()
            _uiState.update { it.copy(snackbarMessage = "Library history cleared") }
        }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun loadExportedVideoForPreview(record: ConversionRecord) {
        onVideoSelected(Uri.parse(record.outputUri))
    }

    fun updateCameraConfig(transform: (CameraRecordingConfig) -> CameraRecordingConfig) {
        _uiState.update { it.copy(cameraConfig = transform(it.cameraConfig)) }
    }

    fun saveCameraRecording(result: CameraRecordingResult) {
        val isHdr = result.encoderProfileLabel.contains("Main10", ignoreCase = true)
        viewModelScope.launch {
            repository.saveRecord(
                ConversionRecord(
                    title = result.fileName,
                    sourceUri = result.outputUriString,
                    outputUri = result.outputUriString,
                    profileId = "camera_${result.targetFps}",
                    profileTitle = result.pathHudLabel,
                    width = result.width,
                    height = result.height,
                    durationMs = result.durationMs,
                    outputSizeBytes = result.outputSizeBytes,
                    colorSpaceLabel = if (isHdr) "BT.2020" else "BT.709",
                    transferLabel = if (isHdr) "ST 2084 PQ" else "SDR Gamma",
                    bitDepthLabel = if (isHdr) "10-bit" else "8-bit",
                    targetNits = if (isHdr) 1000 else 100,
                    usedTrueHdrEncoding = isHdr,
                    encoderSummary = "${result.encoderProfileLabel} · ${result.pathHudLabel}",
                ),
            )
            _uiState.update {
                it.copy(
                    snackbarMessage = "Saved ${result.pathHudLabel} (${result.width}×${result.height})",
                )
            }
        }
    }

    override fun onCleared() {
        exporter.cancel()
        super.onCleared()
    }
}
