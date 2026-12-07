package com.example.videoplayer

import androidx.media3.common.Player
import kotlin.math.roundToInt

enum class VideoSourceType(val label: String) {
    AI_GENERATED_CLIP("AI Clip"),
    EDITOR_EXPORT("Editor Export"),
    PROJECT_VIDEO("Video Project"),
    DEVICE_PICKED("Device Video"),
    LIVESTREAM("Live Broadcast"),
    REMOTE_URL("Stream")
}

data class VideoPlaybackRequest(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val uriString: String,
    val mimeType: String? = null,
    val aspectRatioHint: String = "16:9",
    val sourceType: VideoSourceType = VideoSourceType.AI_GENERATED_CLIP,
    val artworkUriString: String? = null
)

data class VideoPlayerUiState(
    val activeVideo: VideoPlaybackRequest? = null,
    val isPlayerModalOpen: Boolean = false,
    val isFullscreen: Boolean = false,
    val isInPipMode: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val volume: Float = 1f,
    val isMuted: Boolean = false,
    val playbackSpeed: Float = 1f,
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    val backgroundPlaybackEnabled: Boolean = false,
    val notificationPermissionMissing: Boolean = false,
    val errorMessage: String? = null
) {
    val hasActiveMedia: Boolean
        get() = activeVideo != null && playbackState != Player.STATE_IDLE

    val canEnterPip: Boolean
        get() = activeVideo != null &&
            (isPlaying || playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING)

    val canAutoEnterPip: Boolean
        get() = activeVideo != null && isPlaying && (isPlayerModalOpen || isFullscreen)

    val isLandscapeVideo: Boolean
        get() = when {
            videoWidth > 0 && videoHeight > 0 -> videoWidth >= videoHeight
            activeVideo?.aspectRatioHint == "9:16" -> false
            else -> true
        }
}

/**
 * Pure lifecycle & Picture-in-Picture policy helpers kept isolated for deterministic unit testing
 * and Android 14+ foreground-service compliance.
 */
object VideoPipPolicy {
    // Android enforces aspect ratio strictly between 1:2.39 and 2.39:1 (~0.4184 .. 2.39)
    private const val MIN_PIP_RATIO = 0.42f
    private const val MAX_PIP_RATIO = 2.38f

    /**
     * Determines whether active video playback must pause when the Activity stops.
     * - Configuration changes (rotation/resize): NEVER pause.
     * - Picture-in-Picture active: NEVER pause (PiP remains on screen while other apps run).
     * - Background playback explicitly enabled by the user: keep running via MediaSessionService.
     * - Otherwise: pause cleanly so playback never runs hidden without user consent.
     */
    fun shouldPauseOnAppStop(
        isInPipMode: Boolean,
        isChangingConfigurations: Boolean,
        backgroundPlaybackEnabled: Boolean
    ): Boolean {
        if (isChangingConfigurations) return false
        if (isInPipMode) return false
        if (backgroundPlaybackEnabled) return false
        return true
    }

    /**
     * Clamps video dimensions into a valid Android PictureInPictureParams Rational pair
     * so 9:16, 16:9, 1:1, or ultra-wide streams never throw IllegalArgumentException.
     */
    fun clampPipAspectRatio(
        videoWidth: Int,
        videoHeight: Int,
        aspectRatioHint: String = "16:9"
    ): Pair<Int, Int> {
        val rawRatio = when {
            videoWidth > 0 && videoHeight > 0 -> videoWidth.toFloat() / videoHeight.toFloat()
            aspectRatioHint == "9:16" -> 9f / 16f
            aspectRatioHint == "1:1" -> 1f
            aspectRatioHint == "4:3" -> 4f / 3f
            aspectRatioHint == "3:4" -> 3f / 4f
            else -> 16f / 9f
        }
        val clamped = rawRatio.coerceIn(MIN_PIP_RATIO, MAX_PIP_RATIO)
        val denominator = 100
        val numerator = (clamped * denominator).roundToInt().coerceIn(42, 238)
        return numerator to denominator
    }

    fun formatDurationMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L).toInt()
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(java.util.Locale.US, hours, minutes, seconds)
        } else {
            "%02d:%02d".format(java.util.Locale.US, minutes, seconds)
        }
    }
}
