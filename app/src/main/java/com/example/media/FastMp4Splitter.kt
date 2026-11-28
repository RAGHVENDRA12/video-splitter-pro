package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import com.example.model.SourceVideo
import com.example.model.VideoSegment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

/**
 * Zero-reencode MP4 stream-copy splitter & concatenator backed by Android's native
 * MediaExtractor + MediaMuxer. Runs 50x-200x faster than full transcoding with zero
 * quality loss whenever no crop, aspect-ratio, resolution, or bitrate re-encode is needed.
 */
object FastMp4Splitter {

    private val SUPPORTED_VIDEO_MIMES = setOf(
        MediaFormat.MIMETYPE_VIDEO_AVC,
        MediaFormat.MIMETYPE_VIDEO_HEVC,
        MediaFormat.MIMETYPE_VIDEO_MPEG4,
        MediaFormat.MIMETYPE_VIDEO_H263
    )

    private val SUPPORTED_AUDIO_MIMES = setOf(
        MediaFormat.MIMETYPE_AUDIO_AAC,
        MediaFormat.MIMETYPE_AUDIO_AMR_NB,
        MediaFormat.MIMETYPE_AUDIO_AMR_WB
    )

    private data class TrackInfo(
        val sourceVideoTrack: Int,
        val sourceAudioTrack: Int,
        val videoFormat: MediaFormat,
        val audioFormat: MediaFormat?,
        val maxBufferSize: Int
    )

    /**
     * Splits [source] into separate MP4 files matching [segments] using zero-reencode stream copy.
     * Returns null if the source codecs/container are incompatible with MP4 MediaMuxer so caller
     * can seamlessly fall back to Media3 Transformer.
     */
    suspend fun splitSegments(
        context: Context,
        source: SourceVideo,
        segments: List<VideoSegment>,
        outputFiles: List<File>,
        onProgress: (clipIndex: Int, totalClips: Int, overallProgress: Float, status: String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (segments.size != outputFiles.size || segments.isEmpty()) return@withContext false

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, source.uri, null)
            val tracks = inspectTracks(extractor) ?: return@withContext false

            var buffer = ByteBuffer.allocateDirect(tracks.maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            val total = segments.size

            segments.forEachIndexed { idx, segment ->
                coroutineContext.ensureActive()
                val outFile = outputFiles[idx]
                if (outFile.exists()) outFile.delete()

                val partNum = idx + 1
                onProgress(
                    partNum,
                    total,
                    (idx.toFloat() / total.toFloat()).coerceIn(0f, 0.99f),
                    "Fast splitting part $partNum of $total…"
                )

                val ok = writeSingleSegment(
                    extractor = extractor,
                    tracks = tracks,
                    rotationDegrees = source.rotationDegrees,
                    startUs = segment.startMs * 1000L,
                    endUs = segment.endMs * 1000L,
                    outputFile = outFile,
                    bufferProvider = { needed ->
                        if (needed > buffer.capacity()) {
                            buffer = ByteBuffer.allocateDirect(needed + 65_536)
                        }
                        buffer
                    },
                    bufferInfo = bufferInfo,
                    onSegmentProgress = { segFrac ->
                        val overall = ((idx.toFloat() + segFrac) / total.toFloat()).coerceIn(0f, 0.99f)
                        onProgress(
                            partNum,
                            total,
                            overall,
                            "Fast splitting part $partNum of $total (${(segFrac * 100).toInt()}%)…"
                        )
                    }
                )
                if (!ok || !outFile.exists() || outFile.length() == 0L) {
                    return@withContext false
                }
            }
            true
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            false
        } finally {
            runCatching { extractor.release() }
        }
    }

