package com.example.videoplayer

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Shared application-level MediaController coordinator bound on demand to [VideoPlaybackService].
 * Keeps video playback continuous across:
 * - Portrait & Landscape configuration changes
 * - Fullscreen & Inline transitions
 * - Native Picture-in-Picture (enter/resize/restore)
 * - Background playback & screen lock (when enabled by user)
 * - Returning to the app via Media Notification
 */
class VideoPlaybackController private constructor(
    private val appContext: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(VideoPlayerUiState())
    val uiState: StateFlow<VideoPlayerUiState> = _uiState.asStateFlow()

    private val _playerFlow = MutableStateFlow<Player?>(null)
    val playerFlow: StateFlow<Player?> = _playerFlow.asStateFlow()

    private var controller: MediaController? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var isConnecting = false
    private var pendingReadyAction: ((MediaController) -> Unit)? = null
    private var tickerJob: Job? = null
    private var volumeBeforeMute: Float = 1f

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val ctrl = controller
            _uiState.update {
                it.copy(
                    playbackState = playbackState,
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = ctrl?.duration?.coerceAtLeast(0L) ?: it.durationMs,
                    bufferedPositionMs = ctrl?.bufferedPosition?.coerceAtLeast(0L) ?: it.bufferedPositionMs
                )
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _uiState.update {
                    it.copy(videoWidth = videoSize.width, videoHeight = videoSize.height)
                }
            }
        }

        override fun onVolumeChanged(volume: Float) {
            _uiState.update {
                it.copy(
                    volume = volume.coerceIn(0f, 1f),
                    isMuted = volume <= 0.001f
                )
            }
        }

        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _uiState.update { it.copy(playbackSpeed = playbackParameters.speed) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (mediaItem == null && _uiState.value.playbackState == Player.STATE_IDLE) {
                _uiState.update { it.copy(positionMs = 0L, isPlaying = false) }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Video playback error: ${error.localizedMessage ?: error.errorCodeName}"
                )
            }
        }
    }

    private fun ensureConnected(onReady: (MediaController) -> Unit) {
        val existing = controller
        if (existing != null && existing.isConnected) {
            if (_playerFlow.value !== existing) {
                _playerFlow.value = existing
            }
            onReady(existing)
            return
        }

        pendingReadyAction = onReady
        if (isConnecting) return
        isConnecting = true

        val token = SessionToken(appContext, ComponentName(appContext, VideoPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                isConnecting = false
                controllerFuture = null
                runCatching {
                    val ctrl = future.get()
                    controller = ctrl
                    ctrl.removeListener(playerListener)
                    ctrl.addListener(playerListener)
                    _playerFlow.value = ctrl
                    startProgressTicker()
                    val action = pendingReadyAction
                    pendingReadyAction = null
                    action?.invoke(ctrl)
                    val currentState = _uiState.value
                    if (currentState.volume < 0.999f) {
                        ctrl.volume = currentState.volume
                    }
                    if (kotlin.math.abs(currentState.playbackSpeed - 1f) > 0.01f) {
                        ctrl.setPlaybackSpeed(currentState.playbackSpeed)
                    }
                }.onFailure { err ->
                    pendingReadyAction = null
                    _uiState.update {
                        it.copy(
                            isPlaying = false,
                            isBuffering = false,
                            errorMessage = "Unable to connect video player: ${err.message ?: "service error"}"
                        )
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    private fun startProgressTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(350L)
                val ctrl = controller
                if (ctrl != null && ctrl.isConnected) {
                    val dur = ctrl.duration.takeIf { it > 0L } ?: _uiState.value.durationMs
                    val pos = ctrl.currentPosition.coerceAtLeast(0L)
                    val buf = ctrl.bufferedPosition.coerceAtLeast(0L)
                    _uiState.update {
                        it.copy(
                            isPlaying = ctrl.isPlaying,
                            playbackState = ctrl.playbackState,
                            isBuffering = ctrl.playbackState == Player.STATE_BUFFERING,
                            positionMs = pos,
                            durationMs = dur,
                            bufferedPositionMs = buf
                        )
                    }
                }
            }
        }
    }

    fun playVideo(
        request: VideoPlaybackRequest,
        openModal: Boolean = true,
        autoPlay: Boolean = true
    ) {
        if (request.uriString.isBlank()) {
            _uiState.update { it.copy(errorMessage = "Video source URI is empty.") }
            return
        }
        val previous = _uiState.value.activeVideo
        val isSameVideo = previous != null &&
            previous.uriString == request.uriString &&
            previous.id == request.id &&
            controller?.mediaItemCount ?: 0 > 0

        _uiState.update {
            it.copy(
                activeVideo = request,
                isPlayerModalOpen = openModal || it.isPlayerModalOpen,
                errorMessage = null
            )
        }

        ensureConnected { ctrl ->
            if (!isSameVideo) {
                val item = VideoPlaybackService.requestToMediaItem(request)
                ctrl.setMediaItem(item)
                ctrl.prepare()
            } else if (ctrl.playbackState == Player.STATE_ENDED) {
                ctrl.seekTo(0L)
            }
            if (autoPlay) {
                ctrl.play()
            }
        }
    }

    fun openPlayerModal() {
        if (_uiState.value.activeVideo != null) {
            _uiState.update { it.copy(isPlayerModalOpen = true) }
        }
    }

    fun closePlayerModal() {
        _uiState.update { it.copy(isPlayerModalOpen = false, isFullscreen = false) }
    }

    fun togglePlayPause() {
        ensureConnected { ctrl ->
            if (ctrl.isPlaying) {
                ctrl.pause()
            } else {
                if (ctrl.playbackState == Player.STATE_ENDED) {
                    ctrl.seekTo(0L)
                }
                ctrl.play()
            }
        }
    }

    fun play() {
        ensureConnected { ctrl ->
            if (ctrl.playbackState == Player.STATE_ENDED) {
                ctrl.seekTo(0L)
            }
            ctrl.play()
        }
    }

    fun pause() {
        controller?.let { ctrl ->
            if (ctrl.isConnected && (ctrl.isPlaying || ctrl.playWhenReady)) {
                ctrl.pause()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        _uiState.update { it.copy(positionMs = safePos) }
        controller?.let { ctrl ->
            if (ctrl.isConnected) ctrl.seekTo(safePos)
        }
    }

    fun seekBy(deltaMs: Long) {
        val current = controller?.currentPosition ?: _uiState.value.positionMs
        val duration = controller?.duration?.takeIf { it > 0 } ?: _uiState.value.durationMs
        val target = if (duration > 0) {
            (current + deltaMs).coerceIn(0L, duration)
        } else {
            (current + deltaMs).coerceAtLeast(0L)
        }
        seekTo(target)
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        if (clamped > 0.001f) volumeBeforeMute = clamped
        _uiState.update { it.copy(volume = clamped, isMuted = clamped <= 0.001f) }
        controller?.let { ctrl ->
            if (ctrl.isConnected) ctrl.volume = clamped
        }
    }

    fun toggleMute() {
        val currentlyMuted = _uiState.value.isMuted || _uiState.value.volume <= 0.001f
        if (currentlyMuted) {
            setVolume(volumeBeforeMute.takeIf { it > 0.05f } ?: 1f)
        } else {
            volumeBeforeMute = _uiState.value.volume.takeIf { it > 0.05f } ?: 1f
            setVolume(0f)
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        val safeSpeed = speed.coerceIn(0.25f, 3.0f)
        _uiState.update { it.copy(playbackSpeed = safeSpeed) }
        controller?.let { ctrl ->
            if (ctrl.isConnected) ctrl.setPlaybackSpeed(safeSpeed)
        }
    }

    fun setFullscreen(fullscreen: Boolean) {
        _uiState.update {
            it.copy(
                isFullscreen = fullscreen,
                isPlayerModalOpen = if (fullscreen) true else it.isPlayerModalOpen
            )
        }
    }

    fun setBackgroundPlaybackEnabled(enabled: Boolean) {
        _uiState.update { it.copy(backgroundPlaybackEnabled = enabled) }
    }

    fun setNotificationPermissionMissing(missing: Boolean) {
        _uiState.update { it.copy(notificationPermissionMissing = missing) }
    }

    fun onPipModeChanged(isInPip: Boolean) {
        _uiState.update { state ->
            state.copy(
                isInPipMode = isInPip,
                isFullscreen = if (isInPip) false else state.isFullscreen
            )
        }
    }

    /**
     * Called from MainActivity lifecycle when the Activity enters STOPPED state.
     * - If in PiP, keep playing.
     * - If rotating / config changing, keep playing.
     * - If user explicitly enabled Background Playback, keep running in MediaSessionService.
     * - Otherwise pause cleanly.
     */
    fun onAppStopped(isInPipMode: Boolean, isChangingConfigurations: Boolean) {
        val state = _uiState.value
        val shouldPause = VideoPipPolicy.shouldPauseOnAppStop(
            isInPipMode = isInPipMode,
            isChangingConfigurations = isChangingConfigurations,
            backgroundPlaybackEnabled = state.backgroundPlaybackEnabled
        )
        if (shouldPause) {
            pause()
        }
    }

    /**
     * Stops playback completely, clears active media items, removes notification & foreground service,
     * and resets player overlay state.
     */
    fun stopPlayback() {
        tickerJob?.cancel()
        pendingReadyAction = null
        controllerFuture?.let { future ->
            runCatching { MediaController.releaseFuture(future) }
        }
        controllerFuture = null
        isConnecting = false
        val ctrl = controller
        if (ctrl != null && ctrl.isConnected) {
            runCatching {
                ctrl.sendCustomCommand(
                    SessionCommand(VideoPlaybackService.ACTION_CUSTOM_STOP, Bundle.EMPTY),
                    Bundle.EMPTY
                )
            }
            runCatching {
                ctrl.playWhenReady = false
                ctrl.stop()
                ctrl.clearMediaItems()
            }
        }
        runCatching {
            appContext.stopService(Intent(appContext, VideoPlaybackService::class.java))
        }
        _uiState.update {
            VideoPlayerUiState(
                volume = it.volume,
                isMuted = it.isMuted,
                backgroundPlaybackEnabled = it.backgroundPlaybackEnabled
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun handleNotificationReturnIntent(intent: Intent?) {
        val fromNotification = intent?.action == VideoPlaybackService.ACTION_OPEN_VIDEO_PLAYER ||
            intent?.getBooleanExtra(VideoPlaybackService.EXTRA_OPEN_VIDEO_PLAYER, false) == true
        if (fromNotification && _uiState.value.activeVideo != null) {
            _uiState.update {
                it.copy(
                    isPlayerModalOpen = true,
                    isInPipMode = false
                )
            }
        }
    }

    fun releaseControllerConnection() {
        tickerJob?.cancel()
        pendingReadyAction = null
        controllerFuture?.let { future ->
            runCatching { MediaController.releaseFuture(future) }
        }
        controllerFuture = null
        isConnecting = false
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        _playerFlow.value = null
    }

    companion object {
        @Volatile
        private var INSTANCE: VideoPlaybackController? = null

        fun getInstance(context: Context): VideoPlaybackController {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: VideoPlaybackController(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
