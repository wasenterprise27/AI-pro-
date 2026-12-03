package com.example.music

import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.TimeUnit

/**
 * Background audio streaming service powered by Jetpack Media3 ExoPlayer + MediaSessionService.
 * Attaches Firebase ID tokens dynamically via ResolvingDataSource for authenticated Cloud Functions
 * audio streaming, while playing locally cached files offline without network dependency.
 */
@OptIn(UnstableApi::class)
class MusicPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("AIPro001Music/14.0")
            .setConnectTimeoutMs(20_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)

        val baseFactory = DefaultDataSource.Factory(this, httpFactory)

        val resolvingFactory = ResolvingDataSource.Factory(baseFactory) { dataSpec ->
            val scheme = dataSpec.uri.scheme.orEmpty().lowercase()
            if (scheme == "http" || scheme == "https") {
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

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        mediaSession = MediaSession.Builder(this, player).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0 ||
            player.playbackState == Player.STATE_ENDED
        ) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    companion object {
        fun trackToMediaItem(track: MusicTrack, localFilePath: String?): MediaItem {
            val uriString = if (!localFilePath.isNullOrBlank() && java.io.File(localFilePath).exists()) {
                android.net.Uri.fromFile(java.io.File(localFilePath)).toString()
            } else {
                MusicRepository.buildStreamUrl(track.trackId)
            }
            val extras = Bundle().apply {
                putString("trackId", track.trackId)
                putString("artistId", track.artistId)
                putString("genre", track.genre)
            }
            return MediaItem.Builder()
                .setMediaId(track.trackId)
                .setUri(uriString)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist(track.artistName)
                        .setAlbumTitle(track.albumTitle)
                        .setGenre(track.genre)
                        .setExtras(extras)
                        .build()
                )
                .build()
        }
    }
}