    /**
     * Merges multiple retained [segments] from the same [source] into a single MP4 via stream-copy.
     * Returns false if source codecs cannot be muxed directly so caller can fall back to Transformer.
     */
    suspend fun mergeSegments(
        context: Context,
        source: SourceVideo,
        segments: List<VideoSegment>,
        outputFile: File,
        onProgress: (overallProgress: Float, status: String) -> Unit
    ): Boolean = withContext(Dispatchers.IO) {
        if (segments.isEmpty()) return@withContext false
        if (outputFile.exists()) outputFile.delete()

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            extractor.setDataSource(context, source.uri, null)
            val tracks = inspectTracks(extractor) ?: return@withContext false

            extractor.selectTrack(tracks.sourceVideoTrack)
            if (tracks.sourceAudioTrack >= 0) {
                extractor.selectTrack(tracks.sourceAudioTrack)
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (source.rotationDegrees != 0) {
                muxer.setOrientationHint(source.rotationDegrees)
            }
            val muxerVideoTrack = muxer.addTrack(tracks.videoFormat)
            val muxerAudioTrack = if (tracks.audioFormat != null) {
                muxer.addTrack(tracks.audioFormat)
            } else {
                -1
            }
            muxer.start()
            muxerStarted = true

            var buffer = ByteBuffer.allocateDirect(tracks.maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L
            var timelineOffsetUs = 0L
            val totalRetainedUs = segments.sumOf { it.durationMs * 1000L }.coerceAtLeast(1L)
            var writtenDurationUs = 0L
            var packetCounter = 0

            for ((segIdx, segment) in segments.withIndex()) {
                coroutineContext.ensureActive()
                val segStartUs = segment.startMs * 1000L
                val segEndUs = segment.endMs * 1000L
                if (segEndUs <= segStartUs) continue

                extractor.seekTo(segStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

                var segmentBaseUs = -1L
                var videoReachedEnd = false
                var audioReachedEnd = tracks.sourceAudioTrack < 0
                var segMaxRelativeUs = 0L

                while (true) {
                    if (++packetCounter % 64 == 0) {
                        coroutineContext.ensureActive()
                    }
                    val trackIdx = extractor.sampleTrackIndex
                    if (trackIdx < 0) break

                    val sampleTimeUs = extractor.sampleTime
                    if (sampleTimeUs < 0) {
                        extractor.advance()
                        continue
                    }

                    val isVideo = trackIdx == tracks.sourceVideoTrack
                    val isAudio = trackIdx == tracks.sourceAudioTrack

                    if (segmentBaseUs < 0L) {
                        // Start every merged section cleanly on a video keyframe
                        if (!isVideo) {
                            extractor.advance()
                            continue
                        }
                        val isSync = (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        if (!isSync && sampleTimeUs < segEndUs) {
                            extractor.advance()
                            continue
                        }
                        segmentBaseUs = sampleTimeUs
                    }

                    if (isVideo && sampleTimeUs >= segEndUs) {
                        videoReachedEnd = true
                    }
                    if (isAudio && sampleTimeUs >= segEndUs) {
                        audioReachedEnd = true
                    }
                    if (videoReachedEnd && audioReachedEnd) break

                    if ((isVideo && !videoReachedEnd) || (isAudio && !audioReachedEnd)) {
                        val relPtsUs = sampleTimeUs - segmentBaseUs
                        if (relPtsUs >= 0L) {
                            val needed = extractor.sampleSize.toInt().coerceAtLeast(1)
                            if (needed > buffer.capacity()) {
                                buffer = ByteBuffer.allocateDirect(needed + 65_536)
                            }
                            buffer.clear()
                            val sampleSize = extractor.readSampleData(buffer, 0)
                            if (sampleSize > 0) {
                                var pts = timelineOffsetUs + relPtsUs
                                val targetMuxerTrack = if (isVideo) muxerVideoTrack else muxerAudioTrack
                                if (isVideo) {
                                    if (lastVideoPtsUs >= 0L && pts <= lastVideoPtsUs) {
                                        pts = lastVideoPtsUs + 1_000L
                                    }
                                    lastVideoPtsUs = pts
                                } else {
                                    if (lastAudioPtsUs >= 0L && pts <= lastAudioPtsUs) {
                                        pts = lastAudioPtsUs + 1_000L
                                    }
                                    lastAudioPtsUs = pts
                                }
                                if (relPtsUs > segMaxRelativeUs) segMaxRelativeUs = relPtsUs

                                bufferInfo.offset = 0
                                bufferInfo.size = sampleSize
                                bufferInfo.presentationTimeUs = pts
                                bufferInfo.flags = mapSampleFlags(extractor.sampleFlags)
                                muxer.writeSampleData(targetMuxerTrack, buffer, bufferInfo)
                            }
                        }
                    }

                    if (packetCounter % 120 == 0) {
                        val progress = ((writtenDurationUs + segMaxRelativeUs).toFloat() / totalRetainedUs.toFloat())
                            .coerceIn(0f, 0.99f)
                        onProgress(
                            progress,
                            "Fast merging section ${segIdx + 1} of ${segments.size} (${(progress * 100).toInt()}%)…"
                        )
                    }

                    if (!extractor.advance()) break
                }

                writtenDurationUs += segMaxRelativeUs
                timelineOffsetUs = maxOf(lastVideoPtsUs, lastAudioPtsUs, timelineOffsetUs) + 33_333L
            }

            if (lastVideoPtsUs < 0L) return@withContext false

            muxer.stop()
            muxerStarted = false
            muxer.release()
            muxer = null
            onProgress(1f, "Merge complete")
            outputFile.exists() && outputFile.length() > 0L
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            false
        } finally {
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Streams the source MP4 directly into keyframe-aligned parts each strictly <= [maxBytesPerPart].
     * Returns the list of created files on success, or null if a single GOP exceeds [maxBytesPerPart]
     * or codecs are unsupported (triggering bitrate-targeted Transformer fallback).
     */
    suspend fun splitByMaxBytes(
        context: Context,
        source: SourceVideo,
        jobDir: File,
        baseName: String,
        maxBytesPerPart: Long,
        onProgress: (partIndex: Int, overallProgress: Float, status: String) -> Unit
    ): List<File>? = withContext(Dispatchers.IO) {
        // Reserve 6% MP4 moov/stbl container overhead so final file stays strictly under ceiling
        val softRolloverBytes = (maxBytesPerPart * 0.93).toLong().coerceAtLeast(256_000L)
        val createdFiles = mutableListOf<File>()
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            extractor.setDataSource(context, source.uri, null)
            val tracks = inspectTracks(extractor) ?: return@withContext null

            extractor.selectTrack(tracks.sourceVideoTrack)
            if (tracks.sourceAudioTrack >= 0) {
                extractor.selectTrack(tracks.sourceAudioTrack)
            }

            var buffer = ByteBuffer.allocateDirect(tracks.maxBufferSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var partIndex = 0
            var muxerVideoTrack = -1
            var muxerAudioTrack = -1
            var currentPartBytes = 0L
            var partBasePtsUs = -1L
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L
            var currentFile: File? = null
            var packetCounter = 0
            val totalDurationUs = (source.durationMs * 1000L).coerceAtLeast(1L)

            fun openNextPart(): Boolean {
                if (muxerStarted) {
                    muxer?.stop()
                    muxerStarted = false
                }
                muxer?.release()
                muxer = null

                // Validate finished file stayed strictly within ceiling
                val finished = currentFile
                if (finished != null && finished.length() > maxBytesPerPart) {
                    return false
                }

                partIndex++
                val nextFile = File(
                    jobDir,
                    String.format(Locale.US, "%s_part_%02d.mp4", baseName, partIndex)
                )
                if (nextFile.exists()) nextFile.delete()
                createdFiles.add(nextFile)
                currentFile = nextFile

                val newMuxer = MediaMuxer(nextFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                if (source.rotationDegrees != 0) {
                    newMuxer.setOrientationHint(source.rotationDegrees)
                }
                muxerVideoTrack = newMuxer.addTrack(tracks.videoFormat)
                muxerAudioTrack = if (tracks.audioFormat != null) {
                    newMuxer.addTrack(tracks.audioFormat)
                } else {
                    -1
                }
                newMuxer.start()
                muxer = newMuxer
                muxerStarted = true
                currentPartBytes = 0L
                partBasePtsUs = -1L
                lastVideoPtsUs = -1L
                lastAudioPtsUs = -1L
                return true
            }

            if (!openNextPart()) return@withContext null

            while (true) {
                if (++packetCounter % 64 == 0) {
                    coroutineContext.ensureActive()
                }
                val trackIdx = extractor.sampleTrackIndex
                if (trackIdx < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs < 0) {
                    extractor.advance()
                    continue
                }

                val isVideo = trackIdx == tracks.sourceVideoTrack
                val isAudio = trackIdx == tracks.sourceAudioTrack
                if (!isVideo && !isAudio) {
                    extractor.advance()
                    continue
                }

                val isSync = (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0

                // Roll over cleanly to next part on a video keyframe before crossing MB ceiling
                if (isVideo && isSync && currentPartBytes >= softRolloverBytes && lastVideoPtsUs >= 0L) {
                    if (!openNextPart()) {
                        createdFiles.forEach { runCatching { it.delete() } }
                        return@withContext null
                    }
                }

                if (partBasePtsUs < 0L) {
                    if (!isVideo) {
                        extractor.advance()
                        continue
                    }
                    partBasePtsUs = sampleTimeUs
                }

                val relPts = sampleTimeUs - partBasePtsUs
                if (relPts >= 0L) {
                    val needed = extractor.sampleSize.toInt().coerceAtLeast(1)
                    if (needed > buffer.capacity()) {
                        buffer = ByteBuffer.allocateDirect(needed + 65_536)
                    }
                    buffer.clear()
                    val sampleSize = extractor.readSampleData(buffer, 0)
                    if (sampleSize > 0) {
                        var pts = relPts
                        val targetTrack = if (isVideo) muxerVideoTrack else muxerAudioTrack
                        if (isVideo) {
                            if (lastVideoPtsUs >= 0L && pts <= lastVideoPtsUs) {
                                pts = lastVideoPtsUs + 1_000L
                            }
                            lastVideoPtsUs = pts
                        } else {
                            if (lastAudioPtsUs >= 0L && pts <= lastAudioPtsUs) {
                                pts = lastAudioPtsUs + 1_000L
                            }
                            lastAudioPtsUs = pts
                        }

                        bufferInfo.offset = 0
                        bufferInfo.size = sampleSize
                        bufferInfo.presentationTimeUs = pts
                        bufferInfo.flags = mapSampleFlags(extractor.sampleFlags)
                        muxer?.writeSampleData(targetTrack, buffer, bufferInfo)
                        currentPartBytes += sampleSize
                    }
                }

                if (packetCounter % 160 == 0) {
                    val pct = (sampleTimeUs.toFloat() / totalDurationUs.toFloat()).coerceIn(0f, 0.99f)
                    onProgress(
                        partIndex,
                        pct,
                        "Fast size-splitting part $partIndex (${(pct * 100).toInt()}%)…"
                    )
                }

                if (!extractor.advance()) break
            }

            if (muxerStarted) {
                muxer?.stop()
                muxerStarted = false
            }
            muxer?.release()
            muxer = null

            // Verify every generated file is non-empty and strictly <= maxBytesPerPart
            val valid = createdFiles.isNotEmpty() &&
                createdFiles.all { it.exists() && it.length() in 1L..maxBytesPerPart }

            if (!valid) {
                createdFiles.forEach { runCatching { it.delete() } }
                return@withContext null
            }

            createdFiles
        } catch (t: Throwable) {
            createdFiles.forEach { runCatching { it.delete() } }
            if (t is kotlinx.coroutines.CancellationException) throw t
            null
        } finally {
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private suspend fun writeSingleSegment(
        extractor: MediaExtractor,
        tracks: TrackInfo,
        rotationDegrees: Int,
        startUs: Long,
        endUs: Long,
        outputFile: File,
        bufferProvider: (Int) -> ByteBuffer,
        bufferInfo: MediaCodec.BufferInfo,
        onSegmentProgress: (Float) -> Unit
    ): Boolean {
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        try {
            extractor.unselectTrack(tracks.sourceVideoTrack)
            if (tracks.sourceAudioTrack >= 0) {
                extractor.unselectTrack(tracks.sourceAudioTrack)
            }
            extractor.selectTrack(tracks.sourceVideoTrack)
            if (tracks.sourceAudioTrack >= 0) {
                extractor.selectTrack(tracks.sourceAudioTrack)
            }

            if (startUs > 0L) {
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                // If closest sync jumped past endUs, step back to previous sync
                if (extractor.sampleTime >= endUs) {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                }
            } else {
                extractor.seekTo(0L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            if (rotationDegrees != 0) {
                muxer.setOrientationHint(rotationDegrees)
            }
            val muxerVideoTrack = muxer.addTrack(tracks.videoFormat)
            val muxerAudioTrack = if (tracks.audioFormat != null) {
                muxer.addTrack(tracks.audioFormat)
            } else {
                -1
            }
            muxer.start()
            muxerStarted = true

            val maxDurationUs = (endUs - startUs).coerceAtLeast(100_000L)
            var basePtsUs = -1L
            var lastVideoPtsUs = -1L
            var lastAudioPtsUs = -1L
            var videoDone = false
            var audioDone = tracks.sourceAudioTrack < 0
            var packetCount = 0

            while (true) {
                if (++packetCount % 64 == 0) {
                    coroutineContext.ensureActive()
                }
                val trackIdx = extractor.sampleTrackIndex
                if (trackIdx < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs < 0) {
                    extractor.advance()
                    continue
                }

                val isVideo = trackIdx == tracks.sourceVideoTrack
                val isAudio = trackIdx == tracks.sourceAudioTrack

                if (basePtsUs < 0L) {
                    if (!isVideo) {
                        extractor.advance()
                        continue
                    }
                    val isSync = (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                    if (!isSync && sampleTimeUs < endUs) {
                        extractor.advance()
                        continue
                    }
                    basePtsUs = sampleTimeUs
                }

                val relPts = sampleTimeUs - basePtsUs
                val effectiveLimitUs = if (startUs == 0L) {
                    endUs
                } else {
                    // Never exceed requested segment duration (e.g. <= 60s for Status clips)
                    minOf(endUs, basePtsUs + maxDurationUs)
                }

                if (isVideo && sampleTimeUs >= effectiveLimitUs && lastVideoPtsUs >= 0L) {
                    videoDone = true
                }
                if (isAudio && sampleTimeUs >= effectiveLimitUs && lastAudioPtsUs >= 0L) {
                    audioDone = true
                }
                if (videoDone && audioDone) break

                if ((isVideo && !videoDone) || (isAudio && !audioDone)) {
                    if (relPts >= 0L) {
                        val needed = extractor.sampleSize.toInt().coerceAtLeast(1)
                        val buf = bufferProvider(needed)
                        buf.clear()
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize > 0) {
                            var pts = relPts
                            val targetTrack = if (isVideo) muxerVideoTrack else muxerAudioTrack
                            if (isVideo) {
                                if (lastVideoPtsUs >= 0L && pts <= lastVideoPtsUs) {
                                    pts = lastVideoPtsUs + 1_000L
                                }
                                lastVideoPtsUs = pts
                            } else {
                                if (lastAudioPtsUs >= 0L && pts <= lastAudioPtsUs) {
                                    pts = lastAudioPtsUs + 1_000L
                                }
                                lastAudioPtsUs = pts
                            }

                            bufferInfo.offset = 0
                            bufferInfo.size = sampleSize
                            bufferInfo.presentationTimeUs = pts
                            bufferInfo.flags = mapSampleFlags(extractor.sampleFlags)
                            muxer.writeSampleData(targetTrack, buf, bufferInfo)
                        }
                    }
                }

                if (packetCount % 160 == 0 && relPts >= 0L) {
                    onSegmentProgress((relPts.toFloat() / maxDurationUs.toFloat()).coerceIn(0f, 0.99f))
                }

                if (!extractor.advance()) break
            }

            if (lastVideoPtsUs < 0L) return false

            muxer.stop()
            muxerStarted = false
            muxer.release()
            muxer = null
            onSegmentProgress(1f)
            return true
        } finally {
            runCatching {
                if (muxerStarted) muxer?.stop()
            }
            runCatching { muxer?.release() }
        }
    }

    private fun inspectTracks(extractor: MediaExtractor): TrackInfo? {
        var videoTrack = -1
        var audioTrack = -1
        var videoFormat: MediaFormat? = null
        var audioFormat: MediaFormat? = null
        var maxInputSize = 1024 * 1024

        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (videoTrack < 0 && mime.startsWith("video/")) {
                if (mime !in SUPPORTED_VIDEO_MIMES) return null
                videoTrack = i
                videoFormat = format
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxInputSize = maxOf(maxInputSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            } else if (audioTrack < 0 && mime.startsWith("audio/")) {
                if (mime !in SUPPORTED_AUDIO_MIMES) return null
                audioTrack = i
                audioFormat = format
                if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    maxInputSize = maxOf(maxInputSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                }
            }
        }

        val vFmt = videoFormat ?: return null
        // Cap initial buffer allocation at 4MB (grows dynamically if needed)
        val safeInitialCap = maxInputSize.coerceIn(512 * 1024, 4 * 1024 * 1024)
        return TrackInfo(
            sourceVideoTrack = videoTrack,
            sourceAudioTrack = audioTrack,
            videoFormat = vFmt,
            audioFormat = audioFormat,
            maxBufferSize = safeInitialCap
        )
    }

    private fun mapSampleFlags(extractorFlags: Int): Int {
        var flags = 0
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_KEY_FRAME
        }
        if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_PARTIAL_FRAME) != 0) {
            flags = flags or MediaCodec.BUFFER_FLAG_PARTIAL_FRAME
        }
        return flags
    }
}
