package com.example

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.session.MediaSessionService
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.PipFullBleedVideoSurface
import com.example.ui.components.VideoMiniPlayerBar
import com.example.videoplayer.PipHelper
import com.example.videoplayer.VideoPipPolicy
import com.example.videoplayer.VideoPlaybackController
import com.example.videoplayer.VideoPlaybackRequest
import com.example.videoplayer.VideoPlaybackService
import com.example.videoplayer.VideoPlayerUiState
import com.example.videoplayer.VideoSourceType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoPlaybackTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        runCatching {
            VideoPlaybackController.getInstance(context).stopPlayback()
            VideoPlaybackController.getInstance(context).releaseControllerConnection()
        }
    }

    @Test
    fun `manifest and play compliance preserves branding, enables PiP, FGS mediaPlayback, and avoids broad storage perms`() {
        val pm = context.packageManager
        val pkgName = context.packageName
        assertEquals("com.aistudio.contentgenai.vyrkzp", pkgName)
        assertEquals("AI pro 001", context.getString(R.string.app_name))

        val pkgInfo = pm.getPackageInfo(
            pkgName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES
        )
        val perms = pkgInfo.requestedPermissions?.toSet().orEmpty()

        // Required foreground & notification permissions
        assertTrue(perms.contains(android.Manifest.permission.FOREGROUND_SERVICE))
        assertTrue(perms.contains(android.Manifest.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK))
        assertTrue(perms.contains(android.Manifest.permission.WAKE_LOCK))
        assertTrue(perms.contains(android.Manifest.permission.POST_NOTIFICATIONS))

        // Play Policy: no broad storage permissions
        assertFalse(perms.contains("android.permission.READ_EXTERNAL_STORAGE"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_VIDEO"))
        assertFalse(perms.contains("android.permission.READ_MEDIA_IMAGES"))

        // MainActivity PiP + configChanges flags
        val mainActivityInfo = pm.getActivityInfo(
            ComponentName(pkgName, MainActivity::class.java.name),
            PackageManager.GET_META_DATA
        )
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, mainActivityInfo.launchMode)
        val expectedConfigs = ActivityInfo.CONFIG_ORIENTATION or
            ActivityInfo.CONFIG_SCREEN_SIZE or
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE or
            ActivityInfo.CONFIG_SCREEN_LAYOUT
        assertEquals(expectedConfigs, mainActivityInfo.configChanges and expectedConfigs)

        // Verify android:supportsPictureInPicture="true" in compiled AndroidManifest.xml
        var supportsPipInManifest = false
        context.assets.openXmlResourceParser("AndroidManifest.xml").use { parser ->
            var event = parser.eventType
            while (event != org.xmlpull.v1.XmlPullParser.END_DOCUMENT) {
                if (event == org.xmlpull.v1.XmlPullParser.START_TAG && parser.name == "activity") {
                    val actName = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "name")
                    if (actName == ".MainActivity" || actName == MainActivity::class.java.name) {
                        val pipVal = parser.getAttributeValue("http://schemas.android.com/apk/res/android", "supportsPictureInPicture")
                        supportsPipInManifest = (pipVal == "true")
                    }
                }
                event = parser.next()
            }
        }
        assertTrue("MainActivity must declare android:supportsPictureInPicture=\"true\"", supportsPipInManifest)

        // VideoPlaybackService & MusicPlaybackService foregroundServiceType="mediaPlayback"
        val videoServiceInfo = pm.getServiceInfo(
            ComponentName(pkgName, VideoPlaybackService::class.java.name),
            0
        )
        assertFalse(videoServiceInfo.exported)
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            videoServiceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )

        val musicServiceInfo = pm.getServiceInfo(
            ComponentName(pkgName, com.example.music.MusicPlaybackService::class.java.name),
            0
        )
        assertEquals(
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            musicServiceInfo.foregroundServiceType and ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    @Test
    fun `requestToMediaItem builds MP4 and HLS MediaItems with proper metadata`() {
        val mp4Req = VideoPlaybackRequest(
            id = "clip_1",
            title = "Product Promo",
            subtitle = "AI Video Studio",
            uriString = "file:///data/local/tmp/sample.mp4",
            mimeType = "video/mp4",
            aspectRatioHint = "9:16",
            sourceType = VideoSourceType.AI_GENERATED_CLIP
        )
        val mp4Item = VideoPlaybackService.requestToMediaItem(mp4Req)
        assertEquals("clip_1", mp4Item.mediaId)
        assertEquals("Product Promo", mp4Item.mediaMetadata.title.toString())
        assertEquals("AI Video Studio", mp4Item.mediaMetadata.artist.toString())
        assertEquals(MimeTypes.VIDEO_MP4, mp4Item.localConfiguration?.mimeType)

        val hlsReq = VideoPlaybackRequest(
            id = "stream_1",
            title = "Artist Live",
            uriString = "https://cdn.example.com/live/playlist.m3u8",
            sourceType = VideoSourceType.LIVESTREAM
        )
        val hlsItem = VideoPlaybackService.requestToMediaItem(hlsReq)
        assertEquals(MimeTypes.APPLICATION_M3U8, hlsItem.localConfiguration?.mimeType)
    }

    @Test
    fun `pip aspect ratio clamping stays within valid Android O+ bounds for portrait, landscape, and extreme ratios`() {
        fun ratioOf(pair: Pair<Int, Int>) = pair.first.toFloat() / pair.second.toFloat()

        val portrait = VideoPipPolicy.clampPipAspectRatio(1080, 1920, "9:16")
        assertTrue(ratioOf(portrait) in 0.42f..2.38f)

        val landscape = VideoPipPolicy.clampPipAspectRatio(1920, 1080, "16:9")
        assertTrue(ratioOf(landscape) in 0.42f..2.38f)

        val ultraTall = VideoPipPolicy.clampPipAspectRatio(100, 1000, "9:16")
        assertTrue(ratioOf(ultraTall) in 0.42f..2.38f)

        val ultraWide = VideoPipPolicy.clampPipAspectRatio(4000, 400, "16:9")
        assertTrue(ratioOf(ultraWide) in 0.42f..2.38f)

        // Build real PictureInPictureParams under API 36
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val state = VideoPlayerUiState(
                activeVideo = VideoPlaybackRequest(
                    id = "v1",
                    title = "PiP Clip",
                    uriString = "https://example.com/video.mp4"
                ),
                isPlaying = true,
                isPlayerModalOpen = true,
                videoWidth = 1920,
                videoHeight = 1080
            )
            val params = PipHelper.buildPictureInPictureParams(
                context = context,
                sourceRectHint = Rect(0, 0, 1080, 608),
                state = state
            )
            assertNotNull(params)
        }
    }

    @Test
    fun `app switching and independent PiP vs background playback policy behaves as specified`() {
        // 1. In PiP WITHOUT background playback -> stays playing (PiP independent of background playback)
        assertFalse(
            VideoPipPolicy.shouldPauseOnAppStop(
                isInPipMode = true,
                isChangingConfigurations = false,
                backgroundPlaybackEnabled = false
            )
        )

        // 2. Minimized WITHOUT PiP and WITHOUT background playback -> must pause
        assertTrue(
            VideoPipPolicy.shouldPauseOnAppStop(
                isInPipMode = false,
                isChangingConfigurations = false,
                backgroundPlaybackEnabled = false
            )
        )

        // 3. Minimized or screen-locked WITH user-enabled background playback -> continues playing
        assertFalse(
            VideoPipPolicy.shouldPauseOnAppStop(
                isInPipMode = false,
                isChangingConfigurations = false,
                backgroundPlaybackEnabled = true
            )
        )

        // 4. Portrait <-> Landscape orientation change -> never pauses
        assertFalse(
            VideoPipPolicy.shouldPauseOnAppStop(
                isInPipMode = false,
                isChangingConfigurations = true,
                backgroundPlaybackEnabled = false
            )
        )
    }

    @Test
    fun `VideoPlaybackService initializes MediaSession, movie audio attributes, and custom Stop command`() {
        val controller = Robolectric.buildService(VideoPlaybackService::class.java)
            .create()
            .get()
        try {
            val attrs = VideoPlaybackService.buildMovieAudioAttributes()
            assertEquals(C.USAGE_MEDIA, attrs.usage)
            assertEquals(C.AUDIO_CONTENT_TYPE_MOVIE, attrs.contentType)

            // Stop command stops and releases service cleanly
            controller.stopAndReleaseSession()
            val shadowService = Shadows.shadowOf(controller)
            assertTrue(shadowService.isStoppedBySelf)
        } finally {
            controller.onDestroy()
        }
    }

    @Test
    fun `controller handles playback controls, volume, speed, fullscreen, returning from notification, and Stop`() {
        val serviceIntent = Intent(MediaSessionService.SERVICE_INTERFACE).apply {
            setClassName(context, VideoPlaybackService::class.java.name)
        }
        val serviceController = Robolectric.buildService(VideoPlaybackService::class.java, serviceIntent).create()
        val service = serviceController.get()
        val binder = service.onBind(serviceIntent)
        val componentName = ComponentName(context, VideoPlaybackService::class.java)
        Shadows.shadowOf(context as Application)
            .setComponentNameAndServiceForBindService(componentName, binder)

        try {
            val vc = VideoPlaybackController.getInstance(context)
            val req = VideoPlaybackRequest(
                id = "test_video_1",
                title = "Creator Tutorial",
                subtitle = "1080p MP4",
                uriString = "file:///data/local/tmp/demo.mp4",
                aspectRatioHint = "16:9",
                sourceType = VideoSourceType.DEVICE_PICKED
            )

            vc.playVideo(req, openModal = true, autoPlay = true)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertEquals("test_video_1", vc.uiState.value.activeVideo?.id)
            assertTrue(vc.uiState.value.isPlayerModalOpen)

            // Fullscreen & minimize & restore from notification
            vc.setFullscreen(true)
            assertTrue(vc.uiState.value.isFullscreen)

            vc.closePlayerModal()
            assertFalse(vc.uiState.value.isFullscreen)
            assertFalse(vc.uiState.value.isPlayerModalOpen)

            val returnIntent = Intent(context, MainActivity::class.java).apply {
                action = VideoPlaybackService.ACTION_OPEN_VIDEO_PLAYER
                putExtra(VideoPlaybackService.EXTRA_OPEN_VIDEO_PLAYER, true)
            }
            vc.handleNotificationReturnIntent(returnIntent)
            assertTrue(vc.uiState.value.isPlayerModalOpen)
            assertFalse(vc.uiState.value.isInPipMode)

            // PiP mode hides fullscreen chrome independently of background playback
            vc.onPipModeChanged(true)
            assertTrue(vc.uiState.value.isInPipMode)
            assertFalse(vc.uiState.value.isFullscreen)
            assertFalse(vc.uiState.value.backgroundPlaybackEnabled)

            // Restore from PiP
            vc.onPipModeChanged(false)
            assertFalse(vc.uiState.value.isInPipMode)

            // Volume / Mute & Speed & Seek state transitions
            vc.setVolume(0.65f)
            assertEquals(0.65f, vc.uiState.value.volume, 0.01f)
            assertFalse(vc.uiState.value.isMuted)

            vc.toggleMute()
            assertTrue(vc.uiState.value.isMuted)
            assertEquals(0f, vc.uiState.value.volume, 0.01f)

            vc.toggleMute()
            assertFalse(vc.uiState.value.isMuted)
            assertEquals(0.65f, vc.uiState.value.volume, 0.01f)

            vc.setPlaybackSpeed(1.5f)
            assertEquals(1.5f, vc.uiState.value.playbackSpeed, 0.01f)

            vc.seekTo(12_000L)
            assertEquals(12_000L, vc.uiState.value.positionMs)

            // Background toggle
            vc.setBackgroundPlaybackEnabled(true)
            assertTrue(vc.uiState.value.backgroundPlaybackEnabled)

            // Stop clears active video cleanly
            vc.stopPlayback()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertNull(vc.uiState.value.activeVideo)
            assertFalse(vc.uiState.value.isPlaying)
            assertFalse(vc.uiState.value.isPlayerModalOpen)
            assertFalse(vc.uiState.value.isFullscreen)
            assertEquals(Player.STATE_IDLE, vc.uiState.value.playbackState)
        } finally {
            VideoPlaybackController.getInstance(context).releaseControllerConnection()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            service.onDestroy()
        }
    }

    @Test
    fun `mini player bar and PiP surface compose cleanly with Play, PiP, Restore, and Stop actions`() {
        var restoreClicks = 0
        var playPauseClicks = 0
        var pipClicks = 0
        var stopClicks = 0

        val state = VideoPlayerUiState(
            activeVideo = VideoPlaybackRequest(
                id = "mini_1",
                title = "Sample AI Reel",
                uriString = "file:///tmp/reel.mp4"
            ),
            isPlaying = true,
            positionMs = 5_000L,
            durationMs = 20_000L,
            backgroundPlaybackEnabled = true
        )

        composeRule.setContent {
            VideoMiniPlayerBar(
                uiState = state,
                onRestore = { restoreClicks++ },
                onTogglePlayPause = { playPauseClicks++ },
                onEnterPip = { pipClicks++ },
                onStop = { stopClicks++ }
            )
        }

        composeRule.onNodeWithTag("video_mini_player_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("video_mini_play_pause_btn").performClick()
        composeRule.onNodeWithTag("video_mini_stop_btn").performClick()
        composeRule.onNodeWithTag("video_mini_restore_btn").performClick()

        assertEquals(1, playPauseClicks)
        assertEquals(1, stopClicks)
        assertEquals(1, restoreClicks)
    }

    @Test
    fun `PiP full-bleed video surface renders cleanly without player chrome`() {
        composeRule.setContent {
            PipFullBleedVideoSurface(player = null)
        }
        composeRule.onNodeWithTag("pip_video_surface").assertIsDisplayed()
    }
}
