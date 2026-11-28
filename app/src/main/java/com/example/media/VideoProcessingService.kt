package com.example.media

import android.content.Context
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Crop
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
import com.example.model.AspectRatioPreset
import com.example.model.CropRect
import com.example.model.ExportMode
import com.example.model.ExportedClip
import com.example.model.ResolutionPreset
import com.example.model.SegmentPlanner
import com.example.model.SourceVideo
import com.example.model.VideoSegment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs

data class ExportRequest(
    val source: SourceVideo,
    val segments: List<VideoSegment>,
    val cropRect: CropRect,
    val aspectRatio: AspectRatioPreset,
    val blurredFillEnabled: Boolean,
    val resolution: ResolutionPreset,
    val exportMode: ExportMode,
    val targetVideoBitrateBps: Int? = null,
    val targetMaxBytesPerPart: Long? = null,
    val strictMaxBytesPerPart: Long? = null
)

data class ExportProgressUpdate(
    val currentClipIndex: Int,
    val totalClips: Int,
    val overallProgress: Float,
    val statusMessage: String
)

/**
 * Dual-path on-device video processing engine:
 * 1) Instant zero-reencode MP4 stream-copy (FastMp4Splitter) whenever no visual effects
 *    (crop, aspect reframe, resolution scaling) are applied — 50x-200x faster.
 * 2) Hardware-accelerated Jetpack Media3 Transformer for visual transforms, blurred-fill
 *    GL shading, and bitrate-targeted strict MB compression with automatic retry.
 */
