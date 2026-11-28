package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.media.AppPreferencesStore
import com.example.media.BlackBarDetector
import com.example.media.ExportRequest
import com.example.media.ExportStorageManager
import com.example.media.VideoMetadataHelper
import com.example.media.VideoProcessingService
import com.example.model.AspectRatioPreset
import com.example.model.BlackBarScanState
import com.example.model.CropRect
import com.example.model.EditorUiState
import com.example.model.ExportJobState
import com.example.model.ExportMode
import com.example.model.ExportedClip
import com.example.model.ManualCutSnapshot
import com.example.model.ResolutionPreset
import com.example.model.SegmentPlanner
import com.example.model.SplitModeType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val preferencesStore = AppPreferencesStore(appContext)
    private val storageManager = ExportStorageManager(appContext)
    private val processingService = VideoProcessingService(appContext, storageManager)

    val hasSeenIntro: StateFlow<Boolean?> = preferencesStore.hasSeenIntro.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = null
    )

    private val _uiState = MutableStateFlow(EditorUiState())
    val uiState: StateFlow<EditorUiState> = _uiState.asStateFlow()

    private var scanJob: Job? = null
    private var exportJob: Job? = null

    init {
        refreshExportedClips()
    }

    fun markIntroCompleted() {
        viewModelScope.launch {
            preferencesStore.markIntroSeen()
        }
    }

    fun onVideoSelected(uri: Uri) {
        // Attempt to take persistable read permission for SAF document URIs (ignored if Photo Picker)
        runCatching {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        scanJob?.cancel()
        _uiState.update { it.copy(isLoadingVideo = true, userMessage = null) }

        viewModelScope.launch {
            val result = VideoMetadataHelper.extractSourceVideo(appContext, uri)
            result.fold(
                onSuccess = { video ->
                    _uiState.update {
                        it.copy(
                            sourceVideo = video,
                            isLoadingVideo = false,
                            cropRect = CropRect.FULL,
                            blackBarScanState = BlackBarScanState.Idle,
                            manualMarkersMs = emptyList(),
                            removedManualSegmentIndices = emptySet(),
                            manualUndoStack = emptyList(),
                            userMessage = null
                        )
                    }
                },
                onFailure = {
                    _uiState.update {
                        it.copy(
                            isLoadingVideo = false,
                            userMessage = appContext.getString(R.string.error_video_unreadable)
                        )
                    }
                }
            )
        }
    }

    fun setSplitMode(mode: SplitModeType) {
        _uiState.update { current ->
            val updatedExportMode = if (mode == SplitModeType.ONE_PART) {
                ExportMode.COMBINED_SINGLE_VIDEO
            } else if (mode == SplitModeType.FIXED_60S || mode == SplitModeType.CUSTOM || mode == SplitModeType.FILE_SIZE) {
                ExportMode.SEPARATE_CLIPS
            } else {
                current.exportMode
            }
            current.copy(
                splitMode = mode,
                exportMode = updatedExportMode,
                userMessage = null
            )
        }
    }

    fun setCustomDurationInput(raw: String) {
        val filtered = raw.filter { it.isDigit() }.take(5)
        _uiState.update { it.copy(customDurationInput = filtered, userMessage = null) }
    }

    fun setMaxFileSizeMbInput(raw: String) {
        val filtered = raw.filter { it.isDigit() }.take(4)
        _uiState.update { it.copy(maxFileSizeMbInput = filtered, userMessage = null) }
    }

    fun setStrictSizeCeiling(enabled: Boolean) {
        _uiState.update { it.copy(strictSizeCeiling = enabled) }
    }

    fun setAspectRatio(preset: AspectRatioPreset) {
        _uiState.update { it.copy(aspectRatio = preset) }
    }

    fun setBlurredFillEnabled(enabled: Boolean) {
        _uiState.update { it.copy(blurredFillEnabled = enabled) }
    }

    fun setResolution(preset: ResolutionPreset) {
        _uiState.update { it.copy(resolution = preset) }
    }

    fun setExportMode(mode: ExportMode) {
        _uiState.update { it.copy(exportMode = mode) }
    }

    fun updateCropRect(cropRect: CropRect) {
        val sanitized = cropRect.sanitized()
        _uiState.update { it.copy(cropRect = sanitized) }
    }

    fun resetCrop() {
        _uiState.update {
            it.copy(
                cropRect = CropRect.FULL,
                blackBarScanState = BlackBarScanState.Idle
            )
        }
    }

    fun detectBlackBars() {
        val video = _uiState.value.sourceVideo ?: run {
            showMessage(appContext.getString(R.string.error_no_video))
            return
        }
        scanJob?.cancel()
        _uiState.update { it.copy(blackBarScanState = BlackBarScanState.Scanning(0.05f)) }

        scanJob = viewModelScope.launch {
            val result = BlackBarDetector.detect(
                context = appContext,
                uri = video.uri,
                durationMs = video.durationMs,
                onProgress = { progress ->
                    _uiState.update {
                        it.copy(blackBarScanState = BlackBarScanState.Scanning(progress))
                    }
                }
            )
            result.fold(
                onSuccess = { detected ->
                    if (detected != null && detected.isCropped) {
                        _uiState.update {
                            it.copy(
                                cropRect = detected,
                                blackBarScanState = BlackBarScanState.Detected(detected)
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(blackBarScanState = BlackBarScanState.NoBarsFound)
                        }
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            blackBarScanState = BlackBarScanState.Error(
                                error.message ?: "Unable to scan video frames."
                            )
                        )
                    }
                }
            )
        }
    }

    fun addManualMarker(positionMs: Long) {
        val state = _uiState.value
        val video = state.sourceVideo ?: return
        if (!SegmentPlanner.canInsertMarker(positionMs, video.durationMs, state.manualMarkersMs)) {
            showMessage(appContext.getString(R.string.error_cut_too_close))
            return
        }
        val snapshot = ManualCutSnapshot(state.manualMarkersMs, state.removedManualSegmentIndices)
        val newMarkers = (state.manualMarkersMs + positionMs).sorted()
        val insertedIdx = newMarkers.indexOf(positionMs)

        // Shift removed segment indices cleanly after split point
        val updatedRemoved = state.removedManualSegmentIndices.flatMap { oldIdx ->
            when {
                oldIdx < insertedIdx -> listOf(oldIdx)
                oldIdx == insertedIdx -> listOf(oldIdx, oldIdx + 1)
                else -> listOf(oldIdx + 1)
            }
        }.toSet()

        _uiState.update {
            it.copy(
                manualMarkersMs = newMarkers,
                removedManualSegmentIndices = updatedRemoved,
                manualUndoStack = (it.manualUndoStack + snapshot).takeLast(25),
                userMessage = null
            )
        }
    }

    fun deleteManualMarker(markerMs: Long) {
        val state = _uiState.value
        val removePos = state.manualMarkersMs.indexOf(markerMs)
        if (removePos < 0) return

        val snapshot = ManualCutSnapshot(state.manualMarkersMs, state.removedManualSegmentIndices)
        val newMarkers = state.manualMarkersMs.filterNot { it == markerMs }
        val updatedRemoved = state.removedManualSegmentIndices.mapNotNull { idx ->
            when {
                idx < removePos -> idx
                idx == removePos || idx == removePos + 1 -> null // Re-keep merged range
                else -> idx - 1
            }
        }.toSet()

        _uiState.update {
            it.copy(
                manualMarkersMs = newMarkers,
                removedManualSegmentIndices = updatedRemoved,
                manualUndoStack = (it.manualUndoStack + snapshot).takeLast(25)
            )
        }
    }

    fun toggleManualSegmentRetention(segmentIndex: Int) {
        val state = _uiState.value
        val segments = state.manualSegments
        if (segmentIndex !in segments.indices) return

        val currentlyRemoved = segmentIndex in state.removedManualSegmentIndices
        val retainedCount = segments.count { it.isRetained }

        if (!currentlyRemoved && retainedCount <= 1) {
            showMessage(appContext.getString(R.string.error_no_retained_segments))
            return
        }

        val snapshot = ManualCutSnapshot(state.manualMarkersMs, state.removedManualSegmentIndices)
        val updatedRemoved = if (currentlyRemoved) {
            state.removedManualSegmentIndices - segmentIndex
        } else {
            state.removedManualSegmentIndices + segmentIndex
        }

        _uiState.update {
            it.copy(
                removedManualSegmentIndices = updatedRemoved,
                manualUndoStack = (it.manualUndoStack + snapshot).takeLast(25),
                userMessage = null
            )
        }
    }

    fun undoManualCut() {
        val state = _uiState.value
        val last = state.manualUndoStack.lastOrNull() ?: return
        _uiState.update {
            it.copy(
                manualMarkersMs = last.markersMs,
                removedManualSegmentIndices = last.removedIndices,
                manualUndoStack = it.manualUndoStack.dropLast(1),
                userMessage = null
            )
        }
    }

    fun clearManualMarkers() {
        val state = _uiState.value
        if (state.manualMarkersMs.isEmpty() && state.removedManualSegmentIndices.isEmpty()) return
        val snapshot = ManualCutSnapshot(state.manualMarkersMs, state.removedManualSegmentIndices)
        _uiState.update {
            it.copy(
                manualMarkersMs = emptyList(),
                removedManualSegmentIndices = emptySet(),
                manualUndoStack = (it.manualUndoStack + snapshot).takeLast(25),
                userMessage = null
            )
        }
    }

    fun startExport(onExportCompleted: () -> Unit) {
        val state = _uiState.value
        val video = state.sourceVideo ?: run {
            showMessage(appContext.getString(R.string.error_no_video))
            return
        }

        if (!state.cropRect.isValid()) {
            showMessage("Invalid crop geometry. Please reset or adjust crop handles.")
            return
        }

        val targetVideoBitrate: Int?
        val targetMaxBytes: Long?
        val strictMaxBytes: Long?
        val segments = when (state.splitMode) {
            SplitModeType.FIXED_60S -> {
                targetVideoBitrate = null
                targetMaxBytes = null
                strictMaxBytes = null
                SegmentPlanner.planFixed60s(video.durationMs)
            }
            SplitModeType.CUSTOM -> {
                val secs = state.customDurationSeconds ?: run {
                    showMessage(appContext.getString(R.string.error_invalid_duration))
                    return
                }
                targetVideoBitrate = null
                targetMaxBytes = null
                strictMaxBytes = null
                SegmentPlanner.planCustomDuration(video.durationMs, secs)
            }
            SplitModeType.ONE_PART -> {
                targetVideoBitrate = null
                targetMaxBytes = null
                strictMaxBytes = null
                SegmentPlanner.planOnePart(video.durationMs)
            }
            SplitModeType.MANUAL -> {
                val retained = state.manualSegments.filter { it.isRetained }
                if (retained.isEmpty()) {
                    showMessage(appContext.getString(R.string.error_no_retained_segments))
                    return
                }
                targetVideoBitrate = null
                targetMaxBytes = null
                strictMaxBytes = null
                retained
            }
            SplitModeType.FILE_SIZE -> {
                val maxMb = state.maxFileSizeMb ?: run {
                    showMessage(appContext.getString(R.string.error_invalid_size))
                    return
                }
                val plan = SegmentPlanner.planFileSizeSplit(video, maxMb)
                targetVideoBitrate = plan.targetVideoBitrateBps
                targetMaxBytes = plan.maxBytesPerPart
                strictMaxBytes = if (state.strictSizeCeiling) plan.maxBytesPerPart else null
                plan.segments
            }
        }

        val estimatedBytes = video.fileSizeBytes.coerceAtLeast(10L * 1024L * 1024L)
        if (!VideoMetadataHelper.hasSufficientStorage(appContext, estimatedBytes)) {
            showMessage(appContext.getString(R.string.error_low_storage))
            return
        }

        val effectiveExportMode = when (state.splitMode) {
            SplitModeType.ONE_PART -> ExportMode.COMBINED_SINGLE_VIDEO
            SplitModeType.MANUAL -> state.exportMode
            else -> state.exportMode
        }

        val request = ExportRequest(
            source = video,
            segments = segments,
            cropRect = state.cropRect,
            aspectRatio = state.aspectRatio,
            blurredFillEnabled = state.blurredFillEnabled,
            resolution = state.resolution,
            exportMode = effectiveExportMode,
            targetVideoBitrateBps = targetVideoBitrate,
            targetMaxBytesPerPart = targetMaxBytes,
            strictMaxBytesPerPart = strictMaxBytes
        )

        exportJob?.cancel()
        _uiState.update {
            it.copy(
                exportJobState = ExportJobState.Running(
                    currentClipIndex = 1,
                    totalClips = if (effectiveExportMode == ExportMode.COMBINED_SINGLE_VIDEO) 1 else segments.size,
                    overallProgress = 0f,
                    statusMessage = "Preparing hardware encoder…"
                ),
                userMessage = null
            )
        }

        exportJob = viewModelScope.launch {
            try {
                val generated = processingService.export(request) { progress ->
                    _uiState.update {
                        it.copy(
                            exportJobState = ExportJobState.Running(
                                currentClipIndex = progress.currentClipIndex,
                                totalClips = progress.totalClips,
                                overallProgress = progress.overallProgress,
                                statusMessage = progress.statusMessage
                            )
                        )
                    }
                }
                val allClips = storageManager.loadSavedClips()
                _uiState.update {
                    it.copy(
                        exportJobState = ExportJobState.Success(generated),
                        exportedClips = allClips
                    )
                }
                onExportCompleted()
            } catch (_: CancellationException) {
                val allClips = storageManager.loadSavedClips()
                _uiState.update {
                    it.copy(
                        exportJobState = ExportJobState.Cancelled,
                        exportedClips = allClips,
                        userMessage = "Export cancelled and temporary files cleaned up."
                    )
                }
            } catch (t: Throwable) {
                val allClips = storageManager.loadSavedClips()
                _uiState.update {
                    it.copy(
                        exportJobState = ExportJobState.Error(
                            t.localizedMessage ?: "Export failed while processing video."
                        ),
                        exportedClips = allClips
                    )
                }
            }
        }
    }

    fun cancelExport() {
        processingService.cancelActiveExport()
        exportJob?.cancel()
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(exportJobState = ExportJobState.Idle) }
    }

    fun refreshExportedClips() {
        viewModelScope.launch {
            val saved = storageManager.loadSavedClips()
            _uiState.update { it.copy(exportedClips = saved) }
        }
    }

    fun deleteExportedClip(clip: ExportedClip) {
        viewModelScope.launch {
            storageManager.deleteClip(clip)
            val updated = storageManager.loadSavedClips()
            _uiState.update { it.copy(exportedClips = updated) }
        }
    }

    fun clearAllExportedClips() {
        viewModelScope.launch {
            storageManager.clearAllClips()
            _uiState.update { it.copy(exportedClips = emptyList()) }
        }
    }

    fun shareClip(activityContext: Context, clip: ExportedClip) {
        storageManager.shareClip(activityContext, clip)
    }

    fun shareAllClips(activityContext: Context) {
        storageManager.shareAllClips(activityContext, _uiState.value.exportedClips)
    }

    fun dismissUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    private fun showMessage(message: String) {
        _uiState.update { it.copy(userMessage = message) }
    }

    override fun onCleared() {
        super.onCleared()
        scanJob?.cancel()
        processingService.cancelActiveExport()
        exportJob?.cancel()
    }
}
