package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.model.EditorUiState
import com.example.model.ExportMode
import com.example.model.SegmentPlanner
import com.example.model.VideoSegment
import com.example.ui.components.InlineMessageBanner
import com.example.ui.components.VideoPreviewPlayer
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.MonoMetricSmallStyle
import com.example.ui.theme.MonoTimecodeStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualCutScreen(
    uiState: EditorUiState,
    exoPlayer: ExoPlayer,
    currentPositionMs: Long,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onBreakAtMarker: (Long) -> Unit,
    onDeleteMarker: (Long) -> Unit,
    onToggleSegmentRetention: (Int) -> Unit,
    onUndo: () -> Unit,
    onClearMarkers: () -> Unit,
    onSelectExportMode: (ExportMode) -> Unit,
    onStartExport: () -> Unit,
    onDismissMessage: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val video = uiState.sourceVideo
    val segments = uiState.manualSegments
    val keptSegments = segments.filter { it.isRetained }
    val keptDurationMs = keptSegments.sumOf { it.durationMs }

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
                        modifier = Modifier.testTag("manual_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Text(
                        text = stringResource(R.string.manual_studio_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                actions = {
                    IconButton(
                        onClick = onUndo,
                        enabled = uiState.manualUndoStack.isNotEmpty(),
                        modifier = Modifier.testTag("manual_undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = stringResource(R.string.action_undo)
                        )
                    }
                    IconButton(
                        onClick = onClearMarkers,
                        enabled = uiState.manualMarkersMs.isNotEmpty() || uiState.removedManualSegmentIndices.isNotEmpty(),
                        modifier = Modifier.testTag("manual_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_clear_markers)
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (video != null) {
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    tonalElevation = 4.dp,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Separate clips vs Save as one video toggle
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ManualExportToggleTile(
                                label = stringResource(R.string.export_mode_separate),
                                selected = uiState.exportMode == ExportMode.SEPARATE_CLIPS,
                                onClick = { onSelectExportMode(ExportMode.SEPARATE_CLIPS) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("manual_export_separate")
                            )
                            ManualExportToggleTile(
                                label = stringResource(R.string.export_mode_combined),
                                selected = uiState.exportMode == ExportMode.COMBINED_SINGLE_VIDEO,
                                onClick = { onSelectExportMode(ExportMode.COMBINED_SINGLE_VIDEO) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("manual_export_combined")
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${keptSegments.size} of ${segments.size} segments kept",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Retained: ${SegmentPlanner.formatDurationShort(keptDurationMs)}",
                                    style = MonoMetricSmallStyle,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Button(
                                onClick = onStartExport,
                                enabled = keptSegments.isNotEmpty(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("manual_export_now_button")
                            ) {
                                Icon(Icons.Filled.Output, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.exportMode == ExportMode.COMBINED_SINGLE_VIDEO) {
                                        "Export One Video"
                                    } else {
                                        "Export ${keptSegments.size} Clips"
                                    },
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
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
                Text("Select a video in the main editor first.")
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    uiState.userMessage?.let { msg ->
                        InlineMessageBanner(message = msg, onDismiss = onDismissMessage)
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    VideoPreviewPlayer(
                        exoPlayer = exoPlayer,
                        sourceVideo = video,
                        cropRect = uiState.cropRect,
                        aspectRatio = uiState.aspectRatio,
                        blurredFillEnabled = uiState.blurredFillEnabled,
                        currentPositionMs = currentPositionMs,
                        isPlaying = isPlaying,
                        onTogglePlayPause = onTogglePlayPause,
                        onSeekTo = onSeekTo,
                        markersMs = uiState.manualMarkersMs,
                        segments = segments,
                        stepSeconds = 1L,
                        viewportHeightFraction = 0.92f
                    )
                }

                // Break at marker primary control row
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onBreakAtMarker(currentPositionMs) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("break_at_marker_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCut,
                                contentDescription = null,
                                modifier = Modifier.size(19.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${stringResource(R.string.action_break_at_marker)} (${SegmentPlanner.formatTimecode(currentPositionMs)})",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }

                        OutlinedButton(
                            onClick = onNavigateBack,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .testTag("manual_done_button")
                        ) {
                            Text(stringResource(R.string.manual_done))
                        }
                    }
                }

                // Cut markers chips list (allows reviewing & deleting individual markers)
                if (uiState.manualMarkersMs.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Cut Markers (${uiState.manualMarkersMs.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                uiState.manualMarkersMs.forEach { marker ->
                                    InputChip(
                                        selected = false,
                                        onClick = { onSeekTo(marker) },
                                        label = {
                                            Text(
                                                text = SegmentPlanner.formatTimecode(marker),
                                                style = MonoMetricSmallStyle
                                            )
                                        },
                                        trailingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = "Delete marker at ${SegmentPlanner.formatTimecode(marker)}",
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable { onDeleteMarker(marker) }
                                            )
                                        },
                                        modifier = Modifier.testTag("marker_chip_$marker")
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = "Segments — Tap Keep/Remove to discard unwanted parts",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                items(segments, key = { it.index }) { segment ->
                    ManualSegmentCard(
                        segment = segment,
                        onSeek = { onSeekTo(segment.startMs) },
                        onToggleRetention = { onToggleSegmentRetention(segment.index) }
                    )
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun ManualSegmentCard(
    segment: VideoSegment,
    onSeek: () -> Unit,
    onToggleRetention: () -> Unit
) {
    val extended = LocalExtendedColors.current
    val cardBg = if (segment.isRetained) {
        MaterialTheme.colorScheme.surfaceVariant
    } else {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
    }
    val borderColor = if (segment.isRetained) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    }

    Surface(
        onClick = onSeek,
        color = cardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_segment_card_${segment.index}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            if (segment.isRetained) extended.successContainer
                            else MaterialTheme.colorScheme.errorContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${segment.index + 1}",
                        style = MonoTimecodeStyle,
                        color = if (segment.isRetained) extended.success else MaterialTheme.colorScheme.error
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${SegmentPlanner.formatTimecode(segment.startMs)} → ${SegmentPlanner.formatTimecode(segment.endMs)}",
                        style = MonoTimecodeStyle,
                        textDecoration = if (segment.isRetained) TextDecoration.None else TextDecoration.LineThrough,
                        color = if (segment.isRetained) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = "Duration ${SegmentPlanner.formatDurationShort(segment.durationMs)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                onClick = onToggleRetention,
                color = if (segment.isRetained) extended.successContainer else MaterialTheme.colorScheme.error,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .testTag("toggle_segment_${segment.index}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (segment.isRetained) Icons.Filled.CheckCircle else Icons.Filled.Restore,
                        contentDescription = null,
                        tint = if (segment.isRetained) extended.success else MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (segment.isRetained) {
                            stringResource(R.string.segment_keep)
                        } else {
                            stringResource(R.string.segment_removed)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (segment.isRetained) extended.success else MaterialTheme.colorScheme.onError
                    )
                }
            }
        }
    }
}

@Composable
private fun ManualExportToggleTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline),
        modifier = modifier.heightIn(min = 44.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