@OptIn(UnstableApi::class)
class VideoProcessingService(
    private val context: Context,
    private val storageManager: ExportStorageManager
) {

    @Volatile
    private var activeTransformer: Transformer? = null

    fun cancelActiveExport() {
        val current = activeTransformer
        if (current != null) {
            android.os.Handler(Looper.getMainLooper()).post {
                runCatching { current.cancel() }
            }
        }
    }

    suspend fun export(
        request: ExportRequest,
        onProgress: (ExportProgressUpdate) -> Unit
    ): List<ExportedClip> {
        val retained = request.segments.filter { it.isRetained && it.durationMs > 0L }
        require(retained.isNotEmpty()) { "No retained segments to export." }

        val jobDir = storageManager.createJobOutputDir()
        val createdFiles = mutableListOf<File>()

        try {
            val videoEffects = buildVideoEffects(
                source = request.source,
                cropRect = request.cropRect,
                aspectRatio = request.aspectRatio,
                blurredFillEnabled = request.blurredFillEnabled,
                resolution = request.resolution
            )

            val hasVisualEffects = videoEffects.isNotEmpty()
            val shouldCombine = request.exportMode == ExportMode.COMBINED_SINGLE_VIDEO && retained.size > 1
            val baseName = safeBaseName(request.source.displayName)

            // FAST PATH 1: File-size split via instant stream-copy when no visual transforms are active
            val fastSizeCapBytes = request.strictMaxBytesPerPart ?: request.targetMaxBytesPerPart
            if (!hasVisualEffects && !shouldCombine && fastSizeCapBytes != null) {
                val fastSizeFiles = FastMp4Splitter.splitByMaxBytes(
                    context = context,
                    source = request.source,
                    jobDir = jobDir,
                    baseName = baseName,
                    maxBytesPerPart = fastSizeCapBytes,
                    onProgress = { partIdx, pct, msg ->
                        onProgress(
                            ExportProgressUpdate(
                                currentClipIndex = partIdx,
                                totalClips = maxOf(partIdx, retained.size),
                                overallProgress = pct,
                                statusMessage = msg
                            )
                        )
                    }
                )
                if (fastSizeFiles != null && fastSizeFiles.isNotEmpty()) {
                    createdFiles.addAll(fastSizeFiles)
                    return fastSizeFiles.map { toExportedClip(it) }
                }
            }

            // FAST PATH 2: Separate clips or merged single video via instant zero-reencode stream-copy
            if (!hasVisualEffects && request.targetVideoBitrateBps == null && request.strictMaxBytesPerPart == null) {
                if (shouldCombine) {
                    val mergedFile = File(jobDir, "merged_$baseName.mp4")
                    createdFiles.add(mergedFile)
                    val fastMerged = FastMp4Splitter.mergeSegments(
                        context = context,
                        source = request.source,
                        segments = retained,
                        outputFile = mergedFile,
                        onProgress = { pct, msg ->
                            onProgress(
                                ExportProgressUpdate(
                                    currentClipIndex = 1,
                                    totalClips = 1,
                                    overallProgress = pct,
                                    statusMessage = msg
                                )
                            )
                        }
                    )
                    if (fastMerged) {
                        return listOf(toExportedClip(mergedFile))
                    } else {
                        runCatching { mergedFile.delete() }
                        createdFiles.remove(mergedFile)
                    }
                } else {
                    val fastOutFiles = retained.indices.map { idx ->
                        File(jobDir, String.format(Locale.US, "%s_part_%02d.mp4", baseName, idx + 1))
                    }
                    createdFiles.addAll(fastOutFiles)
                    val fastSplitOk = FastMp4Splitter.splitSegments(
                        context = context,
                        source = request.source,
                        segments = retained,
                        outputFiles = fastOutFiles,
                        onProgress = { partIdx, total, pct, msg ->
                            onProgress(
                                ExportProgressUpdate(
                                    currentClipIndex = partIdx,
                                    totalClips = total,
                                    overallProgress = pct,
                                    statusMessage = msg
                                )
                            )
                        }
                    )
                    if (fastSplitOk) {
                        return fastOutFiles.map { toExportedClip(it) }
                    } else {
                        fastOutFiles.forEach { runCatching { it.delete() } }
                        createdFiles.removeAll(fastOutFiles.toSet())
                    }
                }
            }

            // FULL TRANSFORM PATH: Media3 Transformer (crop, aspect ratio, blurred fill, resolution, or bitrate compression)
            if (shouldCombine) {
                val outFile = File(jobDir, "merged_$baseName.mp4")
                createdFiles.add(outFile)
                onProgress(
                    ExportProgressUpdate(
                        currentClipIndex = 1,
                        totalClips = 1,
                        overallProgress = 0.02f,
                        statusMessage = "Merging ${retained.size} kept sections into one video…"
                    )
                )
                val editedItems = retained.map { seg ->
                    val mediaItem = buildClippedMediaItem(request.source, seg)
                    EditedMediaItem.Builder(mediaItem)
                        .setEffects(Effects(emptyList(), videoEffects))
                        .build()
                }
                val sequence = EditedMediaItemSequence.Builder(editedItems).build()
                val composition = Composition.Builder(listOf(sequence)).build()

                runTransformerWithBitrateRetry(
                    outputFile = outFile,
                    hasVisualEffects = hasVisualEffects,
                    initialBitrateBps = request.targetVideoBitrateBps,
                    strictMaxBytes = request.strictMaxBytesPerPart,
                    startBlock = { transformer, path ->
                        transformer.start(composition, path)
                    },
                    onPartProgress = { partPct, statusSuffix ->
                        onProgress(
                            ExportProgressUpdate(
                                currentClipIndex = 1,
                                totalClips = 1,
                                overallProgress = partPct,
                                statusMessage = if (statusSuffix != null) {
                                    "Merging video ($statusSuffix)…"
                                } else {
                                    "Merging ${retained.size} kept sections (${(partPct * 100).toInt()}%)…"
                                }
                            )
                        )
                    }
                )
                return listOf(toExportedClip(outFile))
            } else {
                val results = mutableListOf<ExportedClip>()
                val total = retained.size

                retained.forEachIndexed { idx, segment ->
                    val partNum = idx + 1
                    val outFile = File(
                        jobDir,
                        String.format(Locale.US, "%s_part_%02d.mp4", baseName, partNum)
                    )
                    createdFiles.add(outFile)

                    val mediaItem = buildClippedMediaItem(request.source, segment)
                    val editedItem = EditedMediaItem.Builder(mediaItem)
                        .setEffects(Effects(emptyList(), videoEffects))
                        .build()

                    runTransformerWithBitrateRetry(
                        outputFile = outFile,
                        hasVisualEffects = hasVisualEffects,
                        initialBitrateBps = request.targetVideoBitrateBps,
                        strictMaxBytes = request.strictMaxBytesPerPart,
                        startBlock = { transformer, path ->
                            transformer.start(editedItem, path)
                        },
                        onPartProgress = { partPct, statusSuffix ->
                            val overall = ((idx.toFloat() + partPct) / total.toFloat()).coerceIn(0f, 1f)
                            val msg = if (statusSuffix != null) {
                                "Part $partNum of $total • $statusSuffix"
                            } else {
                                "Rendering part $partNum of $total (${(partPct * 100).toInt()}%)…"
                            }
                            onProgress(
                                ExportProgressUpdate(
                                    currentClipIndex = partNum,
                                    totalClips = total,
                                    overallProgress = overall,
                                    statusMessage = msg
                                )
                            )
                        }
                    )

                    results.add(toExportedClip(outFile))
                }
                return results
            }
        } catch (t: Throwable) {
            withContext(Dispatchers.IO) {
                createdFiles.forEach { runCatching { it.delete() } }
                runCatching { jobDir.deleteRecursively() }
            }
            throw t
        } finally {
            activeTransformer = null
        }
    }

    private fun buildClippedMediaItem(source: SourceVideo, segment: VideoSegment): MediaItem {
        val builder = MediaItem.Builder().setUri(source.uri)
        val isFullRange = segment.startMs <= 0L && segment.endMs >= source.durationMs
        if (!isFullRange) {
            builder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(segment.startMs.coerceAtLeast(0L))
                    .setEndPositionMs(segment.endMs.coerceAtMost(source.durationMs))
                    .build()
            )
        }
        return builder.build()
    }

    private fun buildVideoEffects(
        source: SourceVideo,
        cropRect: CropRect,
        aspectRatio: AspectRatioPreset,
        blurredFillEnabled: Boolean,
        resolution: ResolutionPreset
    ): List<Effect> {
        val effects = mutableListOf<Effect>()
        val safeCrop = cropRect.sanitized()

        if (safeCrop.isCropped) {
            val ndcLeft = -1f + 2f * safeCrop.left
            val ndcRight = 1f - 2f * safeCrop.right
            val ndcBottom = -1f + 2f * safeCrop.bottom
            val ndcTop = 1f - 2f * safeCrop.top
            effects.add(Crop(ndcLeft, ndcRight, ndcBottom, ndcTop))
        }

        val targetDims = SegmentPlanner.computeOutputDimensions(
            source = source,
            cropRect = safeCrop,
            aspectRatio = aspectRatio,
            resolution = resolution
        )

        val croppedW = (source.displayWidth * safeCrop.widthFraction).coerceAtLeast(1f)
        val croppedH = (source.displayHeight * safeCrop.heightFraction).coerceAtLeast(1f)
        val croppedRatio = croppedW / croppedH
        val targetRatio = targetDims.width.toFloat() / targetDims.height.toFloat()
        val aspectDiffers = abs(croppedRatio - targetRatio) > 0.025f

        if (aspectDiffers && blurredFillEnabled) {
            effects.add(BlurredBackgroundEffect(targetDims.width, targetDims.height))
        } else if (aspectDiffers || resolution != ResolutionPreset.ORIGINAL || safeCrop.isCropped) {
            effects.add(
                Presentation.createForWidthAndHeight(
                    targetDims.width,
                    targetDims.height,
                    Presentation.LAYOUT_SCALE_TO_FIT
                )
            )
        }

        return effects
    }

    private suspend fun runTransformerWithBitrateRetry(
        outputFile: File,
        hasVisualEffects: Boolean,
        initialBitrateBps: Int?,
        strictMaxBytes: Long?,
        startBlock: (Transformer, String) -> Unit,
        onPartProgress: (Float, String?) -> Unit
    ) {
        var currentBitrate = initialBitrateBps
        val maxAttempts = if (strictMaxBytes != null) 3 else 1

        for (attempt in 1..maxAttempts) {
            if (outputFile.exists()) outputFile.delete()
            val retryLabel = if (attempt > 1) {
                "Tightening bitrate (retry $attempt/$maxAttempts)"
            } else {
                null
            }
            runSingleTransform(
                outputFile = outputFile,
                hasVisualEffects = hasVisualEffects,
                videoBitrateBps = currentBitrate,
                startBlock = startBlock,
                onProgress = { pct -> onPartProgress(pct, retryLabel) }
            )

            val cap = strictMaxBytes ?: return
            val actualSize = outputFile.length()
            if (actualSize <= cap || attempt == maxAttempts) {
                return
            }

            val overshootRatio = cap.toDouble() / actualSize.toDouble()
            val baseBps = currentBitrate ?: 2_500_000
            currentBitrate = (baseBps * overshootRatio * 0.82)
                .toInt()
                .coerceAtLeast(SegmentPlanner.MIN_VIDEO_BITRATE_BPS)
        }
    }

    private suspend fun runSingleTransform(
        outputFile: File,
        hasVisualEffects: Boolean,
        videoBitrateBps: Int?,
        startBlock: (Transformer, String) -> Unit,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine<Unit> { continuation ->
            val builder = Transformer.Builder(context)

            // Only force H.264 video transcoding when visual effects or bitrate targets require it;
            // leave audio untouched (transmuxed) to save CPU/encoding time on every export.
            if (hasVisualEffects || videoBitrateBps != null) {
                builder.setVideoMimeType(MimeTypes.VIDEO_H264)
            } else {
                builder.experimentalSetTrimOptimizationEnabled(true)
            }

            if (videoBitrateBps != null) {
                val encoderSettings = VideoEncoderSettings.Builder()
                    .setBitrate(videoBitrateBps)
                    .build()
                val encoderFactory = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(encoderSettings)
                    .build()
                builder.setEncoderFactory(encoderFactory)
            }

            var progressJob: kotlinx.coroutines.Job? = null
            var transformerRef: Transformer? = null

            val listener = object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    progressJob?.cancel()
                    activeTransformer = null
                    onProgress(1f)
                    if (continuation.isActive) {
                        continuation.resume(Unit)
                    }
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    progressJob?.cancel()
                    activeTransformer = null
                    if (continuation.isActive) {
                        continuation.resumeWithException(exportException)
                    }
                }
            }

            val transformer = builder.addListener(listener).build()
            transformerRef = transformer
            activeTransformer = transformer

            continuation.invokeOnCancellation {
                progressJob?.cancel()
                android.os.Handler(Looper.getMainLooper()).post {
                    runCatching { transformerRef?.cancel() }
                    activeTransformer = null
                }
            }

            try {
                startBlock(transformer, outputFile.absolutePath)
            } catch (t: Throwable) {
                activeTransformer = null
                if (continuation.isActive) {
                    continuation.resumeWithException(t)
                }
                return@suspendCancellableCoroutine
            }

            val progressHolder = ProgressHolder()
            progressJob = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob()).launch {
                while (isActive && continuation.isActive) {
                    val state = runCatching { transformer.getProgress(progressHolder) }.getOrNull()
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress((progressHolder.progress / 100f).coerceIn(0f, 0.99f))
                    }
                    delay(120L)
                }
            }
        }
    }

    private suspend fun toExportedClip(file: File): ExportedClip {
        val (durationMs, width, height) = VideoMetadataHelper.extractFileMetadata(file)
        return ExportedClip(
            id = file.absolutePath,
            filePath = file.absolutePath,
            displayName = file.name,
            durationMs = durationMs,
            width = width,
            height = height,
            sizeBytes = file.length(),
            createdAtMs = file.lastModified()
        )
    }

    private fun safeBaseName(displayName: String): String {
        val withoutExt = displayName.substringBeforeLast(".")
        val cleaned = withoutExt.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24)
        return cleaned.ifBlank { "video" }
    }
}
