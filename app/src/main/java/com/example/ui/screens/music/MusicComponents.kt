package com.example.ui.screens.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.music.*
import com.example.ui.theme.*
import java.util.Locale

fun formatSecondsMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

fun formatMsMmSs(ms: Long): String = formatSecondsMmSs((ms / 1000L).toInt())

@Composable
fun MusicArtworkThumbnail(
    trackId: String,
    artworkUrl: String,
    authToken: String?,
    sizeDp: Int = 52
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                Brush.linearGradient(listOf(RoyalBlueDeep, VibrantPurple, ElectricBlue))
            ),
        contentAlignment = Alignment.Center
    ) {
        if (artworkUrl.isNotBlank() && !authToken.isNullOrBlank()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(MusicRepository.buildArtworkUrl(trackId))
                    .addHeader("Authorization", "Bearer $authToken")
                    .crossfade(true)
                    .build(),
                contentDescription = stringResource(R.string.music_artwork_cd),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = stringResource(R.string.music_artwork_cd),
                tint = GoldAccent,
                modifier = Modifier.size((sizeDp * 0.52f).dp)
            )
        }
    }
}

@Composable
fun MusicTrackRow(
    track: MusicTrack,
    isPlaying: Boolean,
    isLiked: Boolean,
    isEntitledOrDownloaded: Boolean,
    authToken: String?,
    onPlay: () -> Unit,
    onArtistClick: () -> Unit,
    onLikeToggle: () -> Unit,
    onDownloadClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit,
    onReportClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("music_track_card_${track.trackId}"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = if (isPlaying) 4.dp else 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MusicArtworkThumbnail(
                    trackId = track.trackId,
                    artworkUrl = track.artworkUrl,
                    authToken = authToken,
                    sizeDp = 52
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = track.artistName.ifBlank { "Artist" },
                            style = MaterialTheme.typography.bodySmall,
                            color = ElectricBlue,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.clickable(onClick = onArtistClick)
                        )
                        Text(
                            text = " · ${track.genre} · ${formatSecondsMmSs(track.durationSeconds)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val badgeLabel = when {
                            isEntitledOrDownloaded -> "Unlocked"
                            track.accessRule == TrackAccessRule.FREE -> "Free Download"
                            track.accessRule == TrackAccessRule.REWARDED_AD -> "Watch Ad -> Download"
                            else -> "$${"%.2f".format(track.priceUsd)}"
                        }
                        val badgeColor = when {
                            isEntitledOrDownloaded || track.accessRule == TrackAccessRule.FREE -> EmeraldSuccess
                            track.accessRule == TrackAccessRule.REWARDED_AD -> AmberWarning
                            else -> VibrantPurple
                        }
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = badgeColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = badgeLabel,
                                color = badgeColor,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "${track.validStreamsCount} plays · ${track.eligibleDownloadsCount} dl",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onPlay,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("play_track_${track.trackId}")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                        contentDescription = stringResource(R.string.music_play_cd),
                        tint = VibrantPurple,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onLikeToggle,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.music_like_cd),
                        tint = if (isLiked) RoseError else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("${track.likesCount}", fontSize = 12.sp)
                }
                TextButton(
                    onClick = onAddToPlaylistClick,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Playlist", fontSize = 12.sp)
                }
                FilledTonalButton(
                    onClick = onDownloadClick,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("download_track_${track.trackId}")
                ) {
                    Icon(
                        imageVector = when {
                            isEntitledOrDownloaded -> Icons.Default.DownloadDone
                            track.accessRule == TrackAccessRule.REWARDED_AD -> Icons.Default.OndemandVideo
                            track.accessRule == TrackAccessRule.PAID -> Icons.Default.ShoppingCart
                            else -> Icons.Default.Download
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = when {
                            isEntitledOrDownloaded -> "Save"
                            track.accessRule == TrackAccessRule.REWARDED_AD -> "Free (Ad)"
                            track.accessRule == TrackAccessRule.PAID -> "Buy"
                            else -> "Download"
                        },
                        fontSize = 12.sp
                    )
                }
                IconButton(
                    onClick = onReportClick,
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        Icons.Default.Flag,
                        contentDescription = stringResource(R.string.music_report_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun MusicMiniPlayerBar(
    playerState: MusicPlayerUiState,
    authToken: String?,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val track = playerState.currentTrack ?: return
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onExpand)
            .testTag("music_mini_player"),
        color = RoyalBlueDeep,
        contentColor = Color.White,
        shadowElevation = 8.dp
    ) {
        Column {
            val dur = playerState.durationMs.coerceAtLeast(1L)
            LinearProgressIndicator(
                progress = { (playerState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = GoldAccent,
                trackColor = Color.White.copy(alpha = 0.2f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MusicArtworkThumbnail(
                    trackId = track.trackId,
                    artworkUrl = track.artworkUrl,
                    authToken = authToken,
                    sizeDp = 42
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "${track.artistName} · ${formatMsMmSs(playerState.positionMs)} / ${formatMsMmSs(playerState.durationMs)}",
                        color = TextSecondaryDark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 11.sp
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous track", tint = Color.White)
                }
                IconButton(
                    onClick = onTogglePlayPause,
                    modifier = Modifier.size(48.dp).testTag("mini_player_play_pause")
                ) {
                    if (playerState.isBuffering) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), color = GoldAccent, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play or pause",
                            tint = GoldAccent,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next track", tint = Color.White)
                }
            }
        }
    }
}

@Composable
fun MusicFullPlayerDialog(
    playerState: MusicPlayerUiState,
    likedTrackIds: Set<String>,
    entitledTrackIds: Set<String>,
    authToken: String?,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeek: (Long) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onLike: (MusicTrack) -> Unit,
    onDownload: (MusicTrack) -> Unit,
    onReport: (MusicTrack) -> Unit
) {
    val track = playerState.currentTrack ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Minimize") }
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MusicArtworkThumbnail(track.trackId, track.artworkUrl, authToken, sizeDp = 56)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${track.artistName} · ${track.genre}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                playerState.errorMessage?.let { err ->
                    Surface(
                        color = RoseError.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    ) {
                        Text(err, color = RoseError, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                    }
                }
                val dur = playerState.durationMs.coerceAtLeast(1000L).toFloat()
                Slider(
                    value = playerState.positionMs.toFloat().coerceIn(0f, dur),
                    onValueChange = { onSeek(it.toLong()) },
                    valueRange = 0f..dur
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatMsMmSs(playerState.positionMs), style = MaterialTheme.typography.labelSmall)
                    Text(formatMsMmSs(playerState.durationMs), style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onToggleShuffle, modifier = Modifier.size(48.dp)) {
                        Icon(
                            Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (playerState.shuffleEnabled) VibrantPurple else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onPrevious, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(30.dp))
                    }
                    FilledIconButton(
                        onClick = onTogglePlayPause,
                        modifier = Modifier.size(56.dp),
                        shape = CircleShape
                    ) {
                        Icon(
                            if (playerState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = "Play/Pause",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(30.dp))
                    }
                    IconButton(onClick = onToggleRepeat, modifier = Modifier.size(48.dp)) {
                        Icon(
                            imageVector = when (playerState.repeatMode) {
                                PlaybackRepeatMode.ONE -> Icons.Default.RepeatOne
                                else -> Icons.Default.Repeat
                            },
                            contentDescription = "Repeat mode",
                            tint = if (playerState.repeatMode != PlaybackRepeatMode.OFF) VibrantPurple
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Volume", modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Slider(
                        value = playerState.volume,
                        onValueChange = onVolumeChange,
                        valueRange = 0f..1f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    TextButton(onClick = { onLike(track) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(
                            if (likedTrackIds.contains(track.trackId)) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = if (likedTrackIds.contains(track.trackId)) RoseError else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Like")
                    }
                    TextButton(onClick = { onDownload(track) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(Icons.Default.Download, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(if (entitledTrackIds.contains(track.trackId) || track.accessRule == TrackAccessRule.FREE) "Save Offline" else "Unlock")
                    }
                    TextButton(onClick = { onReport(track) }, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                        Icon(Icons.Default.Flag, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Report")
                    }
                }
                if (playerState.queue.size > 1) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    Text("Up Next (${playerState.queue.size} tracks)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    LazyColumn(modifier = Modifier.heightIn(max = 150.dp)) {
                        items(playerState.queue.indices.toList()) { idx ->
                            val qTrack = playerState.queue[idx]
                            val current = idx == playerState.currentIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectQueueIndex(idx) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}. ${qTrack.title}",
                                    fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                                    color = if (current) VibrantPurple else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(formatSecondsMmSs(qTrack.durationSeconds), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun PlaylistPickerDialog(
    playlists: List<MusicPlaylist>,
    track: MusicTrack,
    onDismiss: () -> Unit,
    onAddToExisting: (playlistId: String) -> Unit,
    onCreateAndAdd: (name: String) -> Unit
) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        title = { Text("Add '${track.title}' to Playlist") },
        text = {
            Column {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("New Playlist Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Button(
                    onClick = { if (newName.trim().length >= 2) onCreateAndAdd(newName.trim()) },
                    enabled = newName.trim().length >= 2,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Create Playlist & Add Track")
                }
                if (playlists.isNotEmpty()) {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 180.dp)) {
                        items(playlists, key = { it.playlistId }) { pl ->
                            ListItem(
                                headlineContent = { Text(pl.name) },
                                supportingContent = { Text("${pl.trackIds.size} tracks") },
                                trailingContent = {
                                    TextButton(onClick = { onAddToExisting(pl.playlistId) }) { Text("Add") }
                                }
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun ReportTrackDialog(
    track: MusicTrack,
    onDismiss: () -> Unit,
    onSubmit: (reason: String, details: String, contact: String) -> Unit
) {
    val reasons = listOf(
        "COPYRIGHT_INFRINGEMENT" to "Copyright Infringement",
        "UNAUTHORIZED_DISTRIBUTION" to "Unauthorized Distribution",
        "EXPLICIT_OR_UNSAFE" to "Explicit / Unsafe Content",
        "STREAM_FRAUD" to "Suspected Stream Manipulation"
    )
    var selectedReason by remember { mutableStateOf(reasons.first().first) }
    var details by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details.trim(), contact.trim()) },
                enabled = details.trim().length >= 5,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Submit Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        title = { Text("Report '${track.title}'") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                reasons.forEach { (key, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedReason = key }
                            .padding(vertical = 2.dp)
                    ) {
                        RadioButton(selected = selectedReason == key, onClick = { selectedReason = key })
                        Text(label, style = MaterialTheme.typography.bodySmall)
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("Evidence / Reason Details") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = contact,
                    onValueChange = { contact = it },
                    label = { Text("Rights Owner Contact (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    )
}

@Composable
fun ArtistPageDialog(
    page: ArtistPageData,
    likedTrackIds: Set<String>,
    entitledTrackIds: Set<String>,
    currentPlayingTrackId: String?,
    isPlaying: Boolean,
    authToken: String?,
    onDismiss: () -> Unit,
    onToggleFollow: () -> Unit,
    onPlayTrack: (List<MusicTrack>, Int) -> Unit,
    onLikeTrack: (MusicTrack) -> Unit,
    onDownloadTrack: (MusicTrack) -> Unit,
    onAddToPlaylist: (MusicTrack) -> Unit,
    onReportTrack: (MusicTrack) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
        title = {
            Column {
                Text(page.artist.stageName, fontWeight = FontWeight.Bold)
                Text(
                    "${page.artist.primaryGenre} · ${page.artist.countryCode} · ${page.artist.followersCount} followers",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                item {
                    if (page.artist.bio.isNotBlank()) {
                        Text(page.artist.bio, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                    }
                    Button(
                        onClick = onToggleFollow,
                        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(if (page.isFollowing) Icons.Default.Check else Icons.Default.PersonAdd, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (page.isFollowing) "Following Artist" else "Follow Artist")
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("Released Tracks (${page.tracks.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                }
                if (page.tracks.isEmpty()) {
                    item {
                        Text("No approved public tracks yet.", style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    items(page.tracks.indices.toList()) { idx ->
                        val t = page.tracks[idx]
                        MusicTrackRow(
                            track = t,
                            isPlaying = isPlaying && currentPlayingTrackId == t.trackId,
                            isLiked = likedTrackIds.contains(t.trackId),
                            isEntitledOrDownloaded = entitledTrackIds.contains(t.trackId),
                            authToken = authToken,
                            onPlay = { onPlayTrack(page.tracks, idx) },
                            onArtistClick = {},
                            onLikeToggle = { onLikeTrack(t) },
                            onDownloadClick = { onDownloadTrack(t) },
                            onAddToPlaylistClick = { onAddToPlaylist(t) },
                            onReportClick = { onReportTrack(t) }
                        )
                    }
                }
            }
        }
    )
}
