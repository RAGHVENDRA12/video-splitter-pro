package com.example.model

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class FileSizePlan(
    val segments: List<VideoSegment>,
    val targetVideoBitrateBps: Int,
    val targetAudioBitrateBps: Int,
    val maxBytesPerPart: Long
)

data class OutputDimensions(
    val width: Int,
    val height: Int
)

object SegmentPlanner {

    const val MIN_CUT_GAP_MS = 500L
    const val SIXTY_SECONDS_MS = 60_000L
    const val DEFAULT_AUDIO_BITRATE_BPS = 128_000
    const val MIN_VIDEO_BITRATE_BPS = 250_000
    const val MAX_VIDEO_BITRATE_BPS = 24_000_000

    fun planFixed60s(durationMs: Long): List<VideoSegment> {
        return planByDurationMs(durationMs, SIXTY_SECONDS_MS)
    }

    fun planCustomDuration(durationMs: Long, customSeconds: Int): List<VideoSegment> {
        require(customSeconds >= 1) { "Custom duration must be at least 1 second." }
        return planByDurationMs(durationMs, customSeconds * 1000L)
    }

    fun planByDurationMs(durationMs: Long, chunkDurationMs: Long): List<VideoSegment> {
        if (durationMs <= 0L || chunkDurationMs <= 0L) return emptyList()
        val segments = mutableListOf<VideoSegment>()
        var start = 0L
        var index = 0
        while (start < durationMs) {
            val end = min(start + chunkDurationMs, durationMs)
            segments.add(
                VideoSegment(
                    index = index,
                    startMs = start,
                    endMs = end,
                    isRetained = true
                )
            )
            start = end
            index++
        }
        return segments
    }

    fun planOnePart(durationMs: Long): List<VideoSegment> {
        if (durationMs <= 0L) return emptyList()
        return listOf(VideoSegment(index = 0, startMs = 0L, endMs = durationMs, isRetained = true))
    }

    fun buildManualSegments(
        durationMs: Long,
        sortedMarkers: List<Long>,
        removedIndices: Set<Int>
    ): List<VideoSegment> {
        if (durationMs <= 0L) return emptyList()
        val boundaries = buildList {
            add(0L)
            sortedMarkers
                .filter { it in MIN_CUT_GAP_MS..(durationMs - MIN_CUT_GAP_MS) }
                .distinct()
                .sorted()
                .forEach { add(it) }
            add(durationMs)
        }
        return (0 until boundaries.lastIndex).map { idx ->
            VideoSegment(
                index = idx,
                startMs = boundaries[idx],
                endMs = boundaries[idx + 1],
                isRetained = idx !in removedIndices
            )
        }
    }

    fun canInsertMarker(
        positionMs: Long,
        durationMs: Long,
        existingMarkers: List<Long>,
        minGapMs: Long = MIN_CUT_GAP_MS
    ): Boolean {
        if (durationMs < minGapMs * 2) return false
        if (positionMs < minGapMs || positionMs > durationMs - minGapMs) return false
        return existingMarkers.none { kotlin.math.abs(it - positionMs) < minGapMs }
    }

    fun planFileSizeSplit(
        source: SourceVideo,
        maxMb: Int
    ): FileSizePlan = planFileSizeSplit(
        durationMs = source.durationMs,
        sourceFileSizeBytes = source.fileSizeBytes,
        sourceBitrateBps = source.bitrateBps,
        maxMb = maxMb
    )

