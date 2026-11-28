package com.example.model

import android.net.Uri

data class SourceVideo(
    val uri: Uri,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val fileSizeBytes: Long,
    val bitrateBps: Long
) {
    val displayWidth: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) height else width

    val displayHeight: Int
        get() = if (rotationDegrees == 90 || rotationDegrees == 270) width else height

    val aspectRatio: Float
        get() = if (displayHeight > 0) displayWidth.toFloat() / displayHeight.toFloat() else 16f / 9f
}

enum class SplitModeType {
    FIXED_60S,
    CUSTOM,
    ONE_PART,
    MANUAL,
    FILE_SIZE
}

enum class AspectRatioPreset(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    RATIO_9_16("9:16", 9f / 16f),
    RATIO_4_5("4:5", 4f / 5f),
    RATIO_1_1("1:1", 1f),
    RATIO_4_3("4:3", 4f / 3f),
    RATIO_16_9("16:9", 16f / 9f)
}

enum class ResolutionPreset(val label: String, val maxShortSide: Int?) {
    ORIGINAL("Original", null),
    P1080("1080p", 1080),
    P720("720p", 720),
    P480("480p", 480)
}

enum class ExportMode {
    SEPARATE_CLIPS,
    COMBINED_SINGLE_VIDEO
}

/**
 * Normalized edge insets in [0f..1f] removed from each side of the displayed frame.
 */
data class CropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f
) {
    val isCropped: Boolean
        get() = left > 0.005f || top > 0.005f || right > 0.005f || bottom > 0.005f

    val widthFraction: Float
        get() = (1f - left - right).coerceIn(0.15f, 1f)

    val heightFraction: Float
        get() = (1f - top - bottom).coerceIn(0.15f, 1f)

    fun isValid(): Boolean {
        return left in 0f..0.85f &&
            right in 0f..0.85f &&
            top in 0f..0.85f &&
            bottom in 0f..0.85f &&
            (left + right) <= 0.85f &&
            (top + bottom) <= 0.85f
    }

    fun sanitized(): CropRect {
        val clampedLeft = left.coerceIn(0f, 0.8f)
        val clampedRight = right.coerceIn(0f, (0.85f - clampedLeft).coerceAtLeast(0f))
        val clampedTop = top.coerceIn(0f, 0.8f)
        val clampedBottom = bottom.coerceIn(0f, (0.85f - clampedTop).coerceAtLeast(0f))
        return CropRect(clampedLeft, clampedTop, clampedRight, clampedBottom)
    }

    companion object {
        val FULL = CropRect(0f, 0f, 0f, 0f)
    }
}

sealed class BlackBarScanState {
    data object Idle : BlackBarScanState()
    data class Scanning(val progress: Float) : BlackBarScanState()
    data class Detected(val proposedCrop: CropRect) : BlackBarScanState()
    data object NoBarsFound : BlackBarScanState()
    data class Error(val message: String) : BlackBarScanState()
}

data class VideoSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val isRetained: Boolean = true
) {
    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)
}

data class ManualCutSnapshot(
    val markersMs: List<Long>,
    val removedIndices: Set<Int>
)

data class ExportedClip(
    val id: String,
    val filePath: String,
    val displayName: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val createdAtMs: Long
)

sealed class ExportJobState {
    data object Idle : ExportJobState()
    data class Running(
        val currentClipIndex: Int,
        val totalClips: Int,
        val overallProgress: Float,
        val statusMessage: String
    ) : ExportJobState()

    data class Success(val clips: List<ExportedClip>) : ExportJobState()
    data object Cancelled : ExportJobState()
    data class Error(val message: String) : ExportJobState()
}

data class EditorUiState(
    val sourceVideo: SourceVideo? = null,
    val isLoadingVideo: Boolean = false,
    val splitMode: SplitModeType = SplitModeType.FIXED_60S,
    val customDurationInput: String = "30",
    val maxFileSizeMbInput: String = "16",
    val strictSizeCeiling: Boolean = true,
    val cropRect: CropRect = CropRect.FULL,
    val blackBarScanState: BlackBarScanState = BlackBarScanState.Idle,
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.ORIGINAL,
    val blurredFillEnabled: Boolean = true,
    val resolution: ResolutionPreset = ResolutionPreset.ORIGINAL,
    val exportMode: ExportMode = ExportMode.SEPARATE_CLIPS,
    val manualMarkersMs: List<Long> = emptyList(),
    val removedManualSegmentIndices: Set<Int> = emptySet(),
    val manualUndoStack: List<ManualCutSnapshot> = emptyList(),
    val exportJobState: ExportJobState = ExportJobState.Idle,
    val exportedClips: List<ExportedClip> = emptyList(),
    val userMessage: String? = null
) {
    val customDurationSeconds: Int?
        get() = customDurationInput.trim().toIntOrNull()?.takeIf { it >= 1 }

    val maxFileSizeMb: Int?
        get() = maxFileSizeMbInput.trim().toIntOrNull()?.takeIf { it >= 1 }

    val manualSegments: List<VideoSegment>
        get() {
            val video = sourceVideo ?: return emptyList()
            return SegmentPlanner.buildManualSegments(
                durationMs = video.durationMs,
                sortedMarkers = manualMarkersMs,
                removedIndices = removedManualSegmentIndices
            )
        }
}
