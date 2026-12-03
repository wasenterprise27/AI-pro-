package com.example.videostudio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.StaticOverlaySettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.abs

data class MediaProbeResult(
    val durationMs: Long,
    val isImage: Boolean
)

@OptIn(UnstableApi::class, ExperimentalApi::class)
class VideoProjectEditorEngine(
    private val context: Context,
    private val scope: CoroutineScope
) {
    private var previewPlayer: CompositionPlayer? = null
    private var activeTransformer: Transformer? = null
    private var exportProgressJob: Job? = null

    private val _playerState = MutableStateFlow<CompositionPlayer?>(null)
    val playerState: StateFlow<CompositionPlayer?> = _playerState.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    private val _exportProgress = MutableStateFlow(0)
    val exportProgress: StateFlow<Int> = _exportProgress.asStateFlow()

    private val _editorError = MutableStateFlow<String?>(null)
    val editorError: StateFlow<String?> = _editorError.asStateFlow()

    suspend fun probeMediaUri(uriString: String): MediaProbeResult = withContext(Dispatchers.IO) {
        val uri = Uri.parse(uriString)
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
        val isImage = mime.startsWith("image/") ||
            uriString.endsWith(".jpg", true) ||
            uriString.endsWith(".jpeg", true) ||
            uriString.endsWith(".png", true) ||
            uriString.endsWith(".webp", true)

        if (isImage) {
            return@withContext MediaProbeResult(durationMs = 5_000L, isImage = true)
        }

        val retriever = MediaMetadataRetriever()
        val durationMs = try {
            if (uri.scheme == "file" && uri.path != null) {
                retriever.setDataSource(uri.path)
            } else {
                retriever.setDataSource(context, uri)
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 8_000L
        } catch (_: Exception) {
            8_000L
        } finally {
            runCatching { retriever.release() }
        }
        MediaProbeResult(durationMs = durationMs.coerceAtLeast(1_000L), isImage = false)
    }

    private fun createTextBannerOverlay(
        titleText: String,
        subtitleText: String
    ): Effect? {
        val cleanTitle = titleText.trim()
        val cleanSub = subtitleText.trim()
        if (cleanTitle.isEmpty() && cleanSub.isEmpty()) return null

        val combined = buildString {
            if (cleanTitle.isNotEmpty()) append(cleanTitle)
            if (cleanTitle.isNotEmpty() && cleanSub.isNotEmpty()) append("\n")
            if (cleanSub.isNotEmpty()) append(cleanSub)
        }

        val width = 900
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 40f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(6f, 0f, 2f, Color.BLACK)
        }
        val staticLayout = StaticLayout.Builder
            .obtain(combined, 0, combined.length, textPaint, width - 64)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
        val height = (staticLayout.height + 48).coerceIn(80, 320)

        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(175, 17, 24, 39)
        }
        canvas.drawRoundRect(RectF(8f, 4f, width - 8f, height - 4f), 22f, 22f, bgPaint)
        canvas.save()
        canvas.translate(32f, 24f)
        staticLayout.draw(canvas)
        canvas.restore()

        val settings = StaticOverlaySettings.Builder()
            .setOverlayFrameAnchor(0f, -0.68f)
            .setBackgroundFrameAnchor(0f, -0.68f)
            .build()
        val overlay = BitmapOverlay.createStaticBitmapOverlay(bitmap, settings)
        return OverlayEffect(listOf(overlay))
    }

    private fun createVolumeAudioProcessor(volume: Float): AudioProcessor? {
        if (abs(volume - 1.0f) < 0.02f) return null
        val gain = volume.coerceIn(0f, 1.5f)
        val processor = ChannelMixingAudioProcessor()
        processor.putChannelMixingMatrix(ChannelMixingMatrix(1, 2, floatArrayOf(gain, gain)))
        processor.putChannelMixingMatrix(ChannelMixingMatrix(2, 2, floatArrayOf(gain, 0f, 0f, gain)))
        return processor
    }

    fun buildComposition(timeline: EditorTimelineState): Composition {
        val editedClips = timeline.clips.map { clip ->
            val uri = Uri.parse(clip.uriString)
            val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
            val isImage = mime.startsWith("image/") ||
                clip.uriString.endsWith(".jpg", true) ||
                clip.uriString.endsWith(".png", true) ||
                clip.uriString.endsWith(".webp", true)

            val mediaItemBuilder = MediaItem.Builder().setUri(uri)
            if (isImage) {
                mediaItemBuilder.setImageDurationMs(clip.effectiveDurationMs)
            } else {
                mediaItemBuilder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                        .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 500L))
                        .build()
                )
            }

            val videoEffects = mutableListOf<Effect>()
            val captionToRender = buildString {
                if (clip.overlayText.isNotBlank()) {
                    append(clip.overlayText.trim())
                } else if (timeline.globalTextOverlay.isNotBlank()) {
                    append(timeline.globalTextOverlay.trim())
                }
            }
            val subtitleToRender = if (timeline.showSubtitles) clip.subtitleText else ""
            createTextBannerOverlay(captionToRender, subtitleToRender)?.let { videoEffects.add(it) }

            val audioProcessors = mutableListOf<AudioProcessor>()
            createVolumeAudioProcessor(clip.volume)?.let { audioProcessors.add(it) }

            val builder = EditedMediaItem.Builder(mediaItemBuilder.build())
                .setDurationUs(clip.effectiveDurationMs * 1_000L)
                .setEffects(Effects(audioProcessors, videoEffects))
            if (isImage) {
                builder.setFrameRate(30)
            }
            builder.build()
        }

        val videoSequence = EditedMediaItemSequence.withAudioAndVideoFrom(editedClips)

        // Prioritize attached voiceover audio track, or background music if voiceover not attached
        val selectedAuxAudioUri = timeline.voiceoverUri ?: timeline.backgroundAudioUri
        val selectedAuxVolume = if (timeline.voiceoverUri != null) timeline.voiceoverVolume else timeline.backgroundAudioVolume

        return if (!selectedAuxAudioUri.isNullOrBlank()) {
            val audioProcessors = mutableListOf<AudioProcessor>()
            createVolumeAudioProcessor(selectedAuxVolume)?.let { audioProcessors.add(it) }
            val auxItem = EditedMediaItem.Builder(MediaItem.fromUri(selectedAuxAudioUri))
                .setEffects(Effects(audioProcessors, emptyList()))
                .build()
            val audioSequence = EditedMediaItemSequence.withAudioFrom(listOf(auxItem))
                .buildUpon()
                .setIsLooping(timeline.voiceoverUri == null) // loop only BGM, not narration
                .build()
            Composition.Builder(videoSequence, audioSequence).build()
        } else {
            Composition.Builder(videoSequence).build()
        }
    }

    fun preparePreview(timeline: EditorTimelineState) {
        _editorError.value = null
        if (timeline.clips.isEmpty()) {
            releasePreview()
            return
        }
        try {
            val composition = buildComposition(timeline)
            val player = previewPlayer ?: CompositionPlayer.Builder(context).build().also { newPlayer ->
                newPlayer.addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        _isPlaying.value = playing
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        _editorError.value = "Preview error: ${error.localizedMessage ?: error.errorCodeName}"
                        _isPlaying.value = false
                    }
                })
                previewPlayer = newPlayer
                _playerState.value = newPlayer
            }
            player.setComposition(composition)
            player.prepare()
            player.play()
        } catch (e: Exception) {
            _editorError.value = "Failed to initialize preview: ${e.message ?: "unknown error"}"
        }
    }

    fun togglePlayPause() {
        val player = previewPlayer ?: return
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0L)
            }
            player.play()
        }
    }

    fun exportTimelineToMp4(
        timeline: EditorTimelineState,
        onComplete: (Result<File>) -> Unit
    ) {
        if (_isExporting.value) return
        if (timeline.clips.isEmpty()) {
            onComplete(Result.failure(IllegalArgumentException("Add at least one clip before exporting.")))
            return
        }

        _editorError.value = null
        _isExporting.value = true
        _exportProgress.value = 0

        val outDir = File(context.filesDir, "video_studio/exports").apply { mkdirs() }
        val outFile = File(outDir, "export_${UUID.randomUUID()}.mp4")

        try {
            val composition = buildComposition(timeline)
            val transformer = Transformer.Builder(context)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        exportProgressJob?.cancel()
                        _isExporting.value = false
                        _exportProgress.value = 100
                        onComplete(Result.success(outFile))
                    }

                    override fun onError(
                        composition: Composition,
                        exportResult: ExportResult,
                        exportException: ExportException
                    ) {
                        exportProgressJob?.cancel()
                        _isExporting.value = false
                        val msg = exportException.localizedMessage ?: exportException.errorCodeName
                        _editorError.value = "Export failed: $msg"
                        runCatching { outFile.delete() }
                        onComplete(Result.failure(exportException))
                    }
                })
                .build()

            activeTransformer = transformer
            transformer.start(composition, outFile.absolutePath)

            val holder = ProgressHolder()
            exportProgressJob?.cancel()
            exportProgressJob = scope.launch(Dispatchers.Main) {
                while (isActive && _isExporting.value) {
                    val state = transformer.getProgress(holder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        _exportProgress.value = holder.progress.coerceIn(0, 99)
                    }
                    delay(250L)
                }
            }
        } catch (e: Exception) {
            exportProgressJob?.cancel()
            _isExporting.value = false
            _editorError.value = "Export failed to start: ${e.message}"
            onComplete(Result.failure(e))
        }
    }

    fun cancelExport() {
        exportProgressJob?.cancel()
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        _isExporting.value = false
        _exportProgress.value = 0
    }

    fun releasePreview() {
        runCatching {
            previewPlayer?.stop()
            previewPlayer?.release()
        }
        previewPlayer = null
        _playerState.value = null
        _isPlaying.value = false
    }

    fun releaseAll() {
        cancelExport()
        releasePreview()
    }
}
