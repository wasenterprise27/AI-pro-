package com.example.videoplayer

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.example.MainActivity
import com.example.R
import com.example.monetization.UmeBackendRepository
import com.google.android.gms.tasks.Tasks
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.TimeUnit

/**
 * Persistent background & lock-screen video playback service backed by Jetpack Media3
 * ExoPlayer + MediaSessionService.
 *
 * Key Play & Android 14+ compliance behaviors:
 * - Foreground type declared as `mediaPlayback` in AndroidManifest.xml.
 * - Started only upon explicit user playback actions.
 * - Handles audio focus transitions and headphone/Bluetooth disconnection (`setHandleAudioBecomingNoisy(true)`).
 * - Maintains network/CPU wake lock (`C.WAKE_MODE_NETWORK`) during active screen-locked playback.
 * - Provides MediaStyle notification with Play/Pause, Seek, custom Stop command, and tap-to-return Intent.
 */
@OptIn(UnstableApi::class)
class VideoPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(VIDEO_CHANNEL_ID)
            .setChannelName(R.string.video_playback_channel_name)
            .build()
            .also { provider ->
                provider.setSmallIcon(R.drawable.ic_launcher_foreground)
            }
        setMediaNotificationProvider(notificationProvider)

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("AIPro001Video/18.0")
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)

        val baseFactory = DefaultDataSource.Factory(this, httpFactory)

        val fnHost = runCatching {
            Uri.parse(UmeBackendRepository.resolveFunctionsBaseUrl()).host
        }.getOrNull()

        val resolvingFactory = ResolvingDataSource.Factory(baseFactory) { dataSpec ->
            val scheme = dataSpec.uri.scheme.orEmpty().lowercase()
            val isBackendHost = !fnHost.isNullOrBlank() &&
                dataSpec.uri.host.equals(fnHost, ignoreCase = true)
            if ((scheme == "http" || scheme == "https") && isBackendHost) {
                val token = try {
                    val user = FirebaseAuth.getInstance().currentUser
                    if (user != null) {
                        Tasks.await(user.getIdToken(false), 6, TimeUnit.SECONDS).token
                    } else null
                } catch (_: Exception) {
                    null
                }
                if (!token.isNullOrBlank()) {
                    dataSpec.buildUpon()
                        .setHttpRequestHeaders(
                            dataSpec.httpRequestHeaders + mapOf("Authorization" to "Bearer $token")
                        )
                        .build()
                } else {
                    dataSpec
                }
            } else {
                dataSpec
            }
        }

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(buildMovieAudioAttributes(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        val stopButton = buildStopCommandButton()

        val returnIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_VIDEO_PLAYER
            putExtra(EXTRA_OPEN_VIDEO_PLAYER, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            REQUEST_CODE_SESSION_ACTIVITY,
            returnIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callback = object : MediaSession.Callback {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo
            ): MediaSession.ConnectionResult {
                if (!isTrustedController(session, controller)) {
                    return MediaSession.ConnectionResult.reject()
                }
                val sessionCommands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS
                    .buildUpon()
                    .add(SessionCommand(ACTION_CUSTOM_STOP, Bundle.EMPTY))
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(sessionCommands)
                    .setAvailablePlayerCommands(MediaSession.ConnectionResult.DEFAULT_PLAYER_COMMANDS)
                    .build()
            }

            override fun onPostConnect(session: MediaSession, controller: MediaSession.ControllerInfo) {
                session.setCustomLayout(controller, listOf(stopButton))
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                if (customCommand.customAction == ACTION_CUSTOM_STOP) {
                    stopAndReleaseSession()
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
                return super.onCustomCommand(session, controller, customCommand, args)
            }
        }

        mediaSession = MediaSession.Builder(this, player)
            .setId(MEDIA_SESSION_ID)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(callback)
            .setCustomLayout(listOf(stopButton))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val session = mediaSession ?: return null
        return if (isTrustedController(session, controllerInfo)) session else null
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (!shouldKeepServiceAlive(player)) {
            stopAndReleaseSession()
        }
    }

    fun stopAndReleaseSession() {
        mediaSession?.player?.let { player ->
            player.playWhenReady = false
            player.stop()
            player.clearMediaItems()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    private fun isTrustedController(
        session: MediaSession,
        controller: MediaSession.ControllerInfo
    ): Boolean {
        return session.isMediaNotificationController(controller) ||
            session.isAutoCompanionController(controller) ||
            controller.packageName == packageName
    }

    private fun buildStopCommandButton(): CommandButton {
        return CommandButton.Builder(CommandButton.ICON_STOP)
            .setDisplayName(getString(R.string.video_player_stop_cd))
            .setSessionCommand(SessionCommand(ACTION_CUSTOM_STOP, Bundle.EMPTY))
            .setSlots(CommandButton.SLOT_OVERFLOW, CommandButton.SLOT_FORWARD_SECONDARY)
            .build()
    }

    companion object {
        const val VIDEO_CHANNEL_ID = "video_playback_channel"
        const val MEDIA_SESSION_ID = "ai_pro_001_video_session"
        const val ACTION_CUSTOM_STOP = "com.example.videoplayer.action.STOP_PLAYBACK"
        const val ACTION_OPEN_VIDEO_PLAYER = "com.example.videoplayer.action.OPEN_PLAYER"
        const val EXTRA_OPEN_VIDEO_PLAYER = "com.example.videoplayer.extra.OPEN_VIDEO_PLAYER"
        private const val REQUEST_CODE_SESSION_ACTIVITY = 4102

        fun buildMovieAudioAttributes(): AudioAttributes {
            return AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build()
        }

        fun shouldKeepServiceAlive(player: Player?): Boolean {
            if (player == null) return false
            if (player.mediaItemCount == 0) return false
            if (!player.playWhenReady) return false
            return player.playbackState != Player.STATE_ENDED &&
                player.playbackState != Player.STATE_IDLE
        }

        fun requestToMediaItem(request: VideoPlaybackRequest): MediaItem {
            val resolvedMime = when {
                !request.mimeType.isNullOrBlank() -> request.mimeType
                request.uriString.contains(".m3u8", ignoreCase = true) -> MimeTypes.APPLICATION_M3U8
                request.uriString.contains(".mpd", ignoreCase = true) -> MimeTypes.APPLICATION_MPD
                else -> null
            }

            val metadata = MediaMetadata.Builder()
                .setTitle(request.title.ifBlank { "AI Pro oo1 Video" })
                .setArtist(request.subtitle.ifBlank { request.sourceType.label })
                .apply {
                    if (!request.artworkUriString.isNullOrBlank()) {
                        setArtworkUri(Uri.parse(request.artworkUriString))
                    }
                }
                .build()

            return MediaItem.Builder()
                .setMediaId(request.id)
                .setUri(Uri.parse(request.uriString))
                .apply {
                    if (resolvedMime != null) setMimeType(resolvedMime)
                }
                .setMediaMetadata(metadata)
                .build()
        }
    }
}
