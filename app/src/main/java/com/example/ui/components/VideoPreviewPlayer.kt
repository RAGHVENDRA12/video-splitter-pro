package com.example.ui.components

import androidx.annotation.OptIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward5
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay5
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.model.AspectRatioPreset
import com.example.model.CropRect
import com.example.model.SegmentPlanner
import com.example.model.SourceVideo
import com.example.model.VideoSegment
import com.example.ui.theme.MonoMetricSmallStyle
import com.example.ui.theme.MonoTimecodeStyle
import kotlin.math.abs

@OptIn(UnstableApi::class)
@Composable
fun VideoPreviewPlayer(
    exoPlayer: ExoPlayer,
    sourceVideo: SourceVideo,
    cropRect: CropRect,
    aspectRatio: AspectRatioPreset,
    blurredFillEnabled: Boolean,
    currentPositionMs: Long,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier,
    markersMs: List<Long> = emptyList(),
    segments: List<VideoSegment> = emptyList(),
    showControls: Boolean = true,
    stepSeconds: Long = 5L,
    viewportHeightFraction: Float = 1f,
    overlayContent: (@Composable BoxScope.() -> Unit)? = null
) {
    val targetCanvasRatio = aspectRatio.ratio ?: sourceVideo.aspectRatio
    val effectiveCroppedRatio =
        (sourceVideo.displayWidth * cropRect.widthFraction) /
            (sourceVideo.displayHeight * cropRect.heightFraction).coerceAtLeast(1f)
    val hasReframeMargins = aspectRatio != AspectRatioPreset.ORIGINAL &&
        abs(targetCanvasRatio - effectiveCroppedRatio) > 0.03f

    Column(modifier = modifier.fillMaxWidth()) {
        // Cinema preview frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height((252 * viewportHeightFraction).dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF140D0F))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            // Canvas simulating output aspect ratio & optional blurred backdrop fill
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 8.dp, horizontal = 10.dp)
                    .aspectRatio(
                        ratio = targetCanvasRatio.coerceIn(0.45f, 2.2f),
                        matchHeightConstraintsFirst = targetCanvasRatio <= 1.25f
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (hasReframeMargins && blurredFillEnabled) {
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF47242A),
                                    Color(0xFF28181D),
                                    Color(0xFF4B272E)
                                )
                            )
                        } else {
                            Brush.verticalGradient(listOf(Color.Black, Color.Black))
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { onTogglePlayPause() }
                        .testTag("video_preview_surface"),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                player = exoPlayer
                            }
                        },
                        update = { view ->
                            if (view.player !== exoPlayer) {
                                view.player = exoPlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Subtle visual crop dim overlay when cropped (and not on interactive crop editor)
                    if (cropRect.isCropped && overlayContent == null) {
                        CropPreviewMaskOverlay(cropRect = cropRect)
                    }

                    // Optional custom overlay (e.g., draggable handles in CropScreen)
                    if (overlayContent != null) {
                        overlayContent()
                    }
                }
            }

            // Top-left live output badge
            val dims = SegmentPlanner.computeOutputDimensions(
                source = sourceVideo,
                cropRect = cropRect,
                aspectRatio = aspectRatio,
                resolution = com.example.model.ResolutionPreset.ORIGINAL
            )
            Surface(
                color = Color(0xB8180E10),
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = aspectRatio.label,
                        style = MonoMetricSmallStyle,
                        color = Color.White
                    )
                    if (hasReframeMargins && blurredFillEnabled) {
                        Text(
                            text = "• BLUR FILL",
                            style = MonoMetricSmallStyle,
                            color = Color(0xFFFFA5AC)
                        )
                    } else if (cropRect.isCropped) {
                        Text(
                            text = "• CROPPED",
                            style = MonoMetricSmallStyle,
                            color = Color(0xFFFFA5AC)
                        )
                    } else {
                        Text(
                            text = "• ${dims.width}×${dims.height}",
                            style = MonoMetricSmallStyle,
                            color = Color(0xFFD8C5C7)
                        )
                    }
                }
            }
        }

        if (showControls) {
            Spacer(modifier = Modifier.height(10.dp))

            // Interactive scrub timeline with markers and removed intervals
            InteractiveVideoScrubber(
                durationMs = sourceVideo.durationMs,
                currentPositionMs = currentPositionMs,
                markersMs = markersMs,
                segments = segments,
                onSeekTo = onSeekTo
            )

            Spacer(modifier = Modifier.height(4.dp))

            // Transport bar + monospaced timecodes
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = SegmentPlanner.formatTimecode(currentPositionMs),
                    style = MonoTimecodeStyle,
                    color = MaterialTheme.colorScheme.onBackground
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(
                        onClick = {
                            onSeekTo((currentPositionMs - stepSeconds * 1000L).coerceAtLeast(0L))
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("seek_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Replay5,
                            contentDescription = "Rewind $stepSeconds seconds",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Surface(
                        onClick = onTogglePlayPause,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause video" else "Play video",
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = {
                            onSeekTo(
                                (currentPositionMs + stepSeconds * 1000L)
                                    .coerceAtMost(sourceVideo.durationMs)
                            )
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("seek_forward_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Forward5,
                            contentDescription = "Forward $stepSeconds seconds",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Text(
                    text = SegmentPlanner.formatTimecode(sourceVideo.durationMs),
                    style = MonoTimecodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CropPreviewMaskOverlay(cropRect: CropRect) {
    val primaryColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = Modifier.fillMaxSize()) {
        val leftPx = size.width * cropRect.left
        val rightPx = size.width * (1f - cropRect.right)
        val topPx = size.height * cropRect.top
        val bottomPx = size.height * (1f - cropRect.bottom)
        val dimColor = Color(0x99000000)

        drawRect(dimColor, Offset(0f, 0f), Size(size.width, topPx))
        drawRect(dimColor, Offset(0f, bottomPx), Size(size.width, size.height - bottomPx))
        drawRect(dimColor, Offset(0f, topPx), Size(leftPx, bottomPx - topPx))
        drawRect(dimColor, Offset(rightPx, topPx), Size(size.width - rightPx, bottomPx - topPx))
        drawRect(
            color = primaryColor,
            topLeft = Offset(leftPx, topPx),
            size = Size((rightPx - leftPx).coerceAtLeast(1f), (bottomPx - topPx).coerceAtLeast(1f)),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
        )
    }
}

@Composable
fun InteractiveVideoScrubber(
    durationMs: Long,
    currentPositionMs: Long,
    markersMs: List<Long>,
    segments: List<VideoSegment>,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val progress = (currentPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val trackColor = MaterialTheme.colorScheme.surfaceContainer
    val activeColor = MaterialTheme.colorScheme.primary
    val removedColor = MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
    val markerColor = Color.White

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
            .semantics { contentDescription = "Video timeline scrubber" }
            .testTag("video_scrubber")
            .pointerInput(safeDuration) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekTo((frac * safeDuration).toLong())
                }
            }
            .pointerInput(safeDuration) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    onSeekTo((frac * safeDuration).toLong())
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val trackHeight = 10.dp.toPx()
            val trackTop = (size.height - trackHeight) / 2f
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

            // Base track
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackHeight),
                cornerRadius = corner
            )

            // Highlight removed segments if in Manual mode
            segments.filter { !it.isRetained }.forEach { seg ->
                val x1 = (seg.startMs.toFloat() / safeDuration) * size.width
                val x2 = (seg.endMs.toFloat() / safeDuration) * size.width
                drawRect(
                    color = removedColor,
                    topLeft = Offset(x1, trackTop),
                    size = Size((x2 - x1).coerceAtLeast(2f), trackHeight)
                )
            }

            // Played progress bar
            val playheadX = progress * size.width
            drawRoundRect(
                color = activeColor,
                topLeft = Offset(0f, trackTop),
                size = Size(playheadX.coerceAtLeast(4f), trackHeight),
                cornerRadius = corner
            )

            // Manual cut marker ticks
            markersMs.forEach { marker ->
                val mx = (marker.toFloat() / safeDuration) * size.width
                drawLine(
                    color = activeColor,
                    start = Offset(mx, trackTop - 5.dp.toPx()),
                    end = Offset(mx, trackTop + trackHeight + 5.dp.toPx()),
                    strokeWidth = 3.dp.toPx()
                )
                drawCircle(
                    color = markerColor,
                    radius = 2.5.dp.toPx(),
                    center = Offset(mx, size.height / 2f)
                )
            }

            // Playhead thumb
            drawCircle(
                color = activeColor,
                radius = 9.dp.toPx(),
                center = Offset(playheadX.coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), size.height / 2f)
            )
            drawCircle(
                color = Color.White,
                radius = 4.dp.toPx(),
                center = Offset(playheadX.coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), size.height / 2f)
            )
        }
    }
}
