package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.ExportProgressModal
import com.example.ui.screens.CropScreen
import com.example.ui.screens.ExportResultsScreen
import com.example.ui.screens.MainEditorScreen
import com.example.ui.screens.ManualCutScreen
import com.example.ui.screens.PromoIntroScreen
import com.example.ui.theme.VideoSplitterTheme
import com.example.viewmodel.EditorViewModel
import kotlinx.coroutines.delay

object AppRoutes {
    const val ROUTE_INTRO = "intro"
    const val ROUTE_EDITOR = "editor"
    const val ROUTE_CROP = "crop"
    const val ROUTE_MANUAL = "manual"
    const val ROUTE_RESULTS = "results"
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VideoSplitterTheme {
                VideoSplitterApp()
            }
        }
    }
}

@Composable
fun VideoSplitterApp(
    viewModel: EditorViewModel = viewModel()
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val hasSeenIntro by viewModel.hasSeenIntro.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    if (hasSeenIntro == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
        return
    }

    val navController = rememberNavController()
    val startDestination = remember(hasSeenIntro) {
        if (hasSeenIntro == true) AppRoutes.ROUTE_EDITOR else AppRoutes.ROUTE_INTRO
    }

    // Shared lifecycle-aware ExoPlayer instance for smooth preview & scrubbing across screens
    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            repeatMode = Player.REPEAT_MODE_OFF
        }
    }

    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    isPlaying = false
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Bind new source video to ExoPlayer whenever user picks a video
    LaunchedEffect(uiState.sourceVideo?.uri) {
        val uri = uiState.sourceVideo?.uri
        if (uri != null) {
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = false
            currentPositionMs = 0L
        } else {
            exoPlayer.stop()
            exoPlayer.clearMediaItems()
            currentPositionMs = 0L
        }
    }

    // Smoothly poll playback position while video is playing
    LaunchedEffect(isPlaying, uiState.sourceVideo?.uri) {
        while (isPlaying) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            delay(60L)
        }
    }

    val togglePlayPause: () -> Unit = {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            if (exoPlayer.playbackState == Player.STATE_ENDED) {
                exoPlayer.seekTo(0L)
                currentPositionMs = 0L
            }
            exoPlayer.play()
        }
    }

    val seekTo: (Long) -> Unit = { targetMs ->
        val maxDuration = uiState.sourceVideo?.durationMs ?: 0L
        val clamped = targetMs.coerceIn(0L, maxDuration.coerceAtLeast(0L))
        exoPlayer.seekTo(clamped)
        currentPositionMs = clamped
    }

    // Zero-permission Android Photo Picker (VideoOnly)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.onVideoSelected(uri)
        }
    }

    // Storage Access Framework fallback for browsing device video documents
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.onVideoSelected(uri)
        }
    }

    val launchGalleryPicker: () -> Unit = {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
        )
    }

    val launchDocumentPicker: () -> Unit = {
        documentPickerLauncher.launch(arrayOf("video/*"))
    }

    val startExportAndOpenResults: () -> Unit = {
        exoPlayer.pause()
        viewModel.startExport {
            navController.navigate(AppRoutes.ROUTE_RESULTS) {
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable(AppRoutes.ROUTE_INTRO) {
            PromoIntroScreen(
                onStartSplitting = {
                    viewModel.markIntroCompleted()
                    navController.navigate(AppRoutes.ROUTE_EDITOR) {
                        popUpTo(AppRoutes.ROUTE_INTRO) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable(AppRoutes.ROUTE_EDITOR) {
            MainEditorScreen(
                uiState = uiState,
                exoPlayer = exoPlayer,
                currentPositionMs = currentPositionMs,
                isPlaying = isPlaying,
                onTogglePlayPause = togglePlayPause,
                onSeekTo = seekTo,
                onPickFromGallery = launchGalleryPicker,
                onBrowseFiles = launchDocumentPicker,
                onSelectSplitMode = viewModel::setSplitMode,
                onCustomDurationChange = viewModel::setCustomDurationInput,
                onMaxFileSizeMbChange = viewModel::setMaxFileSizeMbInput,
                onStrictCeilingChange = viewModel::setStrictSizeCeiling,
                onDetectBlackBars = viewModel::detectBlackBars,
                onOpenManualCrop = {
                    navController.navigate(AppRoutes.ROUTE_CROP)
                },
                onResetCrop = viewModel::resetCrop,
                onSelectAspectRatio = viewModel::setAspectRatio,
                onBlurredFillChange = viewModel::setBlurredFillEnabled,
                onSelectResolution = viewModel::setResolution,
                onSelectExportMode = viewModel::setExportMode,
                onOpenManualCutStudio = {
                    navController.navigate(AppRoutes.ROUTE_MANUAL)
                },
                onStartExport = startExportAndOpenResults,
                onOpenExports = {
                    viewModel.refreshExportedClips()
                    navController.navigate(AppRoutes.ROUTE_RESULTS)
                },
                onOpenIntro = {
                    navController.navigate(AppRoutes.ROUTE_INTRO)
                },
                onDismissMessage = viewModel::dismissUserMessage
            )
        }

        composable(AppRoutes.ROUTE_CROP) {
            CropScreen(
                uiState = uiState,
                exoPlayer = exoPlayer,
                currentPositionMs = currentPositionMs,
                isPlaying = isPlaying,
                onTogglePlayPause = togglePlayPause,
                onSeekTo = seekTo,
                onDetectBlackBars = viewModel::detectBlackBars,
                onApplyCrop = viewModel::updateCropRect,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(AppRoutes.ROUTE_MANUAL) {
            ManualCutScreen(
                uiState = uiState,
                exoPlayer = exoPlayer,
                currentPositionMs = currentPositionMs,
                isPlaying = isPlaying,
                onTogglePlayPause = togglePlayPause,
                onSeekTo = seekTo,
                onBreakAtMarker = viewModel::addManualMarker,
                onDeleteMarker = viewModel::deleteManualMarker,
                onToggleSegmentRetention = viewModel::toggleManualSegmentRetention,
                onUndo = viewModel::undoManualCut,
                onClearMarkers = viewModel::clearManualMarkers,
                onSelectExportMode = viewModel::setExportMode,
                onStartExport = startExportAndOpenResults,
                onDismissMessage = viewModel::dismissUserMessage,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(AppRoutes.ROUTE_RESULTS) {
            ExportResultsScreen(
                clips = uiState.exportedClips,
                onShareClip = { clip -> viewModel.shareClip(context, clip) },
                onShareAll = { viewModel.shareAllClips(context) },
                onDeleteClip = viewModel::deleteExportedClip,
                onClearAll = viewModel::clearAllExportedClips,
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }

    ExportProgressModal(
        state = uiState.exportJobState,
        onCancel = viewModel::cancelExport,
        onDismissError = viewModel::dismissExportDialog
    )
}
