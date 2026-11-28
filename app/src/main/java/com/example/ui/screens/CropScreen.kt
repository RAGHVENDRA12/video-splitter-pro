package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.model.AspectRatioPreset
import com.example.model.BlackBarScanState
import com.example.model.CropRect
import com.example.model.EditorUiState
import com.example.ui.components.VideoPreviewPlayer
import com.example.ui.theme.MonoMetricSmallStyle
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class DragHandle { NONE, LEFT, RIGHT, TOP, BOTTOM }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(
    uiState: EditorUiState,
    exoPlayer: ExoPlayer,
    currentPositionMs: Long,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onDetectBlackBars: () -> Unit,
    onApplyCrop: (CropRect) -> Unit,
    onNavigateBack: () -> Unit
) {
    val video = uiState.sourceVideo
    var draftCrop by remember(video?.uri) { mutableStateOf(uiState.cropRect) }

    // Sync auto-detected black bars into draft crop immediately when detection finishes
    LaunchedEffect(uiState.blackBarScanState) {
        val scan = uiState.blackBarScanState
        if (scan is BlackBarScanState.Detected) {
            draftCrop = scan.proposedCrop
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("crop_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.crop_screen_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = { draftCrop = CropRect.FULL },
                        modifier = Modifier.testTag("crop_reset_action")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_reset_crop)
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { draftCrop = CropRect.FULL },
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("crop_reset_button")
                    ) {
                        Text(stringResource(R.string.action_reset_crop))
                    }
                    Button(
                        onClick = {
                            onApplyCrop(draftCrop.sanitized())
                            onNavigateBack()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .heightIn(min = 50.dp)
                            .testTag("apply_crop_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_apply_crop))
                    }
                }
            }
        }
    ) { innerPadding ->
        if (video == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("No video selected")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Interactive preview with draggable edge crop frame and rule-of-thirds grid
                VideoPreviewPlayer(
                    exoPlayer = exoPlayer,
                    sourceVideo = video,
                    cropRect = draftCrop,
                    aspectRatio = AspectRatioPreset.ORIGINAL,
                    blurredFillEnabled = false,
                    currentPositionMs = currentPositionMs,
                    isPlaying = isPlaying,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekTo = onSeekTo,
                    viewportHeightFraction = 1.15f,
                    overlayContent = {
                        InteractiveCropOverlay(
                            cropRect = draftCrop,
                            onCropChange = { draftCrop = it }
                        )
                    }
                )

                // Auto black-bar detection card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Auto Black-Bar Detection",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val statusText = when (val s = uiState.blackBarScanState) {
                                    is BlackBarScanState.Scanning -> stringResource(R.string.crop_status_scanning)
                                    is BlackBarScanState.Detected -> "Detected bars applied — drag edges to refine"
                                    is BlackBarScanState.NoBarsFound -> stringResource(R.string.crop_status_none)
                                    is BlackBarScanState.Error -> s.message
                                    BlackBarScanState.Idle -> "Scan frames for letterbox or pillarbox bars"
                                }
                                Text(
                                    text = statusText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = onDetectBlackBars,
                                enabled = uiState.blackBarScanState !is BlackBarScanState.Scanning,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .testTag("crop_screen_detect_button")
                            ) {
                                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        if (uiState.blackBarScanState is BlackBarScanState.Scanning) {
                            Spacer(modifier = Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { uiState.blackBarScanState.progress.coerceIn(0f, 1f) },
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                        }
                    }
                }

                // Precision edge sliders
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val croppedW = (video.displayWidth * draftCrop.widthFraction).roundToInt()
                        val croppedH = (video.displayHeight * draftCrop.heightFraction).roundToInt()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Manual Edge Crop",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${croppedW}×${croppedH}px",
                                style = MonoMetricSmallStyle,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        CropSliderRow(
                            label = stringResource(R.string.crop_top),
                            value = draftCrop.top,
                            onValueChange = { v ->
                                draftCrop = draftCrop.copy(top = v).sanitized()
                            }
                        )
                        CropSliderRow(
                            label = stringResource(R.string.crop_bottom),
                            value = draftCrop.bottom,
                            onValueChange = { v ->
                                draftCrop = draftCrop.copy(bottom = v).sanitized()
                            }
                        )
                        CropSliderRow(
                            label = stringResource(R.string.crop_left),
                            value = draftCrop.left,
                            onValueChange = { v ->
                                draftCrop = draftCrop.copy(left = v).sanitized()
                            }
                        )
                        CropSliderRow(
                            label = stringResource(R.string.crop_right),
                            value = draftCrop.right,
                            onValueChange = { v ->
                                draftCrop = draftCrop.copy(right = v).sanitized()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CropSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(64.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..0.42f,
            colors = SliderDefaults.colors(
                thumbColor = MaterialTheme.colorScheme.primary,
                activeTrackColor = MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainer
            ),
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${(value * 100).roundToInt()}%",
            style = MonoMetricSmallStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(40.dp)
        )
    }
}

@Composable
private fun InteractiveCropOverlay(
    cropRect: CropRect,
    onCropChange: (CropRect) -> Unit
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    var activeHandle by remember { mutableStateOf(DragHandle.NONE) }
    var latestCrop by remember { mutableStateOf(cropRect) }
    latestCrop = cropRect

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .testTag("interactive_crop_canvas")
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { start ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val nx = start.x / w
                        val ny = start.y / h
                        val leftX = latestCrop.left
                        val rightX = 1f - latestCrop.right
                        val topY = latestCrop.top
                        val bottomY = 1f - latestCrop.bottom

                        val distances = listOf(
                            DragHandle.LEFT to abs(nx - leftX),
                            DragHandle.RIGHT to abs(nx - rightX),
                            DragHandle.TOP to abs(ny - topY),
                            DragHandle.BOTTOM to abs(ny - bottomY)
                        )
                        val nearest = distances.minByOrNull { it.second }
                        activeHandle = if (nearest != null && nearest.second < 0.22f) {
                            nearest.first
                        } else {
                            DragHandle.NONE
                        }
                    },
                    onDragEnd = { activeHandle = DragHandle.NONE },
                    onDragCancel = { activeHandle = DragHandle.NONE },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val dx = dragAmount.x / w
                        val dy = dragAmount.y / h

                        val updated = when (activeHandle) {
                            DragHandle.LEFT -> latestCrop.copy(left = (latestCrop.left + dx).coerceIn(0f, 0.42f))
                            DragHandle.RIGHT -> latestCrop.copy(right = (latestCrop.right - dx).coerceIn(0f, 0.42f))
                            DragHandle.TOP -> latestCrop.copy(top = (latestCrop.top + dy).coerceIn(0f, 0.42f))
                            DragHandle.BOTTOM -> latestCrop.copy(bottom = (latestCrop.bottom - dy).coerceIn(0f, 0.42f))
                            DragHandle.NONE -> latestCrop
                        }.sanitized()
                        onCropChange(updated)
                    }
                )
            }
    ) {
        val leftPx = size.width * cropRect.left
        val rightPx = size.width * (1f - cropRect.right)
        val topPx = size.height * cropRect.top
        val bottomPx = size.height * (1f - cropRect.bottom)
        val rectW = (rightPx - leftPx).coerceAtLeast(2f)
        val rectH = (bottomPx - topPx).coerceAtLeast(2f)
        val scrim = Color(0xA6000000)

        // Dim cropped-out borders
        drawRect(scrim, Offset(0f, 0f), Size(size.width, topPx))
        drawRect(scrim, Offset(0f, bottomPx), Size(size.width, size.height - bottomPx))
        drawRect(scrim, Offset(0f, topPx), Size(leftPx, rectH))
        drawRect(scrim, Offset(rightPx, topPx), Size(size.width - rightPx, rectH))

        // Rule-of-thirds grid
        val gridColor = Color.White.copy(alpha = 0.4f)
        for (i in 1..2) {
            val gx = leftPx + rectW * (i / 3f)
            val gy = topPx + rectH * (i / 3f)
            drawLine(gridColor, Offset(gx, topPx), Offset(gx, bottomPx), strokeWidth = 1.dp.toPx())
            drawLine(gridColor, Offset(leftPx, gy), Offset(rightPx, gy), strokeWidth = 1.dp.toPx())
        }

        // Crisp crop border
        drawRect(
            color = Color.White,
            topLeft = Offset(leftPx, topPx),
            size = Size(rectW, rectH),
            style = Stroke(width = 2.dp.toPx())
        )

        // Coral edge grab pills
        val pillLen = 22.dp.toPx()
        val pillThick = 4.dp.toPx()
        val midX = (leftPx + rightPx) / 2f
        val midY = (topPx + bottomPx) / 2f
        drawLine(primaryColor, Offset(midX - pillLen / 2, topPx), Offset(midX + pillLen / 2, topPx), pillThick)
        drawLine(primaryColor, Offset(midX - pillLen / 2, bottomPx), Offset(midX + pillLen / 2, bottomPx), pillThick)
        drawLine(primaryColor, Offset(leftPx, midY - pillLen / 2), Offset(leftPx, midY + pillLen / 2), pillThick)
        drawLine(primaryColor, Offset(rightPx, midY - pillLen / 2), Offset(rightPx, midY + pillLen / 2), pillThick)
    }
}