    fun planFileSizeSplit(
        durationMs: Long,
        sourceFileSizeBytes: Long,
        sourceBitrateBps: Long,
        maxMb: Int
    ): FileSizePlan {
        require(maxMb >= 1) { "Maximum file size must be at least 1 MB." }
        val maxBytes = maxMb.toLong() * 1024L * 1024L
        val safeTargetBytes = (maxBytes * 0.90).toLong().coerceAtLeast(256_000L)
        val durationSec = (durationMs / 1000.0).coerceAtLeast(1.0)

        val effectiveTotalBytes = if (sourceFileSizeBytes > 0L) {
            sourceFileSizeBytes
        } else {
            ((sourceBitrateBps.coerceAtLeast(1_500_000L) / 8.0) * durationSec).toLong()
        }

        val estimatedPartCount = max(1, ceil(effectiveTotalBytes.toDouble() / safeTargetBytes.toDouble()).toInt())
        val chunkDurationMs = max(1000L, ceil(durationMs.toDouble() / estimatedPartCount).toLong())
        val segments = planByDurationMs(durationMs, chunkDurationMs)

        val longestPartSec = (segments.maxOfOrNull { it.durationMs } ?: durationMs) / 1000.0
        val targetTotalBps = ((safeTargetBytes * 8.0) / longestPartSec.coerceAtLeast(1.0)).toLong()
        val audioBitrate = if (targetTotalBps < 600_000L) 64_000 else DEFAULT_AUDIO_BITRATE_BPS
        val targetVideoBitrate = (targetTotalBps - audioBitrate)
            .coerceIn(MIN_VIDEO_BITRATE_BPS.toLong(), MAX_VIDEO_BITRATE_BPS.toLong())
            .toInt()

        return FileSizePlan(
            segments = segments,
            targetVideoBitrateBps = targetVideoBitrate,
            targetAudioBitrateBps = audioBitrate,
            maxBytesPerPart = maxBytes
        )
    }

    fun computePlannedSegments(state: EditorUiState): List<VideoSegment> {
        val video = state.sourceVideo ?: return emptyList()
        return when (state.splitMode) {
            SplitModeType.FIXED_60S -> planFixed60s(video.durationMs)
            SplitModeType.CUSTOM -> {
                val secs = state.customDurationSeconds ?: return emptyList()
                planCustomDuration(video.durationMs, secs)
            }
            SplitModeType.ONE_PART -> planOnePart(video.durationMs)
            SplitModeType.MANUAL -> state.manualSegments.filter { it.isRetained }
            SplitModeType.FILE_SIZE -> {
                val mb = state.maxFileSizeMb ?: return emptyList()
                planFileSizeSplit(video, mb).segments
            }
        }
    }

    fun computeOutputDimensions(
        source: SourceVideo,
        cropRect: CropRect,
        aspectRatio: AspectRatioPreset,
        resolution: ResolutionPreset
    ): OutputDimensions = computeOutputDimensions(
        displayWidth = source.displayWidth,
        displayHeight = source.displayHeight,
        cropRect = cropRect,
        aspectRatio = aspectRatio,
        resolution = resolution
    )

    fun computeOutputDimensions(
        displayWidth: Int,
        displayHeight: Int,
        cropRect: CropRect,
        aspectRatio: AspectRatioPreset,
        resolution: ResolutionPreset
    ): OutputDimensions {
        val safeCrop = cropRect.sanitized()
        val croppedW = (displayWidth * safeCrop.widthFraction).roundToInt().coerceAtLeast(64)
        val croppedH = (displayHeight * safeCrop.heightFraction).roundToInt().coerceAtLeast(64)
        val targetRatio = aspectRatio.ratio ?: (croppedW.toFloat() / croppedH.toFloat())

        val baseShortSide = min(croppedW, croppedH)
        val effectiveShortSide = when (resolution) {
            ResolutionPreset.ORIGINAL -> baseShortSide
            else -> resolution.maxShortSide ?: baseShortSide
        }

        val (rawW, rawH) = if (targetRatio >= 1f) {
            val h = effectiveShortSide
            val w = (h * targetRatio).roundToInt()
            w to h
        } else {
            val w = effectiveShortSide
            val h = (w / targetRatio).roundToInt()
            w to h
        }

        val evenW = ((rawW.coerceIn(64, 3840) + 1) / 2) * 2
        val evenH = ((rawH.coerceIn(64, 3840) + 1) / 2) * 2
        return OutputDimensions(width = evenW, height = evenH)
    }

    fun formatTimecode(ms: Long): String {
        val clamped = ms.coerceAtLeast(0L)
        val totalTenths = clamped / 100L
        val tenths = totalTenths % 10
        val totalSeconds = clamped / 1000L
        val seconds = totalSeconds % 60
        val minutes = (totalSeconds / 60) % 60
        val hours = totalSeconds / 3600
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }

    fun formatDurationShort(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 -> String.format(Locale.US, "%dh %02dm %02ds", hours, minutes, seconds)
            minutes > 0 -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> String.format(Locale.US, "%ds", seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 100.0) {
            String.format(Locale.US, "%.0f MB", mb)
        } else if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes / 1024.0
            String.format(Locale.US, "%.0f KB", kb)
        }
    }
}
