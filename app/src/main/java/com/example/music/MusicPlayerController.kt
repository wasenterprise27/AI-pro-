package com.example.music

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class MusicPlayerUiState(
    val currentTrack: MusicTrack? = null,
    val queue: List<MusicTrack> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 1f,
    val repeatMode: PlaybackRepeatMode = PlaybackRepeatMode.OFF,
    val shuffleEnabled: Boolean = false,
    val isSheetExpanded: Boolean = false,
    val errorMessage: String? = null
)

class MusicPlayerController(
    private val context: Context,
    private val onValidStreamReached: (trackId: String, sessionId: String, playedSeconds: Int) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(MusicPlayerUiState())
    val state: StateFlow<MusicPlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private var tickerJob: Job? = null
    private var localPaths: Map<String, String> = emptyMap()
    private var activeSessionId: String = ""
    private var sessionReported: Boolean = false
    private var accumulatedPlayMs: Long = 0L
    private var minStreamSeconds: Int = 30

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = controller?.duration?.coerceAtLeast(0L) ?: it.durationMs
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            val idx = _state.value.queue.indexOfFirst { it.trackId == id }
            if (idx >= 0) {
                resetStreamTracking()
                val track = _state.value.queue[idx]
                _state.update {
                    it.copy(
                        currentIndex = idx,
                        currentTrack = track,
                        positionMs = 0L,
                        durationMs = (track.durationSeconds * 1000L).coerceAtLeast(0L),
                        errorMessage = null
                    )
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Audio playback error: ${error.localizedMessage ?: "Unable to stream track"}"
                )
            }
        }
    }

    fun updateMinStreamSeconds(seconds: Int) {
        minStreamSeconds = seconds.coerceIn(10, 120)
    }

    private fun ensureConnected(onReady: (MediaController) -> Unit) {
        val existing = controller
        if (existing != null && existing.isConnected) {
            onReady(existing)
            return
        }
        val appCtx = context.applicationContext
        val token = SessionToken(appCtx, ComponentName(appCtx, MusicPlaybackService::class.java))
        val future = MediaController.Builder(appCtx, token).buildAsync()
        future.addListener(
            {
                runCatching {
                    val ctrl = future.get()
                    controller = ctrl
                    ctrl.addListener(listener)
                    startTicker()
                    onReady(ctrl)
                }.onFailure { err ->
                    _state.update { it.copy(errorMessage = "Audio session failed: ${err.message}") }
                }
            },
            ContextCompat.getMainExecutor(appCtx)
        )
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (true) {
                delay(500L)
                val ctrl = controller
                if (ctrl != null && ctrl.isConnected) {
                    val pos = ctrl.currentPosition.coerceAtLeast(0L)
                    val dur = ctrl.duration.takeIf { it > 0 }
                        ?: ((_state.value.currentTrack?.durationSeconds ?: 0) * 1000L)
                    val playing = ctrl.isPlaying
                    if (playing) {
                        accumulatedPlayMs += 500L
                        val playedSec = (accumulatedPlayMs / 1000L).toInt()
                        val track = _state.value.currentTrack
                        if (track != null && !sessionReported && playedSec >= minStreamSeconds) {
                            sessionReported = true
                            onValidStreamReached(track.trackId, activeSessionId, playedSec)
                        }
                    }
                    _state.update {
                        it.copy(
                            isPlaying = playing,
                            positionMs = pos,
                            durationMs = dur.coerceAtLeast(0L)
                        )
                    }
                }
            }
        }
    }

    private fun resetStreamTracking() {
        activeSessionId = "msess_${UUID.randomUUID()}"
        sessionReported = false
        accumulatedPlayMs = 0L
    }

    fun playTracks(
        tracks: List<MusicTrack>,
        startIndex: Int = 0,
        downloadedPaths: Map<String, String> = emptyMap(),
        expandSheet: Boolean = false
    ) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        localPaths = downloadedPaths
        resetStreamTracking()
        val chosen = tracks[safeIdx]
        _state.update {
            it.copy(
                queue = tracks,
                currentIndex = safeIdx,
                currentTrack = chosen,
                isSheetExpanded = expandSheet || it.isSheetExpanded,
                errorMessage = null,
                durationMs = (chosen.durationSeconds * 1000L).coerceAtLeast(0L)
            )
        }
        ensureConnected { ctrl ->
            val items = tracks.map { MusicPlaybackService.trackToMediaItem(it, downloadedPaths[it.trackId]) }
            ctrl.setMediaItems(items, safeIdx, 0L)
            ctrl.prepare()
            ctrl.play()
        }
    }

    fun playLocalOffline(localTrack: LocalDownloadedTrack) {
        val synthetic = MusicTrack(
            trackId = localTrack.trackId,
            title = localTrack.title,
            artistName = localTrack.artistName,
            genre = localTrack.genre,
            audioFormat = runCatching { AudioFormat.valueOf(localTrack.audioFormat) }.getOrDefault(AudioFormat.MP3),
            durationSeconds = localTrack.durationSeconds,
            accessRule = TrackAccessRule.FREE,
            processingStatus = TrackProcessingStatus.READY,
            moderationStatus = TrackModerationStatus.APPROVED
        )
        playTracks(
            tracks = listOf(synthetic),
            startIndex = 0,
            downloadedPaths = mapOf(localTrack.trackId to localTrack.localFilePath),
            expandSheet = false
        )
    }

    fun togglePlayPause() {
        ensureConnected { ctrl ->
            if (ctrl.isPlaying) ctrl.pause() else ctrl.play()
        }
    }

    fun seekTo(positionMs: Long) {
        ensureConnected { ctrl ->
            ctrl.seekTo(positionMs.coerceAtLeast(0L))
            _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
        }
    }

    fun next() {
        val cur = _state.value
        val nextIdx = MusicQueuePlanner.nextIndex(
            currentIndex = cur.currentIndex,
            queueSize = cur.queue.size,
            repeatMode = cur.repeatMode,
            shuffleEnabled = cur.shuffleEnabled,
            randomSeed = (System.currentTimeMillis() % 1000).toInt()
        ) ?: return
        ensureConnected { ctrl ->
            ctrl.seekToDefaultPosition(nextIdx)
            ctrl.play()
        }
    }

    fun previous() {
        val cur = _state.value
        val prevIdx = MusicQueuePlanner.previousIndex(
            currentIndex = cur.currentIndex,
            queueSize = cur.queue.size,
            positionMs = cur.positionMs,
            repeatMode = cur.repeatMode
        )
        ensureConnected { ctrl ->
            if (cur.positionMs > 4000L) {
                ctrl.seekTo(0L)
            } else {
                ctrl.seekToDefaultPosition(prevIdx)
                ctrl.play()
            }
        }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        _state.update { it.copy(volume = clamped) }
        ensureConnected { ctrl -> ctrl.volume = clamped }
    }

    fun cycleRepeatMode() {
        val next = when (_state.value.repeatMode) {
            PlaybackRepeatMode.OFF -> PlaybackRepeatMode.ALL
            PlaybackRepeatMode.ALL -> PlaybackRepeatMode.ONE
            PlaybackRepeatMode.ONE -> PlaybackRepeatMode.OFF
        }
        _state.update { it.copy(repeatMode = next) }
        ensureConnected { ctrl ->
            ctrl.repeatMode = when (next) {
                PlaybackRepeatMode.OFF -> Player.REPEAT_MODE_OFF
                PlaybackRepeatMode.ALL -> Player.REPEAT_MODE_ALL
                PlaybackRepeatMode.ONE -> Player.REPEAT_MODE_ONE
            }
        }
    }

    fun toggleShuffle() {
        val next = !_state.value.shuffleEnabled
        _state.update { it.copy(shuffleEnabled = next) }
        ensureConnected { ctrl -> ctrl.shuffleModeEnabled = next }
    }

    fun setSheetExpanded(expanded: Boolean) {
        _state.update { it.copy(isSheetExpanded = expanded) }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun release() {
        tickerJob?.cancel()
        controller?.release()
        controller = null
    }
}
