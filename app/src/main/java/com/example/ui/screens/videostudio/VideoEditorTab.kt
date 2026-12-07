package com.example.ui.screens.videostudio

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.ExperimentalApi
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.PlayerView
import com.example.ui.theme.*
import com.example.videostudio.*
import kotlin.math.roundToInt

@OptIn(UnstableApi::class, ExperimentalApi::class)
@Composable
fun VideoEditorTab(
    timeline: EditorTimelineState,
    completedJobs: List<VideoJob>,
    folders: List<VideoFolder>,
    previewPlayer: CompositionPlayer?,
    isPlaying: Boolean,
    isExporting: Boolean,
    exportProgress: Int,
    editorError: String?,
    onAddJobClip: (VideoJob) -> Unit,
    onAddLocalMedia: (Uri) -> Unit,
    onSetBackgroundAudio: (Uri?, String) -> Unit,
    onUpdateMeta: (title: String, globalOverlay: String, showSubtitles: Boolean, voiceVol: Float, bgmVol: Float) -> Unit,
    onMoveClip: (from: Int, to: Int) -> Unit,
    onRemoveClip: (String) -> Unit,
    onUpdateClip: (clipId: String, startMs: Long, endMs: Long, overlayText: String, subtitleText: String, volume: Float) -> Unit,
    onPreparePreview: () -> Unit,
    onTogglePlay: () -> Unit,
    onSaveProject: (folderId: String) -> Unit,
    onExportMp4: () -> Unit,
    onCancelExport: () -> Unit,
    lastExportedFile: java.io.File? = null,
    onPlayExportedVideo: (java.io.File) -> Unit = {}
) {
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) onAddLocalMedia(uri)
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onSetBackgroundAudio(uri, uri.lastPathSegment ?: "Music Track")
    }

    var selectedFolderId by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("video_editor_tab"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Real Media3 CompositionPlayer Preview Window
        item {
            VideoStudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Media3 Real-Time Timeline (${timeline.clips.size} clips • ${timeline.totalDurationMs / 1000}s)",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = RoyalBlueDeep
                    )
                    Text(
                        text = "Cut: Sequential",
                        fontSize = 11.sp,
                        color = ElectricBlue,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (previewPlayer != null && timeline.clips.isNotEmpty()) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = previewPlayer
                                useController = true
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        update = { view -> view.player = previewPlayer },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(RoyalBlueDeep)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(LightCanvasBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (timeline.clips.isEmpty()) {
                                "Add generated AI clips or device photos/videos below to build your timeline."
                            } else {
                                "Tap 'Build & Preview' to load Media3 CompositionPlayer."
                            },
                            fontSize = 12.sp,
                            color = TextSecondaryLight,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }

                if (!editorError.isNullOrBlank()) {
                    Text(editorError, fontSize = 11.sp, color = RoseError)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onPreparePreview,
                        enabled = timeline.clips.isNotEmpty() && !isExporting,
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("editor_preview_btn")
                    ) {
                        Icon(Icons.Default.PlayCircleFilled, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Build & Preview", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = onTogglePlay,
                        enabled = previewPlayer != null,
                        modifier = Modifier
                            .weight(0.8f)
                            .heightIn(min = 48.dp)
                    ) {
                        Text(if (isPlaying) "Pause" else "Play", fontSize = 12.sp)
                    }
                }
            }
        }

        // Import Clips & Background Audio
        item {
            VideoStudioCard {
                Text("Timeline Sources", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = RoyalBlueDeep)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            mediaPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("editor_pick_media_btn")
                    ) {
                        Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Photo / Video", fontSize = 11.sp)
                    }

                    OutlinedButton(
                        onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("editor_pick_audio_btn")
                    ) {
                        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (timeline.backgroundAudioUri == null) "Add Music" else "Change Music", fontSize = 11.sp)
                    }
                }

                if (completedJobs.isNotEmpty()) {
                    Text("Import Completed AI Clips:", fontSize = 11.sp, color = TextSecondaryLight)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(completedJobs, key = { it.jobId }) { job ->
                            AssistChip(
                                onClick = { onAddJobClip(job) },
                                label = { Text("+ ${job.prompt.take(20)}", fontSize = 11.sp) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        }

        // Project Title, Global Overlay & Audio Track Controls
        item {
            VideoStudioCard {
                Text("Project & Audio Mix", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = RoyalBlueDeep)
                OutlinedTextField(
                    value = timeline.title,
                    onValueChange = {
                        onUpdateMeta(it, timeline.globalTextOverlay, timeline.showSubtitles, timeline.voiceoverVolume, timeline.backgroundAudioVolume)
                    },
                    label = { Text("Project Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = timeline.globalTextOverlay,
                    onValueChange = {
                        onUpdateMeta(timeline.title, it, timeline.showSubtitles, timeline.voiceoverVolume, timeline.backgroundAudioVolume)
                    },
                    label = { Text("Default Banner Text Overlay (Applied Across Clips)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Burn Clip Subtitles Into Video", fontSize = 12.sp, color = TextPrimaryLight)
                    Switch(
                        checked = timeline.showSubtitles,
                        onCheckedChange = {
                            onUpdateMeta(timeline.title, timeline.globalTextOverlay, it, timeline.voiceoverVolume, timeline.backgroundAudioVolume)
                        }
                    )
                }

                if (!timeline.voiceoverUri.isNullOrBlank()) {
                    Text("Voiceover: ${timeline.voiceoverLabel} (${(timeline.voiceoverVolume * 100).roundToInt()}%)", fontSize = 12.sp, color = VibrantPurple, fontWeight = FontWeight.Bold)
                    Slider(
                        value = timeline.voiceoverVolume,
                        onValueChange = {
                            onUpdateMeta(timeline.title, timeline.globalTextOverlay, timeline.showSubtitles, it, timeline.backgroundAudioVolume)
                        },
                        valueRange = 0f..1.5f
                    )
                }
                if (!timeline.backgroundAudioUri.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("BGM Track: ${timeline.backgroundAudioLabel} (${(timeline.backgroundAudioVolume * 100).roundToInt()}%)", fontSize = 12.sp, color = ElectricBlue)
                        TextButton(onClick = { onSetBackgroundAudio(null, "") }) { Text("Remove") }
                    }
                    Slider(
                        value = timeline.backgroundAudioVolume,
                        onValueChange = {
                            onUpdateMeta(timeline.title, timeline.globalTextOverlay, timeline.showSubtitles, timeline.voiceoverVolume, it)
                        },
                        valueRange = 0f..1.5f
                    )
                    if (!timeline.voiceoverUri.isNullOrBlank()) {
                        Text(
                            text = "Note: Media3 Composition plays Voiceover track when both Voiceover and BGM are attached.",
                            fontSize = 10.sp,
                            color = TextSecondaryLight
                        )
                    }
                }
                Text(
                    text = "Transition Mode: Hard Cut (Sequential) — native crossfade transitions are unavailable in Media3 Composition.",
                    fontSize = 10.sp,
                    color = TextSecondaryLight
                )
            }
        }

        // Per-Clip Trim, Reorder, Overlay & Subtitle Editor
        items(timeline.clips.size) { index ->
            val clip = timeline.clips[index]
            VideoStudioCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Clip ${index + 1}: ${clip.title}",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = RoyalBlueDeep,
                        modifier = Modifier.weight(1f)
                    )
                    Row {
                        IconButton(
                            onClick = { onMoveClip(index, index - 1) },
                            enabled = index > 0,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.ArrowUpward, contentDescription = "Move clip up")
                        }
                        IconButton(
                            onClick = { onMoveClip(index, index + 1) },
                            enabled = index < timeline.clips.lastIndex,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.ArrowDownward, contentDescription = "Move clip down")
                        }
                        IconButton(
                            onClick = { onRemoveClip(clip.clipId) },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove clip", tint = RoseError)
                        }
                    }
                }

                val maxSec = (clip.sourceDurationMs / 1000f).coerceAtLeast(1f)
                val startSec = clip.trimStartMs / 1000f
                val endSec = (clip.trimEndMs / 1000f).coerceAtMost(maxSec)
                Text(
                    text = "Trim: ${startSec.roundToInt()}s – ${endSec.roundToInt()}s (Effective: ${clip.effectiveDurationMs / 1000}s)",
                    fontSize = 11.sp,
                    color = TextSecondaryLight
                )
                RangeSlider(
                    value = startSec..endSec,
                    onValueChange = { range ->
                        val newStart = (range.start * 1000L).toLong()
                        val newEnd = (range.endInclusive * 1000L).toLong()
                        onUpdateClip(clip.clipId, newStart, newEnd, clip.overlayText, clip.subtitleText, clip.volume)
                    },
                    valueRange = 0f..maxSec
                )

                Text("Clip Audio Volume: ${(clip.volume * 100).roundToInt()}%", fontSize = 11.sp, color = TextSecondaryLight)
                Slider(
                    value = clip.volume,
                    onValueChange = { vol ->
                        onUpdateClip(clip.clipId, clip.trimStartMs, clip.trimEndMs, clip.overlayText, clip.subtitleText, vol)
                    },
                    valueRange = 0f..1.5f
                )

                OutlinedTextField(
                    value = clip.overlayText,
                    onValueChange = { txt ->
                        onUpdateClip(clip.clipId, clip.trimStartMs, clip.trimEndMs, txt, clip.subtitleText, clip.volume)
                    },
                    label = { Text("Clip Title Overlay (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clip.subtitleText,
                    onValueChange = { sub ->
                        onUpdateClip(clip.clipId, clip.trimStartMs, clip.trimEndMs, clip.overlayText, sub, clip.volume)
                    },
                    label = { Text("Clip Subtitle Line (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Save Project + Real Media3 Transformer MP4 Export
        item {
            VideoStudioCard {
                if (folders.isNotEmpty()) {
                    Text("Save into Folder:", fontSize = 11.sp, color = TextSecondaryLight)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedFolderId.isEmpty(),
                                onClick = { selectedFolderId = "" },
                                label = { Text("All Projects", fontSize = 11.sp) }
                            )
                        }
                        items(folders, key = { it.folderId }) { f ->
                            FilterChip(
                                selected = selectedFolderId == f.folderId,
                                onClick = { selectedFolderId = f.folderId },
                                label = { Text(f.name, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                if (isExporting) {
                    LinearProgressIndicator(
                        progress = { (exportProgress.coerceIn(0, 100)) / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Media3 Rendering MP4: $exportProgress%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = VibrantPurple)
                        TextButton(onClick = onCancelExport) { Text("Cancel", color = RoseError) }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onSaveProject(selectedFolderId) },
                        enabled = !isExporting,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp)
                            .testTag("editor_save_project_btn")
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save Project", fontSize = 12.sp)
                    }

                    Button(
                        onClick = onExportMp4,
                        enabled = timeline.clips.isNotEmpty() && !isExporting,
                        colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 50.dp)
                            .testTag("editor_export_mp4_btn")
                    ) {
                        Icon(Icons.Default.DownloadDone, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export MP4", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (lastExportedFile != null && lastExportedFile.exists()) {
                    OutlinedButton(
                        onClick = { onPlayExportedVideo(lastExportedFile) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("editor_play_exported_btn")
                    ) {
                        Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Watch Exported MP4 (Fullscreen / PiP)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
