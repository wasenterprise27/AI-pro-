package com.example.ui.components

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Rect
import android.os.Build
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.ui.theme.*
import com.example.videoplayer.PipHelper
import com.example.videoplayer.VideoPipPolicy
import com.example.videoplayer.VideoPlaybackController
import com.example.videoplayer.VideoPlayerUiState
import com.example.videoplayer.findComponentActivity
import kotlin.math.roundToInt

/**
 * Full-bleed video surface shown exclusively while the Activity is in native Picture-in-Picture mode.
 * Chrome and controls are hidden so Android renders clean floating video and system/RemoteAction controls.
 */
@OptIn(UnstableApi::class)
@Composable
fun PipFullBleedVideoSurface(
    player: Player?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("pip_video_surface"),
        contentAlignment = Alignment.Center
    ) {
        if (player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== player) {
                        view.player = player
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(color = Color.White)
        }
    }
}

/**
 * Compact persistent mini-bar displayed inside the app when playback is minimized in-app
 * or active in the background. Allows instant restore, play/pause, floating PiP, or full Stop.
 */
@Composable
fun VideoMiniPlayerBar(
    uiState: VideoPlayerUiState,
    onRestore: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onEnterPip: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val active = uiState.activeVideo ?: return
    val context = LocalContext.current
    val pipSupported = remember(context) { PipHelper.isPipSupported(context) }

    Surface(
        color = RoyalBlueDeep,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onRestore)
            .testTag("video_mini_player_bar")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            val fraction = if (uiState.durationMs > 0L) {
                (uiState.positionMs.toFloat() / uiState.durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f
            LinearProgressIndicator(
                progress = { fraction },
                color = GoldAccent,
                trackColor = Color.White.copy(alpha = 0.2f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(VibrantPurple.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SmartDisplay,
                        contentDescription = null,
                        tint = GoldAccent
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clickable(onClick = onRestore)
                        .testTag("video_mini_restore_btn")
                ) {
                    Text(
                        text = active.title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(if (uiState.isPlaying) "Playing" else "Paused")
                            if (uiState.backgroundPlaybackEnabled) append(" • Background Ready")
                            if (uiState.durationMs > 0L) {
                                append(" • ")
                                append(VideoPipPolicy.formatDurationMs(uiState.positionMs))
                                append("/")
                                append(VideoPipPolicy.formatDurationMs(uiState.durationMs))
                            }
                        },
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("video_mini_play_pause_btn")
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.video_player_play_pause_cd),
                        tint = Color.White
                    )
                }

                if (pipSupported) {
                    IconButton(
                        onClick = onEnterPip,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("video_mini_pip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PictureInPictureAlt,
                            contentDescription = stringResource(R.string.video_player_pip_cd),
                            tint = CyanAccentLight
                        )
                    }
                }

                IconButton(
                    onClick = onStop,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("video_mini_stop_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = stringResource(R.string.video_player_stop_cd),
                        tint = RoseError
                    )
                }
            }
        }
    }
}

/**
 * Full-featured persistent Media3 ExoPlayer overlay supporting:
 * - Portrait & Landscape layouts
 * - Edge-to-edge Fullscreen toggle with automatic immersive system bars
 * - Native Picture-in-Picture floating window trigger + sourceRectHint
 * - Play, Pause, Seek, Skip +/-10s, Volume Slider, Mute, and Playback Speed
 * - Explicit user-initiated Background Playback toggle (+ Android 13+ notification permission check)
 * - Clean Stop & Release action
 */
