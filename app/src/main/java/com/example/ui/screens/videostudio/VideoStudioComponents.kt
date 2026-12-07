package com.example.ui.screens.videostudio

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.ui.theme.*
import java.io.File

@Composable
fun VideoStudioCard(
    modifier: Modifier = Modifier,
    borderColor: Color = Color(0xFFE0E7FF),
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 3.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
fun VideoStudioStatusBanner(
    statusMessage: String?,
    errorMessage: String?,
    onDismiss: () -> Unit
) {
    if (errorMessage != null) {
        Surface(
            color = RoseError.copy(alpha = 0.1f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, RoseError.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_studio_error_banner")
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.ErrorOutline, contentDescription = "Error", tint = RoseError)
                Text(
                    text = errorMessage,
                    fontSize = 12.sp,
                    color = RoyalBlueDeep,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss error", tint = RoyalBlueDeep)
                }
            }
        }
    } else if (statusMessage != null) {
        Surface(
            color = EmeraldSuccess.copy(alpha = 0.12f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, EmeraldSuccess.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("video_studio_status_banner")
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = "Status", tint = EmeraldSuccess)
                Text(
                    text = statusMessage,
                    fontSize = 12.sp,
                    color = RoyalBlueDeep,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Dismiss message", tint = RoyalBlueDeep)
                }
            }
        }
    }
}

@Composable
fun ProviderUnconfiguredNotice(
    providerTitle: String,
    missingRequirements: List<String>
) {
    Surface(
        color = AmberWarning.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, GoldAccentDeep.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("provider_unconfigured_notice")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = GoldAccentDeep, modifier = Modifier.size(18.dp))
                Text(
                    text = "$providerTitle Setup Required",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = RoyalBlueDeep
                )
            }
            missingRequirements.forEach { req ->
                Text(
                    text = "• $req",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = TextSecondaryLight
                )
            }
        }
    }
}

@Composable
fun VideoStudioHeaderBar(
    credits: Int,
    planName: String,
    dailyUsed: Int,
    dailyLimit: Int,
    onRefresh: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(listOf(RoyalBlueDeep, VibrantPurpleDeep, ElectricBlue))
            )
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "AI Video Studio & Director",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White
                )
                Text(
                    text = "$planName Plan • $credits Credits • $dailyUsed/$dailyLimit daily videos",
                    fontSize = 12.sp,
                    color = GoldAccent,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("video_studio_refresh_btn")
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Refresh Video Studio", tint = Color.White)
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
fun LocalMp4VideoPlayer(
    videoFile: File,
    modifier: Modifier = Modifier,
    title: String = "AI Generated Video",
    aspectRatioHint: String = "9:16"
) {
    val context = LocalContext.current
    val player = remember(videoFile.absolutePath) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.fromFile(videoFile)))
                repeatMode = Player.REPEAT_MODE_ONE
                prepare()
            }
    }
    var isMuted by remember(videoFile.absolutePath) { mutableStateOf(false) }

    DisposableEffect(videoFile.absolutePath) {
        onDispose {
            player.release()
        }
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = true
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view -> view.player = player },
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(RoyalBlueDeep)
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = {
                    isMuted = !isMuted
                    player.volume = if (isMuted) 0f else 1f
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("local_video_mute_btn")
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (isMuted) "Unmute video" else "Mute video",
                    modifier = Modifier.size(16.dp)
                )
            }
            Button(
                onClick = {
                    player.pause()
                    com.example.videoplayer.VideoPlaybackController.getInstance(context).playVideo(
                        com.example.videoplayer.VideoPlaybackRequest(
                            id = videoFile.absolutePath,
                            title = title,
                            subtitle = "Local MP4 • ExoPlayer",
                            uriString = Uri.fromFile(videoFile).toString(),
                            mimeType = "video/mp4",
                            aspectRatioHint = aspectRatioHint,
                            sourceType = com.example.videoplayer.VideoSourceType.AI_GENERATED_CLIP
                        ),
                        openModal = true,
                        autoPlay = true
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("local_video_open_full_player_btn")
            ) {
                Icon(Icons.Default.PictureInPictureAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Fullscreen / PiP / Background", fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun ReportContentDialog(
    jobId: String,
    projectId: String,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String) -> Unit
) {
    var reason by remember { mutableStateOf("Quality or Artifact Issue") }
    var details by remember { mutableStateOf("") }
    val reasons = listOf("Safety / Policy Concern", "Quality or Artifact Issue", "Broken Video File")

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = { Text("Report Generated Content", fontWeight = FontWeight.Bold, color = RoyalBlueDeep) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reasons.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = reason == r, onClick = { reason = r })
                        Text(r, fontSize = 13.sp, color = TextPrimaryLight)
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Optional notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(reason, details) },
                colors = ButtonDefaults.buttonColors(containerColor = VibrantPurple)
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
