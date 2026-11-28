package com.example.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import com.example.model.CropRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlin.math.min

/**
 * On-device multi-frame luminance detector for letterbox and pillarbox black bars.
 * Guards against naturally dark scenes by ignoring near-black frames and intersecting
 * detected edge thicknesses across all valid sampled frames.
 */
object BlackBarDetector {

    private const val SAMPLE_COUNT = 6
    private const val LUMA_THRESHOLD = 22
    private const val NON_BLACK_PIXEL_FRACTION_LIMIT = 0.06f
    private const val MIN_SIGNIFICANT_BAR = 0.03f
    private const val MAX_ALLOWED_BAR_PER_SIDE = 0.38f

    suspend fun detect(
        context: Context,
        uri: Uri,
        durationMs: Long,
        onProgress: (Float) -> Unit
    ): Result<CropRect?> = withContext(Dispatchers.Default) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                var minTop = 1f
                var minBottom = 1f
                var minLeft = 1f
                var minRight = 1f
                var validFramesAnalyzed = 0

                val safeStartUs = (durationMs * 50L).coerceAtMost(durationMs * 500L) // ~5%
                val safeEndUs = (durationMs * 950L).coerceAtLeast(safeStartUs + 1_000L) // ~95%
                val spanUs = (safeEndUs - safeStartUs).coerceAtLeast(1_000L)

                for (i in 0 until SAMPLE_COUNT) {
                    coroutineContext.ensureActive()
                    val fraction = if (SAMPLE_COUNT > 1) i.toFloat() / (SAMPLE_COUNT - 1) else 0.5f
                    val timeUs = safeStartUs + (spanUs * fraction).toLong()
                    val rawFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        retriever.getScaledFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                            200,
                            200
                        )
                    } else {
                        retriever.getFrameAtTime(
                            timeUs,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        )
                    }
                    onProgress((i + 1).toFloat() / SAMPLE_COUNT)

                    if (rawFrame != null) {
                        val scaled = scaleDownForAnalysis(rawFrame)
                        if (scaled !== rawFrame) rawFrame.recycle()
                        try {
                            val margins = measureBlackMargins(scaled)
                            if (margins != null) {
                                validFramesAnalyzed++
                                minTop = min(minTop, margins.top)
                                minBottom = min(minBottom, margins.bottom)
                                minLeft = min(minLeft, margins.left)
                                minRight = min(minRight, margins.right)
                            }
                        } finally {
                            scaled.recycle()
                        }
                    }
                }

                if (validFramesAnalyzed == 0) {
                    return@runCatching null
                }

                val proposed = CropRect(
                    left = if (minLeft >= MIN_SIGNIFICANT_BAR) minLeft.coerceAtMost(MAX_ALLOWED_BAR_PER_SIDE) else 0f,
                    top = if (minTop >= MIN_SIGNIFICANT_BAR) minTop.coerceAtMost(MAX_ALLOWED_BAR_PER_SIDE) else 0f,
                    right = if (minRight >= MIN_SIGNIFICANT_BAR) minRight.coerceAtMost(MAX_ALLOWED_BAR_PER_SIDE) else 0f,
                    bottom = if (minBottom >= MIN_SIGNIFICANT_BAR) minBottom.coerceAtMost(MAX_ALLOWED_BAR_PER_SIDE) else 0f
                ).sanitized()

                if (proposed.isCropped) proposed else null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }

    private fun scaleDownForAnalysis(bitmap: Bitmap): Bitmap {
        val maxDim = 240
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val scale = maxDim.toFloat() / maxOf(w, h).toFloat()
        val targetW = (w * scale).toInt().coerceAtLeast(32)
        val targetH = (h * scale).toInt().coerceAtLeast(32)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun measureBlackMargins(bitmap: Bitmap): CropRect? {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return null

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        fun lumaAt(x: Int, y: Int): Int {
            val c = pixels[y * w + x]
            return (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        }

        // Skip naturally dark / fade-to-black frames (>88% dark pixels)
        var brightPixels = 0
        val step = 2
        var totalSampled = 0
        for (y in 0 until h step step) {
            for (x in 0 until w step step) {
                totalSampled++
                if (lumaAt(x, y) > LUMA_THRESHOLD) brightPixels++
            }
        }
        if (totalSampled == 0 || brightPixels.toFloat() / totalSampled < 0.12f) {
            return null
        }

        val maxRowNonBlack = (w * NON_BLACK_PIXEL_FRACTION_LIMIT).toInt().coerceAtLeast(1)
        val maxColNonBlack = (h * NON_BLACK_PIXEL_FRACTION_LIMIT).toInt().coerceAtLeast(1)

        var topRows = 0
        for (y in 0 until (h * MAX_ALLOWED_BAR_PER_SIDE).toInt()) {
            var nonBlack = 0
            for (x in 0 until w) {
                if (lumaAt(x, y) > LUMA_THRESHOLD) nonBlack++
            }
            if (nonBlack <= maxRowNonBlack) topRows++ else break
        }

        var bottomRows = 0
        for (y in h - 1 downTo h - (h * MAX_ALLOWED_BAR_PER_SIDE).toInt()) {
            var nonBlack = 0
            for (x in 0 until w) {
                if (lumaAt(x, y) > LUMA_THRESHOLD) nonBlack++
            }
            if (nonBlack <= maxRowNonBlack) bottomRows++ else break
        }

        var leftCols = 0
        for (x in 0 until (w * MAX_ALLOWED_BAR_PER_SIDE).toInt()) {
            var nonBlack = 0
            for (y in 0 until h) {
                if (lumaAt(x, y) > LUMA_THRESHOLD) nonBlack++
            }
            if (nonBlack <= maxColNonBlack) leftCols++ else break
        }

        var rightCols = 0
        for (x in w - 1 downTo w - (w * MAX_ALLOWED_BAR_PER_SIDE).toInt()) {
            var nonBlack = 0
            for (y in 0 until h) {
                if (lumaAt(x, y) > LUMA_THRESHOLD) nonBlack++
            }
            if (nonBlack <= maxColNonBlack) rightCols++ else break
        }

        return CropRect(
            left = leftCols.toFloat() / w,
            top = topRows.toFloat() / h,
            right = rightCols.toFloat() / w,
            bottom = bottomRows.toFloat() / h
        )
    }
}