@OptIn(UnstableApi::class)
@Composable
fun PersistentVideoPlayerOverlay(
    uiState: VideoPlayerUiState,
    player: Player?,
    controller: VideoPlaybackController,
    onSourceBoundsChanged: (Rect) -> Unit
) {
    val active = uiState.activeVideo ?: return
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findComponentActivity() }
    val pipSupported = remember(context) { PipHelper.isPipSupported(context) }

    var showControlsHud by remember { mutableStateOf(true) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    var latestSourceBounds by remember { mutableStateOf<Rect?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        controller.setNotificationPermissionMissing(!granted)
        controller.setBackgroundPlaybackEnabled(true)
    }

    // Back handler exits fullscreen first, then minimizes overlay
    BackHandler {
        if (uiState.isFullscreen) {
            controller.setFullscreen(false)
        } else {
            controller.closePlayerModal()
        }
    }

    // Apply immersive fullscreen bars + landscape hint only when isFullscreen == true
    DisposableEffect(uiState.isFullscreen, activity) {
        if (activity != null && uiState.isFullscreen) {
            val insetsController = WindowCompat.getInsetsController(activity.window, view)
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
            if (uiState.isLandscapeVideo) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
        onDispose {
            if (activity != null && uiState.isFullscreen) {
                val insetsController = WindowCompat.getInsetsController(activity.window, view)
                insetsController.show(WindowInsetsCompat.Type.systemBars())
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    fun requestBackgroundToggle(enabled: Boolean) {
        if (!enabled) {
            controller.setBackgroundPlaybackEnabled(false)
            controller.setNotificationPermissionMissing(false)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        controller.setNotificationPermissionMissing(false)
        controller.setBackgroundPlaybackEnabled(true)
    }

    fun triggerPip() {
        PipHelper.enterPipMode(
            activity = activity,
            sourceRectHint = latestSourceBounds,
            state = uiState
        )
    }

    Surface(
        color = if (uiState.isFullscreen) Color.Black else Color(0xFF0A0F1E),
        modifier = Modifier
            .fillMaxSize()
            .testTag("persistent_video_player_overlay")
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isLandscapeViewport = maxWidth > maxHeight

            if (uiState.isFullscreen) {
                // Edge-to-edge immersive fullscreen player
                Box(modifier = Modifier.fillMaxSize()) {
                    ExoVideoSurfaceBox(
                        player = player,
                        uiState = uiState,
                        showHud = showControlsHud,
                        pipSupported = pipSupported,
                        onToggleHud = { showControlsHud = !showControlsHud },
                        onPlayPause = { controller.togglePlayPause() },
                        onSeekBy = { controller.seekBy(it) },
                        onEnterPip = { triggerPip() },
                        onToggleFullscreen = { controller.setFullscreen(false) },
                        onStop = { controller.stopPlayback() },
                        onBoundsChanged = { rect ->
                            latestSourceBounds = rect
                            onSourceBoundsChanged(rect)
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (showControlsHud) {
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                    )
                                )
                                .navigationBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            VideoSeekAndTimeRow(
                                uiState = uiState,
                                isScrubbing = isScrubbing,
                                scrubMs = scrubMs,
                                onScrubChange = { ms ->
                                    isScrubbing = true
                                    scrubMs = ms
                                },
                                onScrubFinished = {
                                    isScrubbing = false
                                    controller.seekTo(scrubMs)
                                }
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                VideoVolumeQuickControl(
                                    volume = uiState.volume,
                                    isMuted = uiState.isMuted,
                                    onToggleMute = { controller.toggleMute() },
                                    onVolumeChange = { controller.setVolume(it) },
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { controller.setFullscreen(false) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Icon(
                                        Icons.Default.FullscreenExit,
                                        contentDescription = stringResource(R.string.video_player_fullscreen_cd),
                                        tint = Color.White
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Exit Fullscreen", color = Color.White, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            } else if (isLandscapeViewport) {
                // Landscape side-by-side layout (video viewport left + controls panel right)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.35f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black)
                    ) {
                        ExoVideoSurfaceBox(
                            player = player,
                            uiState = uiState,
                            showHud = showControlsHud,
                            pipSupported = pipSupported,
                            onToggleHud = { showControlsHud = !showControlsHud },
                            onPlayPause = { controller.togglePlayPause() },
                            onSeekBy = { controller.seekBy(it) },
                            onEnterPip = { triggerPip() },
                            onToggleFullscreen = { controller.setFullscreen(true) },
                            onStop = { controller.stopPlayback() },
                            onBoundsChanged = { rect ->
                                latestSourceBounds = rect
                                onSourceBoundsChanged(rect)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        PlayerHeaderStrip(
                            title = active.title,
                            subtitle = active.subtitle.ifBlank { active.sourceType.label },
                            pipSupported = pipSupported,
                            onMinimize = { controller.closePlayerModal() },
                            onEnterPip = { triggerPip() }
                        )
                        PlayerControlsCard(
                            uiState = uiState,
                            isScrubbing = isScrubbing,
                            scrubMs = scrubMs,
                            pipSupported = pipSupported,
                            onScrubChange = { ms -> isScrubbing = true; scrubMs = ms },
                            onScrubFinished = { isScrubbing = false; controller.seekTo(scrubMs) },
                            onTogglePlayPause = { controller.togglePlayPause() },
                            onSeekBy = { controller.seekBy(it) },
                            onToggleMute = { controller.toggleMute() },
                            onVolumeChange = { controller.setVolume(it) },
                            onSpeedSelect = { controller.setPlaybackSpeed(it) },
                            onToggleFullscreen = { controller.setFullscreen(true) },
                            onEnterPip = { triggerPip() },
                            onToggleBackgroundPlay = { requestBackgroundToggle(it) },
                            onStop = { controller.stopPlayback() }
                        )
                    }
                }
            } else {
                // Portrait vertical stacked layout
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(14.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PlayerHeaderStrip(
                        title = active.title,
                        subtitle = active.subtitle.ifBlank { active.sourceType.label },
                        pipSupported = pipSupported,
                        onMinimize = { controller.closePlayerModal() },
                        onEnterPip = { triggerPip() }
                    )

                    val ratio = if (uiState.videoWidth > 0 && uiState.videoHeight > 0) {
                        (uiState.videoWidth.toFloat() / uiState.videoHeight.toFloat()).coerceIn(0.6f, 2.0f)
                    } else if (active.aspectRatioHint == "9:16") {
                        0.75f
                    } else {
                        16f / 9f
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(ratio)
                            .heightIn(max = 390.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black)
                    ) {
                        ExoVideoSurfaceBox(
                            player = player,
                            uiState = uiState,
                            showHud = showControlsHud,
                            pipSupported = pipSupported,
                            onToggleHud = { showControlsHud = !showControlsHud },
                            onPlayPause = { controller.togglePlayPause() },
                            onSeekBy = { controller.seekBy(it) },
                            onEnterPip = { triggerPip() },
                            onToggleFullscreen = { controller.setFullscreen(true) },
                            onStop = { controller.stopPlayback() },
                            onBoundsChanged = { rect ->
                                latestSourceBounds = rect
                                onSourceBoundsChanged(rect)
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    if (uiState.errorMessage != null) {
                        Surface(
                            color = RoseError.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = RoseError)
                                Text(
                                    text = uiState.errorMessage,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { controller.dismissError() }) {
                                    Text("OK", color = GoldAccent)
                                }
                            }
                        }
                    }

                    PlayerControlsCard(
                        uiState = uiState,
                        isScrubbing = isScrubbing,
                        scrubMs = scrubMs,
                        pipSupported = pipSupported,
                        onScrubChange = { ms -> isScrubbing = true; scrubMs = ms },
                        onScrubFinished = { isScrubbing = false; controller.seekTo(scrubMs) },
                        onTogglePlayPause = { controller.togglePlayPause() },
                        onSeekBy = { controller.seekBy(it) },
                        onToggleMute = { controller.toggleMute() },
                        onVolumeChange = { controller.setVolume(it) },
                        onSpeedSelect = { controller.setPlaybackSpeed(it) },
                        onToggleFullscreen = { controller.setFullscreen(true) },
                        onEnterPip = { triggerPip() },
                        onToggleBackgroundPlay = { requestBackgroundToggle(it) },
                        onStop = { controller.stopPlayback() }
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerHeaderStrip(
    title: String,
    subtitle: String,
    pipSupported: Boolean,
    onMinimize: () -> Unit,
    onEnterPip: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        IconButton(
            onClick = onMinimize,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("video_player_minimize_btn")
        ) {
            Icon(
                imageVector = Icons.Default.KeyboardArrowDown,
                contentDescription = "Minimize player",
                tint = Color.White
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 16.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = CyanAccentLight,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (pipSupported) {
            FilledTonalIconButton(
                onClick = onEnterPip,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = VibrantPurple.copy(alpha = 0.28f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("video_pip_button")
            ) {
                Icon(
                    imageVector = Icons.Default.PictureInPictureAlt,
                    contentDescription = stringResource(R.string.video_player_pip_cd)
                )
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ExoVideoSurfaceBox(
    player: Player?,
    uiState: VideoPlayerUiState,
    showHud: Boolean,
    pipSupported: Boolean,
    onToggleHud: () -> Unit,
    onPlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onEnterPip: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onStop: () -> Unit,
    onBoundsChanged: (Rect) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val b = coords.boundsInWindow()
                onBoundsChanged(
                    Rect(
                        b.left.roundToInt(),
                        b.top.roundToInt(),
                        b.right.roundToInt(),
                        b.bottom.roundToInt()
                    )
                )
            }
            .clickable(onClick = onToggleHud)
            .testTag("video_exo_surface"),
        contentAlignment = Alignment.Center
    ) {
        if (player != null) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        this.player = player
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    if (view.player !== player) {
                        view.player = player
                    }
                    view.keepScreenOn = uiState.isPlaying
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (uiState.isBuffering) {
            CircularProgressIndicator(
                color = GoldAccent,
                modifier = Modifier
                    .size(42.dp)
                    .testTag("video_buffering_indicator")
            )
        }

        if (showHud) {
            // Subtle top-right quick actions inside viewport (PiP, Fullscreen, Stop)
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (pipSupported) {
                    Surface(
                        color = Color.Black.copy(alpha = 0.62f),
                        shape = CircleShape
                    ) {
                        IconButton(
                            onClick = onEnterPip,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_viewport_pip_btn")
                        ) {
                            Icon(
                                Icons.Default.PictureInPictureAlt,
                                contentDescription = stringResource(R.string.video_player_pip_cd),
                                tint = Color.White
                            )
                        }
                    }
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = CircleShape
                ) {
                    IconButton(
                        onClick = onToggleFullscreen,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("video_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (uiState.isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                            contentDescription = stringResource(R.string.video_player_fullscreen_cd),
                            tint = Color.White
                        )
                    }
                }
                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = CircleShape
                ) {
                    IconButton(
                        onClick = onStop,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("video_viewport_stop_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.video_player_stop_cd),
                            tint = RoseError
                        )
                    }
                }
            }

            // Center Play / Pause / Skip controls
            if (!uiState.isBuffering) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(color = Color.Black.copy(alpha = 0.55f), shape = CircleShape) {
                        IconButton(
                            onClick = { onSeekBy(-10_000L) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_rewind_10s_btn")
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White)
                        }
                    }

                    FilledIconButton(
                        onClick = onPlayPause,
                        colors = IconButtonDefaults.filledIconButtonColors(containerColor = VibrantPurple),
                        modifier = Modifier
                            .size(56.dp)
                            .testTag("video_play_pause_btn")
                    ) {
                        Icon(
                            imageVector = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(R.string.video_player_play_pause_cd),
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Surface(color = Color.Black.copy(alpha = 0.55f), shape = CircleShape) {
                        IconButton(
                            onClick = { onSeekBy(10_000L) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("video_forward_10s_btn")
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoSeekAndTimeRow(
    uiState: VideoPlayerUiState,
    isScrubbing: Boolean,
    scrubMs: Long,
    onScrubChange: (Long) -> Unit,
    onScrubFinished: () -> Unit
) {
    val totalMs = uiState.durationMs.coerceAtLeast(1L)
    val currentDisplayMs = if (isScrubbing) scrubMs else uiState.positionMs.coerceIn(0L, totalMs)
    Column(modifier = Modifier.fillMaxWidth()) {
        Slider(
            value = currentDisplayMs.toFloat(),
            onValueChange = { onScrubChange(it.toLong()) },
            onValueChangeFinished = onScrubFinished,
            valueRange = 0f..totalMs.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = GoldAccent,
                activeTrackColor = VibrantPurple,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_seek_slider")
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = VideoPipPolicy.formatDurationMs(currentDisplayMs),
                fontSize = 11.sp,
                color = CyanAccentLight,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = if (uiState.durationMs > 0L) VideoPipPolicy.formatDurationMs(uiState.durationMs) else "--:--",
                fontSize = 11.sp,
                color = Color.White.copy(alpha = 0.78f),
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun VideoVolumeQuickControl(
    volume: Float,
    isMuted: Boolean,
    onToggleMute: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IconButton(
            onClick = onToggleMute,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("video_mute_btn")
        ) {
            Icon(
                imageVector = if (isMuted || volume <= 0.01f) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = stringResource(R.string.video_player_mute_cd),
                tint = if (isMuted) AmberWarning else Color.White
            )
        }
        Slider(
            value = if (isMuted) 0f else volume,
            onValueChange = onVolumeChange,
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = CyanAccentLight,
                activeTrackColor = ElectricBlueBright,
                inactiveTrackColor = Color.White.copy(alpha = 0.22f)
            ),
            modifier = Modifier
                .weight(1f)
                .testTag("video_volume_slider")
        )
        Text(
            text = "${((if (isMuted) 0f else volume) * 100).roundToInt()}%",
            fontSize = 11.sp,
            color = Color.White.copy(alpha = 0.8f),
            modifier = Modifier.width(34.dp)
        )
    }
}

@Composable
private fun PlayerControlsCard(
    uiState: VideoPlayerUiState,
    isScrubbing: Boolean,
    scrubMs: Long,
    pipSupported: Boolean,
    onScrubChange: (Long) -> Unit,
    onScrubFinished: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onToggleMute: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onSpeedSelect: (Float) -> Unit,
    onToggleFullscreen: () -> Unit,
    onEnterPip: () -> Unit,
    onToggleBackgroundPlay: (Boolean) -> Unit,
    onStop: () -> Unit
) {
    Surface(
        color = Color(0xFF141C33),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            VideoSeekAndTimeRow(
                uiState = uiState,
                isScrubbing = isScrubbing,
                scrubMs = scrubMs,
                onScrubChange = onScrubChange,
                onScrubFinished = onScrubFinished
            )

            // Primary Transport Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedIconButton(
                    onClick = { onSeekBy(-10_000L) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White)
                }

                Button(
                    onClick = onTogglePlayPause,
                    colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("video_card_play_pause_btn")
                ) {
                    Icon(
                        imageVector = if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.video_player_play_pause_cd)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (uiState.isPlaying) "Pause" else "Play", fontWeight = FontWeight.Bold)
                }

                OutlinedIconButton(
                    onClick = { onSeekBy(10_000L) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White)
                }
            }

            // Volume Control
            VideoVolumeQuickControl(
                volume = uiState.volume,
                isMuted = uiState.isMuted,
                onToggleMute = onToggleMute,
                onVolumeChange = onVolumeChange,
                modifier = Modifier.fillMaxWidth()
            )

            // Speed Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Speed", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5f, 1.0f, 1.5f, 2.0f).forEach { spd ->
                        val selected = kotlin.math.abs(uiState.playbackSpeed - spd) < 0.05f
                        FilterChip(
                            selected = selected,
                            onClick = { onSpeedSelect(spd) },
                            label = { Text("${spd}x", fontSize = 11.sp) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))

            // Background Playback Toggle (strictly user-initiated for Android 14+ & Play compliance)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.video_player_background_label),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = if (uiState.backgroundPlaybackEnabled) {
                            "Continues playing when minimized or screen locked with notification controls"
                        } else {
                            "Off — pauses if you leave the app (PiP works independently)"
                        },
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    if (uiState.notificationPermissionMissing) {
                        Text(
                            text = "Notification permission denied: system media tray controls may be hidden on Android 13+.",
                            fontSize = 10.sp,
                            color = AmberWarning
                        )
                    }
                }
                Switch(
                    checked = uiState.backgroundPlaybackEnabled,
                    onCheckedChange = onToggleBackgroundPlay,
                    modifier = Modifier.testTag("video_background_play_switch")
                )
            }

            // Fullscreen, Floating PiP & Stop Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onToggleFullscreen,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("video_controls_fullscreen_btn")
                ) {
                    Icon(Icons.Default.Fullscreen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Fullscreen", fontSize = 11.sp, maxLines = 1)
                }

                if (pipSupported) {
                    Button(
                        onClick = onEnterPip,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("video_controls_pip_btn")
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Floating", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }

                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = RoseError),
                    modifier = Modifier
                        .weight(0.9f)
                        .heightIn(min = 48.dp)
                        .testTag("video_stop_button")
                ) {
                    Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stop", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
