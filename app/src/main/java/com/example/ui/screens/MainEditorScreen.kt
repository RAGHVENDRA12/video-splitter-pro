package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.model.AspectRatioPreset
import com.example.model.BlackBarScanState
import com.example.model.EditorUiState
import com.example.model.ExportMode
import com.example.model.ResolutionPreset
import com.example.model.SegmentPlanner
import com.example.model.SplitModeType
import com.example.ui.components.EditorSectionCard
import com.example.ui.components.InlineMessageBanner
import com.example.ui.components.SplitModePillBar
import com.example.ui.components.VideoPreviewPlayer
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.MonoMetricSmallStyle
import com.example.ui.theme.MonoTimecodeStyle
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainEditorScreen(
    uiState: EditorUiState,
    exoPlayer: ExoPlayer,
    currentPositionMs: Long,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onPickFromGallery: () -> Unit,
    onBrowseFiles: () -> Unit,
    onSelectSplitMode: (SplitModeType) -> Unit,
    onCustomDurationChange: (String) -> Unit,
    onMaxFileSizeMbChange: (String) -> Unit,
    onStrictCeilingChange: (Boolean) -> Unit,
    onDetectBlackBars: () -> Unit,
    onOpenManualCrop: () -> Unit,
    onResetCrop: () -> Unit,
    onSelectAspectRatio: (AspectRatioPreset) -> Unit,
    onBlurredFillChange: (Boolean) -> Unit,
    onSelectResolution: (ResolutionPreset) -> Unit,
    onSelectExportMode: (ExportMode) -> Unit,
    onOpenManualCutStudio: () -> Unit,
    onStartExport: () -> Unit,
    onOpenExports: () -> Unit,
    onOpenIntro: () -> Unit,
    onDismissMessage: () -> Unit
) {
    val plannedSegments = SegmentPlanner.computePlannedSegments(uiState)

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentCut,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            uiState.sourceVideo?.let { video ->
                                Text(
                                    text = "${video.displayName} • ${SegmentPlanner.formatDurationShort(video.durationMs)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (uiState.sourceVideo != null) {
                        IconButton(
                            onClick = onPickFromGallery,
                            modifier = Modifier.testTag("change_video_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.SwapHoriz,
                                contentDescription = stringResource(R.string.action_change_video)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenExports,
                        modifier = Modifier.testTag("open_exports_button")
                    ) {
                        BadgedBox(
                            badge = {
                                if (uiState.exportedClips.isNotEmpty()) {
                                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                                        Text("${uiState.exportedClips.size}")
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Filled.VideoLibrary,
                                contentDescription = stringResource(R.string.action_view_exports)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenIntro,
                        modifier = Modifier.testTag("open_intro_info_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "About Video Splitter"
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (uiState.sourceVideo != null) {
                EditorStickyBottomBar(
                    uiState = uiState,
                    plannedCount = plannedSegments.size,
                    onStartExport = onStartExport
                )
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            val isExpanded = maxWidth >= 820.dp

            if (uiState.isLoadingVideo) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Reading video metadata…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (uiState.sourceVideo == null) {
                EmptyVideoImportView(
                    exportedCount = uiState.exportedClips.size,
                    userMessage = uiState.userMessage,
                    onDismissMessage = onDismissMessage,
                    onPickFromGallery = onPickFromGallery,
                    onBrowseFiles = onBrowseFiles,
                    onOpenExports = onOpenExports
                )
            } else if (isExpanded) {
                // Canonical two-pane layout on tablets / foldables
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                    ) {
                        uiState.userMessage?.let { msg ->
                            InlineMessageBanner(message = msg, onDismiss = onDismissMessage)
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        VideoPreviewPlayer(
                            exoPlayer = exoPlayer,
                            sourceVideo = uiState.sourceVideo,
                            cropRect = uiState.cropRect,
                            aspectRatio = uiState.aspectRatio,
                            blurredFillEnabled = uiState.blurredFillEnabled,
                            currentPositionMs = currentPositionMs,
                            isPlaying = isPlaying,
                            onTogglePlayPause = onTogglePlayPause,
                            onSeekTo = onSeekTo,
                            markersMs = if (uiState.splitMode == SplitModeType.MANUAL) uiState.manualMarkersMs else emptyList(),
                            segments = if (uiState.splitMode == SplitModeType.MANUAL) uiState.manualSegments else emptyList(),
                            viewportHeightFraction = 1.25f
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        SourceQuickActionsRow(
                            onPickFromGallery = onPickFromGallery,
                            onBrowseFiles = onBrowseFiles
                        )
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        EditorControlsColumn(
                            uiState = uiState,
                            plannedCount = plannedSegments.size,
                            onSelectSplitMode = onSelectSplitMode,
                            onCustomDurationChange = onCustomDurationChange,
                            onMaxFileSizeMbChange = onMaxFileSizeMbChange,
                            onStrictCeilingChange = onStrictCeilingChange,
                            onDetectBlackBars = onDetectBlackBars,
                            onOpenManualCrop = onOpenManualCrop,
                            onResetCrop = onResetCrop,
                            onSelectAspectRatio = onSelectAspectRatio,
                            onBlurredFillChange = onBlurredFillChange,
                            onSelectResolution = onSelectResolution,
                            onSelectExportMode = onSelectExportMode,
                            onOpenManualCutStudio = onOpenManualCutStudio
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            } else {
                // Mobile portrait vertical flow
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    uiState.userMessage?.let { msg ->
                        InlineMessageBanner(message = msg, onDismiss = onDismissMessage)
                    }

                    VideoPreviewPlayer(
                        exoPlayer = exoPlayer,
                        sourceVideo = uiState.sourceVideo,
                        cropRect = uiState.cropRect,
                        aspectRatio = uiState.aspectRatio,
                        blurredFillEnabled = uiState.blurredFillEnabled,
                        currentPositionMs = currentPositionMs,
                        isPlaying = isPlaying,
                        onTogglePlayPause = onTogglePlayPause,
                        onSeekTo = onSeekTo,
                        markersMs = if (uiState.splitMode == SplitModeType.MANUAL) uiState.manualMarkersMs else emptyList(),
                        segments = if (uiState.splitMode == SplitModeType.MANUAL) uiState.manualSegments else emptyList()
                    )

                    EditorControlsColumn(
                        uiState = uiState,
                        plannedCount = plannedSegments.size,
                        onSelectSplitMode = onSelectSplitMode,
                        onCustomDurationChange = onCustomDurationChange,
                        onMaxFileSizeMbChange = onMaxFileSizeMbChange,
                        onStrictCeilingChange = onStrictCeilingChange,
                        onDetectBlackBars = onDetectBlackBars,
                        onOpenManualCrop = onOpenManualCrop,
                        onResetCrop = onResetCrop,
                        onSelectAspectRatio = onSelectAspectRatio,
                        onBlurredFillChange = onBlurredFillChange,
                        onSelectResolution = onSelectResolution,
                        onSelectExportMode = onSelectExportMode,
                        onOpenManualCutStudio = onOpenManualCutStudio
                    )

                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyVideoImportView(
    exportedCount: Int,
    userMessage: String?,
    onDismissMessage: () -> Unit,
    onPickFromGallery: () -> Unit,
    onBrowseFiles: () -> Unit,
    onOpenExports: () -> Unit
) {
    Column(
        modifier = Modifier
            .widthIn(max = 540.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        userMessage?.let { msg ->
            InlineMessageBanner(message = msg, onDismiss = onDismissMessage)
            Spacer(modifier = Modifier.height(14.dp))
        }

        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(24.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_empty_video_1795832703186),
                    contentDescription = "Select a local video to split",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(18.dp))
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = stringResource(R.string.editor_select_video_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = stringResource(R.string.editor_select_video_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(20.dp))

                Button(
                    onClick = onPickFromGallery,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("pick_gallery_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_pick_gallery),
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedButton(
                    onClick = onBrowseFiles,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                        .testTag("browse_files_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_browse_files),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        if (exportedCount > 0) {
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                onClick = onOpenExports,
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("empty_view_exports_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "View $exportedCount previously exported clip${if (exportedCount > 1) "s" else ""}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "Open",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceQuickActionsRow(
    onPickFromGallery: () -> Unit,
    onBrowseFiles: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OutlinedButton(
            onClick = onPickFromGallery,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Gallery")
        }
        OutlinedButton(
            onClick = onBrowseFiles,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
        ) {
            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Files")
        }
    }
}

@Composable
private fun EditorControlsColumn(
    uiState: EditorUiState,
    plannedCount: Int,
    onSelectSplitMode: (SplitModeType) -> Unit,
    onCustomDurationChange: (String) -> Unit,
    onMaxFileSizeMbChange: (String) -> Unit,
    onStrictCeilingChange: (Boolean) -> Unit,
    onDetectBlackBars: () -> Unit,
    onOpenManualCrop: () -> Unit,
    onResetCrop: () -> Unit,
    onSelectAspectRatio: (AspectRatioPreset) -> Unit,
    onBlurredFillChange: (Boolean) -> Unit,
    onSelectResolution: (ResolutionPreset) -> Unit,
    onSelectExportMode: (ExportMode) -> Unit,
    onOpenManualCutStudio: () -> Unit
) {
    val video = uiState.sourceVideo ?: return

    // 1. Split Mode Pill Selector
    SplitModePillBar(
        selectedMode = uiState.splitMode,
        onSelectMode = onSelectSplitMode
    )

    // 2. Mode-Specific Configuration Card
    ModeConfigurationCard(
        uiState = uiState,
        plannedCount = plannedCount,
        onCustomDurationChange = onCustomDurationChange,
        onMaxFileSizeMbChange = onMaxFileSizeMbChange,
        onStrictCeilingChange = onStrictCeilingChange,
        onOpenManualCutStudio = onOpenManualCutStudio
    )

    // 3. Crop & Black Bars Card
    EditorSectionCard(
        title = stringResource(R.string.section_crop_bars),
        icon = Icons.Filled.Crop,
        trailing = {
            if (uiState.cropRect.isCropped) {
                Surface(
                    onClick = onResetCrop,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.testTag("reset_crop_chip")
                ) {
                    Text(
                        text = stringResource(R.string.action_reset_crop),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onDetectBlackBars,
                enabled = uiState.blackBarScanState !is BlackBarScanState.Scanning,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("detect_black_bars_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoFixHigh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_detect_black_bars),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium
                )
            }

            OutlinedButton(
                onClick = onOpenManualCrop,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("manual_crop_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_manual_crop),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }

        BlackBarScanFeedback(uiState.blackBarScanState, uiState.cropRect.isCropped)
    }

    // 4. Aspect Ratio & Blurred Fill Card
    EditorSectionCard(
        title = stringResource(R.string.section_aspect_ratio),
        icon = Icons.Filled.AspectRatio,
        trailing = {
            val outDims = SegmentPlanner.computeOutputDimensions(
                video,
                uiState.cropRect,
                uiState.aspectRatio,
                uiState.resolution
            )
            Text(
                text = "${outDims.width}×${outDims.height}",
                style = MonoMetricSmallStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AspectRatioPreset.entries.forEach { preset ->
                val selected = preset == uiState.aspectRatio
                FilterChip(
                    selected = selected,
                    onClick = { onSelectAspectRatio(preset) },
                    label = {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = LocalExtendedColors.current.cardElevated
                    ),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .testTag("aspect_chip_${preset.name.lowercase()}")
                )
            }
        }

        AnimatedVisibility(visible = uiState.aspectRatio != AspectRatioPreset.ORIGINAL) {
            Column {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = LocalExtendedColors.current.cardElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.blurred_fill_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.blurred_fill_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = uiState.blurredFillEnabled,
                            onCheckedChange = onBlurredFillChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("blurred_fill_switch")
                        )
                    }
                }
            }
        }
    }

    // 5. Resolution & Output Format Card
    EditorSectionCard(
        title = stringResource(R.string.section_resolution),
        icon = Icons.Filled.HighQuality
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ResolutionPreset.entries.forEach { preset ->
                val selected = preset == uiState.resolution
                FilterChip(
                    selected = selected,
                    onClick = { onSelectResolution(preset) },
                    label = {
                        Text(
                            text = preset.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        containerColor = LocalExtendedColors.current.cardElevated
                    ),
                    modifier = Modifier
                        .heightIn(min = 42.dp)
                        .testTag("resolution_chip_${preset.name.lowercase()}")
                )
            }
        }

        if (uiState.splitMode != SplitModeType.ONE_PART) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.section_export_mode),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ExportModeOptionTile(
                    label = stringResource(R.string.export_mode_separate),
                    selected = uiState.exportMode == ExportMode.SEPARATE_CLIPS,
                    onClick = { onSelectExportMode(ExportMode.SEPARATE_CLIPS) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_mode_separate")
                )
                ExportModeOptionTile(
                    label = stringResource(R.string.export_mode_combined),
                    selected = uiState.exportMode == ExportMode.COMBINED_SINGLE_VIDEO,
                    onClick = { onSelectExportMode(ExportMode.COMBINED_SINGLE_VIDEO) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("export_mode_combined")
                )
            }
        }
    }
}

@Composable
private fun ModeConfigurationCard(
    uiState: EditorUiState,
    plannedCount: Int,
    onCustomDurationChange: (String) -> Unit,
    onMaxFileSizeMbChange: (String) -> Unit,
    onStrictCeilingChange: (Boolean) -> Unit,
    onOpenManualCutStudio: () -> Unit
) {
    val video = uiState.sourceVideo ?: return

    when (uiState.splitMode) {
        SplitModeType.FIXED_60S -> {
            EditorSectionCard(
                title = "60-Second Status Split",
                icon = Icons.Filled.Timer,
                trailing = {
                    Text(
                        text = "$plannedCount clip${if (plannedCount != 1) "s" else ""}",
                        style = MonoTimecodeStyle,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            ) {
                val remainderMs = video.durationMs % 60_000L
                val summary = if (plannedCount <= 1) {
                    "Video is already under 60s and will export cleanly as 1 clip."
                } else if (remainderMs > 0L) {
                    "Produces ${plannedCount - 1} full 60s clips plus a ${SegmentPlanner.formatDurationShort(remainderMs)} final clip."
                } else {
                    "Produces $plannedCount consecutive 60-second clips with no gaps."
                }
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SplitModeType.CUSTOM -> {
            EditorSectionCard(
                title = "Custom Duration Split",
                icon = Icons.Filled.Timer,
                trailing = {
                    if (plannedCount > 0) {
                        Text(
                            text = "$plannedCount clip${if (plannedCount != 1) "s" else ""}",
                            style = MonoTimecodeStyle,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            ) {
                OutlinedTextField(
                    value = uiState.customDurationInput,
                    onValueChange = onCustomDurationChange,
                    label = { Text(stringResource(R.string.custom_duration_label)) },
                    supportingText = { Text(stringResource(R.string.custom_duration_hint)) },
                    isError = uiState.customDurationSeconds == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_duration_input")
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(15, 30, 45, 90, 120).forEach { sec ->
                        FilterChip(
                            selected = uiState.customDurationSeconds == sec,
                            onClick = { onCustomDurationChange(sec.toString()) },
                            label = { Text("${sec}s") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = LocalExtendedColors.current.cardElevated
                            )
                        )
                    }
                }
            }
        }

        SplitModeType.ONE_PART -> {
            EditorSectionCard(
                title = "Single Video Export",
                icon = Icons.Filled.Movie
            ) {
                Text(
                    text = stringResource(R.string.one_part_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        SplitModeType.MANUAL -> {
            val allSegs = uiState.manualSegments
            val keptCount = allSegs.count { it.isRetained }
            val removedCount = allSegs.size - keptCount

            EditorSectionCard(
                title = "Manual Cuts & Remove Sections",
                icon = Icons.Filled.ContentCut
            ) {
                Text(
                    text = if (uiState.manualMarkersMs.isEmpty()) {
                        stringResource(R.string.manual_summary_hint)
                    } else {
                        "${uiState.manualMarkersMs.size} cut marker${if (uiState.manualMarkersMs.size != 1) "s" else ""} • $keptCount kept, $removedCount removed"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onOpenManualCutStudio,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_manual_studio_button")
                ) {
                    Icon(Icons.Filled.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.manual_open_studio),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        SplitModeType.FILE_SIZE -> {
            EditorSectionCard(
                title = "Split by Max File Size",
                icon = Icons.Filled.Speed
            ) {
                OutlinedTextField(
                    value = uiState.maxFileSizeMbInput,
                    onValueChange = onMaxFileSizeMbChange,
                    label = { Text(stringResource(R.string.size_limit_label)) },
                    isError = uiState.maxFileSizeMb == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    suffix = { Text("MB") },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("max_size_mb_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    listOf(8, 16, 25, 50, 100).forEach { mb ->
                        FilterChip(
                            selected = uiState.maxFileSizeMb == mb,
                            onClick = { onMaxFileSizeMbChange(mb.toString()) },
                            label = { Text("$mb MB") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = LocalExtendedColors.current.cardElevated
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = LocalExtendedColors.current.cardElevated,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.size_strict_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.size_strict_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Switch(
                            checked = uiState.strictSizeCeiling,
                            onCheckedChange = onStrictCeilingChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.testTag("strict_ceiling_switch")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BlackBarScanFeedback(scanState: BlackBarScanState, isCropped: Boolean) {
    when (scanState) {
        is BlackBarScanState.Scanning -> {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.crop_status_scanning),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { scanState.progress.coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
            )
        }

        is BlackBarScanState.Detected -> {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                color = LocalExtendedColors.current.successContainer,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = LocalExtendedColors.current.success,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.crop_status_detected),
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalExtendedColors.current.success
                    )
                }
            }
        }

        is BlackBarScanState.NoBarsFound -> {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.crop_status_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        is BlackBarScanState.Error -> {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = scanState.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        BlackBarScanState.Idle -> {
            if (isCropped) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Custom crop active — tap Manual Crop to refine.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ExportModeOptionTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else LocalExtendedColors.current.cardElevated
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val border = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline

    Surface(
        color = bg,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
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

@Composable
private fun EditorStickyBottomBar(
    uiState: EditorUiState,
    plannedCount: Int,
    onStartExport: () -> Unit
) {
    val isCombined = uiState.splitMode == SplitModeType.ONE_PART ||
        uiState.exportMode == ExportMode.COMBINED_SINGLE_VIDEO

    val outputLabel = when {
        plannedCount == 0 -> "Check split settings"
        isCombined -> "1 merged MP4 (${uiState.resolution.label})"
        else -> "$plannedCount MP4 clip${if (plannedCount != 1) "s" else ""} • ${uiState.resolution.label}"
    }

    val ctaText = if (isCombined) {
        stringResource(R.string.action_export_video)
    } else {
        stringResource(R.string.action_split_now)
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 4.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = outputLabel,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val isFastCopy = !uiState.cropRect.isCropped &&
                    uiState.aspectRatio == AspectRatioPreset.ORIGINAL &&
                    uiState.resolution == ResolutionPreset.ORIGINAL
                val cropNote = if (isFastCopy) {
                    "Instant lossless stream-copy • Ultra fast"
                } else if (uiState.cropRect.isCropped) {
                    val keepW = (uiState.cropRect.widthFraction * 100).roundToInt()
                    val keepH = (uiState.cropRect.heightFraction * 100).roundToInt()
                    "Re-encode • Crop ${keepW}%×${keepH}% • ${uiState.aspectRatio.label}"
                } else {
                    "Re-encode • ${uiState.aspectRatio.label} • ${uiState.resolution.label}"
                }
                Text(
                    text = cropNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isFastCopy) {
                        LocalExtendedColors.current.success
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Button(
                onClick = onStartExport,
                enabled = plannedCount > 0,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .heightIn(min = 50.dp)
                    .testTag("split_now_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Output,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = ctaText,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}
